package com.noam.qwen4;

import org.json.*;
import java.util.regex.*;

/** A clear request for a known game needs no thinking: its kind, name, colors and materials are in the words themselves. */
public final class Gamer {
    static final Pattern NEW = Pattern.compile("(?iu)^\\s*(?:קיו[, ]+)?(?:אני רוצה ש|בבקשה )?(?:תבנה|בנה|תיצור|צור|תכין|הכן|תעשה|build|make|create)(?: לי| לנו| me)?(?= )");
    private static final Pattern GAME = Pattern.compile("(?iu)(?:משחק(?:ון)?|game)(?![\\p{L}])");
    private static final String[][] KIND = {{"נחש|snake", "snake", "נחש"}, {"זיכרון|זכרון|memory|pairs", "memory", "משחק זיכרון"}, {"טטריס|tetris|falling blocks", "blocks", "טטריס"}, {"2048", "merge", "2048"}, {"מבוך|maze", "maze3d", "המבוך"}, {"פלאפי(?: בירד)?|flappy(?: bird)?", "fly", "עוף"}, {"שובר לבנים|breakout|bricks", "bricks", "שובר לבנים"}, {"תופס|לתפוס|catch(?:ing)?", "catch", "תפוס"}, {"חלליות|חללית|בחלל|space(?: shooter)?", "shooter", "קרב בחלל"}, {"ריצה|runner|running", "runner", "רץ"}};
    private static final String[][] DEEP = {{"race3d", "מרוץ"}, {"run3d", "ריצה"}, {"shooter3d", "הזירה"}, {"build3d", "עולם הבלוקים"}, {"ball3d", "הכדור"}, {"fly3d", "טיסה"}};
    private static final String[][] COLOR = {{"אדו(?:ם|מה)|red", "red"}, {"כחו(?:ל|לה)|blue", "blue"}, {"ירו(?:ק|קה)|green", "green"}, {"צהו(?:ב|בה)|yellow", "yellow"}, {"שחו(?:ר|רה)|black", "black"}, {"לב(?:ן|נה)|white", "white"}, {"סגו(?:ל|לה)|purple", "purple"}, {"ורו(?:ד|דה)|pink", "pink"}, {"כתו(?:ם|מה)|orange", "orange"}};
    private static final String[][] STUFF = {{"דשא|grass", "grass"}, {"שלג|snow", "snow"}, {"חול|מדבר|sand|desert", "sand"}, {"לבה|lava", "lava"}, {"קרח|ice", "ice"}, {"זהב|gold", "gold"}, {"עץ|wood", "wood"}, {"אבן|stone", "stone"}, {"מתכת|metal", "metal"}, {"ניאון|neon", "neon"}, {"שיש|marble", "marble"}};
    private static final Pattern NAME = Pattern.compile("(?iu)(?:called|named|בשם|שקוראים לו|ששמו|שנקרא)\\s+[\"'׳״]?([\\p{L}\\d][\\p{L}\\d -]{0,24}?)[\"'׳״]?(?=\\s+(?:with|and|עם|ו)|\\s*[,.!]|\\s*$)");
    private static String cut(String s, String re) { return Pattern.compile("(?iu)(?<![\\p{L}])(?:ה|ב|ל|של |עם )?(?:" + re + ")(?![\\p{L}])").matcher(s).replaceAll(" "); }
    private static boolean has(String s, String re) { return !cut(s, re).equals(s); }

    /** Is a new game asked for, and not a change in the one that is open? */
    static boolean fresh(String u) { return NEW.matcher(u).find() && GAME.matcher(u).find(); }

    /** The whole call for the game tool, or null when the request holds wishes that have to be weighed. */
    static JSONObject of(String u) throws JSONException {
        if (u.length() > 170 || !fresh(u) || Agent.OWN.matcher(u).find() || u.matches("(?isu).*(תמונה|תמונות|צירפתי|attached|picture|photo|image|project|פרויקט).*")) return null;
        String s = NEW.matcher(u).replaceFirst(" "), kind = null, title = null;
        Matcher n = NAME.matcher(s);
        if (n.find()) { title = n.group(1).trim(); s = s.substring(0, n.start()) + " " + s.substring(n.end()); }
        Matcher d = Pattern.compile("This one is (\\w+)").matcher(Agent.kind3(u));
        if (d.find()) { kind = d.group(1); for (String[] x : DEEP) if (x[0].equals(kind) && title == null) title = x[1]; }
        else for (String[] k : KIND) if (has(s, k[0])) { kind = k[1]; if (title == null) title = k[2]; break; }
        if (kind == null) return null;
        JSONObject a = new JSONObject().put("kind", kind).put("title", title);
        for (String[] c : COLOR) if (has(s, c[0])) { if (!a.has("hero")) a.put("hero", c[1]); s = cut(s, c[0]); }
        for (String[] m : STUFF) if (has(s, m[0])) { if (!a.has("ground")) a.put("ground", m[1]); s = cut(s, m[0]); }
        if (has(s, "לילה|night")) { a.put("time", "night"); s = cut(s, "לילה|night"); } else if (has(s, "שקיעה|sunset")) { a.put("time", "sunset"); s = cut(s, "שקיעה|sunset"); }
        if (has(s, "מהיר|מהר|fast")) { a.put("speed", 1.4); s = cut(s, "מהיר|מהר|fast"); }
        s = cut(s, "משחק|משחקון|game|games|תלת[ -]?מי?מדי?|three[ -]?d|3[ -]?d|מי?מדי?|מרוץ|מירוץ|מכונית|מכוניות|נהיגה|race|racing|cars?|driving|מיינקראפט|minecraft|בלוקים|קוביות|עולם|blocks?|מטוס|טיסה|plane|flight|flying|יריות|ירי|זירה|shooter|shooting|arena|fps|כדור|מתגלגל|ball|rolling|ריצה|אינסופית|subway|run|runner|endless|like|כמו|בסגנון|style|a|an|the|with|of|in|on|new|חדש|יפה|מגניב|פשוט|nice|cool|simple|לטלפון|רקע|רצפה|ground|background|שחקן|player|בבקשה|please");
        for (String[] k : KIND) s = cut(s, k[0]);
        int left = 0; for (String w : s.trim().split("[^\\p{L}\\d]+")) if (w.length() > 2) left++;
        return left > 1 ? null : a;
    }
}
