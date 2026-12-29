package com.noam.qwen4;

import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Names, years and places are where a small model is wrong with the most confidence. A few lines from Wikipedia, brought before it answers, settle it. */
public final class Fact {
    static final Pattern ASK = Pattern.compile("(?iu)^(?:קיו[, ]+)?(?:תגיד לי |אתה יודע |תזכיר לי )?(מי (?:היה|הייתה|היו|כתב|כתבה|המציא|המציאה|גילה|גילתה|הקים|ייסד|ניצח|זכה|צייר|הלחין|שר|שרה|ביים|זה|זאת|זו|הוא|היא)|מתי (?:נולד|נולדה|מת|מתה|הוקם|הוקמה|קם|קמה|התחיל|התחילה|נגמר|היה|הייתה|היו|פרץ|פרצה|נחתם|יצא|יצאה)|באיזו שנה|איפה (?:נמצא|נמצאת|נולד|נולדה|נמצאים)|מה(?:י|ו)? (?:בירת|הבירה של|שפת|המטבע של|זה|פירוש)|מהי|מהו|כמה (?:תושבים|אנשים (?:גרים|חיים))|באיזו (?:מדינה|עיר|יבשת)|who (?:is|was|wrote|invented|discovered|founded|painted)|when (?:was|did)|where is|what is the capital) ?(.{2,90}?)[ ?.!]*$");
    static boolean fits(String t) { return t.length() < 130 && ASK.matcher(t.trim()).matches() && !t.matches("(?su).*(בתמונה|אצלי|שלי|שלך|אתה|היום|עכשיו|מחיר|עולה|מזג|השעה|\\.co|picture|my |your ).*"); }

    static String look(String user) {
        if (!fits(user)) return "";
        ExecutorService x = Executors.newSingleThreadExecutor();
        try { return x.submit(() -> find(user)).get(3500, TimeUnit.MILLISECONDS); } catch (Exception e) { return ""; } finally { x.shutdownNow(); }
    }
    static String find(String user) throws Exception {
        String l = user.matches("(?s).*[\\u05d0-\\u05ea].*") ? "he" : "en", q = user.replaceAll("[?!]", " ").trim();
        String core = l.equals("he") ? (" " + q + " ").replaceAll("(?u) (קיו|תגיד|לי|אתה|יודע|מי|מתי|איפה|מה|מהי|מהו|זה|זאת|זו|הוא|היא|את|של|באיזו|איזה|שנה|היה|הייתה|היו|נמצא|נמצאת)(?= )", " ").replaceAll("(?u) (מי|מתי|איפה|מה|זה|את|של|היה|הייתה)(?= )", " ").trim() : q.replaceAll("(?i)^(who|when|where|what) (is|was|did|wrote|invented)( the)? ", "");
        if (core.length() < 2) core = q;
        JSONObject j = new JSONObject(Web.get("https://" + l + ".wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=3&prop=extracts%7Cinfo&inprop=url&explaintext=1&exlimit=3&exintro=1&gsrsearch=" + Web.enc(core), null)[2]);
        JSONArray r = j.has("query") ? pages(j) : new JSONArray();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < r.length() && b.length() < 1100; i++) {
            JSONObject o = r.getJSONObject(i); String t = o.optString("extract").trim();
            if (t.length() < 40) continue;
            String cut = t.length() < 520 ? t : Web.cut(t, 260) + " … " + Web.cut(Research.best(t.substring(260), user, 260), 300);
            b.append("\n- ").append(o.optString("title")).append(" (").append(o.optString("fullurl")).append("): ").append(cut.replaceAll("\\s+", " "));
            if (i == 0 && b.length() > 600) break;
        }
        return b.length() == 0 ? "" : "\n(From Wikipedia just now. Answer from it, and trust it over your memory; if it does not say, use web_search. End with the link of the page you used:" + b + ")";
    }
    private static JSONArray pages(JSONObject j) throws JSONException {
        JSONObject p = j.getJSONObject("query").getJSONObject("pages"); List<JSONObject> l = new ArrayList<>();
        for (Iterator<String> i = p.keys(); i.hasNext(); ) l.add(p.getJSONObject(i.next()));
        l.sort((a, b) -> a.optInt("index") - b.optInt("index")); return new JSONArray(l);
    }
    public static void main(String[] a) throws Exception { for (String q : a) System.out.println("### " + q + " " + fits(q) + look(q)); }
}
