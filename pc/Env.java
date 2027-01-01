package com.noam.qwen4;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

/**
 * Runs the harness: a program in the closed room that the model may rewrite.
 * It reaches the model, the web search and the page check only through small files in its task folder, answered from here.
 */
final class Env {
    private static final int ASKS = 400, ROUND = 30;
    private static int live = -1; private static volatile String seen = "";

    /** What the user sees while an answer is made. */
    interface Eye { void words(String soFar); void status(String line); void pace(int tokens, double perSecond); void thought(String t); void step(JSONObject o); void code(String soFar); }
    record Result(String text, File out) {}

    static boolean ready() { try { Free.prepare(); } catch (Exception e) { Pc.log("harness " + e); } return new File(Free.version(), "agent.py").isFile(); }

    static void wipe(File d) throws IOException {
        if (!Files.exists(d.toPath(), LinkOption.NOFOLLOW_LINKS)) return;
        BasicFileAttributes a = Files.readAttributes(d.toPath(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (a.isDirectory() && !a.isOther() && !a.isSymbolicLink()) { File[] l = d.listFiles(); if (l != null) for (File f : l) wipe(f); }
        Files.deleteIfExists(d.toPath());
    }
    private static String text(File f, int most) throws IOException {
        if (!f.isFile()) return ""; if (f.length() > most) throw new IOException(f.getName() + " is too large");
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }
    private static boolean stop() { return Pc.stopping || Learn.on && Learn.halt; }

    /** One task. at: the folder it gets, where: which copy of the harness does it. */
    static Result run(String at, String where, String task, Map<String, byte[]> files, int seconds, Eye eye) throws Exception {
        File t = Room.in("tasks/" + at);
        for (int k = 0; ; k++) try { wipe(t); break; } catch (IOException e) { if (k > 24) throw e; Thread.sleep(200); } // Windows lets go of a file a moment after its program ended
        Files.createDirectories(new File(t, "ask").toPath()); Files.createDirectories(new File(t, "out").toPath());
        Files.writeString(new File(t, "task.txt").toPath(), task);
        for (Map.Entry<String, byte[]> e : files.entrySet()) Files.write(Room.in("tasks/" + at + "/" + e.getKey()).toPath(), e.getValue());
        final boolean[] over = {false}; Thread bridge = new Thread(() -> bridge(at, over, eye)); bridge.setDaemon(true); bridge.start();
        try {
            String there = File.separatorChar == '\\' ? "..\\tasks\\" + at : "../tasks/" + at, o = Room.run("", "", "cd " + where + " && python -B agent.py " + there, "", seconds);
            if (stop()) throw new InterruptedIOException();
            File out = Room.in("tasks/" + at + "/out"); String a = text(Room.in("tasks/" + at + "/answer.txt"), 400000).trim(); String[] l = out.list();
            if (a.isEmpty() && (l == null || l.length == 0)) throw new Exception("no answer was written. " + Web.cut(o.length() > 1500 ? o.substring(o.length() - 1500) : o, 1500));
            return new Result(a, out);
        } finally { over[0] = true; bridge.interrupt(); }
    }

    /** Answers what the harness asks for, one thing after another. */
    private static void bridge(String at, boolean[] over, Eye eye) {
        int asked = 0, steps = 0; String line = "";
        while (!over[0]) try {
            if (eye != null) { String s = text(Room.in("tasks/" + at + "/status.txt"), 2000).trim(); if (!s.equals(line)) eye.status(line = s); }
            { String[] l = text(Room.in("tasks/" + at + "/steps.jsonl"), 8_000_000).split("\n"); for (; steps < l.length && !l[steps].isBlank(); steps++) try { step(eye, new JSONObject(l[steps])); } catch (JSONException e) { break; } }
            File[] l = Room.in("tasks/" + at + "/ask").listFiles((d, n) -> n.matches("[0-9a-f]{32}\\.json"));
            if (l == null || l.length == 0) { Thread.sleep(15); continue; }
            for (File q : l) {
                String id = q.getName().replace(".json", ""); File in = Room.in("tasks/" + at + "/ask/" + q.getName()); JSONObject r = new JSONObject();
                try {
                    if (++asked > ASKS) throw new IOException("more than " + ASKS + " requests for one task"); if (stop()) throw new InterruptedIOException("stopped");
                    r.put("text", serve(new JSONObject(text(in, 4_000_000)), eye));
                } catch (Exception e) { r.put("error", String.valueOf(e.getMessage())); }
                File part = Room.in("tasks/" + at + "/ask/" + id + ".part"); Files.writeString(part.toPath(), r.toString()); Files.deleteIfExists(in.toPath());
                Files.move(part.toPath(), Room.in("tasks/" + at + "/ask/" + id + ".out").toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) { if (over[0]) return; try { Thread.sleep(60); } catch (InterruptedException x) { return; } }
    }
    /** A step that can be seen: in the talk of the user, or while he works on himself. */
    private static void step(Eye eye, JSONObject o) { if (eye != null) eye.step(o); else if (Learn.on) Pc.emit("lab", new JSONObject().put("k", "step").put("s", o)); }
    private static String serve(JSONObject o, Eye eye) throws Exception {
        if (o.has("search")) { String q = Web.cut(o.getString("search").replaceAll("[|\\n]", " "), 300), r = Research.run(q); step(eye, new JSONObject().put("kind", "search").put("t", q).put("out", Web.cut(r, 3000))); return r; }
        if (o.has("browse")) { JSONObject b = o.getJSONObject("browse"); return Eyes.act(b, f -> step(eye, f.put("kind", "web"))); }
        if (o.has("read")) { JSONObject p = Web.read(o.getString("read")); return p.optString("title") + "\n" + p.getString("text"); }
        if (o.has("try_page")) { JSONObject r = Pc.trial(o.getString("try_page")); if (eye != null) seen = r.optString("pic"); String t = r.optString("text"); return r.optDouble("score") <= 0 || t.contains("- mistake:") ? t : ""; }
        JSONArray from = o.getJSONArray("messages"), m = new JSONArray(); int size = 0;
        for (int i = 0; i < from.length(); i++) { JSONObject x = from.getJSONObject(i); String role = x.optString("role"), c = x.optString("content"); m.put(new JSONObject().put("role", role.matches("system|user|assistant") ? role : "user").put("content", c)); size += Agent.tokens(c); }
        int think = Math.max(0, Math.min(16000, o.optInt("thinking"))), room = Own.now != null && Own.now.ctx > 0 ? Own.now.ctx : 16000; if (Learn.on) room = room * 2 / 3;
        if (size + 1500 > room) throw new IOException("the messages are " + size + " tokens, and only " + (room - 1500) + " fit. Shorten or sum up the oldest");
        return Learn.talk(m, Math.min(think, (room - size) / 2), room - size - 300, Math.max(0, Math.min(1.2, o.optDouble("heat", .5))), eye == null ? null : words(eye));
    }
    /** The words of an answer appear as they are written. Code that will be run does not. */
    private static Llm.Sink words(Eye eye) {
        eye.words(""); return new Llm.Sink() {
            final StringBuilder b = new StringBuilder(); long at; boolean code; int from;
            @Override public void token(String s, boolean thinking) {
                if (thinking) { eye.thought(s); return; } b.append(s); int i = cut(b); if (i >= 0 && !code) { code = true; from = i; eye.words(b.substring(0, i).strip()); eye.status(b.indexOf("```html") >= 0 ? "בונה את הדף" : "כותב קוד"); }
                if (code) { if (System.nanoTime() - at > 120_000_000L) { at = System.nanoTime(); eye.code(b.substring(from)); } return; } if (System.nanoTime() - at < ROUND * 1_000_000L) return; at = System.nanoTime(); eye.words(b.toString());
            }
            @Override public void pace(int n, double v) { eye.pace(n, v); }
            private int cut(StringBuilder t) { int b = -1; for (String s : new String[]{"```py", "```html", "<tool_call", "<function="}) { int i = t.indexOf(s); if (i >= 0 && (b < 0 || i < b)) b = i; } return b; }
        };
    }

    /** The model tries its own harness out. */
    static String probe(String q) {
        try { Result r = run("now", "free", q, Map.of(), 420, null); StringBuilder b = new StringBuilder("It answered:\n" + Web.cut(r.text(), 3000)); File[] l = r.out().listFiles(); if (l != null) for (File f : l) b.append("\nout/").append(f.getName()).append(' ').append(f.length()); return b.toString(); }
        catch (Exception e) { return "It failed: " + e.getMessage(); }
    }

    /** A real message of the user, answered by the last version that passed. files: what it made for the user. */
    static String answer(JSONArray before, String text, Map<String, byte[]> with, Eye eye, Consumer<JSONObject> files) throws Exception {
        if (!ready()) throw new Exception("אין גרסה שעובדת"); Room.run("", "", "", "", 0); int v = Free.number(); File to = Room.in("live");
        if (live != v || !new File(to, "agent.py").isFile()) { File[] l = to.listFiles(); if (l != null) for (File f : l) if (!f.getName().equals("memory")) wipe(f); Files.createDirectories(new File(to, "memory").toPath()); Free.copy(Free.version().toPath(), to.toPath(), "live", "memory"); live = v; }
        seen = ""; StringBuilder b = new StringBuilder(); for (int i = Math.max(0, before.length() - 8); i < before.length(); i++) { JSONObject o = before.getJSONObject(i); String r = o.optString("role"); if (r.matches("user|assistant") && o.opt("content") instanceof String s && !s.isBlank()) b.append(r).append(": ").append(Web.cut(s, 1500)).append("\n\n"); }
        Result r = run("user", "live", b.length() == 0 ? text : "Earlier in this talk:\n\n" + b + "Now the user writes:\n\n" + text, with, 3600, eye); String a = r.text();
        String change = text(Room.in("tasks/user/change.txt"), 20000).trim(); if (!change.isEmpty()) Free.wish(Web.cut(change, 1500) + "\nIn the user's own words: " + Web.cut(text, 800));
        File[] l = r.out().listFiles(); if (l != null) Arrays.sort(l); int n = 0;
        if (l != null) for (File f0 : l) try {
            File f = Room.in("tasks/user/out/" + f0.getName()); if (!f.isFile() || n++ > 8) continue;
            if (f.getName().equals("index.html")) { String name = Web.cut(text.replaceAll("[\\\\/:*?\"<>|\\s]+", " ").trim(), 40); Pc.page(name, text(f, 3_000_000), false); /* it was tried before the answer came */ String id = Pc.appId(name); if (!seen.isEmpty()) { Gal.add(new JSONObject().put("t", name).put("kind", "game").put("app", id).put("img", seen)); Pc.emit("own", new JSONObject().put("k", "game")); } files.accept(new JSONObject().put("name", name).put("kind", "page").put("url", Pc.url(id))); continue; }
            String said = Room.run("", "", "", "tasks/user/out/" + f.getName(), 0); JSONObject o = new JSONObject().put("name", said.replaceAll("(?s)^.*Given to the user: [^/]*/", "")).put("kind", "file"); java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)\\.(png|jpe?g|gif|webp)$").matcher(f.getName());
            if (m.find() && f.length() < 12_000_000) o.put("kind", "picture").put("data", "data:image/" + m.group(1).toLowerCase().replace("jpg", "jpeg") + ";base64," + Base64.getEncoder().encodeToString(Files.readAllBytes(f.toPath()))); files.accept(o);
        } catch (Exception e) { Pc.log("harness file " + e.getMessage()); }
        return a.isEmpty() ? "זה מוכן." : a;
    }
}
