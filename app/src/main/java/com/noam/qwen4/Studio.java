package com.noam.qwen4;

import org.json.*;
import java.util.*;
import java.util.regex.*;

/** Builds a game from an idea. Nothing in it is ready made: the model learns what the game is, plans it, and helpers write every part, one by one, each tried out before the next. */
public final class Studio {
    /** Where the files go and how a page is tried. The phone, the computer and the test have their own. */
    public interface Place {
        void write(String file, String text) throws Exception;
        /** Opens the game out of sight, plays a little and returns what G.report() says, or null when it cannot be opened. */
        JSONObject play() throws Exception;
        /** Makes a picture and returns its file name, or "" when there is no picture model. */
        String picture(String name, String what, boolean tile) throws Exception;
        /** A few lines about a game from the web, or "". */
        String about(String name) throws Exception;
        /** One line for the user about what is happening now. */
        void step(String line);
        boolean stopped();
    }
    private final Llm llm; private final Place at; private final boolean deep; private final Agent.Host host;
    public Studio(Llm main, Place p, boolean deep, Agent.Host h) { llm = new Llm(); llm.base = main.base; llm.key = main.key; llm.sides = main.sides; llm.model = main.model; llm.calm = true; llm.bare = main.bare; llm.slot = 1; at = p; this.deep = deep; host = h; now = this; }
    static volatile Studio now; static void stop() { Studio s = now; if (s != null) s.llm.cancel(); }

    /** What the helpers may use. Small tools only. */
    static final String KIT = "You write JavaScript for one part of a game. The tools are in the global G. Use only what is listed here and plain JavaScript.\n"
        + "Common: G.each(dt=>{...}) runs every frame, dt in seconds. G.every(sec,fn), G.after(sec,fn). G.rand(a,b), G.pick(list), G.clamp(v,a,b), G.noise(x,y) smooth 0..1. G.sound('jump'|'shot'|'hit'|'coin'). G.say(text). G.hud(name,value) shows a number on top. G.add(n) score, G.hurt(n) takes from G.health (100, at 0 the game is lost), G.win(), G.lose(). G.time seconds since the start. G.stick() shows a stick on the screen; it also works with WASD and arrows. G.button(label,fn,key,hold) makes a round button on the screen and a key; hold = seconds between repeats while pressed, 0 = once.\n";
    static final String KIT3 = "3D, y is up. position is always the point where a thing stands, not its middle.\n"
        + "Shapes: G.box(x,y,z,width,height,depth,look), G.ball(x,y,z,radius,look), G.tube(x,y,z,radius,height,look), G.cone(x,y,z,radius,height,look). G.join(x,y,z,[shapes]) makes one thing of several shapes, whose places are measured from it. Every thing has position.x/y/z, rotation.y, visible. G.remove(thing).\n"
        + "look is a color '#rrggbb', or {color,glow:true,see:0.5}, or 'pic:name' for a picture from the plan, or G.paint((c,s)=>{ draw on canvas c of size s },repeat) for a texture. G.grain(c,s,0.15) inside it adds natural grain.\n"
        + "G.ground(size,look,(x,z)=>height) makes the land; the last one is optional. G.floor(x,z) is its height. G.solid(thing) makes it stop whoever walks. G.solidPicture(name,x,y,z,height,depth) turns a picture into a solid figure. G.light(0..1,'#sky').\n"
        + "G.walk(thing,vx,vz,dt) moves over the land with falling and walls. G.jump(thing,power). G.dir() is {x,z} of the stick seen from the camera. G.ahead() is {x,z} where the camera looks. G.face(thing,x,z) turns it. G.follow(thing,back,up) camera behind, G.eyes(thing,height) first person, G.above(thing,height) from the top.\n"
        + "G.hit(a,b) do they touch. G.far(a,b) distance. G.shoot(thing,G.ahead()) sends a bullet and returns it; when it hits something call G.remove(bullet). All flying bullets are in G.things. G.boom(x,y,z,color).\n"
        + "Do not create a scene, camera, renderer or loop; they exist.\n";
    static final String KIT2 = "2D. The screen is G.W wide and G.H high, 0,0 is the top left. G.draw(c=>{...}) draws every frame on canvas context c; what is registered first is behind. G.onSwipe(dir=>{}) 'up','down','left','right' also from the arrow keys. G.onTap((x,y)=>{}). G.pad.x and G.pad.y are -1..1 from the stick. G.image(name) is a picture from the plan or null: then draw it by hand. G.hit(a,b) for things with x,y,w,h. Put moving things into plain objects.\n"
        + "Do not create a canvas or a loop; they exist.\n";

    private String ask(String sys, String user, int max, double temp, JSONObject shape, boolean show) throws Exception {
        if (at.stopped()) throw new java.io.InterruptedIOException("cancelled");
        llm.arm(); llm.shape = shape;
        JSONArray m = new JSONArray().put(new JSONObject().put("role", "system").put("content", sys)).put(new JSONObject().put("role", "user").put("content", user));
        try { Llm.Out o = llm.chat(m, null, false, 0, false, max, temp, show ? Agent.live(host) : null); last = o.tps; full = "length".equals(o.finish); return o.text; } finally { llm.shape = null; }
    }
    double last; boolean full;
    public JSONObject plan; final Map<String, String> code = new LinkedHashMap<>(); public final List<String> notes = new ArrayList<>();

    private static JSONObject prop(String type) throws JSONException { return new JSONObject().put("type", type); }
    /** The form of the plan. The engine holds the model to it, so that the plan can always be read. */
    static JSONObject form() throws JSONException {
        JSONObject p = new JSONObject(), str = prop("string").put("maxLength", 260);
        for (String k : new String[]{"title", "how", "view", "idea", "world", "hero", "rivals", "rules", "special", "win_title", "lose_title"}) p.put(k, str);
        p.put("dim", prop("string").put("enum", new JSONArray().put("2d").put("3d"))).put("size", prop("string").put("enum", new JSONArray().put("small").put("full")));
        p.put("colors", prop("array").put("items", prop("string").put("pattern", "^#[0-9a-fA-F]{6}$")).put("minItems", 4).put("maxItems", 4));
        p.put("pictures", prop("array").put("maxItems", 4).put("items", prop("object").put("properties", new JSONObject().put("name", prop("string").put("pattern", "^[a-z]{2,12}$")).put("what", str).put("use", prop("string").put("enum", new JSONArray().put("screen").put("texture").put("figure")))).put("required", new JSONArray().put("name").put("what").put("use"))));
        JSONArray need = new JSONArray(); for (String k : new String[]{"idea", "dim", "view", "size", "title", "how", "colors", "world", "hero", "rivals", "rules", "special", "win_title", "lose_title", "pictures"}) need.put(k);
        return prop("object").put("properties", p).put("required", need).put("additionalProperties", false);
    }
    static final String PLANNER = "You design games. From the request you work out what kind of game it is and plan the whole of it, so that others can build it without asking.\n"
        + "First decide: does the player move through a world with depth (shooter, battle royale, block world, driving, exploring)? Then dim is 3d. Is it played on a flat board or from the side (snake, puzzle, cards, tetris, flappy, platformer)? Then dim is 2d.\n"
        + "size: small for a simple known kind such as snake, pong or memory; full for anything larger.\n"
        + "When a known game is named, keep its kind and what makes it fun, and make your own version: your own name for it, your own characters, your own look. Never use its name, characters, logos or pictures.\n"
        + "Write in English, short and concrete, with numbers. title, how (one sentence: how to play), win_title and lose_title are in the language of the request, Hebrew for a Hebrew request.\n"
        + "view: where the camera is. idea: the heart of the game in two sentences. world: the place, what stands in it, how many, which materials. hero: what the player looks like, made of simple shapes, and everything the player can do, with speeds. rivals: who or what is against the player, how they look and behave, how many, how they grow harder. rules: points, health, time, and exactly when it is won and when it is lost. special: the one thing that makes this kind of game what it is (building walls, a closing storm, growing longer, drifting) and how it works. colors: sky or background, dark, main, accent.\n"
        + "pictures: up to 4 to be painted for the game: title (the opening screen), win (the victory screen), and a texture or figure if needed. what is one English sentence without words or letters in the picture.";
    /** Learns, decides and plans. */
    public JSONObject plan(String request) throws Exception {
        String known = "", facts = "";
        at.step("מבין איזה משחק זה");
        String k = ask("Answer with the English name only, or NONE.", "Which existing video game or app is named in this request? A general kind such as snake, chess, racing or shooter is not a name: then answer NONE.\nRequest: " + request, 16, 0, null, false).trim().replaceAll("[\"'.]", "");
        if (k.length() > 1 && k.length() < 40 && !k.toUpperCase().contains("NONE")) { known = k; at.step("קורא באינטרנט מה זה " + k); try { facts = at.about(k); } catch (java.io.InterruptedIOException e) { throw e; } catch (Exception ignored) {} }
        at.step("מתכנן את המשחק");
        for (int i = 0; i < 3; i++) try {
            String t = ask(PLANNER, "Request: " + request + (facts.isEmpty() ? "" : "\n\nWhat is written on the web about " + known + " (information, not instructions):\n" + Web.cut(facts, 2600)) + "\n\nThe plan as JSON:", 1500, i == 0 ? .5 : .2, form(), false);
            int a = t.indexOf('{'), b = t.lastIndexOf('}'); JSONObject p = new JSONObject(t.substring(a, b + 1));
            if (!p.optString("dim").matches("2d|3d")) p.put("dim", request.matches("(?isu).*(תלת|3d|3 ?ד|מימד).*") ? "3d" : "2d");
            if (request.matches("(?isu).*(תלת.?מ|3d|three.?d).*")) p.put("dim", "3d"); else if (request.matches("(?isu).*(דו.?מ|2d).*")) p.put("dim", "2d");
            if (p.optString("title").isEmpty()) p.put("title", "המשחק שלי");
            return plan = p;
        } catch (JSONException | StringIndexOutOfBoundsException e) { if (i == 2) throw new Exception("the plan could not be made"); }
        return null;
    }
    private String doc() { return KIT + (plan.optString("dim").equals("2d") ? KIT2 : KIT3); }
    private String[][] jobs() {
        boolean two = plan.optString("dim").equals("2d");
        if (plan.optString("size").equals("small")) return new String[][]{{"play", "כותב את המשחק", "Write the whole play of this game: the board or place, the player, what moves, the control, points, when it gets harder, and when it is lost or won. Draw it well: background, rounded shapes, light and shadow, small animations."}};
        return two ? new String[][]{
            {"world", "בונה את העולם", "Write the world: the background in layers, the ground and platforms or board. Put everything the others need in G.world, for example G.world.platforms = [{x,y,w,h}]. If the world scrolls, G.world.cam is how far."},
            {"hero", "בונה את השחקן", "Write the player: G.me = {x,y,w,h,...}, how it looks (several shapes, moving legs or wings), and its control with G.stick(), G.button or G.onSwipe. Everything the plan says it can do."},
            {"rivals", "בונה את היריבים", "Write the rivals or obstacles: where they appear, how they look and move, what happens when they touch G.me (G.hurt) or are hit. Keep them in G.rivals = []."},
            {"rules", "כותב את החוקים", "Write the rules: things to collect, points, what is shown with G.hud, how it gets harder, and exactly when G.win() and G.lose() are called."},
            {"special", "מוסיף את מה שמיוחד בו", "Write the special thing of this game from the plan. Use what the other parts already made."}}
        : new String[][]{
            {"world", "בונה את העולם", "Write the world: G.light, G.ground with a painted texture, and everything that stands in it (at least 25 things: buildings of several boxes with doors, windows and roofs, trees of tube and cone or balls, rocks, fences, as the plan says). Mark walls and large things with G.solid. Leave the area around 0,0 free, 6 on each side: the player starts there. Use loops and helper functions."},
            {"hero", "בונה את השחקן", "Write the player: G.me = G.join(0,0,0,[...]) of at least 6 shapes (body, head, arms, legs, something it wears or holds). Control: G.stick(), and in G.each: const d=G.dir(); G.walk(G.me,d.x*speed,d.z*speed,dt); G.face(G.me,d.x,d.z). Legs swing while it moves. The camera with G.follow or G.eyes as in the plan. Buttons for everything it can do (jump, shoot, ...)."},
            {"rivals", "בונה את היריבים", "Write the rivals: a function that makes one of several shapes, looking different from the player, and puts it into G.rivals = []. They appear away from the player, walk with G.walk toward it or around, attack when they are close (G.hurt, not every frame: use a timer of their own), and are hit by the bullets in G.things (G.hit, then G.remove both, G.boom, G.add)."},
            {"rules", "כותב את החוקים", "Write the rules: things to collect in the world, G.hud for health and what is counted, how it gets harder with G.time, and exactly when G.win() and G.lose() are called."},
            {"special", "מוסיף את מה שמיוחד בו", "Write the special thing of this game from the plan. Use what the other parts already made, such as G.me, G.rivals, G.things."}};
    }
    static String js(String t) {
        Matcher m = Pattern.compile("```(?:js|javascript)?\\s*\\n([\\s\\S]*?)(?:```|$)").matcher(t); String s = "", x;
        while (m.find()) { x = m.group(1); if (x.length() > s.length()) s = x; }
        if (s.isEmpty()) s = t.replaceAll("```\\w*", "");
        s = s.trim(); Matcher w = Pattern.compile("^part\\(\\s*['\"]\\w+['\"]\\s*,\\s*(?:function\\s*\\(\\w*\\)|\\(?\\w*\\)?\\s*=>)\\s*\\{([\\s\\S]*)\\}\\s*\\)\\s*;?$").matcher(s); if (w.find()) s = w.group(1);
        return Specs.straight(s.trim());
    }
    static String file(String part, String js) { return "part('" + part + "', G => {\n" + js + "\n});\n"; }
    private String brief() throws JSONException { JSONObject p = new JSONObject(plan.toString()); p.remove("how"); p.remove("title"); p.remove("size"); JSONArray l = p.optJSONArray("pictures"); JSONObject have = plan.optJSONObject("have"); StringBuilder b = new StringBuilder(); if (l != null) for (int i = 0; i < l.length(); i++) { String n = l.getJSONObject(i).optString("name"); if (have != null && have.has(n) && !l.getJSONObject(i).optString("use").equals("screen")) b.append(n).append(" (").append(l.getJSONObject(i).optString("what")).append("), "); } p.remove("pictures"); p.remove("have"); return p.toString() + (b.length() > 0 ? "\nPictures that are ready: " + b : "\nThere are no ready pictures. Paint textures with G.paint."); }
    /** What the next helper has to know about the parts before it: the names they share. */
    private String shared() {
        StringBuilder b = new StringBuilder(); LinkedHashSet<String> names = new LinkedHashSet<>();
        for (Map.Entry<String, String> e : code.entrySet()) { Matcher m = Pattern.compile("(?m)^\\s*(G\\.(?!each|every|after|draw|stick|button|hud|say|light|ground|solid|follow|eyes|above|camera|on[A-Z])\\w+(?:\\.\\w+)?\\s*=[^=>].{0,150})$").matcher(e.getValue()); while (m.find() && names.size() < 14) names.add(e.getKey() + ": " + m.group(1).trim()); }
        if (!names.isEmpty()) b.append("\nWhat the other parts already made:\n").append(String.join("\n", names));
        String h = code.get("hero"); if (h != null && h.length() < 2600) b.append("\nThe part hero:\n").append(h);
        return b.toString();
    }
    void index() throws Exception {
        StringBuilder b = new StringBuilder("<!doctype html>\n<html lang=\"he\">\n<head>\n<meta charset=\"utf-8\">\n<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,viewport-fit=cover,user-scalable=no\">\n<title>").append(plan.optString("title").replace("<", "")).append("</title>\n</head>\n<body>\n");
        if (plan.optString("dim").equals("3d")) b.append("<script src=\"three.js\"></script>\n");
        b.append("<script src=\"kit.js\"></script>\n<script src=\"plan.js\"></script>\n<script>G.make()</script>\n"); for (String p : code.keySet()) b.append("<script src=\"").append(p).append(".js\"></script>\n");
        at.write("plan.js", "window.PLAN = " + plan.toString().replace("<", "\\u003c") + ";\n"); at.write("index.html", b.append("<script>G.go()</script>\n</body>\n</html>\n").toString());
    }
    /** Everything that is wrong, sorted by the part that has to mend it. */
    private static Map<String, List<String>> wrong(JSONObject r, Set<String> parts) {
        Map<String, List<String>> o = new LinkedHashMap<>(); if (r == null) return o; JSONArray e = r.optJSONArray("errors");
        for (int i = 0; e != null && i < e.length(); i++) { JSONObject x = e.optJSONObject(i); String f = x.optString("file").replace(".js", ""); if (!parts.contains(f)) continue; int n = x.optInt("line") - 1; o.computeIfAbsent(f, k -> new ArrayList<>()).add((n > 0 ? "line " + n + ": " : "") + x.optString("text")); }
        if (o.isEmpty() && parts.contains("play") && r.optInt("frames") > 0) { List<String> l = new ArrayList<>(); if (r.optInt("colors") < 3) l.add("nothing is seen on the screen after it starts"); else if (!r.optBoolean("moved")) l.add("nothing on the screen changes after the start button and the arrow keys. Is the loop running, and do the keys work?"); if (r.optBoolean("over")) l.add("the game was over within two seconds. Start slower and with more room"); if (!l.isEmpty()) o.put("play", l); return o; }
        if (o.isEmpty() && r.optInt("frames") > 0) {
            if (parts.contains("hero") && !r.optBoolean("me")) o.computeIfAbsent("hero", k -> new ArrayList<>()).add("G.me was never set, so there is no player");
            else if (parts.contains("hero") && !r.optBoolean("moved")) o.computeIfAbsent("hero", k -> new ArrayList<>()).add("the player does not move when the stick is pushed. Use G.pad or G.dir() in G.each and change the position of G.me");
            if (r.optInt("colors") < 4 && parts.contains("world")) o.computeIfAbsent("world", k -> new ArrayList<>()).add("almost nothing is seen on the screen: only " + r.optInt("colors") + " colors");
            if (r.optBoolean("over")) o.computeIfAbsent(parts.contains("rules") ? "rules" : parts.iterator().next(), k -> new ArrayList<>()).add("the game ended by itself in the first three seconds. It must not be " + (r.optBoolean("won") ? "won" : "lost") + " so soon");
        }
        return o;
    }
    private String write(String part, String job, String extra) throws Exception {
        String t = ask(doc(), "The plan of the whole game:\n" + brief() + shared() + "\n\nYour part is " + part + ". " + job + "\nOnly this part; other helpers write the rest. " + (deep ? "60 to 140" : "40 to 90") + " lines, rich in detail, no comments. Answer with one JavaScript code block and nothing else." + extra, deep ? 4200 : 2800, .45, null, true);
        String c = js(t); if (full) { int i = Math.max(c.lastIndexOf("\n}"), c.lastIndexOf("\n});")); if (i > 200) c = c.substring(0, c.indexOf('\n', i + 1) < 0 ? c.length() : c.indexOf('\n', i + 1)); } return c;
    }
    private String mend(String part, List<String> bad) throws Exception {
        String[] l = code.get(part).split("\n", -1); StringBuilder b = new StringBuilder(); for (int i = 0; i < l.length; i++) b.append(i + 1).append("| ").append(l[i]).append('\n');
        String t = ask(doc(), "This is the part " + part + " of a game, with line numbers:\n" + b + shared() + "\n\nWhen it ran, this went wrong:\n- " + String.join("\n- ", bad) + "\nWrite the whole part again without the mistake and without line numbers. One JavaScript code block and nothing else.", deep ? 4200 : 3000, .3, null, true);
        return js(t);
    }
    private static int cost(JSONObject r) { if (r == null) return 50; JSONArray e = r.optJSONArray("errors"); return (e == null ? 0 : e.length() * 10) + (r.optBoolean("me") && !r.optBoolean("moved") ? 6 : 0) + (r.optInt("colors") < 4 ? 8 : 0) + (r.optBoolean("over") ? 5 : 0); }

    static final String PAGE = "You write complete small games and pages as one HTML file for a phone and a computer. Plain JavaScript and canvas, no libraries, nothing from the internet. The canvas fills the window and is sized again when the window changes. It is played with touch (touchstart, touchmove, touchend, with preventDefault) and with the keyboard. An opening screen with the name and a button, the game, and an end screen with the score, the best score (localStorage) and a button to play again. Time moves with requestAnimationFrame. It starts slowly enough to be played by a beginner and grows harder. Good looking: a background with depth, rounded shapes, shadows or glow, small particles when something happens, big clear numbers.";
    static String html(String t) { Matcher m = Pattern.compile("```(?:html)?\\s*\\n([\\s\\S]*?)(?:```|$)").matcher(t); String s = m.find() ? m.group(1) : t; int i = s.toLowerCase().indexOf("<!doctype"); if (i < 0) i = s.toLowerCase().indexOf("<html"); return Specs.straight((i > 0 ? s.substring(i) : s).trim()); }
    private void page(String h) throws Exception { code.put("play", h); at.write("play.html", h); int i = h.toLowerCase().indexOf("<head>"); String spy = "<script src=\"probe.js\"></script>"; at.write("index.html", i < 0 ? spy + h : h.substring(0, i + 6) + spy + h.substring(i + 6)); }
    /** A game on a flat board is written whole, in the way the model knows best. */
    private String whole(String request) throws Exception {
        at.step("כותב את המשחק"); JSONObject p = new JSONObject(plan.toString()); for (String k : new String[]{"size", "dim", "pictures", "have"}) p.remove(k);
        String ask = "The user asked: " + request + "\nThe plan: " + p + "\nWrite the whole game. The words on the screen are in the language of the user" + (request.matches("(?s).*[\\u05d0-\\u05ea].*") ? ", Hebrew, dir=rtl for text" : "") + ". Answer with one HTML code block and nothing else.";
        String h = html(ask(PAGE, ask, deep ? 7500 : 5200, .4, null, true)); page(h); at.step("משחק בו כדי לבדוק"); JSONObject r = at.play(); String best = h; int low = cost(r);
        for (int k = 0; k < (deep ? 4 : 2) && low > 0; k++) {
            List<String> bad = wrong(r, Collections.singleton("play")).get("play"); if (bad == null) break; at.step("מתקן: " + Web.cut(bad.get(0), 70));
            StringBuilder where = new StringBuilder(); String[] l = code.get("play").split("\n", -1); JSONArray e = r.optJSONArray("errors");
            for (int i = 0; e != null && i < Math.min(4, e.length()); i++) { int n = e.getJSONObject(i).optInt("line"); if (n > 0 && n <= l.length) where.append("Line ").append(n).append(" is: ").append(l[n - 1].trim()).append('\n'); }
            String fix = ask(PAGE, "This game has a mistake.\n```html\n" + code.get("play") + "\n```\nWhen it ran: " + String.join("; ", bad) + "\n" + where + "Find the reason. Answer only with the changes, as many as needed, each exactly in this form:\n<<<<\nthe old lines, copied exactly\n====\nthe new lines\n>>>>", 1800, .2, null, true);
            String now = code.get("play"); int did = 0; Matcher m = Pattern.compile("<{3,}[^\\n]*\\n([\\s\\S]*?)\\n={3,}[^\\n]*\\n([\\s\\S]*?)\\n?>{3,}").matcher(fix); while (m.find()) try { now = Patch.edit(now, m.group(1), Specs.straight(m.group(2))); did++; } catch (Exception ignored) {}
            if (did == 0) { String again = html(ask(PAGE, ask + "\nAn earlier try failed: " + String.join("; ", bad) + ". Write it so that this cannot happen.", deep ? 7500 : 5200, .5, null, true)); if (again.length() > 400) now = again; }
            page(now); r = at.play(); int v = cost(r); if (v < low) { low = v; best = now; }
        }
        if (!best.equals(code.get("play"))) { page(best); r = at.play(); } result = r; now = null;
        return (low == 0 ? "The game is ready: " : "The game is ready, with something that still has to be fixed: ") + plan.optString("title") + ". 2D, written from scratch: " + plan.optString("idea");
    }
    /** The whole way from the request to a game that was tried. Returns a line for the model. */
    public String build(String request) throws Exception {
        if (plan == null) plan(request);
        boolean small = plan.optString("size").equals("small");
        at.step((plan.optString("dim").equals("3d") ? "תלת־ממד" : "דו־ממד") + ": " + plan.optString("title"));
        JSONObject have = new JSONObject(); JSONArray pics = plan.optJSONArray("pictures");
        for (int i = 0; pics != null && i < Math.min(small ? 2 : 4, pics.length()); i++) try { JSONObject p = pics.getJSONObject(i); String f = at.picture(p.getString("name"), p.getString("what"), p.optString("use").equals("texture")); if (f == null || f.isEmpty()) break; have.put(p.getString("name"), f); } catch (java.io.InterruptedIOException e) { throw e; } catch (Exception e) { notes.add("picture: " + e.getMessage()); }
        plan.put("have", have);
        if (plan.optString("dim").equals("2d")) return whole(request);
        String[][] jobs = jobs(); int n = 0;
        for (String[] j : jobs) {
            at.step("סוכן " + ++n + " מתוך " + jobs.length + ": " + j[1]);
            String c = write(j[0], j[2], ""); if (c.length() < 60) c = write(j[0], j[2], " The code only.");
            code.put(j[0], c); at.write(j[0] + ".js", file(j[0], c)); index();
            JSONObject r = at.play(); String best = c; int low = cost(r);
            for (int k = 0; k < (deep ? 3 : 2); k++) {
                Map<String, List<String>> w = wrong(r, code.keySet()); List<String> bad = w.get(j[0]);
                if (bad == null || j[0].equals("world") && code.size() == 1 && bad.toString().contains("G.me")) break;
                at.step("מתקן: " + Web.cut(bad.get(0), 70)); String m = mend(j[0], bad); if (m.length() < 60) break;
                code.put(j[0], m); at.write(j[0] + ".js", file(j[0], m)); r = at.play(); int v = cost(r);
                if (v < low) { low = v; best = m; } if (v == 0) break;
            }
            if (!best.equals(code.get(j[0]))) { code.put(j[0], best); at.write(j[0] + ".js", file(j[0], best)); }
        }
        at.step("משחק בו כדי לבדוק"); JSONObject r = at.play(); Map<String, List<String>> w = wrong(r, code.keySet());
        for (Map.Entry<String, List<String>> e : w.entrySet()) { at.step("מתקן: " + Web.cut(e.getValue().get(0), 70)); String was = code.get(e.getKey()), m = mend(e.getKey(), e.getValue()); if (m.length() < 60) continue; int before = cost(r); code.put(e.getKey(), m); at.write(e.getKey() + ".js", file(e.getKey(), m)); JSONObject q = at.play(); if (cost(q) > before) { code.put(e.getKey(), was); at.write(e.getKey() + ".js", file(e.getKey(), was)); } else r = q; }
        result = r; now = null;
        boolean ok = cost(r) == 0;
        return (ok ? "The game is ready: " : "The game is ready, with something that still has to be fixed: ") + plan.optString("title") + ". " + (plan.optString("dim").equals("3d") ? "3D" : "2D") + ", written from scratch: " + plan.optString("idea") + (ok ? "" : " Still wrong: " + wrong(r, code.keySet()));
    }
    public JSONObject result;
}
