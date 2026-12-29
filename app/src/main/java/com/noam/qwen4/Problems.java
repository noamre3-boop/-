package com.noam.qwen4;

import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;

/**
 * Everything that went wrong, in one file that stays on the device: what was asked, what was wrong, and what solved it.
 * It is used at once (what fits the next task is told to the model before it starts) and it is kept in the form that training needs.
 */
public final class Problems {
    /** One problem in a line. Set by whoever knows where files go; without it nothing is kept. */
    public static volatile File file; /** A folder where the user can open the readable list and the training file, or null. */ public static volatile File open;
    private static final Pattern SECRET = Pattern.compile("(?iu)(סיסמ|password|passwd|api[ _-]?key|secret|token\\s*[:=]|\\b\\d{13,19}\\b|bearer )");
    static final Pattern SAID = Pattern.compile("(?iu)^.{0,40}?(לא (עובד|עבד|נכון|טוב|הצליח|הצלחת|מה שביקשתי|ביקשתי|התכוונתי|קרה כלום|נפתח|מדויק|פעל|קשור)|טעית|זו? טעות|יש טעות|שגוי|גרוע|פיספסת|פספסת|נכשל|תקוע|wrong|(did ?n.?t|not) work|not what i)");
    public static boolean complaint(String t) { return t.length() < 220 && SAID.matcher(t.trim()).find(); }

    /** Seen in tests with Megamix before anyone used it: what went wrong, and what to do instead. */
    static final String[][] KNOWN = {
        {"game", "המשחק נגמר לבד מיד אחרי ההתחלה", "Never compare a thing with itself when looking for a hit: skip the head and the first three segments. The game cannot end before the player has moved."},
        {"game", "הדמות זזה באלכסון במקום בכיוון אחד", "On a grid move on one axis only: {x:1,y:0} or {x:0,y:1}. Ignore a turn straight back."},
        {"game", "הצעדים לא קורים, כי frame % 10 עם מספר לא שלם", "Never use frame % n for time. Add up seconds: acc += dt; while (acc >= step) { acc -= step; move(); }"},
        {"game", "הלוח נשאר 400 על 400 ולא ממלא את המסך", "Take every size from innerWidth and innerHeight, and work them out again in resize."},
        {"game", "הטקסט במשחק באנגלית כשביקשו בעברית", "Every word on the screen is in the language of the request."},
        {"game", "lastTickTime is not defined", "Declare every variable with let at the top of the script before any function uses it."},
        {"game", "initAudio is not defined", "When you call a new function, write that function too, in the same answer."},
        {"game", "Unexpected token '<'", "No HTML and no <script> tags inside JavaScript. HTML goes to its own block."},
        {"game", "Unexpected token ')'", "Count the brackets of every function before you close it. Prefer short functions."},
        {"game", "שום דבר לא זז במרוץ התלת־ממדי", "Call requestAnimationFrame(loop) as the last line of loop and once at the start. The keys change a speed that loop adds to the position, and the camera follows the player."},
        {"game", "התוספת נכתבה אבל לא נכנסה לקוד", "Give whole functions from the first line to the last. Never write ... for code that stays."},
        {"answer", "אמר שעשה, בלי שבאמת עשה", "Say that something was done only after a tool returned that it worked."},
    };

    /** solved: what was right in the end is in good. */
    public static synchronized void note(String kind, String ask, String wrong, String bad, String good, boolean solved) {
        if (file == null || wrong == null || wrong.trim().length() < 4) return;
        try {
            wrong = Web.cut(wrong.replaceAll("\\s+", " ").trim(), 500); if (SECRET.matcher(ask + "\n" + wrong + "\n" + bad + "\n" + good).find()) return;
            List<JSONObject> l = all(); String same = kind + shape(wrong);
            for (JSONObject o : l) if ((o.optString("kind") + shape(o.optString("wrong"))).equals(same) && o.optString("ask").equals(Web.cut(ask, 1500))) { // the same again: counted, and a solution is added when there is one now
                o.put("times", o.optInt("times", 1) + 1).put("ts", System.currentTimeMillis()); if (solved) o.put("solved", true).put("bad", Web.cut(bad, 9000)).put("good", Web.cut(good, 9000)); save(l); return; }
            l.add(new JSONObject().put("id", "p" + System.nanoTime()).put("ts", System.currentTimeMillis()).put("kind", kind).put("ask", Web.cut(ask, 1500)).put("wrong", wrong).put("bad", Web.cut(bad, 9000)).put("good", Web.cut(good, 9000)).put("solved", solved).put("times", 1));
            while (l.size() > 1500) l.remove(0); save(l);
        } catch (Exception ignored) {}
    }
    /** The kind of an error, without its line and its numbers. */
    static String shape(String w) { return w.replaceAll("line \\d+: ", "").replaceAll("\\d+", "#").toLowerCase(); }
    public static synchronized List<JSONObject> all() {
        List<JSONObject> l = new ArrayList<>(); if (file == null || !file.isFile()) return l;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) { String s; while ((s = r.readLine()) != null) if (!s.trim().isEmpty()) try { l.add(new JSONObject(s)); } catch (JSONException ignored) {} } catch (IOException ignored) {}
        return l;
    }
    private static void put(File f, String t) throws IOException { File d = f.getParentFile(); d.mkdirs(); File n = new File(d, f.getName() + ".new"); try (Writer w = new OutputStreamWriter(new FileOutputStream(n), StandardCharsets.UTF_8)) { w.write(t); } if (!n.renameTo(f)) { f.delete(); n.renameTo(f); } }
    private static void save(List<JSONObject> l) throws IOException { StringBuilder b = new StringBuilder(); for (JSONObject o : l) b.append(o).append('\n'); put(file, b.toString()); File d = open; if (d != null) { put(new File(d, "הבעיות של קיו.md"), readable()); put(new File(d, "אימון.jsonl"), training()); } }
    public static synchronized void clear() { if (file != null) file.delete(); File d = open; if (d != null) { new File(d, "הבעיות של קיו.md").delete(); new File(d, "אימון.jsonl").delete(); } }

    /** Told to the model before it starts: mistakes it made in this kind of work, the frequent and the fitting ones first. */
    public static String before(String kind, String ask, int max) {
        List<Object[]> l = new ArrayList<>(); Set<String> want = new HashSet<>(Recall.words(ask)); Set<String> had = new HashSet<>();
        for (JSONObject o : all()) { if (!o.optString("kind").equals(kind)) continue; String s = shape(o.optString("wrong")); if (!had.add(s)) continue; int n = 0; for (String w : Recall.words(o.optString("ask"))) if (want.contains(w)) n++;
            String fix = ""; if (o.optBoolean("solved") && o.optString("good").length() < 420) fix = " What worked: " + o.optString("good").replaceAll("\\s+", " "); l.add(new Object[]{o.optInt("times", 1) + 2.0 * Math.min(3, n), Web.cut(o.optString("wrong"), 200) + "." + fix}); }
        l.sort((a, b) -> Double.compare((Double) b[0], (Double) a[0])); StringBuilder b = new StringBuilder(); int n = 0;
        for (Object[] x : l) { if (n++ >= max) break; b.append("\n- ").append(x[1]); }
        for (String[] k : KNOWN) if (k[0].equals(kind)) b.append("\n- ").append(k[2]);
        return b.length() == 0 ? "" : "\nMistakes you made before in this kind of work. Do not repeat them:" + b;
    }

    static String name(String kind) { switch (kind) { case "game": return "משחקים וקוד"; case "tool": return "כלים"; case "user": return "המשתמש אמר שזה לא טוב"; default: return "תשובות"; } }
    /** The list for people. */
    public static String readable() {
        List<JSONObject> l = all(); int done = 0; for (JSONObject o : l) if (o.optBoolean("solved")) done++; SimpleDateFormat d = new SimpleDateFormat("d.M.yyyy HH:mm", Locale.US);
        StringBuilder b = new StringBuilder("# הבעיות של קיו\n\n").append(l.size()).append(" בעיות נרשמו, ").append(done).append(" נפתרו. הקובץ נשאר במכשיר.\n");
        for (String k : new String[]{"game", "answer", "tool", "user"}) { boolean any = false; for (int i = l.size() - 1; i >= 0; i--) { JSONObject o = l.get(i); if (!o.optString("kind").equals(k)) continue; if (!any) b.append("\n## ").append(name(k)).append("\n"); any = true;
            b.append("\n### ").append(o.optString("wrong")).append("\n\n- מתי: ").append(d.format(new Date(o.optLong("ts")))).append(o.optInt("times", 1) > 1 ? ", " + o.optInt("times") + " פעמים" : "").append("\n- הבקשה: ").append(Web.cut(o.optString("ask").replaceAll("\\s+", " "), 240)).append("\n- מצב: ").append(o.optBoolean("solved") ? "נפתר" : "עוד לא נפתר").append('\n');
            if (!o.optString("bad").isEmpty()) b.append("\nמה היה:\n\n```\n").append(Web.cut(o.optString("bad"), 1200)).append("\n```\n"); if (o.optBoolean("solved") && !o.optString("good").isEmpty()) b.append("\nמה עבד:\n\n```\n").append(Web.cut(o.optString("good"), 1200)).append("\n```\n"); } }
        b.append("\n## ידוע מבדיקות\n"); for (String[] k : KNOWN) b.append("\n- ").append(k[1]).append("\n  ").append(k[2]).append('\n');
        return b.toString();
    }
    /** One example in a line: the task, the wrong answer and the right one. Only what was really solved. The form fits common training programs. */
    public static String training() {
        StringBuilder b = new StringBuilder();
        for (JSONObject o : all()) if (o.optBoolean("solved") && !o.optString("good").trim().isEmpty()) try {
            String q = o.optString("ask"); if (o.optString("kind").equals("game")) q = "A page has this mistake: " + o.optString("wrong") + "\nThe code:\n" + o.optString("bad") + "\nGive the corrected code only."; else if (o.optString("kind").equals("tool")) q += "\n(Call the right tool.)";
            b.append(new JSONObject().put("prompt", new JSONArray().put(new JSONObject().put("role", "user").put("content", q))).put("chosen", new JSONArray().put(new JSONObject().put("role", "assistant").put("content", o.optString("good")))).put("rejected", new JSONArray().put(new JSONObject().put("role", "assistant").put("content", o.optString("bad"))))).append('\n');
        } catch (JSONException ignored) {}
        return b.toString();
    }
    /** Once: what went wrong in the conversations that are already here. */
    public static void look(List<JSONObject> chats) {
        for (JSONObject c : chats) { JSONArray v = c == null ? null : c.optJSONArray("view"); if (v == null) continue; String ask = "", answer = "";
            for (int i = 0; i < v.length(); i++) { JSONObject x = v.optJSONObject(i); if (x == null) continue; String k = x.optString("k"), t = x.optString("text");
                if (k.equals("user")) { if (!answer.isEmpty() && complaint(t)) note("user", ask, "המשתמש אמר: " + t, answer, "", false); else ask = t; answer = ""; }
                else if (k.equals("answer")) answer = t; else if (k.equals("error")) note("answer", ask, t, "", "", false);
                else if (k.equals("tool") && x.has("ok") && !x.optBoolean("ok") && !t.isEmpty()) note("tool", ask, Web.cut(t, 300), x.optString("line"), "", false); } }
    }
}
