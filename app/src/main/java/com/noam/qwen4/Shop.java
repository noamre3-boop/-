package com.noam.qwen4;

import org.json.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Prices of one product in real shops, read from the shops' own pages: name, price, shop and a link that opens. No model is needed for it. */
public final class Shop {
    static final class P {
        String name = "", url = "", store = ""; double price; boolean exact; // exact: the shop's own product data, not text around a link
    }
    static final String CUR = "(?:₪|ש\"ח|ש״ח|ש'ח|שח|NIS|ILS)", NUM = "(\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)";
    static final Pattern PRICE = Pattern.compile(CUR + "\\s{0,3}" + NUM + "|" + NUM + "\\s{0,3}" + CUR);
    /** The request is for a price or for where to buy, and for nothing else that needs thought. */
    static final Pattern ASK = Pattern.compile("(?iu)(מחיר|מחירים|כמה (זה )?עולה|כמה עולים|(ה|ב)?כי זול|הזול ביותר|בזול|איפה (אפשר )?(קונים|לקנות|למצוא)|קישור(ים)? ל(קנ|מוצר|רכיש)|cheapest|price of|how much is|where (can i|to) buy)");
    static final Pattern MORE = Pattern.compile("(?iu)(השווא|תשוו|כדאי|מומלץ|המלצ|יתרונות|חסרונות|טבלה|דירוג|ביקורות|טיסה|טיסות|מלון|מלונות|צימר|דירה|דירות|רכב|ביטוח|מניה|מניות|ביטקוין|דולר|יורו|דלק|compare|review|flight|hotel|תודיע|תעקוב|כל (יום|בוקר)|@)");
    static boolean asks(String t) { return t.length() < 160 && ASK.matcher(t).find() && !MORE.matcher(t).find() && !item(t).isEmpty(); }

    /** Only the product itself, without the words around it. */
    static String item(String t) {
        String s = " " + t.replaceAll("[?!\"״]", " ").replaceAll("(?u)[.,](?!\\d)", " ") + " ";
        s = s.replaceAll("(?u)(?<=\\s)(עד|מתחת ל-?|פחות מ-?) ?\\d[\\d,]*\\s*(שקל(ים)?|ש.?ח|₪)?(?=\\s)", " ");
        for (int i = 0; i < 2; i++) s = s.replaceAll("(?iu)(?<=\\s)(קיו|היי|שלום|תמצא|מצא|תחפש|חפש|תביא|תן|תגיד|תראה|תבדוק|בדוק|לי|את|מה|המחיר|מחיר|מחירים|המחירים|של|הכי|זול|זולה|זולים|הזול|הזולה|ביותר|כמה|זה|עולה|עולים|איפה|אפשר|קונים|לקנות|למצוא|בישראל|בארץ|באינטרנט|אונליין|אתרים|אתר|לאתרים|לאתר|קישור|קישורים|עם|למוצר|למוצרים|לרכישה|לקנייה|בבקשה|עכשיו|היום|אני|רוצה|מחפש|צריך|בזול|איזה|חנות|חנויות|שקל|שקלים|the|cheapest|price|of|how|much|is|where|can|i|buy|to|find|me|a|an|in|israel|online)(?=\\s)", " ");
        s = s.replaceAll("\\s+", " ").trim();
        if (s.matches("(?u)ל[א-ת]{3,}.*") && t.matches("(?isu).*(מחיר|קישור|זול)[^ ]* " + Pattern.quote(s.split(" ")[0]) + ".*")) s = s.substring(1); // "מחיר לאוזניות"
        return s;
    }
    static double limit(String t) { Matcher m = Pattern.compile("(?u)(?:עד|מתחת ל-?|פחות מ-?)\\s*(\\d[\\d,]*)").matcher(t); return m.find() ? num(m.group(1)) : 0; }
    static double num(String s) { try { return Double.parseDouble(s.replace(",", "")); } catch (Exception e) { return 0; } }

    static final Map<String, List<P>> kept = new ConcurrentHashMap<>();
    static List<P> find(String q, double max) throws Exception {
        ExecutorService ex = Executors.newFixedThreadPool(12);
        long end = System.currentTimeMillis() + 15000;
        List<P> all = Collections.synchronizedList(new ArrayList<>());
        try {
            Set<String> seen = ConcurrentHashMap.newKeySet();
            List<Future<?>> jobs = Collections.synchronizedList(new ArrayList<>());
            for (String u : new String[]{"https://www.zap.co.il/search.aspx?keyword=" + Web.enc(q), "https://www.ivory.co.il/catalog.php?act=cat&q=" + Web.enc(q), "https://ksp.co.il/m_action/api/category/?search=" + Web.enc(q)}) jobs.add(ex.submit(() -> page(u, "", "", q, all)));
            List<Future<?>> s = new ArrayList<>();
            for (String x : new String[]{q + " מחיר", q + " לקנות אונליין ₪", q + " השוואת מחירים"}) s.add(ex.submit(() -> {
                try {
                    JSONArray r = Web.search(x); if (talk) System.out.println("  search " + x + ": " + r.length());
                    for (int i = 0; i < r.length(); i++) {
                        JSONObject o = r.getJSONObject(i); String u = o.getString("url");
                        if (u.matches("(?i).*(youtube|facebook|instagram|tiktok|pinterest|wikipedia|reddit|twitter|linkedin)\\..*") || !seen.add(u) || seen.size() > 16) continue;
                        jobs.add(ex.submit(() -> page(u, o.optString("title"), o.optString("snippet"), q, all)));
                    }
                } catch (Exception e) { if (talk) System.out.println("  search " + x + " " + e); }
            }));
            for (Future<?> f : s) try { f.get(Math.max(1, end - 4000 - System.currentTimeMillis()), TimeUnit.MILLISECONDS); } catch (Exception ignored) {}
            for (Future<?> f : new ArrayList<>(jobs)) try { f.get(Math.max(1, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS); } catch (Exception ignored) {}
        } finally { ex.shutdownNow(); }
        List<P> l; synchronized (all) { l = new ArrayList<>(all); }
        return rank(l, q, max);
    }
    /** Only what really is this product, one line for each shop, cheapest first. */
    static List<P> rank(List<P> all, String q, double max) {
        List<P> l = new ArrayList<>();
        for (P p : all) if (p.price > 0 && fits(p.name, q)) l.add(p);
        List<Double> v = new ArrayList<>();
        for (P p : l) v.add(p.price);
        Collections.sort(v);
        if (v.size() >= 4) { double mid = v.get(v.size() / 2); l.removeIf(p -> p.price < mid * .3 || p.price > mid * 6); } // a monthly payment, a case, a crate of them
        if (max > 0) l.removeIf(p -> p.price > max);
        l.sort((a, b) -> Double.compare(a.price, b.price));
        List<P> o = new ArrayList<>();
        Map<String, Integer> n = new HashMap<>();
        Set<String> same = new HashSet<>();
        for (P p : l) if (same.add(p.store + p.price) && n.merge(p.store, 1, Integer::sum) <= 2 && o.size() < 8) o.add(p);
        return o;
    }
    static final Pattern EXTRA = Pattern.compile("(?iu)(כיסוי|כריות|מגן|נרתיק|מטען|כבל|רצועה|מדבקה|חלק חילוף|סוללה ל|תואם ל|מעמד|מחודש|מוחדש|משומש|יד שנייה|\\bcase\\b|cover|refurb|\\bused\\b|renewed|protector|strap|replacement|ear ?pads?)");
    static boolean fits(String name, String q) {
        if (name.length() < 4) return false;
        Matcher x = EXTRA.matcher(name);
        if (x.find() && !EXTRA.matcher(q).find()) return false;
        String n = same(name), flat = n.replaceAll("[^\\p{L}\\d]", "");
        Set<String> has = Research.roots(n);
        int model = 0, words = 0, hit = 0;
        for (String w : same(q).replaceAll("[^\\p{L}\\d%]", " ").trim().split("\\s+")) {
            if (w.matches("\\d+%?")) { if (!Pattern.compile("(?<!\\d)" + w.replace("%", "") + "(?!\\d)").matcher(n).find()) return false; model++; } // a size or a model number is never optional
            else if (w.matches("[a-z\\d]+")) { if (!(w.length() < 3 ? n.matches("(?s).*(?<![a-z])" + w + "(?![a-z]).*") : flat.contains(w))) return false; model++; }
            else if (w.length() > 1) { words++; if (has.contains(Research.root(w)) || flat.contains(w)) hit++; }
        }
        return model > 1 ? true : words == 0 ? model > 0 : hit >= Math.ceil(words * .6);
    }
    static final String[][] BRANDS = {{"סוני", "sony"}, {"לוגיטק|לוג'יטק", "logitech"}, {"סמסונג", "samsung"}, {"אפל", "apple"}, {"אייפון|איפון", "iphone"}, {"שיאומי|שאומי", "xiaomi"}, {"בוז|בוס", "bose"}, {"דייסון", "dyson"}, {"גלקסי", "galaxy"}, {"איירפודס|אירפודס", "airpods"}, {"פלייסטיישן", "playstation"}, {"נינטנדו", "nintendo"}, {"לנובו", "lenovo"}, {"פיליפס", "philips"}, {"אייפד", "ipad"}, {"מקבוק", "macbook"}, {"פרו", "pro"}, {"קוקה.קולה", "קולה"}, {"אולטרה", "ultra"}};
    /** One spelling for names that are written both ways. */
    static String same(String t) { String s = t.toLowerCase(); for (String[] b : BRANDS) s = s.replaceAll("(?<![א-ת])ל?(" + b[0] + ")(?![א-ת])", b[1]); return s; }

    static volatile boolean talk; // for the tests
    static void page(String url, String title, String snippet, String q, List<P> out) {
        int before = out.size();
        try {
            Web.visit(url);
            String[] r = Web.get(url, null);
            if (r[2].trim().startsWith("{")) ksp(new JSONObject(r[2]), out);
            else read(r[2], r[0], q, out);
        if (talk) { int n = 0; Matcher m = PRICE.matcher(r[2]); while (m.find()) n++; synchronized (out) { System.out.println("  page " + url + " letters " + r[2].length() + " prices " + n + " found " + out.size()); } }
        } catch (Exception e) { if (talk) System.out.println("  page " + url + " " + e); }
        if (out.size() == before && !snippet.isEmpty()) { // the page is closed to us: what the search engine shows of it
            Matcher m = PRICE.matcher(snippet);
            if (m.find()) add(out, title, url, url, m.group(1) != null ? m.group(1) : m.group(2), false);
        }
    }
    static void ksp(JSONObject j, List<P> out) {
        JSONObject r = j.optJSONObject("result"); JSONArray a = r == null ? null : r.optJSONArray("items");
        for (int i = 0; a != null && i < Math.min(25, a.length()); i++) { JSONObject o = a.optJSONObject(i); if (o != null) add(out, o.optString("name"), "https://ksp.co.il/web/item/" + o.optString("uin"), "https://ksp.co.il", String.valueOf(o.optDouble("min_price", o.optDouble("price", 0))), true); }
    }
    static void add(List<P> out, String name, String link, String page, String price, boolean exact) {
        P p = new P();
        p.name = Web.cut(Web.strip(name).replaceAll("\\s*[|–-]\\s*[^|–-]{0,30}$", m(name)), 110); p.price = num(price); p.exact = exact;
        try { URL u = new URL(new URL(page), Web.unescape(link)); if (!u.getProtocol().startsWith("http")) return; p.url = u.toString(); p.store = store(u.getHost()); } catch (Exception e) { return; }
        if (p.price > 0 && !p.name.isEmpty()) out.add(p);
    }
    private static String m(String name) { return name.contains("|") ? "" : "$0"; } // the shop's name after a bar at the end of a title
    static String store(String host) {
        String h = host.toLowerCase().replaceFirst("^(www|m|shop|store)\\.", "");
        String[][] n = {{"zap.co.il", "זאפ"}, {"ksp.co.il", "KSP"}, {"ivory.co.il", "אייבורי"}, {"bug.co.il", "באג"}, {"shufersal.co.il", "שופרסל"}, {"rami-levy.co.il", "רמי לוי"}, {"payngo.co.il", "מחסני חשמל"}, {"lastprice.co.il", "לאסט פרייס"}, {"super-pharm.co.il", "סופר-פארם"}, {"amazon.com", "אמזון"}, {"amazon.co.il", "אמזון"}, {"ybitan.co.il", "יינות ביתן"}, {"carrefour.co.il", "קרפור"}, {"victoryonline.co.il", "ויקטורי"}, {"quik.co.il", "קוויק"}, {"ebay.com", "eBay"}, {"idigital.co.il", "iDigital"}};
        for (String[] x : n) if (h.endsWith(x[0])) return x[1];
        return h;
    }
    static void read(String html, String url, String q, List<P> out) {
        // the shop's own data about the product
        Matcher j = Pattern.compile("(?is)<script[^>]+application/ld\\+json[^>]*>(.*?)</script>").matcher(html);
        int n = out.size();
        while (j.find()) try { walk(new JSONTokener(j.group(1).trim().replaceAll("^/\\*.*?\\*/", "")).nextValue(), url, out, 0); } catch (Exception ignored) {}
        if (out.size() == n) {
            Matcher p = Pattern.compile("(?is)<meta[^>]+(?:property|name|itemprop)=[\"'](?:og:price:amount|product:price:amount|price)[\"'][^>]+content=[\"']([\\d.,]+)").matcher(html), t = Pattern.compile("(?is)<title[^>]*>(.*?)</title>").matcher(html), c = Pattern.compile("(?is)price:currency[\"'][^>]+content=[\"'](\\w+)").matcher(html);
            if (p.find() && t.find() && (!c.find() || c.group(1).equalsIgnoreCase("ILS"))) add(out, t.group(1), url, url, p.group(1), true);
        }
        // a list of products: a link that names the product, and a price next to it
        String h = html.replaceAll("(?is)<(script|style|noscript|svg|head)\\b.*?</\\1>", " ").replaceAll("(?s)<!--.*?-->", " ");
        Matcher a = Pattern.compile("(?is)<a\\b([^>]*)>(.{0,3000}?)</a>").matcher(h);
        List<Object[]> l = new ArrayList<>();
        while (a.find() && l.size() < 80) {
            Matcher u = Pattern.compile("(?i)href=[\"']([^\"'#]+)").matcher(a.group(1));
            if (!u.find() || u.group(1).startsWith("javascript")) continue;
            String t = words(a.group(2));
            Matcher k = Pattern.compile("(?i)(?:title|aria-label|alt)=[\"']([^\"']{6,})").matcher(a.group());
            if (!fits(PRICE.matcher(t).replaceAll(""), q)) { if (k.find() && fits(k.group(1), q)) t = Web.unescape(k.group(1)) + " " + t; else continue; }
            l.add(new Object[]{u.group(1), t, a.start(), a.end()});
        }
        for (int i = 0; i < l.size(); i++) {
            Object[] x = l.get(i);
            int e = (int) x[3], to = Math.min(h.length(), e + 2500);
            for (int k = i + 1; k < l.size(); k++) if (!l.get(k)[0].equals(x[0])) { to = Math.min(to, (int) l.get(k)[2]); break; }
            String v = cheapest((String) x[1]);
            if (v == null) v = cheapest(words(h.substring(e, Math.max(e, to))));
            if (v != null) add(out, PRICE.matcher((String) x[1]).replaceAll(" ").replaceAll("\\s+", " ").trim(), (String) x[0], url, v, false);
        }
        if (out.size() == n) { // a page that only tells the prices in words
            String[] t = Web.text(html).split("\n+");
            for (int i = 0, c = 0; i < t.length && c < 6; i++) if (t[i].length() < 160 && fits(PRICE.matcher(t[i]).replaceAll(" "), q)) {
                String v = cheapest(t[i]);
                if (v == null && i + 1 < t.length && t[i + 1].length() < 60) v = cheapest(t[i + 1]);
                if (v != null) { add(out, PRICE.matcher(t[i]).replaceAll(" ").replaceAll("[|#*]", " ").replaceAll("\\s+", " ").trim(), url, url, v, false); c++; }
            }
        }
    }
    /** The price that is paid: not the monthly one, not the delivery, not what is saved. */
    static String cheapest(String t) {
        Matcher m = PRICE.matcher(Web.cut(t, 700));
        String best = null;
        int n = 0;
        while (m.find() && n < 3) {
            String b = t.substring(Math.max(0, m.start() - 16), m.start()), a = t.substring(m.end(), Math.min(t.length(), m.end() + 14)), v = m.group(1) != null ? m.group(1) : m.group(2);
            if (b.matches("(?su).*(במקום|קודם|לפני|משלוח|חיסכון|חסכת|הנחה|קופון|תשלומים של|x |X ).*") || a.matches("(?su).*(לחודש|בחודש|הנחה|ל-?100|ליחידה).*") || num(v) <= 0) continue;
            n++;
            if (best == null || num(v) < num(best) && num(v) > num(best) * .35) best = v;
        }
        return best;
    }
    private static void walk(Object o, String page, List<P> out, int deep) {
        if (deep > 9 || out.size() > 400) return;
        if (o instanceof JSONArray) { JSONArray a = (JSONArray) o; for (int i = 0; i < Math.min(60, a.length()); i++) walk(a.opt(i), page, out, deep + 1); return; }
        if (!(o instanceof JSONObject)) return;
        JSONObject j = (JSONObject) o;
        if (String.valueOf(j.opt("@type")).contains("Product") && j.has("offers")) { offers(j.opt("offers"), j.optString("name"), j.optString("url", page), page, out); return; }
        for (Iterator<String> i = j.keys(); i.hasNext(); ) walk(j.opt(i.next()), page, out, deep + 1);
    }
    private static void offers(Object f, String name, String link, String page, List<P> out) {
        if (f instanceof JSONArray) { for (int i = 0; i < Math.min(4, ((JSONArray) f).length()); i++) offers(((JSONArray) f).opt(i), name, link, page, out); return; }
        if (!(f instanceof JSONObject)) return;
        JSONObject o = (JSONObject) f;
        Object s = o.opt("priceSpecification"); if (s instanceof JSONArray) s = ((JSONArray) s).opt(0);
        JSONObject sp = s instanceof JSONObject ? (JSONObject) s : new JSONObject();
        String cur = o.optString("priceCurrency", sp.optString("priceCurrency", "ILS")), v = o.optString("price", o.optString("lowPrice", sp.optString("price", "")));
        if (!cur.matches("(?i)ILS|NIS|₪|") || o.optString("availability").matches("(?i).*(OutOfStock|SoldOut|Discontinued).*")) return;
        String u = o.optString("url", ""); add(out, name, u.isEmpty() ? link.isEmpty() ? page : link : u, page, v, true);
    }
    /** The words, with a space where a tag was, so that two prices do not run together. */
    static String words(String h) { return Web.unescape(h.replaceAll("<[^>]+>", " ")).replaceAll("\\s+", " ").trim(); }
    static String money(double v) { return "₪" + (v == Math.rint(v) ? String.format(Locale.US, "%,.0f", v) : String.format(Locale.US, "%,.2f", v)); }
    static String link(P p) { return "[" + p.name.replaceAll("[\\[\\]]", " ").trim() + "](" + p.url.replace("(", "%28").replace(")", "%29").replace(" ", "%20") + ")"; }
    /** The whole answer, ready for the user. */
    static String run(String product, double max) throws Exception {
        String q = item(product); if (q.isEmpty()) q = product.trim();
        if (max <= 0) max = limit(product);
        List<P> l = find(q, max);
        if (l.isEmpty()) return "NO PRICES FOUND for " + q + (max > 0 ? " up to " + money(max) : "") + ". Use web_research with other words, or browse a shop.";
        P b = l.get(0);
        StringBuilder s = new StringBuilder("**הכי זול שמצאתי: " + money(b.price) + "** ב" + (b.store.matches("[א-ת].*") ? "" : "-") + b.store + "\n" + link(b) + "\n");
        if (l.size() > 1) { s.append("\nעוד מחירים:\n"); for (int i = 1; i < l.size(); i++) s.append(i).append(". ").append(money(l.get(i).price)).append(", ").append(l.get(i).store).append(": ").append(link(l.get(i))).append('\n'); }
        return s.append("\nקראתי את המחירים עכשיו מהאתרים. משלוח לא תמיד כלול, אז כדאי להציץ בדף לפני שקונים.").toString();
    }
    public static void main(String[] a) throws Exception { talk = true; for (String q : a) { long t = System.currentTimeMillis(); System.out.println("### " + q + " -> " + item(q)); System.out.println(run(q, 0)); System.out.println((System.currentTimeMillis() - t) / 1000.0 + "s\n"); } }
}
