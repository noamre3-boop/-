package com.noam.qwen4;

import org.json.*;
import java.util.regex.*;

/** Simple phone commands that are clear without a model: done at once, also while the model sleeps. Only whole-sentence matches. */
public class Quick {
    public static class Hit { public String tool; public JSONObject args; public String say; }
    static final String PLEASE = "(?:(?:קיו|היי|בבקשה|תוכל|אפשר|אתה יכול|please|can you|hey|qiu)[, ]+)*", END = "(?: לי)?(?: בבקשה| עכשיו| please| now)?[ .!?]*";
    static final String ON = "(?:תדליק|תפעיל|הדלק|הפעל|להדליק|להפעיל|turn on|switch on)(?: לי)?", OFF = "(?:תכבה|תסגור|כבה|לכבות|תבטל|turn off|switch off)(?: לי)?";

    static Hit hit(String tool, String say, Object... kv) {
        Hit h = new Hit(); h.tool = tool; h.say = say; h.args = new JSONObject();
        try { for (int i = 0; i < kv.length; i += 2) h.args.put((String) kv[i], kv[i + 1]); } catch (JSONException e) { throw new RuntimeException(e); }
        return h;
    }
    static Matcher m(String re, String t) { Matcher m = Pattern.compile("(?iu)^" + PLEASE + "(?:" + re + ")" + END + "$").matcher(t); return m.matches() ? m : null; }
    static int num(String s) {
        if (s.matches("\\d+")) return Integer.parseInt(s);
        String[] w = {"דקה|אחת|one", "שתיים|שתי|two", "שלוש|three", "ארבע|four", "חמש|five", "שש|six", "שבע|seven", "שמונה|eight", "תשע|nine", "עשר|ten"};
        for (int i = 0; i < w.length; i++) if (s.matches(w[i])) return i + 1;
        return 0;
    }

    /** null when the sentence is not one of these. {r} in say is replaced with the tool's own numbers. */
    public static Hit match(String text) {
        String t = text.trim().replaceAll("[\\u200e\\u200f\"״]", "").replaceAll("\\s+", " ");
        if (t.length() > 60) return null;
        Matcher x;
        if (m(ON + " (?:את )?ה?פנס|" + ON + " (?:the )?flashlight|(?:the )?flashlight on", t) != null) return hit("device", "הפנס דולק.", "setting", "flashlight", "value", "on");
        if (m(OFF + " (?:את )?ה?פנס|" + OFF + " (?:the )?flashlight|(?:the )?flashlight off", t) != null) return hit("device", "הפנס כבוי.", "setting", "flashlight", "value", "off");
        if (m("כמה (?:אחוז(?:ים)? )?(?:יש לי )?(?:ב)?ה?סוללה|מה (?:מצב|אחוז) (?:ה)?סוללה(?: שלי)?|כמה סוללה (?:יש|נשאר(?:ה)?)(?: לי)?|(?:what is|what's) my battery(?: level)?|battery level", t) != null) return hit("device", "{battery}", "setting", "status");
        if ((x = m("(?:תשים|שים|תקבע|תגביר|תנמיך|תעביר|תוריד|תעלה|set)(?: לי)? (?:את )?(?:the )?(?:ה?ווליום|ה?עוצמה|ה?עוצמת (?:ה)?קול|volume) (?:ל|על |to )-?(\\d{1,3}) ?(?:%|אחוז(?:ים)?)?", t)) != null && num(x.group(1)) <= 100) return hit("device", "העוצמה " + x.group(1) + "%.", "setting", "volume", "value", x.group(1));
        if ((x = m("(?:תשים|שים|תפעיל|תכוון|set)(?: לי)? (?:a )?(?:טיימר|timer) (?:ל|של |על |for )-?(\\d{1,3}|\\p{L}+) (?:דקות|דקה|דק'|minutes?|min)", t)) != null && num(x.group(1)) > 0) return hit("clock", "טיימר ל-" + num(x.group(1)) + " דקות פועל.", "action", "timer", "minutes", num(x.group(1)));
        if (m("(?:תשים|שים|תפעיל)(?: לי)? טיימר (?:ל|של |על )דקה", t) != null) return hit("clock", "טיימר לדקה פועל.", "action", "timer", "minutes", 1);
        if ((x = m("(?:תשים|שים|תקבע|תכוון|תעיר אותי|set)(?: לי)?(?: an?)? ?(?:שעון(?: מעורר)?|alarm)? ?(?:ל|ב|על |for |at )-?(\\d{1,2}):(\\d{2})", t)) != null && t.matches("(?iu).*(שעון|תעיר|alarm).*") && num(x.group(1)) < 24 && num(x.group(2)) < 60) {
            String at = String.format("%02d:%s", num(x.group(1)), x.group(2));
            return hit("clock", "שעון מעורר ל-" + at + ".", "action", "alarm", "time", at);
        }
        if (m("שיר הבא|תעביר (?:את ה)?שיר|(?:ה)?שיר הבא|next song", t) != null) return hit("media", "עברתי לשיר הבא.", "action", "next");
        if (m("שיר קודם|תחזיר (?:את ה)?שיר|(?:ה)?שיר הקודם|previous song", t) != null) return hit("media", "חזרתי לשיר הקודם.", "action", "previous");
        if (m("תעצור את ה?(?:מוזיקה|שיר)|pause(?: the)? music|stop(?: the)? music", t) != null) return hit("media", "עצרתי.", "action", "pause");
        if (m("תמשיך את ה?(?:מוזיקה|שיר)|resume(?: the)? music", t) != null) return hit("media", "ממשיך לנגן.", "action", "play");
        if ((x = m("(?:תפתח|פתח|לפתוח|open)(?: לי)? (?:את )?(?:the )?(?:אפליקציית )?([\\p{L}\\d'’. -]{2,24})", t)) != null) {
            String n = x.group(1).trim();
            if (!n.matches("(?iu).*( ו|ותגיד|וגם| and |אתר|קובץ|תמונה|site|file|דלת).*") && !n.contains(".") && known(n)) return hit("open_app", "פתחתי את " + n + ".", "name", n);
        }
        return null;
    }
    /** Only apps with a known name; anything else goes to the model. */
    public static java.util.function.Predicate<String> apps = n -> false;
    static boolean known(String n) { return apps.test(n); }

    public static String say(Hit h, String result) {
        if (h.say.equals("{battery}")) { Matcher b = Pattern.compile("Battery (\\d+)%( charging)?").matcher(result); return b.find() ? "הסוללה על " + b.group(1) + "%" + (b.group(2) != null ? ", בטעינה." : ".") : result; }
        return h.say;
    }
}
