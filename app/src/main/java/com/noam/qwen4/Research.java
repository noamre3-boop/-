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
    /** The paragraphs that talk about the question, in their own order. */
    public static String best(String text, String q, int room) {
        String[] words = q.toLowerCase().replaceAll("[^\\p{L}\\d ]", " ").trim().split("\\s+");
        String[] ps = text.split("\n+");
        double[] s = new double[ps.length];
        Integer[] ord = new Integer[ps.length];
        for (int i = 0; i < ps.length; i++) {
            ord[i] = i;
            String l = ps[i].toLowerCase();
            for (String w : words) if (w.length() > 2 && l.contains(w)) s[i] += 1;
            if (l.matches(".*\\d.*")) s[i] += .4;
            if (l.length() < 40) s[i] *= .5;
            if (l.matches(".*(cookie|עוגיות|privacy|newsletter|subscribe|הרשמ).*")) s[i] = 0;
        }
        Arrays.sort(ord, (x, y) -> Double.compare(s[y], s[x]));
        TreeSet<Integer> keep = new TreeSet<>();
        int n = 0;
        for (int i : ord) { if (n >= room || s[i] <= 0) break; if (keep.add(i)) n += Math.min(ps[i].length(), 500); }
        StringBuilder b = new StringBuilder();
        for (int i : keep) b.append(Web.cut(ps[i].trim(), 500)).append('\n');
        return Web.cut(b.toString().trim(), room + 200);
    }
}
