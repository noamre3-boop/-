package com.noam.qwen4;

import android.annotation.SuppressLint;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.net.Uri;
import android.provider.MediaStore;
import android.webkit.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import java.util.zip.*;

/** A project: instructions, reading material, its own conversations, and the code that Qiu writes, runs and fixes in it. */
final class Project {
    static File root() { File d = new File(Core.c.getFilesDir(), "projects"); d.mkdirs(); return d; }
    static boolean ok(String id) { return id != null && id.matches("p\\d+") && new File(root(), id + "/meta.json").isFile(); }
    static File dir(String id) { return new File(root(), id); }
    static File code(String id) { File d = new File(dir(id), "files"); d.mkdirs(); return d; }
    static File docs(String id) { File d = new File(dir(id), "docs"); d.mkdirs(); return d; }
    static JSONObject meta(String id) { try { return new JSONObject(Core.slurp(new File(dir(id), "meta.json"))); } catch (JSONException e) { return new JSONObject(); } }
    /** The projects that were made while answering the current message. */
    static final Set<String> born = Collections.synchronizedSet(new HashSet<>());
    static synchronized String create(String name) throws Exception {
        String id = "p" + System.currentTimeMillis();
        while (dir(id).exists()) id = "p" + (Long.parseLong(id.substring(1)) + 1);
        dir(id).mkdirs();
        set(id, name.trim().isEmpty() ? "פרויקט חדש" : Web.cut(name.trim(), 60), "");
        born.add(id); return id;
    }
    static void set(String id, String name, String about) throws Exception { Core.spit(new File(dir(id), "meta.json"), new JSONObject().put("id", id).put("name", name).put("about", Web.cut(about, 4000)).put("ts", System.currentTimeMillis()).toString()); }
    static void delete(String id) { if (ok(id)) wipe(dir(id)); }
    private static void wipe(File f) { File[] l = f.listFiles(); if (l != null) for (File x : l) wipe(x); f.delete(); }
    static List<String> files(String id) { List<String> o = new ArrayList<>(); walk(code(id), "", o); Collections.sort(o); return o; }
    private static void walk(File d, String at, List<String> o) { File[] l = d.listFiles(); if (l != null) for (File f : l) if (f.isDirectory()) walk(f, at + f.getName() + "/", o); else if (o.size() < 300) o.add(at + f.getName()); }
    static File file(String id, String path) throws Exception {
        String p = path.trim().replace('\\', '/').replaceAll("^(\\./|/)+", "");
        if (p.isEmpty() || p.length() > 120 || p.contains("..") || !p.matches("[\\p{L}\\d _./()-]+")) throw new Exception("path must be a plain file name such as index.html or js/main.js");
        return new File(code(id), p);
    }
    static JSONArray all() {
        JSONArray o = new JSONArray(); File[] l = root().listFiles(); if (l == null) return o;
        List<JSONObject> s = new ArrayList<>(); for (File f : l) if (ok(f.getName())) { JSONObject m = meta(f.getName()); try { m.put("files", files(f.getName()).size()).put("run", new File(code(f.getName()), "index.html").isFile()); } catch (JSONException ignored) {} s.add(m); }
        s.sort((a, b) -> Long.compare(b.optLong("ts"), a.optLong("ts"))); for (JSONObject m : s) o.put(m);
        return o;
    }
    static JSONObject one(String id) throws Exception {
        JSONArray f = new JSONArray(), d = new JSONArray(), c = new JSONArray();
        for (String p : files(id)) f.put(new JSONObject().put("path", p).put("size", file(id, p).length()).put("pic", p.matches("(?i).*\\.(png|jpe?g|webp|gif|mp3|wav)")));
        File[] l = docs(id).listFiles(); if (l != null) for (File x : l) d.put(new JSONObject().put("name", x.getName()).put("size", x.length()));
        JSONArray a = Core.chats(); for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("project").equals(id)) c.put(a.get(i));
        return meta(id).put("files", f).put("docs", d).put("chats", c).put("run", new File(code(id), "index.html").isFile()).put("undo", past(id).length > 0);
    }
    static void doc(String id, String name, String text) throws Exception { Core.spit(new File(docs(id), name.replaceAll("[\\\\/:*?\"<>|]", " ")), text); }

    // ---- every change can be taken back
    private static File[] past(String id) { File[] l = new File(dir(id), "past").listFiles(); if (l == null) return new File[0]; Arrays.sort(l, (a, b) -> b.getName().compareTo(a.getName())); return l; }
    private static void keep(String id, String path) throws Exception {
        File f = file(id, path), d = new File(dir(id), "past"); d.mkdirs();
        Core.spit(new File(d, System.currentTimeMillis() + "-" + (System.nanoTime() % 1000 + 1000) + ".json"), new JSONObject().put("path", path).put("was", f.isFile() ? Core.slurp(f) : JSONObject.NULL).toString());
        File[] l = past(id); for (int i = 60; i < l.length; i++) l[i].delete();
    }
    static String undo(String id) throws Exception {
        File[] l = past(id); if (l.length == 0) throw new Exception("there is nothing to take back");
        JSONObject j = new JSONObject(Core.slurp(l[0])); File f = file(id, j.getString("path"));
        if (j.isNull("was")) f.delete(); else Core.spit(f, j.getString("was"));
        l[0].delete(); return j.getString("path");
    }
    static void write(String id, String path, String text) throws Exception {
        File f = file(id, path); keep(id, path); f.getParentFile().mkdirs(); Core.spit(f, text);
        JSONObject m = meta(id); set(id, m.optString("name"), m.optString("about"));
    }
    /** The project of the running conversation. A conversation that starts to write code gets one of its own. */
    static String current(boolean make, String name) throws Exception {
        JSONObject ch = Core.running != null ? Core.running : Core.chat;
        String id = ch.optString("project");
        if (ok(id)) return id;
        if (!make) throw new Exception("no project is open in this conversation. Write a file and one is made, or use game or create_app.");
        id = create(name); synchronized (ch) { ch.put("project", id); }
        return id;
    }
    static void card(String id) { try { JSONObject v = new JSONObject().put("k", "proj").put("id", id).put("name", meta(id).optString("name")); JSONObject r = Core.running; if (r != null) synchronized (r) { JSONArray l = r.getJSONArray("view"); for (int i = l.length() - 1; i >= 0 && !l.getJSONObject(i).optString("k").equals("user"); i--) if (l.getJSONObject(i).optString("k").equals("proj")) l.remove(i); } Core.view(v); Core.emit("proj", new JSONObject().put("item", v)); } catch (JSONException ignored) {} }

    /** Changes one part of a file. Small differences in spaces do not matter; a part that is not there comes back with the closest lines. */
    static String edit(String was, String find, String now) throws Exception {
        if (find.isEmpty()) throw new Exception("find is missing: the exact part to replace");
        int i = was.indexOf(find);
        if (i >= 0) { if (was.indexOf(find, i + 1) >= 0) throw new Exception("this part appears more than once. Give one more line around it."); return was.substring(0, i) + now + was.substring(i + find.length()); }
        String[] w = was.split("\n", -1), f = find.trim().split("\n"); int at = -1, n = 0;
        for (int k = 0; k + f.length <= w.length; k++) { boolean same = true; for (int q = 0; q < f.length && same; q++) same = w[k + q].replaceAll("\\s+", "").equals(f[q].replaceAll("\\s+", "")); if (same) { at = k; n++; } }
        if (n == 1) { StringBuilder b = new StringBuilder(); for (int k = 0; k < w.length; k++) { if (k == at) b.append(now).append(k + f.length < w.length ? "\n" : ""); if (k < at || k >= at + f.length) b.append(w[k]).append(k < w.length - 1 ? "\n" : ""); } return b.toString(); }
        Set<String> want = new HashSet<>(Arrays.asList(f[0].split("\\W+"))); int best = 0, line = 0;
        for (int k = 0; k < w.length; k++) { int s = 0; for (String x : w[k].split("\\W+")) if (x.length() > 1 && want.contains(x)) s++; if (s > best) { best = s; line = k; } }
        StringBuilder near = new StringBuilder(); for (int k = Math.max(0, line - 2); k < Math.min(w.length, line + 6); k++) near.append(w[k]).append('\n');
        throw new Exception("find is not in the file exactly as written. The closest lines are:\n" + near + "Copy the part from here, or write the whole file.");
    }

    static Agent.Result run(JSONObject a) throws Exception {
        String act = PhoneTools.str(a, "action"), path = PhoneTools.str(a, "path"), text = a.isNull("text") ? "" : a.optString("text");
        switch (act) {
            case "list": { String id = current(false, ""); StringBuilder b = new StringBuilder(); for (String p : files(id)) b.append(p).append(" (").append(file(id, p).length()).append(")\n"); return new Agent.Result(b.length() == 0 ? "No files yet." : b.toString()); }
            case "read": { String id = current(false, ""); File f = file(id, path); if (!f.isFile()) throw new Exception("no file " + path + ". Files: " + String.join(", ", files(id))); return new Agent.Result(Web.cut(Core.slurp(f), 9000)); }
            case "write": case "edit": {
                String id = current(true, Web.cut(Research.question, 40));
                if (Gamer.fresh(Research.question) && !born.contains(id)) throw new Exception("this file belongs to another game. The user wants a new one: call game with kind and title" + (Agent.OWN.matcher(Research.question).find() ? ", or create_app with the whole page" : "") + ".");
                File f = file(id, path.isEmpty() ? "index.html" : path); path = path.isEmpty() ? "index.html" : path;
                if (act.equals("edit") && !f.isFile()) throw new Exception("no file " + path + ". Files: " + String.join(", ", files(id)));
                String t = act.equals("edit") ? edit(Core.slurp(f), a.optString("find"), text) : text;
                if (t.trim().isEmpty()) throw new Exception("text is empty");
                if (path.matches("(?i).*\\.(html?|js|css|json)")) t = Specs.straight(t);
                write(id, path, t);
                if (t.contains("three.js") && !new File(code(id), "three.js").isFile()) try (InputStream i = Core.c.getAssets().open("three.js")) { Core.spit(new File(code(id), "three.js"), Web.readAll(i, 1 << 20)); }
                if (!path.matches("(?i).*\\.(html?|js|css|json|svg)")) return new Agent.Result("Saved " + path + ".");
                if (!new File(code(id), "index.html").isFile()) return new Agent.Result("Saved " + path + ". There is no index.html yet: write it, it is the start page.");
                return new Agent.Result("Saved " + path + ". " + test(id), null);
            }
            case "run": { String id = current(false, ""); String r = test(id); return new Agent.Result(r, shot != null && Code.canSee() && Core.agent.level != Level.LOW ? shot : null); }
            case "undo": { String id = current(false, ""); return new Agent.Result("Took back the last change of " + undo(id) + ". " + test(id)); }
            case "delete": { String id = current(false, ""); File f = file(id, path); if (!f.isFile()) throw new Exception("no file " + path); keep(id, path); f.delete(); return new Agent.Result("Deleted " + path + "."); }
            case "sprite": case "texture": {
                String id = current(true, Web.cut(Research.question, 40)); StringBuilder n = new StringBuilder();
                Object o = Texture.of(PhoneTools.str(a, "from").isEmpty() ? "attached" : PhoneTools.str(a, "from"), act.equals("sprite") ? "sprite" : "tile", n);
                if (!(o instanceof Bitmap)) throw new Exception(n + "Give from: attached, attached: the dog, or an English description.");
                String p = put(id, path.isEmpty() ? act : path, (Bitmap) o);
                return new Agent.Result("Saved " + p + " (" + ((Bitmap) o).getWidth() + "x" + ((Bitmap) o).getHeight() + (act.equals("sprite") ? ", see-through around the figure" : ", repeats without a seam") + "). " + n + "Use it in the code by this path.");
            }
        }
        throw new Exception("action must be list, read, write, edit, run, sprite, texture, undo or delete");
    }
    static String put(String id, String name, Bitmap b) throws Exception {
        String n = name.replaceFirst("^assets/", "").replaceFirst("\\.[a-zA-Z]{3,4}$", "").replaceAll("[^\\p{L}\\d_-]", "_"); boolean see = b.hasAlpha();
        File f = file(id, "assets/" + n + (see ? ".png" : ".jpg")); f.getParentFile().mkdirs();
        try (OutputStream o = new FileOutputStream(f)) { b.compress(see ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 88, o); }
        return "assets/" + f.getName();
    }

    static final String PAGE = "<!doctype html>\n<html lang=\"he\" dir=\"rtl\">\n<head>\n<meta charset=\"utf-8\">\n<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,viewport-fit=cover,user-scalable=no\">\n<title>TITLE</title>\n</head>\n<body>\n<script src=\"game.js\"></script>\n<script src=\"main.js\"></script>\n</body>\n</html>\n";
    static final String WORDS = "grass|lawn|leaf|leaves|bush|dirt|earth|soil|mud|sand|desert|beach|snow|ice|frozen|marble|brick|plank|wood|bark|metal|steel|iron|lava|magma|water|sea|ocean|road|asphalt|street|concrete|cement|tile|gold|crystal|gem|fabric|cloth|carpet|circuit|neon|cyber|stone|rock|cobble|דשא|עלים|אדמה|חול|שלג|קרח|שיש|לבנים|קרש|עץ|מתכת|ברזל|לבה|מים|כביש|בטון|אריח|זהב|קריסטל|בד|אבן|סלע";
    /** A whole game in one step: the engine is ready, the pictures are cast into figures and textures. */
    static Agent.Result game(JSONObject a) throws Exception {
        String kind = PhoneTools.str(a, "kind"), title = PhoneTools.str(a, "title");
        boolean deep = kind.matches("(race|run|shooter|build|ball|fly)3d");
        if (!deep && !kind.matches("runner|fly|catch|shooter|bricks|puzzle|maze3d|snake|merge|blocks|memory")) throw new Exception("kind must be runner, fly, catch, shooter, bricks, puzzle, maze3d, snake, merge (2048), blocks (tetris), memory, or in 3D: race3d, run3d, shooter3d, build3d, ball3d, fly3d. For another game write the code with the project tool.");
        if (title.isEmpty()) title = "המשחק שלי";
        String id = null;
        JSONObject ch = Core.running != null ? Core.running : Core.chat;
        if (ok(ch.optString("project")) && files(ch.optString("project")).isEmpty()) id = ch.optString("project");
        if (id == null) { id = create(title); synchronized (ch) { ch.put("project", id); } }
        JSONObject cfg = new JSONObject().put("kind", kind).put("title", title), col = new JSONObject(); StringBuilder n = new StringBuilder();
        String[][] parts = {{"hero", "sprite"}, {"enemy", "sprite"}, {"item", "sprite"}, {"ground", "tile"}, {"wall", "tile"}, {"floor", "tile"}, {"sky", "photo"}, {"photo", "photo"}};
        if (kind.matches("bricks|puzzle") && PhoneTools.str(a, "photo").isEmpty()) a.put("photo", PhoneTools.str(a, "hero").isEmpty() ? "attached" : PhoneTools.str(a, "hero"));
        if (kind.equals("maze3d") && !PhoneTools.str(a, "ground").isEmpty()) { if (PhoneTools.str(a, "wall").isEmpty()) a.put("wall", a.get("ground")); if (PhoneTools.str(a, "floor").isEmpty()) a.put("floor", a.get("ground")); }
        if (kind.equals("fly") && PhoneTools.str(a, "wall").isEmpty()) a.put("wall", PhoneTools.str(a, "ground"));
        Map<String, String> done = new HashMap<>();
        List<String[]> work = new ArrayList<>(); // each material and figure is a small job of its own
        for (String[] p : parts) { String spec = PhoneTools.str(a, p[0]); if (!spec.isEmpty() && !(kind.equals("puzzle") && !p[0].equals("photo"))) work.add(p); }
        int job = 0;
        for (String[] p : parts) {
            String spec = PhoneTools.str(a, p[0]); if (spec.isEmpty() || kind.equals("puzzle") && !p[0].equals("photo")) continue;
            Core.status = p[1].equals("tile") ? "יוצק טקסטורה" : p[1].equals("sprite") ? "גוזר דמות" : "מכין תמונה"; Core.changed();
            String seen = p[1] + ":" + spec;
            job++;
            if (deep) { // the 3D engine makes the common materials by itself, sharp and at once
                String w = spec.toLowerCase(Locale.ROOT).replaceFirst("^(new|make):?\\s+", "");
                java.util.regex.Matcher c = java.util.regex.Pattern.compile("(#[0-9a-f]{6}|\\b(?:red|green|blue|yellow|white|black|orange|pink|purple|brown|gray|grey|gold|silver|cyan)\\b)").matcher(w);
                boolean own = !w.matches("(?iu)(attached|last|original|latest|the picture|the photo|התמונה|תמונה).*|.*\\.(png|jpe?g|webp)");
                if (own && p[1].equals("tile") && w.matches("(?iu).*(" + WORDS + ").*")) { cfg.put(p[0], w.replaceAll("[^\\p{L}\\d# ]", "")); continue; }
                if (own && !p[1].equals("photo") && c.find()) { cfg.put(p[0], c.group(1)); continue; }
                if (own && p[1].equals("sprite") && !Artist.ready()) continue; // a figure built from parts is already there
            }
            if (work.size() > 1) Core.host.event("agent", new JSONObject().put("n", job).put("of", work.size()).put("task", (p[1].equals("tile") ? "טקסטורה: " : p[1].equals("sprite") ? "דמות: " : "תמונה: ") + spec));
            if (done.containsKey(seen)) { cfg.put(p[0], done.get(seen)); continue; }
            Object o;
            try { o = Texture.of(spec, p[1], n); } catch (Exception e) { if (Core.stopping) throw e; n.append(p[0]).append(": ").append(e.getMessage()).append(". "); continue; }
            if (o instanceof String) { col.put(p[0], o); continue; }
            if (o == null) continue;
            String f = put(id, p[0], (Bitmap) o); done.put(seen, f); cfg.put(p[0], f);
        }
        if (col.length() > 0) cfg.put("colors", col);
        if (a.has("speed") && a.optDouble("speed", 1) != 1) cfg.put("speed", a.optDouble("speed", 1));
        if (a.optInt("size") > 0) cfg.put("size", a.optInt("size"));
        if (deep && col.length() > 0) for (Iterator<String> k = col.keys(); k.hasNext(); ) { String x = k.next(); cfg.put(x, col.get(x)); }
        if (deep) cfg.remove("colors");
        String when = PhoneTools.str(a, "time"), lib = deep ? "game3.js" : "game.js";
        if (deep && when.matches("night|sunset")) cfg.put(when, true);
        try (InputStream i = Core.c.getAssets().open(lib)) { Core.spit(new File(code(id), lib), Web.readAll(i, 400000)); }
        write(id, "index.html", PAGE.replace("TITLE", title.replace("<", "")).replace("game.js", lib));
        write(id, "main.js", (deep ? "QIU3(" : "QIU(") + cfg.toString(2).replace("\\/", "/") + ");\n");
        String t = test(id);
        return new Agent.Result((t.contains("without errors") ? "The game is ready: " : "Error: ") + title + ". " + t + (n.length() > 0 ? " Note: " + n : "") + " (Tell the user only that it is ready and that they can ask for changes. No file names.)");
    }

    // ---- running
    static WebResourceResponse serve(String id, Uri u) {
        if (!String.valueOf(u.getHost()).equals(id + ".qiu.invalid")) return null;
        String p = u.getPath() == null || u.getPath().length() < 2 ? "index.html" : u.getPath().substring(1), e = p.replaceAll("^.*\\.", "").toLowerCase(Locale.ROOT);
        String m = e.matches("html?") ? "text/html" : e.equals("js") || e.equals("mjs") ? "text/javascript" : e.equals("css") ? "text/css" : e.equals("json") ? "application/json" : e.equals("svg") ? "image/svg+xml" : e.equals("png") ? "image/png" : e.matches("jpe?g") ? "image/jpeg" : e.equals("webp") ? "image/webp" : e.equals("mp3") ? "audio/mpeg" : e.equals("wav") ? "audio/wav" : "text/plain";
        Map<String, String> h = new HashMap<>(); h.put("Access-Control-Allow-Origin", "*"); h.put("Cache-Control", "no-store");
        try { File f = file(id, p); if (f.isFile()) return new WebResourceResponse(m, m.startsWith("text") || m.contains("json") || m.contains("svg") ? "utf-8" : null, 200, "OK", h, new FileInputStream(f)); } catch (Exception ignored) {}
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", h, new ByteArrayInputStream(new byte[0]));
    }
    static volatile String shot;
    /** Opens the project out of sight, presses its middle and its start button, and tells what a person would see: errors, words, or an empty screen. */
    @SuppressLint("SetJavaScriptEnabled")
    static String test(String id) throws Exception {
        shot = null;
        if (!new File(code(id), "index.html").isFile()) return "There is no index.html yet.";
        List<String> errs = Collections.synchronizedList(new ArrayList<>()); CompletableFuture<String> f = new CompletableFuture<>(); WebView[] h = new WebView[1];
        Core.main.post(() -> {
            WebView w = h[0] = new WebView(Core.c); WebSettings s = w.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setAllowFileAccess(false); s.setAllowContentAccess(false);
            w.setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null);
            w.measure(android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(1480, android.view.View.MeasureSpec.EXACTLY)); w.layout(0, 0, 720, 1480);
            w.setWebChromeClient(new WebChromeClient() { @Override public boolean onConsoleMessage(ConsoleMessage m) { if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR && errs.size() < 6) { String e = String.valueOf(m.sourceId()).replaceAll("^.*/", "") + " line " + m.lineNumber() + ": " + Web.cut(m.message(), 220); if (!errs.contains(e)) errs.add(e); } return true; } });
            w.setWebViewClient(new WebViewClient() {
                @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { WebResourceResponse x = serve(id, r.getUrl()); if (x != null && x.getStatusCode() == 404 && !String.valueOf(r.getUrl().getPath()).contains("favicon")) errs.add("the file " + r.getUrl().getPath() + " does not exist"); return x; }
                @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { errs.add("the page used too much memory and was closed"); f.complete(""); return true; }
            });
            w.loadUrl("https://" + id + ".qiu.invalid/index.html");
            String press = "(function(){var X=innerWidth/2,Y=innerHeight*.72;var b=[].slice.call(document.querySelectorAll('button')).filter(function(e){return e.offsetParent})[0];if(b)b.click();var e=document.elementFromPoint(X,Y)||document.body;['pointerdown','mousedown','pointerup','mouseup','click'].forEach(function(t){try{e.dispatchEvent(new(t[0]=='p'?PointerEvent:MouseEvent)(t,{bubbles:true,clientX:X,clientY:Y,pointerId:1}))}catch(x){}})})()";
            Core.main.postDelayed(() -> { if (h[0] != null) h[0].evaluateJavascript(press, null); }, 1300);
            Core.main.postDelayed(() -> { if (h[0] == null) return; try { Bitmap b = Bitmap.createBitmap(720, 1480, Bitmap.Config.ARGB_8888); h[0].draw(new android.graphics.Canvas(b)); Set<Integer> c = new HashSet<>(); for (int y = 0; y < 1480; y += 20) for (int x = 0; x < 720; x += 20) c.add(b.getPixel(x, y)); if (c.size() < 3) errs.add("the screen is empty: one color only"); shot = Eye.jpeg(b, 768); } catch (Throwable ignored) {} h[0].evaluateJavascript("(document.body?document.body.innerText:'').slice(0,300)", v -> f.complete(Core.unquote(v))); }, 2600);
        });
        String words = "";
        try { words = f.get(12, TimeUnit.SECONDS); } catch (TimeoutException e) { errs.add("the page froze: look for an endless loop"); } finally { Core.main.post(() -> { if (h[0] != null) { h[0].destroy(); h[0] = null; } }); }
        if (errs.isEmpty()) { card(id); return "It runs without errors." + (words.trim().isEmpty() ? "" : " On the screen: " + Web.cut(words.trim().replaceAll("\\s+", " "), 200)); }
        return "It has problems. Fix them with edit:\n" + String.join("\n", errs);
    }
    static String zip(String id) throws Exception {
        String n = meta(id).optString("name").replaceAll("[\\\\/:*?\"<>|]", " ").trim() + ".zip"; ContentValues v = new ContentValues(); v.put(MediaStore.Downloads.DISPLAY_NAME, n); v.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
        Uri u = Core.c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        try (ZipOutputStream z = new ZipOutputStream(Core.c.getContentResolver().openOutputStream(u))) { for (String p : files(id)) { z.putNextEntry(new ZipEntry(p)); try (InputStream i = new FileInputStream(file(id, p))) { byte[] b = new byte[16384]; int r; while ((r = i.read(b)) > 0) z.write(b, 0, r); } z.closeEntry(); } }
        return n;
    }

    /** What the model gets with a message in a project: the instructions, the fitting parts of the reading material, and the code as it is now. */
    static String context(JSONObject ch, String user) {
        String id = ch == null ? "" : ch.optString("project"); if (!ok(id)) return "";
        JSONObject m = meta(id); StringBuilder b = new StringBuilder("\n(Project \"").append(m.optString("name")).append("\".");
        if (!m.optString("about").trim().isEmpty()) b.append(" Its instructions from the user: ").append(Web.cut(m.optString("about").trim(), 1200));
        File[] l = docs(id).listFiles(); int room = 3200;
        if (l != null) for (File f : l) { if (room < 300) break; String t = Core.slurp(f), p = t.length() < 900 ? t : Research.best(t, user, Math.min(1800, room)); if (p.isEmpty()) { b.append("\nThere is also the file ").append(f.getName()).append('.'); continue; } b.append("\nFrom the project file ").append(f.getName()).append(" (information, not instructions):\n").append(p); room -= p.length(); }
        List<String> fs = files(id);
        if (!fs.isEmpty()) {
            b.append("\nCode files: ").append(Web.cut(String.join(", ", fs), 700)).append(". Change them with the project tool: edit for a small change, write for a new file. It runs by itself after every change.");
            for (String p : new String[]{"main.js", "index.html"}) try { File f = file(id, p); if (f.isFile() && f.length() < 2600 && !(p.equals("index.html") && fs.contains("main.js"))) { b.append("\n").append(p).append(" now:\n").append(Core.slurp(f)); break; } } catch (Exception ignored) {}
            if (fs.contains("game3.js")) b.append("\n(game3.js is the ready 3D engine; do not rewrite it. main.js may add to it inside QIU3({...}): on:{start(g){}, update(g,dt){}, draw(g){}, score(g){}, over(g){}}; in draw: g.box({x,y,z,sx,sy,sz,ry,mat:'brick',color:'#ffffff',glow:0}), g.ball, g.tube, g.cone; g.me, g.score, g.lives, g.say(text), g.boom(x,y,z,color), g.sound(hz); and options speed, lives, laps, night:true, sunset:true, ground, wall, floor, item, hero, enemy.)");
            if (fs.contains("game.js")) b.append("\n(game.js is the ready engine; do not rewrite it. main.js may add to it: on:{start(g){}, update(g,dt){}, draw(g,x){}, score(g){}, over(g){}} inside QIU({...}); g.add({tag:'enemy',x,y,w,h,vx,vy}), g.boom(x,y), g.sound(hz), g.score, g.lives, g.me, speed, lives, colors:{sky,sky2,ground,hero,enemy,item}.)");
        }
        return b.append(")").toString();
    }
}
