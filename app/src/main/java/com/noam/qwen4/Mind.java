package com.noam.qwen4;

import org.json.*;
import java.util.*;
import java.util.regex.*;

/**
 * How the model thinks when it builds. Nothing is ready made: no game, no figure, no picture. A small model fails when it has to hold a whole game in its head at once,
 * so it is led the way a good programmer works: understand the request as rules, write down for every rule how one would see that it works, plan the code, write one small
 * part at a time, run the rules for real, and where one fails follow what happened step by step until the reason is found.
 */
final class Mind {
    private final Studio s; private final Studio.Place at; private final boolean deep, ultra;
    private String code = "", request = ""; private boolean three, he; private JSONArray rules = new JSONArray(), tests = new JSONArray(); private final Map<String, String> about = new LinkedHashMap<>();
    private JSONObject game = new JSONObject();
    /** Everything has its time: a game is there to be played, and what is left over is said openly. */
    private final long begun = System.nanoTime(); private double minutes() { return (System.nanoTime() - begun) / 6e10; }
    /** On a phone alone a word takes long, so there the same way is gone in fewer and larger steps. */
    private boolean slow() { return s.last > 0 && s.last < 45; }
    /** The quickest way: the whole code in one go, then the tests and the drawing at the same time, and thought only where a rule fails. */
    private boolean brief() { return !deep || slow(); }
    private boolean late() { return minutes() > (ultra ? 25 : deep ? 10 : slow() ? 6 : 1.8); }
    Mind(Studio s, Studio.Place at, boolean deep, boolean ultra) { this.s = s; this.at = at; this.deep = deep; this.ultra = ultra; }

    // ---- the page: an empty stage, the code of the model, and the rules it has to keep
    private static final Pattern IN = Pattern.compile("<script src=\"stage\\.js\"></script><script>\\n([\\s\\S]*?)\\n</script>"), KEPT = Pattern.compile("<script>TESTS=([\\s\\S]*?);Stage\\.boot\\(\\)</script>");
    static boolean made(String page) { return page.contains("src=\"stage.js\"") && page.contains("Stage.boot("); }
    static String code(String page) { Matcher m = IN.matcher(page); return m.find() ? m.group(1) : page; }
    /** The first line of the code is this line of the page. */
    private static final int ABOVE = 1;
    private String page() {
        return "<!doctype html><html lang=\"" + (he ? "he\" dir=\"rtl" : "en") + "\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1,viewport-fit=cover\"><title>" + game.optString("title", "Game").replaceAll("[<>&]", "") + "</title></head><body>"
            + (three ? "<script src=\"three.js\"></script>" : "") + "<script src=\"stage.js\"></script><script>\n" + code.trim() + "\n</script>\n<script>TESTS=" + tests.toString().replace("</", "<\\/") + ";Stage.boot()</script></body></html>\n";
    }
    private JSONObject run() throws Exception { at.write("index.html", page()); JSONObject r = at.play(); if (r != null) seen(r); return r == null ? new JSONObject().put("errors", new JSONArray()).put("tests", new JSONArray()) : r; }

    // ---- what the stage gives, told to the model
    private String stage() {
        return "You write a game in plain JavaScript for a phone held upright. Nothing is ready made: no pictures, no figures, no sounds" + (three ? "; only the library THREE (r147, no add-ons)" : ", no library") + ". The page gives you only this:\n"
            + "- W and H: the width and height of the screen in pixels, about 390 and 844." + (three ? " The world itself is in metres: x to the right, y up, z towards the camera; the ground is y = 0.\n" : " x grows to the right, y grows downwards. Places in the game are pixels of this screen.\n")
            + "- input: what the player does. input.x, input.y: the stick, from -1 to 1, y is 1 when it is pulled down. input.touch: a finger is down, at input.px, input.py. input.tap: true for one step after a tap at input.px, input.py. input.swipe: 'up', 'down', 'left' or 'right' for one step, else ''. input.drag: {x0, y0, x, y} while a finger drags from x0, y0 to x, y, else null. input.release: the same for one step when that finger is lifted, else null. For a button named fire: input.fire is true while it is held, and input.pressed is 'fire' for one step.\n"
            + "- The page calls step(dt) and then draw() about 60 times a second; dt is the seconds that passed.\n"
            + "The code has: const GAME; let S = {}; function start(), which fills S with the whole state from the beginning; function step(dt), which moves everything on; function draw(), which shows S. Everything that changes is a field of S. S.over = 'won' or S.over = 'lost' ends the game, and the page shows the end and starts again. Functions of the logic never draw and never use the document.\n"
            + "Write plain, complete code. Every name you use is written down somewhere. Things are removed from an array with filter, never while going through it.";
    }
    private static JSONObject t(String type) throws JSONException { return new JSONObject().put("type", type); }
    private static JSONObject words(int min, int max) throws JSONException { return t("string").put("pattern", "^[A-Za-z0-9 ,.;:()'%+=/-]{" + min + "," + max + "}$"); }
    private static JSONObject whole(JSONObject p, String... need) throws JSONException { JSONArray a = new JSONArray(); for (String k : need) a.put(k); return t("object").put("properties", p).put("required", a).put("additionalProperties", false); }
    private static JSONObject read(String t) throws JSONException { int a = t.indexOf('{'), b = t.lastIndexOf('}'); if (a < 0 || b < a) throw new JSONException("no form"); return new JSONObject(t.substring(a, b + 1)); }

    // ---- 1. understand
    private JSONObject understanding() throws JSONException {
        JSONObject b = whole(new JSONObject().put("name", t("string").put("pattern", "^[a-z]{2,10}$")).put("label", t("string").put("maxLength", 12)), "name", "label");
        return whole(new JSONObject().put("asked", words(10, 700)).put("rules", t("array").put("minItems", 5).put("maxItems", ultra ? 12 : deep ? 10 : 8).put("items", whole(new JSONObject().put("rule", words(20, 190)).put("label", t("string").put("maxLength", 48)), "rule", "label"))).put("three", t("boolean")).put("stick", t("boolean")).put("buttons", t("array").put("maxItems", 3).put("items", b))
            .put("title", t("string").put("maxLength", 28)).put("how", t("string").put("maxLength", 110)), "asked", "rules", "three", "stick", "buttons", "title", "how");
    }
    static final String READER = "You read what a user asks for and turn it into rules that a game can be tested with. You leave nothing out and you soften nothing.\n"
        + "asked: the request said again in English, every part of it.\n"
        + "rules: each one says one thing that happens in the game and that can be seen by running it for some seconds: who does what, when, and what changes because of it, with numbers. First come the rules the user gave, each one on its own, in their order. Then what is still missing for a whole game: how the player moves, what stands in the way, how it is won, how it is lost, how it grows harder. What the user did not say, you invent, and not the first thing that comes to mind. No rule is about how something looks or sounds.\n"
        + "label: the rule in three to six words, in the language of the user, simple and correct.\n"
        + "three: true only when the user wants 3D or a world with depth. stick: true when the player walks, drives or flies with a joystick; false for games that are played by tapping, swiping or dragging. buttons: only those the game needs, with a short label in the language of the user.\n"
        + "title and how (one short sentence: how to play) are in the language of the user, simple and correct.";
    private void understand() throws Exception {
        say("מבין מה ביקשת, כלל אחרי כלל"); boolean d3 = request.matches("(?isu).*(תלת.{0,2}מ|3.{0,2}מימ|3d|three.?d).*"), d2 = request.matches("(?isu).*(דו.{0,2}מימ|2.{0,2}מימ|2d).*");
        for (int i = 0; ; i++) try { game = read(s.ask(READER, "The request:\n" + request + "\n\nThe form as JSON:", 2200, i == 0 ? .5 : .3, understanding(), false, ultra ? 1500 : deep ? 600 : 0)); break; } catch (JSONException e) { if (i == 2) throw new Exception("the request could not be read"); }
        if (d3) game.put("three", true); else if (d2) game.put("three", false); three = game.optBoolean("three"); { JSONArray l = game.getJSONArray("rules"); rules = new JSONArray(); labels.clear(); for (int i = 0; i < l.length(); i++) { JSONObject x = l.getJSONObject(i); rules.put(x.getString("rule")); labels.add(x.optString("label").trim().isEmpty() ? x.getString("rule") : x.getString("label").trim()); } } s.plan = game;
        if (game.optString("title").trim().isEmpty()) game.put("title", he ? "המשחק שלי" : "My game"); say(rules.length() + " כללים, " + (three ? "תלת־ממד" : "דו־ממד") + ": " + game.optString("title"));
    }
    private final List<String> labels = new ArrayList<>(); private final Map<String, Integer> how = new HashMap<>(); private JSONArray film; private String phase = "";
    /** What the user sees while it is built: the rules with what works, and small moving pictures of the game as it is now. state: 0 waits, 1 is being worked on, 2 works, 3 fails. */
    private void live(String now) { if (now != null) phase = now; try { JSONArray l = new JSONArray(); for (int i = 0; i < rules.length(); i++) l.put(new JSONObject().put("t", i < labels.size() ? labels.get(i) : rules.getString(i)).put("s", how.getOrDefault(rules.getString(i), 0))); at.live(new JSONObject().put("title", game.optString("title")).put("phase", phase).put("rules", l).put("film", film == null ? JSONObject.NULL : film)); film = null; } catch (JSONException ignored) {} }
    private void seen(JSONObject r) { JSONArray l = r.optJSONArray("tests"); for (int i = 0; l != null && i < l.length(); i++) how.put(l.optJSONObject(i).optString("rule"), l.optJSONObject(i).optBoolean("ok") ? 2 : 3); if (r.optJSONArray("film") != null && r.optJSONArray("film").length() > 0) film = r.optJSONArray("film"); r.remove("film"); live(null); }
    private void say(String line) { at.step(line); live(line); }
    private String rules() { StringBuilder b = new StringBuilder("The rules of the game:\n"); for (int i = 0; i < rules.length(); i++) b.append(i + 1).append(". ").append(rules.optString(i)).append('\n'); return b.toString(); }
    private static String q(String x) { return "'" + x.replace("\\", "").replace("'", "\u05f3").replace("\n", " ") + "'"; }
    private String head() { StringBuilder b = new StringBuilder("const GAME = { title:" + q(game.optString("title")) + ", how:" + q(game.optString("how")) + ", three:" + three + ", stick:" + game.optBoolean("stick") + ", buttons:{"); JSONArray l = game.optJSONArray("buttons"); Set<String> had = new HashSet<>(); for (int i = 0; l != null && i < l.length(); i++) { JSONObject x = l.optJSONObject(i); if (had.add(x.optString("name"))) b.append(had.size() > 1 ? ", " : " ").append(x.optString("name")).append(":").append(q(x.optString("label"))); } return b.append(had.isEmpty() ? "} };" : " } };").toString(); }

    // ---- 2. plan the code
    private static final Pattern FUN = Pattern.compile("^(?:async\\s+)?function\\s+(\\w+)\\s*\\(");
    private static String name(String item) { Matcher m = FUN.matcher(item); return m.find() ? m.group(1) : ""; }
    private static String body(String f) { int i = f.indexOf('{', f.indexOf(')')); return i < 0 ? "" : f.substring(i + 1, Math.max(i + 1, f.lastIndexOf('}'))); }
    private static String bare(String x) { return x.replaceAll("/\\*[\\s\\S]*?\\*/", "").replaceAll("//[^\\n]*", "").trim(); }
    private static String remark(String x) { StringBuilder b = new StringBuilder(); Matcher m = Pattern.compile("/\\*([\\s\\S]*?)\\*/|//([^\\n]*)").matcher(x); while (m.find()) b.append(' ').append((m.group(1) == null ? m.group(2) : m.group(1)).trim()); return b.toString().replaceAll("\\s+", " ").trim(); }
    private List<String> todo() { List<String> l = new ArrayList<>(); for (String x : Patch.items(code)) { String n = name(x); if (!n.isEmpty() && !n.matches("start|step|draw") && bare(body(x)).replaceAll("^return[^;]{0,12};?$", "").isEmpty()) l.add(n); } return l; }
    private void plan() throws Exception {
        String best = ""; int most = -1;
        for (int k = 0; k < 3 && most < 3; k++) {
            say(k == 0 ? "מתכנן את מבנה הקוד" : "מתכנן שוב, מסודר יותר");
            String a = clean(s.ask(stage(), rules() + "\nPlan the code of this game. Think about which facts have to be remembered so that every rule can be kept, and in which order things happen in one step. Then write only the skeleton, in one ```js block:\n"
                + "let S = {};\nfunction start() { complete: every field of S with its first value, and behind each one a comment that says what it is. What is seen has x, y" + (three ? ", z" : "") + " and its size. Levels and maps are written out as data here or in a const above. }\n"
                + "function step(dt) { complete: it only calls the functions below, in the right order. }\n"
                + "Then 5 to 10 more functions, each with its parameters and an empty body that holds only a comment: what it does exactly, which fields of S it reads and changes, and the numbers of the rules it takes care of. Each does one thing and will need at most 30 lines. Every rule is taken care of by one of them. Nothing about drawing.", 2600, k == 0 ? .3 : .6, null, true, ultra ? 3000 : deep ? 1600 : slow() ? 0 : 500));
            code = ""; put(a); int n = todo().size(); boolean ok = code.contains("function start(") && code.contains("function step("); if (!ok) n = 0; if (n > most) { most = n; best = code; }
        }
        code = best; if (!code.contains("function start(") || !code.contains("function step(")) throw new Exception("the code could not be planned");
        about.clear(); for (String x : Patch.items(code)) if (!name(x).isEmpty()) about.put(name(x), remark(body(x)));
    }
    /** What a function is called and what it is for, without how it does it: enough to write a test that does not only repeat the code. */
    private String outline() { StringBuilder b = new StringBuilder(); for (String x : Patch.items(code)) { String n = name(x); if (n.matches("draw.*|make[A-Z].*|setScene|look|cameraNow")) continue; if (n.isEmpty() || n.matches("start|step")) b.append(x).append('\n'); else b.append(x, 0, x.indexOf('{')).append("{ /* ").append(about.getOrDefault(n, "")).append(" */ }\n"); } return b.toString(); }

    // ---- putting code together
    static String clean(String t) {
        Matcher m = Pattern.compile("```[a-zA-Z]*\\s*\\n([\\s\\S]*?)(?:\\n```|$)").matcher(t); StringBuilder b = new StringBuilder(); while (m.find()) b.append(m.group(1)).append('\n'); String x = b.length() == 0 ? t : b.toString();
        x = x.replaceAll("(?i)</?script[^>]*>", "").replaceAll("(?m)^\\s*(export|import)\\s.*$", ""); return Specs.straight(x.trim()).replaceAll("(?<=[\\u05d0-\\u05ea])['\u2019](?=[\\u05d0-\\u05ea])", "\u05f3");
    }
    /** Takes whole pieces into the code: what has the name of something that is there takes its place. Returns how many went in. */
    private int put(String piece) throws Exception {
        int n = 0; if (code.isEmpty()) code = head() + "\nlet S = {};\n"; JSONArray did = new JSONArray();
        for (String x : Patch.items(piece)) {
            String b = x.trim(); if (b.matches("(?s)^(const|let|var)\\s+(GAME|S|W|H|c|input|scene|camera|renderer|THREE)\\b.*") || name(b).equals("test")) continue; if (Pattern.compile("(?i)(//|/\\*)\\s*(\\.\\.\\.|…|rest of|existing|same as|unchanged|previous code|your code)").matcher(b).find()) continue;
            boolean known = b.matches("(?s)^(async\\s+)?(function|class|const|let|var)\\b.*"); if (!known) continue; if (!name(b).isEmpty() && Studio.open(b) != 0) continue;
            int[] p = Patch.place(code, b); if (p != null) { String was = code.substring(p[0], p[1]); if (was.trim().equals(b)) continue; code = code.substring(0, p[0]) + b + code.substring(p[1]); did.put(new JSONObject().put("a", Web.cut(was, 3000)).put("b", Web.cut(b, 6000))); } else { code = name(b).isEmpty() ? code.replaceFirst("(?m)^let S = \\{\\};\\n", Matcher.quoteReplacement("let S = {};\n" + b + "\n")) : code.trim() + "\n\n" + b + "\n"; did.put(new JSONObject().put("a", "").put("b", Web.cut(b, 6000))); } n++;
        }
        if (n > 0) hunks = did; return n;
    }
    private JSONArray hunks = new JSONArray(); private void show(String job) { if (hunks.length() > 0) at.changed(job, hunks); hunks = new JSONArray(); }

    // ---- 3. a test for every rule, written before the code it tests
    private String test(int i, String more) throws Exception {
        String a = clean(s.ask(stage(), rules() + "\nThe plan of the code:\n```js\n" + outline() + "```\nWrite a test for one rule, function test() { ... }. When it is called, start() has just been called. In the test:\n"
            + "- First put things where the rule needs them, by setting fields of S as they are written in start(). Take away what could disturb.\n"
            + "- run(seconds, what the player does) plays the game on, for example run(0.5, {x:1}) holds the stick to the right for half a second, run(0.1, {tap:true, px:100, py:300}), run(0.1, {pressed:'fire'}), run(0.1, {swipe:'up'}), run(0.1, {release:{x0:100, y0:500, x:60, y:560}}), and run(2) only waits.\n"
            + "- Then compare fields of S with what the rule says. Return true when the rule holds. Otherwise return a short text that says what was seen instead, with the values.\n"
            + "Test what the rule says and nothing more; leave room for small differences. At most 14 lines, one ```js block." + more + "\n\nThe rule to test is number " + (i + 1) + ": " + rules.getString(i), 700, more.isEmpty() ? .2 : .5, null, false));
        for (String x : Patch.items(a)) if (name(x).equals("test") && Studio.open(x) == 0 && x.contains("return")) return x; return "";
    }
    private int skipped;
    private void tests() throws Exception { tests = new JSONArray(); for (int i = 0; i < rules.length() && !(slow() && i >= 4) && !late(); i++) { say("כותב בדיקה לכלל " + (i + 1) + " מתוך " + rules.length()); String x = test(i, ""); if (x.isEmpty() && !slow()) x = test(i, " Answer with function test() only."); if (!x.isEmpty()) tests.put(new JSONObject().put("n", i + 1).put("rule", rules.getString(i)).put("code", x)); } skipped = rules.length() - tests.length(); }

    // ---- 4. one part after the other
    private void write() throws Exception {
        if (slow()) { say("כותב את כל הקוד"); StringBuilder j = new StringBuilder(); for (String f : todo()) j.append("- ").append(f).append(": ").append(about.getOrDefault(f, "")).append('\n');
            put(clean(s.ask(stage(), rules() + "\nThe code so far:\n```js\n" + code + "```\nWrite these functions now, all of them, each one complete:\n" + j + "Use the fields of S exactly as start() names them. Do not write anything again that is there already. One ```js block.", 2600, .2, null, true))); show("הקוד"); }
        List<String> l = todo(); int n = 0;
        for (String f : l) {
            say("כותב חלק " + ++n + " מתוך " + l.size() + ": " + f); String before = code;
            for (int k = 0; k < 2; k++) {
                String a = clean(s.ask(stage(), rules() + "\nThe code so far:\n```js\n" + code + "```\nWrite the function " + f + " now, complete. Its job: " + about.getOrDefault(f, "") + " Think of what happens at the edges: nothing there, two at once, exactly at the border. Use the fields of S exactly as start() names them. A small helper of its own may be added. Do not write anything again that is there already. One ```js block.", 1500, k == 0 ? .2 : .5, null, true, deep ? 500 : 0));
                put(a); if (!todo().contains(f)) break; code = before;
            }
            show(f);
        }
    }

    private boolean whole() throws Exception {
        for (int k = 0; k < 2; k++) {
            say(k == 0 ? "כותב את כל ההיגיון של המשחק" : "כותב שוב, מסודר יותר"); code = "";
            put(clean(s.ask(stage(), rules() + "\nWrite the whole logic of this game now, complete, in one ```js block. No drawing: function draw() comes later.\n"
                + "First let S = {}; then function start(): every field of S with its first value and a short comment; what is seen has x, y" + (three ? ", z" : "") + " and its size; levels and maps are written out as data. Then function step(dt), which only calls the other functions in the right order. Then those functions, 5 to 9 of them, each complete, each doing one thing, with one comment on top: what it does and which rules it takes care of. Every rule is taken care of. Think of the edges: nothing there, two at once, exactly at the border.", 4200, k == 0 ? .25 : .5, null, true, slow() ? 0 : 350)));
            if (code.contains("function start(") && code.contains("function step(")) break;
        }
        if (!code.contains("function start(") || !code.contains("function step(")) return false; about.clear(); for (String x : Patch.items(code)) if (!name(x).isEmpty()) about.put(name(x), Web.cut(remark(body(x)) + above(x), 220)); show("ההיגיון"); return true;
    }
    /** The comment that stands on top of a function. */
    private String above(String item) { int i = code.indexOf(item); if (i <= 0) return ""; String b = code.substring(0, i).trim(); int e = b.lastIndexOf('\n'); String l = b.substring(e + 1).trim(); return l.startsWith("//") ? " " + l.substring(2).trim() : l.endsWith("*/") && l.startsWith("/*") ? " " + l.substring(2, l.length() - 2).trim() : ""; }
    /** All tests in one answer. */
    private String sheet(Studio by) throws Exception {
        return clean(by.ask(stage(), rules() + "\nThe code:\n```js\n" + outline() + "```\nWrite one short test for every rule that can be tried out: function test1() for rule 1, function test2() for rule 2 and so on. start() has just been called before each. In a test: first put things where the rule needs them, by setting fields of S as they are written in start(), and take away what could disturb. "
            + "Then run(seconds, what the player does) plays on: run(0.5, {x:1}) holds the stick to the right, run(0.1, {tap:true, px:100, py:300}), run(0.1, {pressed:'fire'}), run(0.1, {swipe:'up'}), run(0.1, {release:{x0:100, y0:500, x:60, y:560}}), run(2) only waits. Then compare fields of S with what the rule says: return true when it holds, else a short text with the values that were seen. Leave room for small differences. At most 9 lines each. One ```js block.", 2600, .2, null, false));
    }
    private void take(String sheet) throws JSONException { tests = new JSONArray(); for (String x : Patch.items(sheet)) { Matcher m = Pattern.compile("^function\\s+test(\\d+)\\s*\\(").matcher(x); if (!m.find() || Studio.open(x) != 0 || !x.contains("return")) continue; int n = Integer.parseInt(m.group(1)); if (n < 1 || n > rules.length()) continue; tests.put(new JSONObject().put("n", n).put("label", n <= labels.size() ? labels.get(n - 1) : "").put("rule", rules.getString(n - 1)).put("code", x.replaceFirst("function\\s+test\\d+", "function test"))); } skipped = rules.length() - tests.length(); }
    /** The whole picture in one answer. */
    private String picture(Studio by) throws Exception {
        return clean(by.ask(stage() + " c is the canvas 2D context of the whole screen, already sharp.", rules() + "\nThe state of the game:\n```js\n" + outline() + "```\n" + (three
            ? "Write what is seen, in one ```js block:\nfunction setScene(): called once. scene (a THREE.Scene, already there) gets scene.background, scene.fog, a THREE.HemisphereLight, one THREE.DirectionalLight with castShadow, the ground, and what stands around and never moves.\nfunction makeName(o) for every kind of thing in S: returns a new THREE.Group built of 5 to 10 simple meshes with MeshStandardMaterial, with 0, 0, 0 at the place of o and in the size of o.\nfunction cameraNow(): puts camera (already there) where the player sees best, softly, and turns it with camera.lookAt.\nfunction drawInfo(): writes the numbers that matter on c, between y 50 and y 100.\nfunction draw(): if (!scene.userData.ready) { scene.userData.ready = true; setScene(); } then show(o, makeName) for every thing in S that is seen, for example for (const o of S.list) show(o, makeName); the page moves the group to o.x, o.y, o.z; then cameraNow(); drawInfo();"
            : "Write function draw() and small functions it calls, one for each kind of thing, all names beginning with draw: the place over the whole screen, 0, 0 to W, H, with a gradient, something far away and something near; everything in S that the player has to see, each built of 5 to 9 shapes with a light and a dark side, a thin dark outline and details that tell what it is; small movement with performance.now(); and at the top, between y 50 and y 100, the numbers that matter.") + (he ? " Words on the screen are Hebrew." : "") + " It changes nothing in S. At most 130 lines, complete.", 4200, .45, null, by == s));
    }
    /** Both at once where the engine can, one after the other where it cannot. */
    private void both() throws Exception {
        say("כותב בדיקות ומצייר, במקביל"); final String[] t = {""}; final Exception[] bad = {null}; Thread side = null;
        if (s.pair()) { side = new Thread(() -> { try { t[0] = sheet(s.twin()); } catch (Exception e) { bad[0] = e; } }); side.start(); } else t[0] = sheet(s);
        String a = picture(s); if (side != null) side.join(); if (bad[0] instanceof java.io.InterruptedIOException) throw bad[0]; if (t[0].isEmpty()) t[0] = sheet(s); take(t[0]); put(a); show("הציורים");
        if (!code.contains("function draw(")) { put(picture(s)); show("הציורים"); }
    }

    // ---- 5. run the rules, and think where one fails
    private static int bad(JSONObject r) { JSONArray e = r.optJSONArray("errors"); return (e == null ? 0 : e.length()) + (r.optBoolean("frozen") ? 3 : 0); }
    private static int kept(JSONObject r) { int n = 0; JSONArray l = r.optJSONArray("tests"); for (int i = 0; l != null && i < l.length(); i++) if (l.optJSONObject(i).optBoolean("ok")) n++; return n; }
    private static int worth(JSONObject r) { return kept(r) * 10 - bad(r) * 25 - (r.optBoolean("over") ? 8 : 0) - (r.optBoolean("moved") ? 0 : 6) - (r.optInt("colors") < 3 ? 12 : 0) - (r.optJSONArray("notes") == null ? 0 : r.optJSONArray("notes").length() * 3); }
    private String line(int n) { String[] l = code.trim().split("\n", -1); int i = n - 1 - ABOVE; return i >= 0 && i < l.length ? l[i].trim() : ""; }
    /** The function a line of the page belongs to. */
    private String owner(int n) { int i = n - 1 - ABOVE, at = 0, k = 0; String c = code.trim(); while (k < i && at >= 0) { at = c.indexOf('\n', at) + 1; k++; if (at == 0) return ""; } for (String x : Patch.items(c)) { int p = c.indexOf(x); if (at >= p && at < p + x.length()) return name(x); } return ""; }
    private JSONObject mistakes(JSONObject r, int times) throws Exception {
        for (int k = 0; k < (slow() ? Math.min(2, times) : times) && bad(r) > 0; k++) {
            JSONArray e = r.optJSONArray("errors"); StringBuilder b = new StringBuilder(); if (r.optBoolean("frozen")) b.append("- the page froze: there is a loop that never ends\n"); for (int i = 0; e != null && i < Math.min(3, e.length()); i++) { JSONObject x = e.optJSONObject(i); int n = x.optInt("line"); String l = line(n), f = owner(n); b.append("- ").append(x.optString("text")).append(f.isEmpty() ? "" : ", in the function " + f).append(l.isEmpty() ? "" : ", in the line: " + Web.cut(l, 200)).append('\n'); }
            String was = code; say("מתקן שגיאה: " + Web.cut(b.toString().trim().replaceFirst("^- ", ""), 70));
            int n = put(clean(s.ask(stage(), rules() + "\nThe code:\n```js\n" + code + "```\nWhen it ran, this went wrong:\n" + b + "Find the real reason; it can be in another place than where it stopped. Then write again only the functions that have to change, each one complete, in one ```js block.", 2400, k == 0 ? .15 : .5, null, true, ultra ? 2000 : slow() ? 0 : 400))); if (n == 0) continue;
            show("תיקון"); JSONObject now = run(); if (worth(now) >= worth(r) || bad(now) < bad(r)) r = now; else code = was;
        }
        return r;
    }
    private JSONObject prove(JSONObject r, int rounds) throws Exception {
        Map<Integer, Integer> tried = new HashMap<>(); int left = ultra ? 40 : deep ? 24 : slow() ? 2 : 6;
        while (left-- > 0 && !late()) {
            JSONArray l = r.optJSONArray("tests"); int i = -1, least = rounds; for (int k = 0; l != null && k < l.length(); k++) if (!l.optJSONObject(k).optBoolean("ok") && tried.getOrDefault(k, 0) < least) { least = tried.getOrDefault(k, 0); i = k; } if (i < 0) break;
            JSONObject x = l.getJSONObject(i), t = tests.getJSONObject(i); tried.merge(i, 1, Integer::sum); how.put(t.getString("rule"), 1); say("כלל " + t.optInt("n", i + 1) + " עוד לא עובד: " + (t.optInt("n", 0) > 0 && t.optInt("n") <= labels.size() ? labels.get(t.optInt("n") - 1) : "") + ". חושב למה"); String was = code, wt = t.getString("code");
            String a = clean(s.ask(stage(), rules() + "\nThe code:\n```js\n" + logic() + "```\nRule " + t.optInt("n", i + 1) + " was tried out: " + t.getString("rule") + "\nThe test:\n```js\n" + wt + "\n```\nIt said: " + x.optString("said") + "\nWhat happened, step by step:\n" + x.optString("trace") + "\nS at the end: " + x.optString("state")
                + "\n\nGo through the test line by line with the values above, and find the first moment where something else happens than the rule says. Is the reason in the code? Then write again the functions that have to change, each one complete. Is the code right, and the test asks for something the rule does not say, or puts things where they cannot be? Then write function test() again instead. One ```js block.", 2400, least == 0 ? .15 : .6, null, true, ultra ? 3000 : deep ? 1800 : slow() ? 250 : 600));
            boolean mended = false; for (String y : Patch.items(a)) if (name(y).equals("test") && Studio.open(y) == 0 && y.contains("return") && y.contains("run(")) { t.put("code", y); mended = true; } int n = put(a); if (n == 0 && !mended) continue;
            JSONObject now = run(); if (bad(now) > bad(r)) now = mistakes(now, 1); if (worth(now) > worth(r)) { if (n > 0) show("כלל " + t.optInt("n", i + 1)); r = now; say("עובדים " + kept(r) + " מתוך " + tests.length() + " כללים"); } else { code = was; t.put("code", wt); hunks = new JSONArray(); }
        }
        return r;
    }
    /** The code without the drawing, which has nothing to do with the rules. */
    private String logic() { StringBuilder b = new StringBuilder(); for (String x : Patch.items(code)) if (!name(x).matches("draw.*|make[A-Z].*|setScene|cameraNow")) b.append(x).append("\n\n"); return b.toString(); }

    // ---- 6. what is seen: every thing is drawn on its own
    private void draw() throws Exception {
        if (slow() && !three) { say("מצייר את המשחק"); put(clean(s.ask(stage() + " c is the canvas 2D context of the whole screen, already sharp.", rules() + "\nThe state of the game:\n```js\n" + outline() + "```\nWrite function draw() and small functions it calls, one for each kind of thing: the background over the whole screen with a gradient and something in the distance, everything in S that the player has to see, each built of 4 to 8 shapes with a light and a dark side and an outline, and at the top, between y 50 and y 100, the numbers that matter. Names begin with draw. It changes nothing in S. One ```js block, at most 110 lines.", 3000, .4, null, true))); show("הציורים"); if (code.contains("function draw(")) return; }
        say("מחליט מה רואים על המסך"); JSONObject one = whole(new JSONObject().put("name", t("string").put("pattern", "^[A-Z][A-Za-z]{2,16}$")).put("from", t("string").put("pattern", "^S(\\.[A-Za-z]{1,20}){1,3}$")).put("list", t("boolean")).put("what", words(30, 260)), "name", "from", "list", "what");
        JSONObject form = whole(new JSONObject().put("place", words(40, 300)).put("things", t("array").put("minItems", 2).put("maxItems", 8).put("items", one)).put("info", words(5, 160)), "place", "things", "info"), g = null;
        for (int i = 0; g == null; i++) try { g = read(s.ask("You decide how a game looks. Your pictures are your own, clear and full of character.", rules() + "\nThe code:\n```js\n" + logic() + "```\nSay what is seen, as JSON.\nplace: the background: where this is, the light, the colors, what is far and what is near.\nthings: everything in S that the player has to see, from the back to the front. from: where it is in S, for example S.hero or S.coins; list: true when that is an array. what: how it looks: its shape made of simple parts, its colors, what shows its state, and how it moves.\ninfo: which numbers of S the player has to see at the top.", 1500, i == 0 ? .6 : .3, form, false, 0)); } catch (JSONException e) { if (i == 2) throw new Exception("the look could not be decided"); }
        JSONArray l = g.getJSONArray("things"); StringBuilder d = new StringBuilder(); List<String[]> jobs = new ArrayList<>(); Set<String> had = new HashSet<>(); jobs.add(new String[]{three ? "setScene" : "drawPlace", three ? "function setScene() { ... }, called once when the game opens. It fills scene (a THREE.Scene that is there already): scene.background and scene.fog, a THREE.HemisphereLight, one THREE.DirectionalLight with castShadow and a shadow camera that covers the whole field, the ground, and what stands around and never moves. Textures are painted on a small canvas and given with new THREE.CanvasTexture. The place: " : "function drawPlace() { ... }. It fills the whole screen, 0, 0 to W, H, with the place: a gradient for the light, something far away, something nearer, and small details; what moves slowly uses performance.now(). It also draws walls, floors or boards that are data in the code. The place: ", g.getString("place")});
        for (int i = 0; i < l.length(); i++) {
            JSONObject x = l.getJSONObject(i); String n = x.getString("name"), from = x.getString("from"), field = from.split("\\.")[1]; if (!had.add(n) || !Pattern.compile("\\b" + field + "\\b").matcher(logic()).find()) continue;
            if (three) { d.append(x.optBoolean("list") ? "  for (const o of " + from + " || []) show(o, make" + n + ");\n" : "  if (" + from + ") show(" + from + ", make" + n + ");\n"); jobs.add(new String[]{"make" + n, "function make" + n + "(o) { ... return group; }. o is " + (x.optBoolean("list") ? "one of " : "") + from + ". It is called once for each one and returns a new THREE.Group with 0, 0, 0 at the place of o, built of 6 to 14 simple meshes (BoxGeometry, SphereGeometry, CylinderGeometry, ConeGeometry, TorusGeometry) with MeshStandardMaterial in the colors that fit, in the size that o has. The page moves the group with o.x, o.y, o.z. What moves in itself is changed in group.onBeforeRender of one of its meshes. How it looks: ", x.getString("what")}); }
            else { d.append(x.optBoolean("list") ? "  for (const o of " + from + " || []) draw" + n + "(o);\n" : "  if (" + from + ") draw" + n + "(" + from + ");\n"); jobs.add(new String[]{"draw" + n, "function draw" + n + "(o) { ... }. o is " + (x.optBoolean("list") ? "one of " : "") + from + ". It draws it at its place and in its size: c.save(); c.translate(...); then 6 to 16 shapes from the back to the front, with gradients for a light and a dark side, a dark thin outline, details that tell what it is, and a small movement with performance.now(); c.restore(). Its state is seen. How it looks: ", x.getString("what")}); }
        }
        jobs.add(new String[]{"drawInfo", "function drawInfo() { ... }. It writes on c, over everything, what the player has to know, between y 50 and y 110: big numbers with an outline or on a rounded dark plate, " + (he ? "with short Hebrew words (c.direction = 'rtl' when there are words). " : "") + "What is shown: ", g.getString("info")});
        put(three ? "function draw() {\n  if (!scene.userData.ready) { scene.userData.ready = true; setScene(); }\n" + d + "  cameraNow();\n  drawInfo();\n}" : "function draw() {\n  drawPlace();\n" + d + "  drawInfo();\n}"); if (three) jobs.add(1, new String[]{"cameraNow", "function cameraNow() { ... }, called in every picture: it puts camera (a THREE.PerspectiveCamera that is there already) where the player sees best what matters, softly with lerp, and turns it with camera.lookAt. The screen is upright, so stand far enough back.", ""});
        int n = 0; for (String[] j : jobs) { say("מצייר " + ++n + " מתוך " + jobs.size() + ": " + j[0].replaceFirst("^(draw|make)", "")); for (int k = 0; k < 2; k++) { int did = put(clean(s.ask(stage() + (three ? "" : " c is the canvas 2D context of the whole screen, already sharp."), "The state of the game:\n```js\n" + outline() + "```\nWrite " + j[1] + j[2] + "\nOnly this function, complete, at most 45 lines, in one ```js block. It changes nothing in S.", 1900, k == 0 ? .45 : .7, null, true))); if (Pattern.compile("function\\s+" + j[0] + "\\s*\\(").matcher(code).find()) break; } if (!Pattern.compile("function\\s+" + j[0] + "\\s*\\(").matcher(code).find()) put(j[0].startsWith("make") ? "function " + j[0] + "(o) { return new THREE.Group(); }" : "function " + j[0] + "(o) { }"); show(j[0]); }
    }

    // ---- the whole way
    private String told(JSONObject r) {
        StringBuilder y = new StringBuilder(), n = new StringBuilder(); JSONArray l = r.optJSONArray("tests"); for (int i = 0; l != null && i < l.length(); i++) { JSONObject x = l.optJSONObject(i); (x.optBoolean("ok") ? y : n).append("\n- ").append(x.optString("rule")); }
        int k = kept(r), all = tests.length(); JSONArray e = r.optJSONArray("errors"); return " It was written from nothing, and every rule was tried out by running it: " + k + " of " + all + " work." + (skipped > 0 ? " " + skipped + " more rules were built but not tried out, say that too." : "") + (y.length() == 0 ? "" : "\nThese work:" + y) + (n.length() == 0 ? "" : "\nThese do NOT work yet, say so to the user openly and offer to go on with them:" + n) + (e != null && e.length() > 0 ? "\nThere is still a mistake in it: " + e.optJSONObject(0).optString("text") : "");
    }
    private void finish(JSONObject r) throws Exception { at.write("index.html", page()); s.result = r; seen(new JSONObject().put("tests", r.optJSONArray("tests") == null ? new JSONArray() : r.getJSONArray("tests"))); { JSONArray q = new JSONArray(); for (int i = 0; i < rules.length(); i++) q.put(new JSONObject().put("t", i < labels.size() ? labels.get(i) : rules.getString(i)).put("s", how.getOrDefault(rules.getString(i), 0))); at.live(new JSONObject().put("done", true).put("title", game.optString("title")).put("rules", q)); } JSONArray l = r.optJSONArray("tests"); for (int i = 0; l != null && i < l.length(); i++) if (!l.optJSONObject(i).optBoolean("ok")) Problems.note("rule", request, l.optJSONObject(i).optString("rule") + ": " + l.optJSONObject(i).optString("said"), "", "", false); }
    String build(String ask) throws Exception {
        request = ask; he = ask.matches("(?s).*[\\u05d0-\\u05ea].*"); understand(); if (brief()) { if (!whole()) throw new Exception("the code could not be written"); at.step("מראה את התנועה עוד לפני הציורים"); run(); both(); JSONObject r = mistakes(run(), slow() ? 2 : 3); return end(prove(r, 2)); }
        plan(); tests(); write(); say("מריץ את הכללים"); JSONObject r = mistakes(run(), ultra ? 6 : 3); say("עובדים " + kept(r) + " מתוך " + tests.length() + " כללים"); draw(); say("אפשר כבר לשחק. ממשיך לשפר"); r = mistakes(run(), ultra ? 6 : 3); r = prove(r, ultra ? 5 : deep ? 3 : 2); if (r.optInt("colors") < 3 && bad(r) == 0) { put(clean(s.ask(stage(), "The code:\n```js\n" + code + "```\nIt runs, but the screen stays empty. Find out why nothing is seen and write again the functions that have to change, complete, in one ```js block.", 2400, .2, null, true, 700))); r = run(); }
        return end(r);
    }
    private String end(JSONObject r) throws Exception {
        if (r.optInt("colors") < 3 && bad(r) == 0) { put(clean(s.ask(stage(), "The code:\n```js\n" + code + "```\nIt runs, but the screen stays empty. Find out why nothing is seen and write again the functions that have to change, complete, in one ```js block.", 2400, .2, null, true))); r = run(); }
        finish(r); return "The game is ready: " + game.optString("title") + ". " + (three ? "3D" : "2D") + "." + told(r);
    }
    /** A wish for a game that is there: it becomes rules too, and what worked before has to go on working. */
    String change(String ask, String page) throws Exception {
        request = ask; he = page.contains("<html lang=\"he\""); three = page.contains("src=\"three.js\""); code = code(page); Matcher m = KEPT.matcher(page); if (m.find()) tests = new JSONArray(m.group(1)); Matcher ti = Pattern.compile("<title>([^<]*)</title>").matcher(page); if (ti.find()) game.put("title", ti.group(1));
        for (String x : Patch.items(code)) if (!name(x).isEmpty()) about.put(name(x), Web.cut(remark(x), 200)); rules = new JSONArray(); for (int i = 0; i < tests.length(); i++) rules.put(tests.getJSONObject(i).getString("rule")); int old = rules.length(); labels.clear(); for (int i = 0; i < tests.length(); i++) { String b = tests.getJSONObject(i).optString("label"); labels.add(b.isEmpty() ? rules.getString(i) : b); } say("קורא את הקוד שיש"); JSONObject r0 = run(); String was = code, wt = tests.toString();
        JSONObject w = read(s.ask(READER, "A game with these rules is there:\n" + rules() + "\nThe user now asks for this change:\n" + ask + "\n\nlogic: the new rules this adds or changes, each one testable; empty when it is only about how something looks. gone: the numbers of the old rules that cannot be true any more after this change. As JSON:", 900, .3, whole(new JSONObject().put("logic", t("array").put("maxItems", 4).put("items", words(20, 190))).put("gone", t("array").put("maxItems", 4).put("items", t("integer").put("minimum", 1).put("maximum", Math.max(1, old)))), "logic", "gone"), false));
        JSONArray fresh = w.getJSONArray("logic"), gone = w.getJSONArray("gone"); Set<Integer> off = new HashSet<>(); for (int i = 0; i < gone.length(); i++) off.add(gone.getInt(i)); JSONArray keep = new JSONArray(); for (int i = 0; i < tests.length(); i++) if (!off.contains(i + 1)) keep.put(tests.get(i)); tests = keep; for (int i = 0; i < fresh.length(); i++) { rules.put(fresh.getString(i)); labels.add(Web.cut(ask, 48)); } live(null);
        for (int k = 0; k < 2; k++) {
            say(k == 0 ? "משנה רק מה שצריך" : "מנסה בדרך אחרת"); code = was; if (put(clean(s.ask(stage(), rules() + "\nThe code:\n```js\n" + code + "```\nThe user asks: " + ask + "\nChange exactly this, completely, and nothing else. Write again only the functions that have to change, each one complete, and new ones where they are needed, in one ```js block.", 3600, k == 0 ? .2 : .5, null, true, ultra ? 2500 : 700))) == 0) continue; show(Web.cut(ask, 60));
            if (k == 0) for (int i = old; i < rules.length(); i++) { String x = test(i, ""); if (!x.isEmpty()) tests.put(new JSONObject().put("n", i + 1).put("rule", rules.getString(i)).put("code", x)); }
            say("מריץ את הכללים"); JSONObject r = prove(mistakes(run(), 3), ultra ? 4 : 2); if (bad(r) <= bad(r0) && kept(r) >= Math.min(kept(r0) - off.size(), tests.length())) { finish(r); return "The game was changed." + told(r); }
        }
        code = was; tests = new JSONArray(wt); finish(run()); return "Error: the change did not work out, so the game stays as it was.";
    }
}
