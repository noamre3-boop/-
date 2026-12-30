package com.noam.qwen4;

import org.json.*;
import java.util.*;
import java.util.regex.*;

/**
 * How the model builds a game. Nothing is ready made: no game, no figure, no picture. The page gives it a screen, fingers and a clock, under the names every model knows,
 * and the model writes the whole game in one go, in its own way. Then the game is really played, blindly and quickly, and what went wrong goes back to the model with
 * the line and the function, until it runs. What a program can mend by itself is mended without asking.
 */
final class Mind {
    private final Studio s; private final Studio.Place at; private final boolean deep, ultra;
    private String code = "", request = "", first = "", phase = ""; private boolean three, he; private JSONObject game = new JSONObject(); private JSONArray film;
    private final long begun = System.nanoTime(); private double minutes() { return (System.nanoTime() - begun) / 6e10; }
    private boolean slow() { return Studio.alone || s.last > 0 && s.last < 22; }
    private boolean late() { return minutes() > (ultra ? 20 : deep ? 14 : s.large() || slow() ? 9 : 5); }
    Mind(Studio s, Studio.Place at, boolean deep, boolean ultra) { this.s = s; this.at = at; this.deep = deep; this.ultra = ultra; }

    // ---- the page: an empty stage and the code of the model
    private static final Pattern IN = Pattern.compile("<script src=\"stage\\.js\"></script><script>(?:\\(\\(\\)=>\\{)?\\n([\\s\\S]*?)\\n(?:;window\\.Game=[^\\n]*)?</script>");
    static boolean made(String page) { return page.contains("src=\"stage.js\"") && page.contains("Stage.boot("); }
    static String code(String page) { Matcher m = IN.matcher(page); return m.find() ? m.group(1) : page; }
    /** The first line of the code is this line of the page. */
    private static final int ABOVE = 1;
    private String page() {
        return "<!doctype html><html lang=\"" + (he ? "he\" dir=\"rtl" : "en") + "\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1,viewport-fit=cover\"><title>" + game.optString("title", "Game").replaceAll("[<>&]", "") + "</title></head><body>"
            + (three ? "<script src=\"three.js\"></script>" : "") + (Specs.pc ? "<script src=\"kit.js\"></script>" : "") + "<script src=\"stage.js\"></script><script>(()=>{\n" + code.trim() + "\n;window.Game=n=>eval(n)})()</script>\n<script>Stage.boot()</script></body></html>\n";
    }
    private JSONObject run() throws Exception { at.write("index.html", page()); JSONObject r = at.play(); if (r == null) return new JSONObject().put("errors", new JSONArray()).put("moved", true).put("colors", 9); if (r.optJSONArray("film") != null && r.optJSONArray("film").length() > 0) film = r.optJSONArray("film"); r.remove("film"); String f = r.optString("fixed"); if (!f.isEmpty()) { code = f; r.remove("fixed"); at.write("index.html", page()); } JSONArray d = r.optJSONArray("did"); if (d != null && d.length() > 0) { mended += d.length(); say("תוקן לבד: " + d.length() + " דברים בקוד"); } live(null); return r; }
    private int mended;

    // ---- what the page gives, told to the model
    private String stage() {
        JSONArray l = game.optJSONArray("buttons"); StringBuilder b = new StringBuilder(); for (int i = 0; l != null && i < l.length(); i++) { String n = l.optJSONObject(i).optString("name"); b.append(b.length() == 0 ? "" : ", ").append("buttons.").append(n).append(" is true while the button ").append(n).append(" is held"); }
        return "You are a senior JavaScript game developer and artist. Your games run without mistakes, feel good under the finger and look like finished games from a store.\nThe page is ready, for " + (Specs.pc ? "a window on a computer, wider than high; the keys W A S D move the stick, Space, E and Q press the buttons, the mouse is the finger" : "a phone held upright") + ". It gives you these globals:\n- W and H: the size of the screen in pixels, " + (Specs.pc ? "about 1100 x 700, it can change" : "about 390 x 844") + ".\n"
            + (three ? "- THREE (r147, no add-ons), scene, camera (a PerspectiveCamera) and renderer. The page draws the scene after every draw(). hud: a 2D canvas context over the picture, for numbers and signs. One unit is one metre, y is up, the ground is y = 0. The page itself adds the sky with clouds and a sun (from scene.background, a THREE.Color, and scene.fog), reflections, soft shade in corners, rounded edges, grain on plain surfaces and a glow around bright things (emissive with emissiveIntensity 2 to 5): never build a sky, a sun or a halo.\n- part(group, geometry, color, x, y, z, rx, ry, rz) puts a mesh with shadow into a group (null: into the scene) and returns it. lump(radius, rough, detail) is an uneven ball for leaves, rocks and clouds. scatter(geometry, color, count, (o, i) => { o.position.set(..); o.rotation.y = ..; o.scale.setScalar(..); }) puts hundreds of grass blades, flowers or stones at once.\n- Behind a player that looks along f = (sin(yaw), 0, cos(yaw)) the camera stands at player - f * distance; its right hand is (-cos(yaw), 0, sin(yaw)). Stick up moves along f. Never call a function camera, scene, hud, stick or buttons.\n" : "- ctx: the 2D context of the canvas that fills the screen. x grows to the right, y grows downwards.\n")
            + (game.optBoolean("stick") ? "- stick.x and stick.y: the joystick, from -1 to 1; stick.y is -1 when it is pushed up.\n" : "") + (b.length() == 0 ? "" : "- " + b + "; the function onButton(name) is called when one is pressed, if you write it.\n")
            + "- pointer.x, pointer.y, pointer.down: the finger. If you write them, onTap(x, y), onDown(x, y), onMove(x, y), onUp(x, y) and onSwipe(dir) with dir 'up', 'down', 'left' or 'right' are called.\n- gameOver(true) when the game is won, gameOver(false) when it is lost. The page shows the title and the end and starts again.\n"
            + "The page calls init() before every game, then update(dt), dt in seconds, and draw(), 60 times a second.\n" + (Specs.pc ? Specs.MORE + (three ? Specs.DEEP + Specs.BODY + "In init() set window.PLAYER = the group of the player.\n" : Specs.FLAT + "\n") : "") + "You write only JavaScript: no HTML, no CSS, no document, no event listeners, no loop of your own, no image or sound files. Every name you use is declared at the top or written as a function. Things are taken out of a list with filter.";
    }
    /** The game in English, exactly: a small model builds what it reads clearly. */
    private String wish() {
        StringBuilder b = new StringBuilder("The game: ").append(game.optString("wish")).append("\nKind: ").append(game.optString("kind")).append("\nThe player: ").append(game.optString("player")).append("\nRules:\n"); JSONArray l = game.optJSONArray("rules"); for (int i = 0; l != null && i < l.length(); i++) b.append(i + 1).append(". ").append(l.optJSONObject(i).optString("rule")).append('\n');
        return b.append("How it looks: ").append(game.optString("look")).append("\n\nWrite the complete script of this game, at most ").append(Studio.alone ? 170 : 340).append(" lines. First every variable, then init(), then update(dt) with a small function for each thing that happens, then draw() with a small draw function for each kind of thing. Every rule is there. It is easy at first and grows harder. ")
            .append(three ? "Build every figure as a THREE.Group of 8 to 16 parts of different shapes (sphere, cylinder, cone, capsule-like, lump, thin box), with a face, hands and clothes in 3 or 4 colors, and arms and legs as groups that swing. At least 5 kinds of scenery, each with a shape of its own, none a bare box; uneven ground, grass by scatter; one warm DirectionalLight (2.5) with castShadow from the side and one HemisphereLight (1). Quiet colors for the world, strong ones for the player and what matters. The camera follows softly. Foes notice from 40 metres, hurt only from 2 metres. " : "Draw richly: a full background with a gradient, something far and something near that moves; every figure made of many shapes with gradients, a light side, a dark side and an outline; particles when something happens. ").append("Words on the screen are short English words, like Score, Level, Lives.").toString();
    }
    // ---- 1. understand: the wish in English, as a plan
    private static JSONObject t(String type) throws JSONException { return new JSONObject().put("type", type); }
    private static JSONObject words(int min, int max) throws JSONException { return t("string").put("pattern", "^[A-Za-z0-9 ,.;:()'%+=/-]{" + min + "," + max + "}$"); }
    private static JSONObject whole(JSONObject p, String... need) throws JSONException { JSONArray a = new JSONArray(); for (String k : need) a.put(k); return t("object").put("properties", p).put("required", a).put("additionalProperties", false); }
    private JSONObject form() throws JSONException {
        JSONObject b = whole(new JSONObject().put("name", t("string").put("pattern", "^[a-z]{2,10}$")).put("label", t("string").put("maxLength", 12)), "name", "label"), r = whole(new JSONObject().put("rule", words(20, 200)).put("label", t("string").put("maxLength", 46)), "rule", "label");
        return whole(new JSONObject().put("wish", words(12, 1500)).put("kind", words(4, 60)).put("player", words(20, 220)).put("rules", t("array").put("minItems", 5).put("maxItems", deep ? 12 : 9).put("items", r)).put("look", words(40, 420)).put("three", t("boolean")).put("stick", t("boolean")).put("buttons", t("array").put("maxItems", 3).put("items", b)).put("title", t("string").put("maxLength", 26)).put("how", t("string").put("maxLength", 90)), "wish", "kind", "player", "rules", "look", "three", "stick", "buttons", "title", "how");
    }
    static final String READER = "You turn the wish of a user, often written in Hebrew, into a short and exact plan for a game programmer. Hebrew names of known games are often English words written in Hebrew letters: סנייק is Snake, טטריס is a game of falling blocks, פקמן is a maze game with ghosts. Read slowly what is really meant.\n"
        + "wish: everything the user said, translated into clear English, nothing left out.\nkind: the known kind of game this is closest to.\nplayer: who the player is and what the finger does.\nrules: each one says one thing that happens, with numbers, and can be seen on the screen. First all that the user asked for, then what is missing for a full game: what stands in the way, what is collected, how it is won, how it is lost, how it grows harder. label: the same rule in 3 to 6 simple words, in the language of the user.\nlook: the background, and the shape and colors of each thing.\nthree: true only when the user asks for 3D. stick: true when the player walks, drives or flies freely; false when tapping, swiping or dragging is enough. buttons: only those that are needed, for example jump or fire.\ntitle and how: in the language of the user, simple and correct.\n\n"
        + "Example. The wish: משחק שארנב אוסף גזרים ובורח משועל\n{\"wish\":\"A game in which a rabbit collects carrots and runs away from a fox.\",\"kind\":\"top-down collect and escape game\",\"player\":\"a white rabbit that runs freely over a field with the joystick, 170 pixels a second\",\"rules\":[{\"rule\":\"A carrot that the rabbit touches gives 1 point, and a new one grows at a random place.\",\"label\":\"גזר נותן נקודה\"},{\"rule\":\"The fox runs after the rabbit at 90 pixels a second.\",\"label\":\"השועל רודף אחרי הארנב\"},{\"rule\":\"When the fox touches the rabbit, one of 3 lives is lost and the fox starts again from a corner.\",\"label\":\"השועל לוקח חיים\"},{\"rule\":\"After every 5 carrots the fox is 10 percent faster.\",\"label\":\"השועל נהיה מהיר יותר\"},{\"rule\":\"The rabbit can hide in bushes for 2 seconds, where the fox does not see it.\",\"label\":\"אפשר להתחבא בשיח\"},{\"rule\":\"25 carrots win the game; no lives left loses it.\",\"label\":\"25 גזרים מנצחים\"}],\"look\":\"a green field with darker grass, flowers, round bushes and a wooden fence; a white rabbit with long ears; an orange fox with a big tail; bright orange carrots with green leaves\",\"three\":false,\"stick\":true,\"buttons\":[],\"title\":\"ארנב וגזרים\",\"how\":\"מזיזים את הארנב, אוספים גזרים ובורחים מהשועל\"}";
    private void understand() throws Exception {
        say("מבין מה ביקשת"); boolean d3 = request.matches("(?isu).*(תלת.{0,2}מ|3.{0,2}מימ|3d|three.?d|גוף ראשון|first.?person).*"), d2 = request.matches("(?isu).*(דו.{0,2}מימ|2.{0,2}מימ|2d).*");
        for (int i = 0; ; i++) try { String a = s.ask(READER, "The wish: " + request + "\n\nThe plan as JSON:", 2600, i == 0 ? .4 : .2, form(), false, ultra ? 1200 : 0); game = new JSONObject(a.substring(a.indexOf('{'), a.lastIndexOf('}') + 1)); break; } catch (JSONException | IndexOutOfBoundsException e) { if (i == 2) throw new Exception("the request could not be read"); }
        three = !d2 && (d3 || game.optBoolean("three")); game.put("three", three); if (game.optString("title").trim().isEmpty()) game.put("title", he ? "המשחק שלי" : "My game"); JSONArray l = game.optJSONArray("rules"); for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).optString("label").trim().isEmpty()) l.getJSONObject(i).put("label", l.getJSONObject(i).optString("rule")); s.plan = game; live(null);
    }
    private static String q(String x) { return "'" + x.replace("\\", "").replace("'", "\u05f3").replace("\n", " ") + "'"; }
    private String head() throws JSONException {
        StringBuilder b = new StringBuilder("const GAME = { title: " + q(game.optString("title")) + ", how: " + q(game.optString("how")) + ", stick: " + game.optBoolean("stick") + ", buttons: {"); JSONArray l = game.optJSONArray("buttons"), r = game.optJSONArray("rules"); Set<String> had = new HashSet<>(); for (int i = 0; l != null && i < l.length(); i++) { JSONObject x = l.optJSONObject(i); if (had.add(x.optString("name"))) b.append(had.size() > 1 ? ", " : " ").append(x.optString("name")).append(": ").append(q(x.optString("label"))); }
        b.append(had.isEmpty() ? "}, rules: [" : " }, rules: ["); for (int i = 0; r != null && i < r.length(); i++) b.append(i > 0 ? ", " : "").append(q(r.optJSONObject(i).optString("label"))); return b.append("], words: ").append(told.toString()).append(" };").toString();
    }
    private JSONObject told = new JSONObject();
    private static JSONObject line(String role, String text) throws JSONException { return new JSONObject().put("role", role).put("content", text); }
    /** Goes on with the talk: the game as it is now, and what to do about it. What was read before does not have to be read again. */
    private String go(String what, int max, double temp, int think) throws Exception { return clean(s.talk(new JSONArray().put(line("system", stage())).put(line("user", first)).put(line("assistant", "```js\n" + code.trim() + "\n```")).put(line("user", what + "\nWrite again only the functions and lines that have to change, each one complete, and new ones where they are needed, in one ```js block.")), max, temp, true, think)); }

    // ---- what the user sees while it is built
    private void live(String now) { if (now != null) phase = now; try { at.live(new JSONObject().put("title", game.optString("title")).put("phase", phase).put("rules", rules(0)).put("film", film == null ? JSONObject.NULL : film)); film = null; } catch (JSONException ignored) {} }
    private JSONArray rules(int state) throws JSONException { JSONArray l = game.optJSONArray("rules"), o = new JSONArray(); for (int i = 0; l != null && i < Math.min(9, l.length()); i++) o.put(new JSONObject().put("t", l.optJSONObject(i) == null ? l.optString(i) : l.optJSONObject(i).optString("label")).put("s", state)); return o; }
    private void say(String line) { at.step(line); live(line); }
    private static String text(String t, String key) { Matcher m = Pattern.compile("\\b" + key + "\\s*:\\s*(?:'((?:[^'\\\\\\n]|\\\\.)*)'|\"((?:[^\"\\\\\\n]|\\\\.)*)\"|`([^`]*)`)").matcher(t); return !m.find() ? "" : (m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3)).replace("\\'", "'").replace("\\\"", "\"").trim(); }
    /** The first lines of the code say what the game is. */
    private boolean know(String t) {
        int a = t.indexOf("GAME"); if (a < 0) return false; int e = t.indexOf("};", a), f = t.indexOf("\n}", a); if (e < 0 || f >= 0 && f < e) e = f; if (e < 0) return false; String g = t.substring(a, e + 1);
        try { if (!text(g, "title").isEmpty()) game.put("title", text(g, "title")); game.put("how", text(g, "how")); Matcher m = Pattern.compile("\\brules\\s*:\\s*\\[([\\s\\S]*?)\\]").matcher(g); if (m.find()) { JSONArray l = new JSONArray(); Matcher q = Pattern.compile("'((?:[^'\\\\\\n]|\\\\.)*)'|\"((?:[^\"\\\\\\n]|\\\\.)*)\"").matcher(m.group(1)); while (q.find()) l.put((q.group(1) != null ? q.group(1) : q.group(2)).replace("\\'", "'").replace("\\\"", "\"")); game.put("rules", l); } } catch (JSONException ignored) {} return true;
    }
    /** Follows the writing: first what the game is, then every part by its name. */
    private void follow() { final StringBuilder b = new StringBuilder(); final boolean[] known = {false}; final int[] at = {0}; final Pattern f = Pattern.compile("\\nfunction\\s+(\\w+)\\s*\\("); s.hear = t -> { b.append(t); if (!known[0] && t.indexOf('}') >= 0 && know(b.toString())) { known[0] = true; live("כותב את " + game.optString("title")); } if (t.indexOf('(') < 0) return; Matcher m = f.matcher(b); int e = at[0]; String n = ""; while (m.find(e)) { e = m.end(); n = m.group(1); } if (e != at[0]) { at[0] = e; live("כותב: " + n); } }; }

    // ---- putting code together
    private static final Pattern FUN = Pattern.compile("^(?:async\\s+)?function\\s+(\\w+)\\s*\\(");
    private static String name(String item) { Matcher m = FUN.matcher(item); return m.find() ? m.group(1) : ""; }
    static String clean(String t) {
        Matcher m = Pattern.compile("```[a-zA-Z]*\\s*\\n([\\s\\S]*?)(?:\\n```|$)").matcher(t); StringBuilder b = new StringBuilder(); while (m.find()) b.append(m.group(1)).append('\n'); String x = b.length() == 0 ? t : b.toString();
        x = x.replaceAll("(?i)</?script[^>]*>", "").replaceAll("(?m)^\\s*(export|import)\\s.*$", ""); x = Specs.straight(x.trim()).replaceAll("(?<=[\\u05d0-\\u05ea])['\u2019](?=[\\u05d0-\\u05ea])", "\u05f3");
        return x.replaceAll("\\bconst(\\s+)(?!GAME\\b)(?=[\\w$\\[{])", "let$1"); // what was called constant and is changed later stops a game for nothing
    }
    private JSONArray hunks = new JSONArray(); private void show(String job) { if (hunks.length() > 0) at.changed(job, hunks); hunks = new JSONArray(); }
    /** Takes whole pieces into the code: what has the name of something that is there takes its place. Returns how many went in. */
    private int put(String piece) throws Exception {
        int n = 0; JSONArray did = new JSONArray();
        for (String x : Patch.items(piece)) {
            String b = x.trim(); if (Pattern.compile("(?i)(//|/\\*)\\s*(\\.\\.\\.|…|rest of|existing|same as|unchanged|previous code|your code)").matcher(b).find()) continue;
            if (!b.matches("(?s)^(async\\s+)?(function|class|const|let|var)\\b.*") || !name(b).isEmpty() && Studio.open(b) != 0) continue;
            int[] p = Patch.place(code, b); if (p != null) { String was = code.substring(p[0], p[1]); if (was.trim().equals(b)) continue; code = code.substring(0, p[0]) + b + code.substring(p[1]); did.put(new JSONObject().put("a", Web.cut(was, 3000)).put("b", Web.cut(b, 6000))); }
            else { int g = name(b).isEmpty() ? code.indexOf("\nfunction ") : -1; code = g > 0 ? code.substring(0, g) + "\n" + b + code.substring(g) : code.trim() + "\n\n" + b + "\n"; did.put(new JSONObject().put("a", "").put("b", Web.cut(b, 6000))); } n++;
        }
        if (n > 0) hunks = did; return n;
    }

    // ---- what went wrong
    private String line(int n) { String[] l = code.trim().split("\n", -1); int i = n - 1 - ABOVE; return i >= 0 && i < l.length ? l[i].trim() : ""; }
    /** The function a line of the page belongs to. */
    private String owner(int n) { int i = n - 1 - ABOVE, at = 0, k = 0; String c = code.trim(); while (k < i && at >= 0) { at = c.indexOf('\n', at) + 1; k++; if (at == 0) return ""; } for (String x : Patch.items(c)) { int p = c.indexOf(x); if (at >= p && at < p + x.length()) return name(x); } return ""; }
    private static int count(JSONObject r) { JSONArray e = r.optJSONArray("errors"); return (e == null ? 0 : e.length()) + (r.optBoolean("frozen") ? 2 : 0); }
    static int cost(JSONObject r) { return count(r) * 30 + (r.optJSONArray("missing") == null ? 0 : r.optJSONArray("missing").length() * 6) + (r.optJSONArray("notes") == null ? 0 : r.optJSONArray("notes").length() * 8) + (r.optBoolean("over") ? 8 : 0) + (r.optBoolean("moved", true) || count(r) > 0 ? 0 : 12) + (count(r) == 0 && r.optInt("colors", 9) < 5 ? 14 : 0); }
    private List<String> wrong(JSONObject r) {
        List<String> l = new ArrayList<>(); JSONArray e = r.optJSONArray("errors"), n = r.optJSONArray("notes"); if (r.optBoolean("frozen")) l.add("the page froze: there is a loop that never ends");
        for (int i = 0; e != null && i < Math.min(3, e.length()); i++) { JSONObject x = e.optJSONObject(i); String q = line(x.optInt("line")), f = owner(x.optInt("line")); l.add(x.optString("text") + (f.isEmpty() ? "" : ", in the function " + f) + (q.isEmpty() ? "" : ", in the line: " + Web.cut(q, 200))); } JSONArray q0 = r.optJSONArray("missing"); if (q0 != null && q0.length() > 0) { StringBuilder b = new StringBuilder(); for (int i = 0; i < Math.min(6, q0.length()); i++) b.append(i > 0 ? ", " : "").append(q0.optString(i)); l.add("these are used but were never written, write them: " + b); } if (!l.isEmpty()) return l;
        if (!r.optBoolean("moved", true)) l.add("nothing changes while the game runs"); if (r.optBoolean("over")) l.add("the game is over after less than 3 seconds, before one can do anything"); if (r.optInt("colors", 9) < 5) l.add("almost nothing is seen on the screen"); for (int i = 0; n != null && i < n.length(); i++) l.add(n.optString(i)); return l;
    }
    private JSONObject mend(JSONObject r, int rounds) throws Exception {
        for (int k = 0; k < rounds && !late() && cost(r) > 0; k++) {
            String was = code, w = String.join("\n- ", wrong(r)); say("מתקן: " + Web.cut(w, 80));
            if (put(go("The game was played, and this went wrong:\n- " + w + "\nFind the real reason; it can be in another place than where it stopped.", 3200, k == 0 ? .2 : .5, ultra ? 2000 : deep ? 1000 : 0)) == 0) continue;
            JSONObject now = run(); if (cost(now) < cost(r) || cost(now) == cost(r) && !String.join("", wrong(now)).equals(String.join("", wrong(r)))) { show("תיקון"); r = now; } else { code = was; hunks = new JSONArray(); }
        }
        return r;
    }

    // ---- the whole way
    private int think() { return Studio.alone ? 0 : s.large() ? ultra ? 6000 : deep ? 3500 : 1400 : ultra ? 4000 : deep ? 2500 : 0; }
    private boolean whole() { return code.matches("(?s).*\\bfunction\\s+(init|start)\\s*\\(.*") && code.matches("(?s).*\\bfunction\\s+(update|step)\\s*\\(.*") && code.matches("(?s).*\\bfunction\\s+draw\\s*\\(.*"); }
    /** The first lines are given, so that it goes on with the script and does not begin with a page. */
    private String write(Studio by, double temp) throws Exception {
        if (s.large()) return clean(by.talk(new JSONArray().put(line("system", stage())).put(line("user", first + "\nAnswer with one ```js block and nothing else.")), 12000, temp, true, think()));
        String top = "const GAME = { title: '" + game.optString("kind").replaceAll("[^A-Za-z0-9 -]", "") + "' };\n\n// everything that changes\nlet score = 0;\nlet ", a = by.talk(new JSONArray().put(line("system", stage())).put(line("user", first)).put(line("assistant", "```js\n" + top)), Studio.alone ? 5000 : 9000, temp, true, 0);
        if (a.trim().startsWith("```")) a = a.substring(a.indexOf('\n') + 1); if (a.startsWith("const GAME")) top = ""; return clean("```js\n" + top + (a.contains("```") ? a.substring(0, a.indexOf("```")) : a) + "\n```");
    }
    private static boolean whole(String c) { return c.matches("(?s).*\\bupdate\\b.*") && c.matches("(?s).*\\bdraw\\w*\\s*\\(.*") && c.length() > 900; }
    private JSONObject take(String c) throws Exception { int a = c.indexOf("const GAME"), e = a < 0 ? -1 : c.indexOf('{', a), d = 0; char in = 0; for (; e >= 0 && e < c.length(); e++) { char q = c.charAt(e); if (in != 0) { if (q == '\\') e++; else if (q == in) in = 0; } else if (q == '\'' || q == '"' || q == '`') in = q; else if (q == '{') d++; else if (q == '}' && --d == 0) { e++; if (e < c.length() && c.charAt(e) == ';') e++; break; } }
        code = head() + "\n" + (a >= 0 && e > a && d == 0 ? c.substring(0, a) + c.substring(e) : c).trim(); return run(); }
    /** Better is what runs, answers the finger, shows more and gives points. */
    private static double worth(JSONObject r) { return -cost(r) * 10 + Math.min(70, r.optInt("colors")) / 4.0 + (r.optDouble("score") > 0 ? 6 : 0) - Math.min(10, r.optInt("falls")) + (r.optInt("ends") > 0 ? 2 : 0); }
    String build(String ask) throws Exception {
        request = ask; he = ask.matches("(?s).*[\\u05d0-\\u05ea].*"); s.plan = game; game.put("title", he ? "המשחק שלי" : "My game"); understand(); first = wish(); boolean two = s.pair() && !Studio.alone; JSONObject r = null;
        for (int k = 0; k < 2 && r == null; k++) {
            say(two ? "כותב שתי גרסאות במקביל, הטובה נשארת" : "כותב את המשחק"); final String[] other = {""}; Thread side = null; if (two) { final double h = .5; side = new Thread(() -> { try { other[0] = write(s.twin(), h); } catch (Exception ignored) {} }); side.start(); }
            String one; follow(); try { one = write(s, k == 0 ? .2 : .6); } finally { s.hear = null; } if (side != null) side.join(); say("משחק בו כדי לבדוק"); String best = ""; for (String c : new String[]{one, other[0]}) { if (!whole(c)) continue; JSONObject x = take(c); if (r == null || worth(x) > worth(r)) { r = x; best = code; } if (!two) break; } if (r != null) { code = best; at.write("index.html", page()); }
        }
        if (r == null) throw new Exception("the code could not be written"); at.changed("המשחק", new JSONArray().put(new JSONObject().put("a", "").put("b", Web.cut(code, 9000)))); live(null);
        r = mend(r, ultra ? 6 : deep ? 3 : 1); hebrew(r);
        for (int k = 0; k < (ultra ? 4 : deep ? 1 : 0) && !late(); k++) {
            say(k == 0 ? "בודק מול מה שביקשת" : "משפר עוד, סיבוב " + (k + 1)); String was = code; int c = cost(r);
            if (put(go(k % 2 == 0 ? "It runs. Now be the strictest player there is. Go through the request sentence by sentence: is each thing really there, and does it work the way it was meant? Then: is it clear what to do, fair, and does it get harder? Change what is missing or weak." : "It runs. Now be the strictest artist there is. What looks empty, flat or like a plain circle or box? Give the figures shape, light and life, the background depth, and every event something that is seen.", 6500, .5, think())) == 0) break;
            JSONObject now = mend(run(), 2); if (cost(now) <= c) { r = now; show("שיפור"); } else { code = was; hunks = new JSONArray(); r = run(); }
        }
        return end(r, "The game is ready: " + game.optString("title") + ". " + (three ? "3D" : "2D") + ".");
    }
    /** The words on the screen: most are known, the rest is asked for once. */
    private void hebrew(JSONObject r) {
        JSONArray w = r.optJSONArray("words"); if (!he || w == null || late()) return; try { List<String> l = new ArrayList<>(); for (int i = 0; i < w.length() && l.size() < 14; i++) { String x = w.optString(i).replaceAll("^[^A-Za-z]+|[^A-Za-z!?.]+$", ""); if (x.length() > 3 && x.contains(" ") && x.length() < 60 && !told.has(x) && !l.contains(x)) l.add(x); } if (l.isEmpty()) return;
            JSONObject p = new JSONObject(); String[] need = new String[l.size()]; StringBuilder b = new StringBuilder(); for (int i = 0; i < l.size(); i++) { need[i] = "t" + i; p.put(need[i], t("string").put("pattern", "^[\\u05d0-\\u05ea0-9 !?.,:\\-]{2,60}$")); b.append(need[i]).append(": ").append(l.get(i)).append('\n'); }
            JSONObject o = new JSONObject(s.ask("You translate the short texts of a game from English to simple, correct Hebrew. You speak to one player.", b + "\nAs JSON:", 500, .2, whole(p, need), false)); for (int i = 0; i < l.size(); i++) if (!o.optString("t" + i).trim().isEmpty()) told.put(l.get(i), o.optString("t" + i).trim()); code = code.replaceFirst("(?m)^const GAME = .*$", Matcher.quoteReplacement(head()));
        } catch (Exception ignored) {}
    }
    private String end(JSONObject r, String said) throws Exception {
        at.write("index.html", page()); s.result = r; s.notes.add("mended " + mended); at.live(new JSONObject().put("done", true).put("title", game.optString("title")).put("rules", rules(0))); List<String> w = wrong(r); if (!w.isEmpty()) Problems.note("game", request, String.join("; ", w), "", "", false);
        StringBuilder b = new StringBuilder(said).append(" It was written from nothing and played for 22 seconds").append(w.isEmpty() ? " without a mistake." : ", and this is still wrong, say so openly and offer to go on: " + String.join("; ", w) + "."); JSONArray l = game.optJSONArray("rules"); if (l != null && l.length() > 0) { b.append(" What is in it:"); for (int i = 0; i < l.length(); i++) b.append("\n- ").append(l.optJSONObject(i) == null ? l.optString(i) : l.optJSONObject(i).optString("label")); } return b.toString();
    }
    /** A wish for a game that is there. */
    String change(String ask, String page) throws Exception {
        he = page.contains("<html lang=\"he\""); three = page.contains("src=\"three.js\""); code = code(page); know(code); Matcher ti = Pattern.compile("<title>([^<]*)</title>").matcher(page); if (ti.find()) game.put("title", ti.group(1)); { Matcher st = Pattern.compile("stick: ?(true|false)").matcher(code); if (st.find()) game.put("stick", st.group(1).equals("true")); Matcher bt = Pattern.compile("buttons: ?\\{([^}]*)\\}").matcher(code); JSONArray bl = new JSONArray(); if (bt.find()) { Matcher bn = Pattern.compile("(\\w+) ?:").matcher(bt.group(1)); while (bn.find()) bl.put(new JSONObject().put("name", bn.group(1))); } game.put("buttons", bl); } s.plan = game; request = ask; first = "Write the script of the game " + game.optString("title") + ".";
        say("קורא את הקוד שיש"); JSONObject r0 = run(); String was = code; int c0 = cost(r0); String miss = "";
        for (int k = 0; k < 2; k++) {
            say(k == 0 ? "משנה רק מה שצריך" : "מנסה בדרך אחרת"); code = was; if (put(go("The user asks: " + ask + "\nDo exactly this, completely, and nothing else." + miss, 5000, k == 0 ? .3 : .55, ultra ? 2500 : deep ? 1200 : k > 0 && s.large() ? 900 : 0)) == 0) { miss = " An earlier answer held no whole function. Write whole functions, each with its name as it is in the script."; continue; } show(Web.cut(ask, 60)); say("משחק בו כדי לבדוק"); JSONObject r = mend(run(), 2); if (cost(r) <= c0) return end(r, "The game was changed."); miss = " An earlier try broke the game: " + Web.cut(String.join("; ", wrong(r)), 500) + ". Do it in another way that keeps everything working.";
        }
        code = was; end(run(), ""); return "Error: the change did not work out, so the game stays as it was.";
    }
}
