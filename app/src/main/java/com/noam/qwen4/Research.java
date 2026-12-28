package com.noam.qwen4;

import org.json.*;
import java.util.*;
import java.util.concurrent.*;

/** Several searches at once, and the best pages of each one read at the same time. One step instead of ten. */
public class Research {
    public static String run(String questions) throws Exception {
        List<String> qs = new ArrayList<>();
        for (String q : questions.split("[|\\n]")) if (!q.trim().isEmpty() && qs.size() < 4) qs.add(q.trim());
        if (qs.isEmpty()) throw new Exception("questions is empty");
        ExecutorService ex = Executors.newFixedThreadPool(8);
        long end = System.currentTimeMillis() + 26000;
        try {
            List<Future<JSONArray>> found = new ArrayList<>();
            for (String q : qs) found.add(ex.submit(() -> Web.search(q)));
            Set<String> used = ConcurrentHashMap.newKeySet();
            List<List<Object[]>> pages = new ArrayList<>();
            StringBuilder b = new StringBuilder();
            String err = "";
            int per = qs.size() == 1 ? 4 : 2, room = 5600 / Math.max(1, qs.size() * per);
            for (int i = 0; i < qs.size(); i++) {
                List<Object[]> l = new ArrayList<>();
                pages.add(l);
                JSONArray r;
                try { r = found.get(i).get(Math.max(1, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS); } catch (ExecutionException e) { err = String.valueOf(e.getCause().getMessage()); continue; } catch (TimeoutException e) { err = "timeout"; continue; }
                for (int k = 0; k < r.length() && l.size() < per; k++) {
                    JSONObject o = r.getJSONObject(k);
                    String u = o.getString("url"), host = u.replaceAll("^https?://(www\\.)?([^/]+).*$", "$2");
                    if (host.matches(".*(youtube|facebook|instagram|tiktok|pinterest)\\.com") || !used.add(host + i)) continue;
                    String q = qs.get(i);
                    l.add(new Object[]{o, ex.submit(() -> best(Web.read(u).optString("text"), q, room))});
                }
            }
            for (int i = 0; i < qs.size(); i++) {
                b.append("## ").append(qs.get(i)).append('\n');
                for (Object[] p : pages.get(i)) {
                    JSONObject o = (JSONObject) p[0];
                    String t;
                    try { @SuppressWarnings("unchecked") Future<String> f = (Future<String>) p[1]; t = f.get(Math.max(1, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS); } catch (Exception e) { t = ""; }
                    b.append("- ").append(o.optString("title")).append(" (").append(o.optString("url")).append(")\n").append(t.length() > 60 ? t : o.optString("snippet")).append('\n');
                }
                if (pages.get(i).isEmpty()) b.append("(nothing found").append(err.isEmpty() ? "" : ": " + err).append(")\n");
            }
            return b.toString();
        } finally { ex.shutdownNow(); }
    }
    /** What the user asked in this turn. Long pages are cut around it. */
    public static volatile String question = "";

    /** The bare root of a word: small spelling and prefix changes in Hebrew and endings in English no longer matter. */
    static String root(String w) {
        if (w.matches("[\\u05d0-\\u05ea]+")) {
            String s = w;
            if (s.length() > 4) s = s.replaceFirst("^(וה|ול|וב|שה|של|מה|לה|כש)", "");
            if (s.length() > 3) s = s.replaceFirst("^[הובלכמשת]", "");
            if (s.length() > 4) s = s.replaceFirst("(ים|ות|ית|תי|נו)$", "");
            s = s.replaceAll("(?<=.)[וי]", "").replace('ך', 'כ').replace('ם', 'מ').replace('ן', 'נ').replace('ף', 'פ').replace('ץ', 'צ');
            return s.length() < 2 ? w : s;
        }
        return w.length() > 4 ? w.replaceFirst("(ing|ed|es|s)$", "") : w;
    }
    static Set<String> roots(String t) { Set<String> o = new LinkedHashSet<>(); for (String w : t.toLowerCase().replaceAll("[^\\p{L}\\d%]", " ").trim().split("\\s+")) if (w.length() > 2 || w.matches("\\d+")) o.add(root(w)); return o; }

    /** The paragraphs that talk about the question, in their own order. Rare words count more than words that are everywhere on the page. */
    public static String best(String text, String q, int room) {
        List<String> ps = new ArrayList<>();
        Set<String> once = new HashSet<>();
        for (String p : text.split("\n+")) { p = p.trim(); if (p.length() > 1 && once.add(p)) ps.add(p); }
        List<Set<String>> has = new ArrayList<>();
        Map<String, Integer> df = new HashMap<>();
        for (String p : ps) { Set<String> r = roots(p); has.add(r); for (String w : r) df.merge(w, 1, Integer::sum); }
        Set<String> want = roots(q);
        double[] s = new double[ps.size()];
        Integer[] ord = new Integer[ps.size()];
        for (int i = 0; i < s.length; i++) {
            ord[i] = i;
            for (String w : want) if (has.get(i).contains(w)) s[i] += Math.log(1 + (double) s.length / df.get(w));
            String l = ps.get(i);
            if (s[i] > 0 && l.matches(".*\\d.*")) s[i] += .8;
            if (l.length() < 40) s[i] *= .5;
            if (l.toLowerCase().matches(".*(cookie|עוגיות|newsletter|הרשמ).*")) s[i] = 0;
        }
        for (int i = 1; i < s.length; i++) if (ps.get(i - 1).length() < 60 && s[i - 1] > 0) s[i] += s[i - 1]; // a paragraph under a fitting title
        Arrays.sort(ord, (x, y) -> Double.compare(s[y], s[x]));
        TreeSet<Integer> keep = new TreeSet<>();
        int n = 0;
        for (int i : ord) { if (n >= room || s[i] <= 0) break; if (keep.add(i)) { n += Math.min(ps.get(i).length(), 600); if (i + 1 < s.length && n < room && ps.get(i).length() > 60 && ps.get(i + 1).length() > 60) { keep.add(i + 1); n += Math.min(ps.get(i + 1).length(), 600); } } }
        StringBuilder b = new StringBuilder();
        for (int i : keep) b.append(Web.cut(ps.get(i), 600)).append('\n');
        return Web.cut(b.toString().trim(), room + 300);
    }
    /** A long text: its beginning, then the parts about the question. */
    public static String focus(String text, String extra, int room) {
        if (text.length() <= room) return text;
        String b = best(text.substring(Math.min(text.length(), 500)), question + " " + extra, room - 700);
        return text.substring(0, Math.min(text.length(), 500)) + "…\n(The page is long, " + text.length() + " letters. The parts about this task:)\n" + b;
    }
    /** Added under a page that goes on below: what further down fits the task. */
    public static String below(String shown, String full) {
        if (full.length() < 2500) return "";
        StringBuilder rest = new StringBuilder();
        for (String l : full.split("\n+")) if (l.trim().length() > 25 && !shown.contains(Web.cut(l.trim(), 60).replace("…", ""))) rest.append(l.trim()).append('\n');
        String b = best(rest.toString(), question, 700);
        return b.length() < 40 ? "" : "\n(Further down on this page, about this task:)\n" + b;
    }
}
