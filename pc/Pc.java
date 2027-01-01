package com.noam.qwen4;

import com.sun.net.httpserver.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/** Qiu on a computer: the same thinking and the same screen as on the phone, with an engine of its own, or LM Studio when the user picks a model from there. Listens only on this computer. */
public final class Pc {
    static final String KEY = UUID.randomUUID().toString().replace("-", "");
    /** The key of a paired phone: the same window, without what starts programs, changes who may connect or opens things on the screen of the computer. */
    static final String FAR = UUID.randomUUID().toString().replace("-", ""); static final String HOMEONLY = "airClose|extSave|linkOpen|linkCode|linkSame|phoneDrop|startUse|roadUse|folder|appOut|browser|files";
    static File data, home, www; static JSONObject prefs = new JSONObject(), chat, running; static int ui, pages;
    static final Llm llm = new Llm(); static Agent agent; static final Host host = new Host(); static final Tools tools = new Tools();
    static volatile boolean busy, stopping, starting; static volatile String status = "", engine = "OFF", error = "", level = "auto"; static volatile double tps; static volatile long began, seen = System.currentTimeMillis();
    static volatile JSONObject pending; static volatile CompletableFuture<Boolean> approval; static volatile CompletableFuture<String> question;
    static final ExecutorService work = Executors.newSingleThreadExecutor(); static final List<BlockingQueue<String>> ears = new CopyOnWriteArrayList<>(), away = new CopyOnWriteArrayList<>();
    static volatile JSONArray models = new JSONArray();

    // ---- files ----
    static String slurp(File f) { try { return Files.readString(f.toPath()); } catch (IOException e) { return ""; } }
    static synchronized void spit(File f, String s) { try { f.getParentFile().mkdirs(); Path t = Files.createTempFile(f.getParentFile().toPath(), "w", ".tmp"); Files.writeString(t, s); Files.move(t, f.toPath(), StandardCopyOption.REPLACE_EXISTING); } catch (IOException e) { log("save " + e); } }
    static synchronized void log(String s) { String l = new SimpleDateFormat("dd/MM HH:mm:ss").format(new Date()) + " " + s; System.out.println(l); if (data != null) try { File f = new File(data, "qiu.log"); if (f.length() > 1_000_000) Files.move(f.toPath(), new File(data, "qiu-before.log").toPath(), StandardCopyOption.REPLACE_EXISTING); Files.writeString(f.toPath(), l.replaceAll("k=\\w+", "k=...") + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND); } catch (IOException ignored) {} }
    /** Settings come back from yesterday's copy when the file was damaged. */
    static void guard() {
        File s = new File(data, "settings.json"), b = new File(data, "settings-before.json"); if (prefs.length() == 0 && b.length() > 2) try { prefs = new JSONObject(slurp(b)); log("settings came back from the copy"); } catch (JSONException ignored) {}
        if (prefs.length() > 0 && System.currentTimeMillis() - b.lastModified() > 20 * 3600000L) spit(b, prefs.toString());
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> log("thread " + t.getName() + " " + e));
        Thread w = new Thread(() -> { int again = 0; while (true) try { Thread.sleep(15000); if (!busy && !starting && !Own.tuning && own() && Own.died() && again < 3) { again++; log("the engine went down, starting it again"); engine = "OFF"; warm(); } else if (Own.alive()) again = 0; } catch (InterruptedException e) { return; } catch (Throwable e) { log("watch " + e); } }); w.setDaemon(true); w.start();
    }
    static String pref(String k, String d) { return prefs.optString(k, d); }
    static boolean flag(String k, boolean d) { return prefs.optBoolean(k, d); }
    static void setPref(String k, Object v) { synchronized (prefs) { prefs.put(k, v); spit(new File(data, "settings.json"), prefs.toString()); } }
    static JSONArray list(String k) { JSONArray a = prefs.optJSONArray(k); return a == null ? new JSONArray() : a; }
    static File chats() { File d = new File(data, "chats"); d.mkdirs(); return d; }
    static JSONObject fresh() { return new JSONObject().put("id", "c" + System.currentTimeMillis()).put("title", "").put("ts", System.currentTimeMillis()).put("msgs", new JSONArray()).put("view", new JSONArray()); }
    static void save(JSONObject c) { synchronized (c) { spit(new File(chats(), c.getString("id") + ".json"), c.put("ts", System.currentTimeMillis()).toString()); } }
    static List<JSONObject> said() { List<JSONObject> o = new ArrayList<>(); JSONObject r = running; if (r != null) o.add(r); File[] l = new File(data, "chats").listFiles((d, n) -> n.endsWith(".json")); if (l == null) return o; Arrays.sort(l, (a, b) -> Long.compare(b.lastModified(), a.lastModified())); long room = 60_000_000; for (File f : l) { if ((room -= f.length()) < 0) break; if (r != null && f.getName().equals(r.optString("id") + ".json")) continue; try { o.add(new JSONObject(slurp(f))); } catch (Exception ignored) {} } return o; }
    static JSONArray history(String q) {
        File[] l = chats().listFiles((d, n) -> n.endsWith(".json")); JSONArray o = new JSONArray(); if (l == null) return o;
        Arrays.sort(l, (a, b) -> Long.compare(b.lastModified(), a.lastModified())); String w = q.trim().toLowerCase();
        for (int p = 0; p < 2; p++) for (File f : l) try { String s = slurp(f); JSONObject j = new JSONObject(s); if (j.optBoolean("pin") != (p == 0) || w.length() > 1 && !s.toLowerCase().contains(w) || o.length() > 80) continue; o.put(new JSONObject().put("id", j.getString("id")).put("title", j.optString("title")).put("ts", j.optLong("ts")).put("pin", j.optBoolean("pin"))); } catch (JSONException ignored) {}
        return o;
    }

    // ---- events ----
    static void emit(String t, JSONObject d) { try { d.put("type", t); if (!t.matches("state|approve|approved|ask|check|engine")) d.put("chat", running == null ? chat.optString("id") : running.optString("id")); /* a page is looked at in the window of the computer; on the phone only when there is no other */ boolean one = t.matches("check|pair"), alone = one && away.containsAll(ears); if (alone) d.put("away", true); String s = d.toString(); for (BlockingQueue<String> q : ears) if (!one || alone || !away.contains(q)) q.offer(s); } catch (JSONException ignored) {} }
    static void changed() { emit("state", new JSONObject().put("s", state())); }
    static void view(JSONObject i) { JSONObject c = running == null ? chat : running; synchronized (c) { c.getJSONArray("view").put(i); } }
    static JSONObject state() {
        JSONArray mine = new JSONArray(); boolean own = own(); String use = own ? "own" : pref("model", ""); String name = own ? Own.title() : "";
        if (OWN) mine.put(new JSONObject().put("name", Own.title()).put("path", "own").put("eyes", "1").put("gb", 0));
        for (int i = 0; i < models.length() && !(OWN && Own.qwen()); i++) { JSONObject m = models.getJSONObject(i); String id = m.getString("id"); if (id.equals(use)) name = title(id); mine.put(new JSONObject().put("name", title(id) + (m.optString("quantization").isEmpty() ? "" : " " + m.optString("quantization"))).put("path", id).put("eyes", m.optString("type").equals("vlm") ? "1" : "").put("gb", 0)); }
        return new JSONObject().put("ready", !own || Own.ready()).put("lite", true).put("hub", false).put("hubApps", new JSONArray()).put("tier", "local").put("localPath", use).put("model", name.isEmpty() ? "אין מודל" : name).put("ram", 16).put("have", new JSONArray()).put("mine", mine)
            .put("dl", own && !Own.ready() ? Own.state() : own && Own.eyeDone() >= 0 ? new JSONObject().put("on", true).put("done", Own.eyeDone()).put("total", 100).put("phase", "") : new JSONObject().put("on", false).put("done", 0).put("total", 0)).put("free", 9e10).put("engine", engine).put("engineError", error).put("prep", 100).put("busy", busy).put("status", busy && Own.waiting && Own.eyeDone() >= 0 ? "מוריד את הראייה, " + Own.eyeDone() + "%" : status).put("runChat", running == null ? "" : running.optString("id")).put("tps", tps).put("used", 0)
            .put("perms", new JSONArray()).put("auto", prefs.optBoolean("auto")).put("speak", false).put("ideas", prefs.optBoolean("ideas", !(OWN && Own.qwen()))).put("level", pref("level", "auto")).put("way", "").put("wayNote", "").put("canGpu", false).put("boost", "").put("pics", "").put("about", pref("about", "")).put("tone", pref("tone", ""))
            .put("mode", "fast").put("ctx", "" + (own && Own.now != null ? Own.now.ctx : 16384)).put("plan", own && Own.now != null ? Own.now.say() : "").put("threads", "0").put("idle", "20").put("autos", new JSONArray()).put("mcp", Ext.state()).put("memory", list("memory")).put("feed", new JSONArray()).put("apps", list("apps")).put("version", "PC 7").put("mail", new JSONObject().put("user", "")).put("imp", new JSONObject().put("name", ""))
            .put("pending", pending == null ? JSONObject.NULL : pending).put("setup", true).put("duo", false).put("second", false).put("pc", true).put("folder", home.getPath()).put("megamix", true).put("large", own && Own.qwen()).put("q", new JSONObject().put("q_model", pref("q_model", "fast")).put("q_accel", pref("q_accel", "auto")).put("q_ctx", pref("q_ctx", "auto")).put("q_think", pref("q_think", "1500")).put("q_temp", pref("q_temp", "0")).put("q_eyes", pref("q_eyes", "auto")).put("q_room", pref("q_room", "0")).put("q_cmp", pref("q_cmp", "5")).put("q_polish", pref("q_polish", "1")));
    }
    static boolean has(String w) { for (int i = 0; i < models.length(); i++) if (models.getJSONObject(i).getString("id").toLowerCase().contains(w)) return true; return false; }
    static String title(String id) { String s = id.substring(id.lastIndexOf('/') + 1); return s.toLowerCase().contains("megamix") ? "Megamix 4B" : s; }

    static final boolean OWN = System.getProperty("qiu.engine") == null;
    /** Its own engine, unless the user chose a model of LM Studio. */
    static boolean own() { return OWN && (Own.qwen() || pref("model", "own").equals("own")); }

    // ---- LM Studio, for whoever wants another model ----
    static final String LM = System.getProperty("qiu.engine", "http://127.0.0.1:1234");
    static File lms() { File f = new File(System.getProperty("user.home"), ".lmstudio/bin/lms.exe"); if (f.isFile()) return f; f = new File(System.getProperty("user.home"), ".cache/lm-studio/bin/lms.exe"); return f.isFile() ? f : null; }
    static String get(String u, int wait) throws IOException { HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection(); c.setConnectTimeout(1500); c.setReadTimeout(wait); if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode()); return Web.readAll(c.getInputStream(), 4_000_000); }
    static int lms(int wait, String... a) { File f = lms(); if (f == null) return -1; try { List<String> l = new ArrayList<>(); l.add(f.getPath()); l.addAll(Arrays.asList(a)); Process p = new ProcessBuilder(l).redirectErrorStream(true).redirectOutput(new File(data, "lms.log")).start(); p.getOutputStream().close(); if (!p.waitFor(wait, TimeUnit.SECONDS)) { p.destroy(); return -2; } log("lms " + String.join(" ", a) + " -> " + p.exitValue() + " " + Web.cut(slurp(new File(data, "lms.log")).replaceAll("\\s+", " "), 300)); return p.exitValue(); } catch (Exception e) { log("lms " + e); return -3; } }
    /** Which models are there. Versions of LM Studio answer at different addresses. */
    static boolean look() {
        try {
            JSONArray a = new JSONObject(get(LM + "/api/v0/models", 6000)).getJSONArray("data"), k = new JSONArray();
            for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).optString("type").equals("embeddings")) k.put(a.getJSONObject(i));
            models = k; return true;
        } catch (Exception ignored) {}
        try {
            JSONArray a = new JSONObject(get(LM + "/api/v1/models", 6000)).getJSONArray("models"), k = new JSONArray();
            for (int i = 0; i < a.length(); i++) { JSONObject m = a.getJSONObject(i); if (m.optString("type").startsWith("embed")) continue; JSONArray on = m.optJSONArray("loaded_instances"); JSONObject cap = m.optJSONObject("capabilities"), q = m.optJSONObject("quantization"), c = on == null || on.length() == 0 || on.optJSONObject(0) == null ? null : on.getJSONObject(0).optJSONObject("config");
                k.put(new JSONObject().put("id", m.optString("key", m.optString("id"))).put("type", cap != null && cap.optBoolean("vision") ? "vlm" : "llm").put("quantization", q == null ? "" : q.optString("name")).put("state", on != null && on.length() > 0 ? "loaded" : "not-loaded").put("loaded_context_length", c == null ? 0 : c.optInt("context_length"))); }
            models = k; return true;
        } catch (Exception ignored) {}
        try {
            JSONArray a = new JSONObject(get(LM + "/v1/models", 6000)).getJSONArray("data"), k = new JSONArray();
            for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).optString("id").contains("embed")) k.put(new JSONObject().put("id", a.getJSONObject(i).getString("id")).put("type", "vlm").put("state", "loaded"));
            models = k; return true;
        } catch (Exception e) { return false; }
    }
    static JSONObject model(String id) { for (int i = 0; i < models.length(); i++) if (models.getJSONObject(i).getString("id").equals(id)) return models.getJSONObject(i); return null; }
    static synchronized void ensure() throws Exception {
        if (own()) {
            if (!Own.alive()) { engine = "STARTING"; status = "מעלה את " + Own.title() + ", זה לוקח כמה שניות"; changed(); }
            llm.base = Own.ensure(); llm.key = Own.key; llm.model = ""; llm.sides = true; llm.calm = true; llm.exact = llm.one = Specs.exact = Own.qwen(); Llm.done = Own::learn; agent.ctx = Own.now == null ? 24576 : Own.now.ctx; engine = "ON"; error = ""; return;
        }
        Own.kill(); llm.sides = false; llm.key = "";
        if (!look()) {
            engine = "STARTING"; status = "מפעיל את LM Studio"; changed();
            if (lms() == null) throw new IOException("LM Studio לא פועל. פתח אותו, היכנס ללשונית Developer והפעל את השרת (Start Server), ואז נסה שוב.");
            lms(60, "server", "start"); for (int i = 0; i < 30 && !look(); i++) Thread.sleep(500);
            if (!look()) throw new IOException("LM Studio לא ענה. פתח אותו, היכנס ללשונית Developer והפעל את השרת (Start Server).");
        }
        String use = pref("model", "");
        if (model(use) == null) { // Megamix first, then what is already loaded, then whatever is there
            use = ""; for (int i = 0; i < models.length(); i++) { String id = models.getJSONObject(i).getString("id"); if (id.toLowerCase().contains("megamix")) { use = id; break; } }
            if (use.isEmpty()) for (int i = 0; i < models.length(); i++) if (models.getJSONObject(i).optString("state").equals("loaded")) use = models.getJSONObject(i).getString("id");
            if (use.isEmpty() && models.length() > 0) use = models.getJSONObject(0).getString("id");
            if (use.isEmpty()) throw new IOException("אין עדיין מודל ב-LM Studio. בהגדרות, תחת מודל, אפשר להוריד את Megamix בלחיצה.");
            setPref("model", use);
        }
        JSONObject m = model(use); int room = m.optInt("loaded_context_length", 0);
        if (!m.optString("state").equals("loaded") || room > 0 && room < 8000) {
            engine = "STARTING"; status = "טוען את " + title(use); changed();
            if (lms() != null) { lms(60, "unload", "--all"); int r = lms(240, "load", use, "--gpu", "max", "--context-length", "16384", "-y"); if (r != 0) lms(240, "load", use, "--context-length", "16384", "-y"); look(); m = model(use); }
        }
        room = m == null ? 0 : m.optInt("loaded_context_length", 0); agent.ctx = room > 0 ? Math.min(room, 32768) : 16384;
        llm.base = LM; llm.model = use; llm.calm = use.toLowerCase().contains("qwen") || use.toLowerCase().contains("megamix"); engine = "ON"; error = "";
    }
    private static volatile Llm reader; private static volatile String readAt = "";
    /** Reads the long fixed instructions while nobody waits, so that the first answer starts at once. A question that comes in the middle goes first and keeps what was read. */
    static void ahead() {
        if (!own() || !Own.qwen() || busy || reader != null || llm.base.equals(readAt)) return; Llm r = new Llm(); r.base = llm.base; r.key = llm.key; r.model = ""; r.sides = r.exact = r.one = true; reader = r;
        try { long t = System.currentTimeMillis(); JSONObject b = agent.opening(false); JSONArray m = b.getJSONArray("messages"); m.getJSONObject(1).put("content", "."); r.chat(m, b.getJSONArray("tools"), false, 0, true, 1, 0, null); readAt = r.base; log("read ahead in " + (System.currentTimeMillis() - t) + " ms"); } catch (Exception e) { log("read ahead stopped: " + e.getMessage()); } finally { reader = null; }
    }
    static void tune() { Llm.natural = own() && Own.qwen(); Llm.heat = 0; Llm.plan = 0; /* everything but the model and the effort is chosen by itself */ boolean had = false; for (String k : new String[]{"q_temp", "q_think", "q_accel", "q_ctx", "q_eyes", "q_room", "q_cmp", "q_polish"}) if (prefs.has(k)) { prefs.remove(k); had = true; } if (had) setPref("simple", true); }
    static volatile boolean wantTune = Boolean.getBoolean("qiu.tune");
    static void warm() { tune(); if (wantTune && own() && Own.qwen() && Own.newer() != null && !busy) { wantTune = false; busy = true; work.submit(() -> { try { Own.tuneUp(); } catch (Throwable e) { log("tune " + e); } finally { busy = false; status = ""; engine = "OFF"; changed(); warm(); } }); return; } if (starting || busy || own() && !Own.ready()) return; starting = true; new Thread(() -> { try { ensure(); } catch (Exception e) { engine = "FAILED"; error = String.valueOf(e.getMessage()); } finally { starting = false; if (!busy) status = ""; changed(); } if (own() && Own.qwen() && !Own.eyes() && !Boolean.getBoolean("qiu.still")) new Thread(() -> { try { Own.bringEyes(); } catch (Exception e) { log("eyes: " + e); } }).start(); ahead(); }).start(); }

    // ---- a question ----
    private static volatile List<String> parts = List.of();
    /** What was written while he was working waits its turn. */
    private static final ConcurrentLinkedQueue<Object[]> queue = new ConcurrentLinkedQueue<>(); private static volatile List<String> late = List.of(); private static List<String> parts2() { List<String> l = late; late = List.of(); return l; }
    @SuppressWarnings("unchecked") static void next() { Object[] q = queue.poll(); if (q == null || busy) return; JSONObject c = chat; chat = (JSONObject) q[4]; parts = (List<String>) q[3]; send((String) q[0], (List<String>) q[1], (String) q[2]); chat = c; }
    static void send(String text, List<String> images, String want) {
        if (busy) { if (Learn.on) Learn.stop(); if (queue.size() < 20) queue.add(new Object[]{text, images, want, parts2(), chat}); return; } busy = true; stopping = false; running = chat; { Llm r = reader; if (r != null) r.cancel(); }
        work.submit(() -> {
            JSONObject c = running; String answer = null;
            try {
                if (c.getString("title").isEmpty()) c.put("title", Web.cut(text.replaceAll("\\s+", " "), 46));
                tps = 0; began = System.currentTimeMillis(); String effort = want.equals("auto") ? Level.fit(text, !images.isEmpty()) : want; level = effort; JSONObject u = new JSONObject().put("k", "user").put("text", text).put("ts", began); if (!images.isEmpty()) u.put("images", new JSONArray(images));
                view(u); save(c); emit("begin", new JSONObject().put("item", u)); Research.question = text;
                String quick = images.isEmpty() ? Instant.answer(text, java.time.ZonedDateTime.now()) : null;
                if (quick == null && images.isEmpty() && Live.fits(text)) try { quick = Live.answer(text, () -> null); } catch (Exception ignored) {}
                if (quick != null) { answer = quick; c.getJSONArray("msgs").put(new JSONObject().put("role", "user").put("content", text)).put(new JSONObject().put("role", "assistant").put("content", quick)); host.event("answer", new JSONObject().put("text", quick)); }
                else {
                    JSONArray ms = c.getJSONArray("msgs"); boolean old = ms.toString().contains("\"image_url\"");
                    if (own() && Own.qwen()) { int n = 4000 + Agent.tokens(text) + images.size() * 7000; for (int i = 0; i < ms.length(); i++) n += Agent.tokens(ms.getJSONObject(i)); Own.choose(n, old || !images.isEmpty()); Own.fitRoom(n, !(c.optString("id") + "@" + llm.base).equals(held)); }
                    if (own() && Own.qwen() && (old || !images.isEmpty())) { status = "פותח עיניים"; changed(); try { Own.look(false); } catch (Exception e) { if (!images.isEmpty()) throw e; log("no eyes: " + e); } }
                    ensure(); if (own() && Own.qwen() && !Own.see) { if (!images.isEmpty()) throw new IOException("הראייה לא עלתה, כנראה אין מספיק זיכרון פנוי. כדאי לסגור את Chrome ומשחקים ולשלוח שוב."); if (old) blind(ms); }
                    { String h = c.optString("id") + "@" + llm.base; agent.cold = h.equals(held) ? 0 : 22000; if (agent.cold > 0) c.remove("facts"); held = h; agent.keep = agent.cold > 0 || !want.equals("auto") && !want.equals(c.optString("asked")) ? "" : c.optString("mood"); c.put("asked", want); } JSONObject m = own() ? null : model(llm.model); if (!images.isEmpty() && m != null && !m.optString("type").equals("vlm")) throw new IOException("המודל " + title(llm.model) + " לא רואה תמונות ב-LM Studio. בהגדרות, תחת מודל, אפשר לבחור מודל עם ראייה.");
                    status = "חושב"; changed(); List<String> near = parts; parts = List.of(); rounds = top = dull = polished = 0; List<String> all = new ArrayList<>(images); String ask = text; if (own() && Own.see && !images.isEmpty() && !near.isEmpty()) { all.addAll(near); ask += "\n(The first " + (images.size() == 1 ? "picture is" : images.size() + " pictures are") + " whole. The " + near.size() + " after are close-ups of the last whole one, row by row from the top left, with a small overlap. Take the layout from the whole and the details from the close-ups.)"; }
                    if (own() && Own.see && !images.isEmpty() && !measured.isEmpty()) { ask += "\n(" + measured + ")"; measured = ""; }
                    boolean make = Specs.builds(text), open = running != null && !running.optString("game").isEmpty() || c.toString().contains("\"k\":\"app\""); quickBuild = effort.equals("low") && images.isEmpty() && make; layer = 0; Llm.cap = quickBuild ? 500 : 0;
                    agent.extra = (make || open && CHANGE.matcher(text).find() || !images.isEmpty() && text.matches("(?su).*(תעתיק|תבנה|תכין|כמו בתמונה|build|copy|clone).*")) && !c.getJSONArray("msgs").toString().contains("Helpers for the page.") ? Specs.kit(text) : "";
                    if (make && images.isEmpty()) agent.extra += "\n(First the base, quickly: do not plan it in advance, start the page at once and decide while you write. It can be played from beginning to end, with exactly what was asked, in at most about " + (quickBuild ? "260" : "400") + " lines, every function complete. An idea for later goes into a short comment // LATER. After it is saved the next layers come one by one: the look, then the feel of the controls. Each is one single call with only the functions that change.)";
                    if (effort.equals("low") && images.isEmpty() && !make && !old && near.isEmpty() && !(open && CHANGE.matcher(text).find()) && !flag("ownEnv", false) && !NEEDS.matcher(text).find() && (answer = plain(c, text)) != null) { }
                    else if (flag("ownEnv", false) && images.isEmpty() && Room.here() && Env.ready()) answer = mine(c, text); else answer = agent.run(c.getJSONArray("msgs"), ask, all.isEmpty() ? null : all, effort); c.put("mood", llm.mood);
                }
            } catch (Exception e) {
                boolean cut = stopping || e instanceof InterruptedIOException; String s = cut ? "נעצר." : e.getMessage() == null ? e.toString() : e.getMessage(); if (!cut) log("failed: " + e);
                if (e instanceof ConnectException) s = "המנוע נסגר באמצע. אפשר לשאול שוב, ואני אפעיל אותו.";
                repair(c.getJSONArray("msgs")); view(new JSONObject().put("k", cut ? "stopped" : "error").put("text", s)); emit("error", new JSONObject().put("text", s).put("stopped", cut));
            }
            if (answer != null && !stopping && prefs.optBoolean("ideas", !(OWN && Own.qwen()))) ideas(c, text, answer);
            save(c); emit("end", new JSONObject()); busy = false; running = null; status = ""; changed(); next(); if (!busy && own() && Own.better()) { engine = "OFF"; warm(); }
        });
    }
    /** What cannot be answered out of the head: then all the tools come in. */
    private static final java.util.regex.Pattern NEEDS = java.util.regex.Pattern.compile("(?iu)(חפש|באינטרנט|ברשת|גוגל|היום|עכשיו|אתמול|מחר|השבוע|עדכני|אחרונ|חדשות|מזג|מחיר|כמה עולה|תוצא|קישור|לינק|https?:|www\\.|קובץ|קבצים|תיקי|תמונ|צייר|ציור|איור|לוגו|גרף|תרשים|תזכור|תזכיר|זוכר|pdf|אקסל|csv|תריץ|הרץ|פקוד|cmd|powershell|תתקין|תוריד|תפתח|תשלח|מייל|יומן|כמה ימים|כמה פעמים|\\d\\s*[*xX×/+]\\s*\\d|כפול|חלקי|search|internet|today|now|latest|news|price|weather|file|folder|picture|image|draw|remember|run |install|download)");
    private static final String SHORT = "You are Qiu, on the user's own computer. Answer in the language of the user, in natural and correct words of that language alone, directly and briefly, and longer only when a text or a list is asked for. If a right answer depends on the internet, on something current, on a file, on a picture or on running something, write only the word NEED.";
    /** A question gets an answer: a few words of instructions, no tools, no thinking first. null: it needs more than that. */
    private static String plain(JSONObject c, String text) throws Exception {
        JSONArray ms = new JSONArray().put(new JSONObject().put("role", "system").put("content", SHORT)), was = c.getJSONArray("msgs"); for (int i = Math.max(0, was.length() - 8); i < was.length(); i++) { JSONObject o = was.getJSONObject(i); String r = o.optString("role"); if (r.matches("user|assistant") && o.opt("content") instanceof String s && !s.isBlank()) ms.put(new JSONObject().put("role", r).put("content", Web.cut(r.equals("user") ? s.replaceAll("(?s)^\\[[^\\]\\n]{6,30}]\\n", "").replaceAll("(?s)\\n\\((Be quick|Helpers|First the base|Build it|Work it out|Think first).*$", "") : s, 1500))); }
        ms.put(new JSONObject().put("role", "user").put("content", text)); Llm m = new Llm(); m.base = llm.base; m.key = llm.key; m.model = llm.model; m.sides = true; m.slot = 1; m.one = llm.one; helper = m; final StringBuilder head = new StringBuilder(); final boolean[] go = {false}; Llm.Sink live = Agent.live(host);
        try { Llm.Out o = m.chat(ms, null, false, 0, false, 6000, .5, new Llm.Sink() {
            @Override public void token(String s, boolean th) { if (th) return; if (go[0]) { live.token(s, false); return; } head.append(s); String h = head.toString().stripLeading(); if (h.length() >= 5 || !"NEED".startsWith(h)) { if (h.startsWith("NEED")) return; go[0] = true; live.token(h, false); } }
            @Override public void pace(int n, double v) { if (go[0]) live.pace(n, v); } });
            String a = o.text.trim(); if (stopping) throw new InterruptedIOException(); if (a.isEmpty() || a.startsWith("NEED")) return null; tps = o.tps; was.put(new JSONObject().put("role", "user").put("content", text)).put(new JSONObject().put("role", "assistant").put("content", a)); host.event("answer", new JSONObject().put("text", a)); return a; } finally { helper = null; }
    }
    /** Answered by the environment Qwen4 built for itself. */
    private static String mine(JSONObject c, String text) throws Exception {
        emit("stage", new JSONObject().put("t", "עובד בהרנס שלו")); String a = Env.answer(c.getJSONArray("msgs"), text, Map.of(), null, f -> { }); if (stopping) throw new InterruptedIOException();
        c.getJSONArray("msgs").put(new JSONObject().put("role", "user").put("content", text)).put(new JSONObject().put("role", "assistant").put("content", a)); host.event("answer", new JSONObject().put("text", a)); return a;
    }
    /** Started by the user's own press. Whatever the user writes meanwhile ends it and is answered next. */
    static void learn(int kind) { boolean exam = kind == 1, free = kind == 2;
        String no = busy ? (Learn.on ? "קיו כבר לומד" : "קיו באמצע עבודה. לעצור אותה ואז להתחיל") : ears.isEmpty() ? "החלון של קיו לא מחובר. לפתוח אותו מחדש" : System.getProperty("qiu.engine") == null && (!own() || !Own.qwen() || Own.newer() == null) ? "Qwen4 או המנוע החדש עוד לא הורדו" : free && !Room.here() ? "החדר הסגור לא נפתח במחשב הזה: " + Room.why : "";
        if (!no.isEmpty()) { emit("note", new JSONObject().put("t", no)); return; }
        busy = true; stopping = false; chat = running = fresh(); { Llm r = reader; if (r != null) r.cancel(); } JSONObject c = running; began = System.currentTimeMillis(); JSONObject u = new JSONObject().put("k", "user").put("text", exam ? "מבחן לשני המודלים" : free ? "תבנה לעצמך את הסביבה שלך" : "לומד לבד איך לבנות טוב יותר ומהר יותר").put("ts", began); c.put("title", exam ? "מבחן" : free ? "הסביבה של Qwen4" : "לומד לבד"); view(u); Learn.on = true; Free.on = free; if (free) ownWindow(); changed(); emit("learning", new JSONObject());
        work.submit(() -> { try { if (starting) emit("stage", new JSONObject().put("t", "מחכה שהמודל יסיים להיטען")); for (int i = 0; starting && !stopping && i < 1200; i++) Thread.sleep(250); if (stopping) { Learn.on = false; return; } if (exam) Exam.run(); else if (free) Learn.free(); else Learn.run(); } catch (Throwable e) { Learn.on = false; log("learn " + e); } finally { held = ""; save(c); emit("end", new JSONObject()); busy = false; running = null; status = ""; stopping = false; changed(); next(); if (!busy) warm(); } });
    }
    private static String held = "";
    /** Old pictures become words when nothing here can see them. */
    static void blind(JSONArray m) { for (int i = 0; i < m.length(); i++) { JSONObject o = m.getJSONObject(i); if (o.opt("content") instanceof JSONArray) o.put("content", Agent.plain(o.opt("content")) + " (picture removed)"); } }
    static void repair(JSONArray m) { for (int i = m.length() - 1; i >= 0; i--) { JSONObject o = m.getJSONObject(i); if (!"assistant".equals(o.optString("role"))) continue; JSONArray t = o.optJSONArray("tool_calls"); for (int k = m.length() - 1 - i; t != null && k < t.length(); k++) m.put(new JSONObject().put("role", "tool").put("tool_call_id", t.getJSONObject(k).optString("id")).put("content", "Stopped before a result.")); return; } }
    static void ideas(JSONObject c, String user, String answer) {
        List<String> used = new ArrayList<>(); JSONArray v = c.getJSONArray("view"); for (int i = v.length() - 1; i >= 0 && !v.getJSONObject(i).optString("k").equals("user"); i--) if (v.getJSONObject(i).optString("k").equals("tool")) used.add(v.getJSONObject(i).optString("tool"));
        List<String> l = new ArrayList<>(Ideas.after(user, answer, used, false, false)); l.removeIf(x -> x.matches(".*(וואטסאפ|צילום מסך|יומן|כל בוקר|תודיע לי|תזכיר).*")); if (l.isEmpty()) return;
        JSONObject it = new JSONObject().put("k", "ideas").put("l", new JSONArray(l)); view(it); emit("ideas", new JSONObject().put("item", it));
    }
    static String human(String t, JSONObject a) {
        switch (t) {
            case "room": return "בחדר הסגור: " + Web.cut(a.optString("command", a.optString("name")), 90); case "web_search": return "מחפש: " + a.optString("query"); case "web_read": return "קורא את " + a.optString("url").replaceAll("^https?://(www\\.)?([^/]+).*$", "$2"); case "web_research": return "חוקר: " + Web.cut(a.optString("questions").replace("|", ", "), 90);
            case "game": return "בונה משחק מאפס"; case "connector": return "כלי חיצוני: " + a.optString("server") + ", " + a.optString("tool") + " " + Web.cut(a.optString("args"), 200); case "recall": return "נזכר: " + a.optString("query");
            case "shop": return "משווה מחירים: " + a.optString("product"); case "team": return "מחלק לסוכנים"; case "open_url": return "פותח בדפדפן"; case "document": return "מכין PDF: " + a.optString("name"); case "memory": return a.optString("action").equals("forget") ? "שוכח" : "זוכר: " + a.optString("text");
            case "create_app": return a.optString("html").length() < 80 ? "מתקן את " + a.optString("name") : "כתב את " + a.optString("name") + ", " + a.optString("html").split("\n").length + " שורות";
            case "file": return (a.optString("action").equals("write") ? "שומר קובץ: " : a.optString("action").equals("read") ? "קורא קובץ: " : "מחפש בקבצים ") + a.optString("path"); default: return t;
        }
    }
    static final class Host implements Agent.Host {
        private final StringBuilder tok = new StringBuilder(), th = new StringBuilder(); private long last;
        private void flush() { if (th.length() > 0) emit("token", new JSONObject().put("t", th.toString()).put("th", true)); if (tok.length() > 0) emit("token", new JSONObject().put("t", tok.toString()).put("th", false)); th.setLength(0); tok.setLength(0); last = System.currentTimeMillis(); }
        @Override public synchronized void event(String type, JSONObject d) {
            if (type.equals("token")) { (d.getBoolean("th") ? th : tok).append(d.getString("t")); if (System.currentTimeMillis() - last > 60) flush(); return; }
            if (type.equals("build") && d.has("done")) { JSONObject v = new JSONObject().put("k", "rules").put("title", d.optString("title")).put("rules", d.getJSONArray("rules")); view(v); emit("build", d); emit("card", new JSONObject().put("item", v)); return; }
            if (type.matches("writing|pace|reading|build")) { emit(type, d); return; }
            flush();
            switch (type) {
                case "agent": { String t = d.optString("tool"); JSONObject x = d.optJSONObject("args"); String h = (d.getInt("of") == 0 ? "" : "סוכן " + d.getInt("n") + " מתוך " + d.getInt("of") + ": ") + (t.isEmpty() ? Web.cut(d.optString("task"), 70) : human(t, x == null ? new JSONObject() : x)), id = "ag" + d.getInt("n") + (t.isEmpty() ? "" : "-" + System.nanoTime()); view(new JSONObject().put("k", "tool").put("id", id).put("line", h).put("ok", true)); emit("tool", new JSONObject().put("id", id).put("line", h)); emit("result", new JSONObject().put("id", id).put("ok", true).put("text", "")); return; }
                case "changed": { JSONObject v = new JSONObject().put("k", "tool").put("id", "df" + System.nanoTime()).put("line", d.getString("line")).put("ok", true).put("diff", d.getJSONArray("diff")); view(v); emit("changed", new JSONObject().put("item", v)); return; }
                case "thinking": status = "חושב"; break;
                case "again": d.put("line", "פותר שוב כדי להשוות"); view(new JSONObject().put("k", "tool").put("id", "again" + d.getInt("n")).put("line", d.getString("line")).put("ok", true)); break;
                case "thought": view(new JSONObject().put("k", "think").put("text", d.getString("text")).put("n", d.optInt("n")).put("ms", d.getLong("ms"))); break;
                case "speed": tps = d.optDouble("tps"); break;
                case "tool": status = human(d.getString("tool"), d.getJSONObject("args")); d.put("line", status); view(new JSONObject().put("k", "tool").put("id", d.getString("id")).put("tool", d.getString("tool")).put("line", status).put("ts", System.currentTimeMillis())); break;
                case "result": { JSONArray v = running.getJSONArray("view"); for (int i = v.length() - 1; i >= 0; i--) if (d.getString("id").equals(v.getJSONObject(i).optString("id"))) { JSONObject x = v.getJSONObject(i); long ms = System.currentTimeMillis() - x.optLong("ts"); x.put("ok", d.getBoolean("ok")).put("text", d.getString("text")).put("ms", ms); d.put("ms", ms); break; } break; }
                case "say": if (!d.getString("text").trim().isEmpty()) view(new JSONObject().put("k", "say").put("text", d.getString("text"))); break;
                case "answer": d.put("ms", System.currentTimeMillis() - began).put("level", level).put("tps", tps); view(new JSONObject().put("k", "answer").put("text", d.getString("text")).put("tps", tps).put("ms", d.getLong("ms")).put("level", level)); break;
            }
            emit(type, d);
        }
        @Override public boolean approve(String tool, JSONObject a, String target, boolean hard) { CompletableFuture<Boolean> f = new CompletableFuture<>(); approval = f; try { pending = new JSONObject().put("line", human(tool, a)).put("hard", hard); emit("approve", new JSONObject(pending.toString())); return f.get(10, TimeUnit.MINUTES); } catch (Exception e) { return false; } finally { approval = null; pending = null; emit("approved", new JSONObject()); } }
        @Override public String ask(String q) { CompletableFuture<String> f = new CompletableFuture<>(); question = f; try { pending = new JSONObject().put("ask", q); emit("ask", new JSONObject().put("ask", q)); return f.get(10, TimeUnit.MINUTES); } catch (Exception e) { return "(no answer)"; } finally { question = null; pending = null; emit("approved", new JSONObject()); } }
        @Override public boolean autoMode() { return prefs.optBoolean("auto"); }
        @Override public String now() { return new SimpleDateFormat("EEE yyyy-MM-dd HH:mm", Locale.US).format(new Date()); }
    }

    // ---- tools ----
    static String str(JSONObject a, String k) { return a.isNull(k) ? "" : a.optString(k).trim(); }
    /** Only inside Documents/Qiu, whatever the model asks for. */
    static File inside(String p) throws IOException { File f = new File(home, p.replace('\\', '/').replaceAll("^([A-Za-z]:)?/+", "")); if (!f.getCanonicalPath().equals(home.getCanonicalPath()) && !f.getCanonicalPath().startsWith(home.getCanonicalPath() + File.separator)) throw new IOException("only files inside Documents/Qiu"); return f; }
    static final class Tools implements Agent.Tools {
        @Override public String target(String n, JSONObject a) { try { return n.equals("file") && str(a, "action").equals("write") && inside(str(a, "path")).exists() ? "exists" : ""; } catch (IOException e) { return ""; } }
        @Override public boolean hasConnectors() { return false; }
        @Override public String fact(String user) { return Fact.look(user); }
        @Override public String earlier(String user, boolean folded) { JSONObject r = running; if (r == null) return ""; boolean past = Recall.PAST.matcher(user).find(); return Recall.find(past ? said() : List.of(r), r.optString("id"), user, past ? 3200 : 1800, 3); }
        @Override public boolean saved(String name) { JSONArray l = list("apps"); for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).optString("name").equalsIgnoreCase(name.trim()) && !l.getJSONObject(i).optString("file").contains("/")) return true; return false; }
        @Override public String dynamicContext() {
            StringBuilder b = new StringBuilder("Computer: Windows, language he, time zone ").append(TimeZone.getDefault().getID()).append(". The user's files for you are in Documents/Qiu.\n"); JSONArray m = list("memory"); if (running != null && Own.qwen()) { if (running.optJSONArray("facts") == null) running.put("facts", new JSONArray(m.toString())); m = running.getJSONArray("facts"); } // a fact that is saved in the middle is in the conversation anyway. Written here at once, everything would be read again
            if (m.length() > 0) { b.append("Facts to remember about the user:\n"); for (int i = Math.max(0, m.length() - 40); i < m.length(); i++) b.append("- ").append(m.optString(i)).append('\n'); }
            String me = pref("about", "").trim(), tone = pref("tone", ""); if (!me.isEmpty()) b.append("The user asked you to always follow this when you answer: ").append(Web.cut(me, 1200)).append('\n');
            if (!tone.isEmpty()) b.append("Tone: ").append(tone.equals("short") ? "as short as possible" : tone.equals("deep") ? "explain in depth, with examples" : tone.equals("pro") ? "professional and formal" : "friendly and light").append(".\n");
            JSONObject g = running == null ? null : app(running.optString("game")); // the game that was built in this conversation
            if (g != null) b.append("The open game is \"").append(g.getString("name")).append("\", built by you. To change it call create_app with this name and code.\n");
            b.append(Ext.about()); return b.toString();
        }
        @Override public Agent.Result run(String n, JSONObject a) throws Exception {
            switch (n) {
                case "web_search": { JSONArray r = Web.search(str(a, "query")); StringBuilder b = new StringBuilder(); for (int i = 0; i < r.length(); i++) { JSONObject o = r.getJSONObject(i); b.append(i + 1).append(". ").append(o.getString("title")).append('\n').append(o.getString("url")).append('\n').append(o.getString("snippet")).append('\n'); } return new Agent.Result(b.length() == 0 ? "No results. Try other words." : b.toString()); }
                case "web_read": { JSONObject p = Web.read(str(a, "url")); return new Agent.Result(p.optString("title") + "\n" + p.getString("url") + "\n\n" + Research.focus(p.getString("text"), str(a, "find"), 6000)); }
                case "web_research": return new Agent.Result(Research.run(str(a, "questions")));
                case "shop": return new Agent.Result(Shop.run(str(a, "product"), a.optDouble("max", 0)));
                case "team": return new Agent.Result(Team.run(str(a, "tasks"), llm, this, host));
                case "open_url": { String u = str(a, "url"); if (!u.matches("(?i)^https?://.*")) u = "https://" + u; browser(u); return new Agent.Result("Opened " + u); }
                case "create_app": if (str(a, "html").length() < 80 && !str(a, "code").isEmpty()) return seen(str(a, "name"), swap(str(a, "name"), a.getString("code")));
                    if (str(a, "html").length() < 80 && !str(a, "find").isEmpty()) return seen(str(a, "name"), patch(str(a, "name"), a.optString("find"), a.optString("put")));
                    { String x = Specs.phoneIssues(a.getString("html"), Research.question); if (x != null) throw new Exception(x); } return seen(str(a, "name"), page(str(a, "name"), a.getString("html")));
                case "game": return game(a); case "connector": { Object q = a.opt("args"); return Ext.call(str(a, "server"), str(a, "tool"), q instanceof JSONObject ? (JSONObject) q : q == null || q.toString().isBlank() ? new JSONObject() : new JSONObject(q.toString()), host); }
                case "document": return document(str(a, "name"), a.getString("html"));
                case "recall": { String t = Recall.find(said(), running == null ? "" : running.optString("id"), str(a, "query"), 5000, 1); return new Agent.Result(t.isEmpty() ? "Nothing like this was said before." : t); }
                case "memory": { String t = str(a, "text"); JSONArray m = list("memory"), k = new JSONArray(); boolean had = false; for (int i = 0; i < m.length(); i++) { boolean hit = str(a, "action").equals("forget") ? m.getString(i).toLowerCase().contains(t.toLowerCase()) : m.getString(i).equals(t); had |= hit; if (!hit) k.put(m.get(i)); } if (!str(a, "action").equals("forget")) k.put(t); setPref("memory", k); changed(); return new Agent.Result(str(a, "action").equals("forget") ? had ? "Forgotten." : "Nothing matched. Saved facts: " + m : "Saved."); }
                case "file": return file(a);
                case "room": return new Agent.Result(Room.run(str(a, "name"), a.optString("text"), a.optString("command").trim(), str(a, "take"), a.optInt("seconds")));
                default: throw new Exception("there is no tool named " + n + " on the computer");
            }
        }
        private Agent.Result file(JSONObject a) throws Exception {
            File f = inside(str(a, "path"));
            switch (str(a, "action")) {
                case "write": { f.getParentFile().mkdirs(); Files.writeString(f.toPath(), a.optString("text")); view(card(f)); emit("card", new JSONObject().put("item", card(f))); return new Agent.Result("Saved in Documents/Qiu/" + home.toPath().relativize(f.toPath())); }
                case "read": if (!f.isFile()) throw new Exception("no such file"); if (Own.qwen() && f.getName().endsWith(".html") && f.length() > 9000) { String h = Files.readString(f.toPath()); return new Agent.Result(str(a, "query").isEmpty() ? Look.map(h) : Look.at(h, str(a, "query"))); } return new Agent.Result(Web.cut(Files.readString(f.toPath()), Own.qwen() ? 110000 : 9000));
                default: { String q = str(a, "query").toLowerCase(); StringBuilder b = new StringBuilder(); try (java.util.stream.Stream<Path> s = Files.walk(home.toPath(), 5)) { s.filter(Files::isRegularFile).filter(p -> q.isEmpty() || p.getFileName().toString().toLowerCase().contains(q)).limit(60).forEach(p -> b.append(home.toPath().relativize(p)).append('\n')); } return new Agent.Result(b.length() == 0 ? "No files." : b.toString()); }
            }
        }
    }
    static JSONObject card(File f) { return new JSONObject().put("k", "file").put("uri", f.getPath()).put("mime", f.getName().endsWith(".pdf") ? "application/pdf" : "text/plain").put("name", f.getName()); }
    static String safe(String n) { String s = n.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim(); return s.isEmpty() ? "דף" : Web.cut(s, 60).replace("…", ""); }

    // ---- pages that the model makes ----
    static File appFile(String id) { if (id.equals("a0")) return new File(home, "_trial.html"); JSONArray a = list("apps"); for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).getString("id").equals(id)) return new File(home, a.getJSONObject(i).getString("file")); return null; }
    static JSONObject app(String id) { if (id.equals("a0")) return new JSONObject().put("id", "a0").put("name", "trial").put("file", "_trial.html"); JSONArray a = list("apps"); for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).getString("id").equals(id)) return a.getJSONObject(i); return null; }
    /** A page that is thrown away: its place in the list, and its file. */
    static void forget(String id) { JSONArray a = list("apps"), k = new JSONArray(); File f = null; for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).getString("id").equals(id)) f = new File(home, a.getJSONObject(i).getString("file")); else k.put(a.get(i)); setPref("apps", k); if (f != null && f.isFile() && f.getParentFile().equals(home)) f.delete(); }
    static String url(String id) { JSONObject a = app(id); return "http://127.0.0.1:" + pages + "/" + id + (a != null && a.getString("file").contains("/") ? "/index.html" : ""); }
    /** Shows it out of sight in the window; the page itself plays and says what happened. */
    static JSONObject play(String id) throws Exception {
        if (ears.isEmpty()) return null; String c = UUID.randomUUID().toString(); CompletableFuture<JSONObject> w = new CompletableFuture<>(); checks.put(c, w); emit("check", new JSONObject().put("n", c).put("url", url(id) + "?test&check=" + c).put("wait", 21000));
        try { JSONObject r = w.get(22, TimeUnit.SECONDS); return r.optBoolean("hidden") ? null : r; } catch (TimeoutException e) { return new JSONObject("{\"errors\":[],\"frozen\":true,\"frames\":0}"); } finally { checks.remove(c); }
    }
    static Studio.Place place(final String id, final File at) {
        return new Studio.Place() {
            public void write(String f, String x) throws Exception { Files.writeString(new File(at, new File(f).getName()).toPath(), x); }
            public JSONObject play() throws Exception { return Pc.play(id); }
            public String picture(String name, String what, boolean tile) { return ""; }
            public String about(String name) throws Exception { JSONArray r = Web.search(name + " video game gameplay overview"); StringBuilder b = new StringBuilder(); for (int i = 0; i < Math.min(4, r.length()); i++) b.append(r.getJSONObject(i).getString("snippet")).append('\n'); for (int i = 0; i < Math.min(3, r.length()); i++) try { String x = Research.best(Web.read(r.getJSONObject(i).getString("url")).getString("text"), "gameplay players weapons map building goal win", 1500); if (x.length() > 300) { b.append(x); break; } } catch (IOException ignored) {} return b.toString(); }
            public void changed(String job, JSONArray h) { host.event("changed", new JSONObject().put("line", job).put("diff", h)); }
            public void step(String l) { host.event("agent", new JSONObject().put("n", 0).put("of", 0).put("task", l)); }
            public boolean stopped() { return stopping; }
            public void live(JSONObject d) { host.event("build", d); }
        };
    }
    /** The larger model comes for the game and goes again; the talk goes on with the quick one. */
    private static void larger(boolean on) throws Exception {
        if (!own() || on && Own.larger() == null || !on && !Own.building) return;
        if (on) { host.event("agent", new JSONObject().put("n", 0).put("of", 0).put("task", "מעלה את " + Own.larger().name() + ", שבונה את המשחק")); llm.base = Own.build(); llm.key = Own.key; llm.sides = !Own.building; } else { Own.talk(); llm.base = Own.ensure(); llm.sides = true; }
    }
    /** A new game, planned and written from scratch. */
    static Agent.Result game(JSONObject a) throws Exception {
        String t = str(a, "idea"); final String idea = t.length() < 6 || Studio.another(Research.question) ? Research.question : t; JSONObject was = app(running.optString("game"));
        if (was != null && !Studio.another(idea)) { File d0 = new File(home, was.getString("file")).getParentFile(); String now = slurp(new File(d0, "index.html")), r0; if (Mind.made(now)) for (String f : new String[]{"stage.js", "mend.js"}) Files.copy(new File(www, f).toPath(), new File(d0, f).toPath(), StandardCopyOption.REPLACE_EXISTING); larger(true); try { r0 = new Studio(llm, place(was.getString("id"), d0), level, host).change(Research.question.length() > 6 ? Research.question : idea, now); } finally { larger(false); } emit("app", new JSONObject().put("id", was.getString("id")).put("name", was.getString("name"))); return new Agent.Result(r0); }
        String n = safe(Web.cut(idea, 36)); File d = new File(home, n); for (int i = 2; d.exists(); i++) d = new File(home, n + " " + i); d.mkdirs(); final File at = d;
        final String id = "a" + System.currentTimeMillis(); for (String f : new String[]{"three.js", "stage.js", "mend.js"}) Files.copy(new File(www, f).toPath(), new File(d, f).toPath()); spit(new File(d, "kit.js"), kit());
        setPref("apps", list("apps").put(new JSONObject().put("id", id).put("name", n).put("file", d.getName() + "/index.html").put("ts", System.currentTimeMillis())));
        larger(true); String r, title; try { Studio s = new Studio(llm, place(id, at), level, host); r = s.build(idea); title = s.plan.optString("title", n); if (!r.startsWith("Error")) try { r += prettier(id, at); } catch (Exception e) { log("prettier " + e); } } finally { larger(false); } JSONArray k = list("apps"); for (int i = 0; i < k.length(); i++) if (k.getJSONObject(i).getString("id").equals(id)) k.getJSONObject(i).put("name", title); setPref("apps", k); running.put("game", id);
        emit("app", new JSONObject().put("id", id).put("name", title)); view(new JSONObject().put("k", "app").put("id", id).put("name", title));
        return new Agent.Result(r + " It is open beside the conversation. (Tell the user it is ready, in one or two sentences: what kind of game, what one does in it. No file names.)");
    }
    // ---- small helpers: they see one function, not the whole talk, so they answer in seconds ----
    static volatile Llm helper;
    private static String little(String sys, String ask, int max) throws Exception {
        Llm m = new Llm(); m.base = llm.base; m.key = llm.key; m.model = llm.model; m.sides = true; m.exact = m.one = llm.exact; m.mood = "low"; m.slot = 1; helper = m;
        try { return m.chat(new JSONArray().put(new JSONObject().put("role", "system").put("content", sys)).put(new JSONObject().put("role", "user").put("content", ask)), null, false, 0, false, max, 0, null).text; } finally { helper = null; }
    }
    private static final String FIXER = "You mend JavaScript in a web page. You get mistakes and the functions they are in. Answer only with the functions that must change, each one whole with its name, in one ```js block. Add a missing function or variable when that is the mistake. Change nothing else. No words.";
    private static int wrongs(String s) { int n = 0; for (String l : s.split("\n")) if (l.matches("line \\d+:.*|the page .*")) n++; return n; }
    private static File fileOf(String name) { JSONArray l = list("apps"); for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).optString("name").equalsIgnoreCase(name)) return new File(home, l.getJSONObject(i).getString("file")); return null; }
    private static String idOf(String name) { JSONArray l = list("apps"); for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).optString("name").equalsIgnoreCase(name)) return l.getJSONObject(i).getString("id"); return ""; }
    /** The page was saved with mistakes: a helper mends them at once, before the main talk goes on. What does not get better is taken back. */
    static String heal(String name, String said) {
        String did = ""; for (int k = 0; k < 2 && said.contains("Error: saved") && !stopping && own(); k++) try {
            File f = fileOf(name); if (f == null) break; String h = slurp(f), near = Look.around(h, said); if (near.isEmpty()) break; int was = wrongs(said);
            emit("stage", new JSONObject().put("t", "עוזר קטן מתקן " + (was == 1 ? "שגיאה אחת" : was + " שגיאות"))); String r = little(FIXER, "Mistakes:\n" + Web.cut(said.replaceFirst("(?s)\nFix only.*$", ""), 1500) + "\n\nThe functions:\n" + near, 5000);
            List<String[]> l = new ArrayList<>(); String now = Patch.merge(h, r.contains("```") ? r : "```js\n" + r + "\n```", l); if (now.equals(h) || l.isEmpty()) break; String after = page(name, now); if (wrongs(after) > was) { back(idOf(name)); break; } if (after.contains("was put back")) break; said = after; did = "A helper already mended " + l.size() + " parts of what you wrote. ";
        } catch (Exception e) { log("helper " + e); break; }
        return did + said;
    }
    /** A small wish about a page, without the talk: one look at the map, one at the functions, and it is done. */
    static void tiny(String id, String wish, boolean mistakes) {
        if (busy || !own()) { emit("note", new JSONObject().put("t", "קיו באמצע עבודה, נסה עוד רגע")); return; } busy = true; stopping = false; changed();
        work.submit(() -> { String say = "לא מצאתי מה לשנות. כדאי לכתוב את זה בשיחה."; long t = System.currentTimeMillis(); try {
            JSONObject o = app(id); if (o == null) throw new IOException("אין דף כזה"); File f = new File(home, o.getString("file")); String name = o.getString("name"), h = slurp(f), near; ensure(); emit("stage", new JSONObject().put("t", "מחפש את המקום בקוד"));
            if (mistakes) near = Look.around(h, wish); else { String names = little("You find the place in a page's code that a wish is about. Answer only with 1 to 5 names of functions from the map, with commas. No words.", "The wish: " + wish + "\n\n" + Look.map(h).replaceFirst("(?s)\nTo see code.*$", ""), 60); near = Look.at(h, names.replaceAll("[`\\n]", " ").trim()); }
            String css = mistakes || !wish.matches("(?isu).*(צבע|גודל|כפתור|טקסט|עיצוב|רקע|color|size|button|text).*") ? "" : "\n\nThe style of the page:\n" + Web.cut(h.replaceFirst("(?is)^.*?<style[^>]*>", "").replaceFirst("(?is)</style>.*$", ""), 5000);
            emit("stage", new JSONObject().put("t", mistakes ? "עוזר קטן מתקן" : "עוזר קטן משנה")); String r = little(mistakes ? FIXER : "You change a web page a little. Answer only with the functions or top variables that change, each one whole with its name, in one ```js block, and new style rules in a ```css block when needed. Keep all the rest. Words on the screen stay in the language they are in. No other words.", (mistakes ? "Mistakes while playing:\n" : "The wish: ") + wish + "\n\nThe code there:\n" + near + css, 6000);
            List<String[]> l = new ArrayList<>(); String now = Patch.merge(h, r.contains("```") ? r : "```js\n" + r + "\n```", l); if (!now.equals(h) && !l.isEmpty() && !stopping) { String after = heal(name, page(name, now)); say = after.contains("was put back") ? "השינוי שבר את הדף, אז החזרתי את הקודם" : after.contains("Error: saved") ? "שונה, אבל נשארו שגיאות. אפשר לחזור עם 'גרסה קודמת'" : "בוצע ב-" + Math.max(1, (System.currentTimeMillis() - t) / 1000) + " שניות, " + l.size() + " חלקים"; }
        } catch (Throwable e) { say = stopping ? "נעצר" : "לא הצלחתי: " + e.getMessage(); log("tiny " + e); } finally { emit("note", new JSONObject().put("t", say)); emit("end", new JSONObject()); busy = false; status = ""; changed(); next(); } });
    }
    static String info() {
        com.sun.management.OperatingSystemMXBean os = (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean(); double s = 0; int n = 0; String[] l = slurp(new File(data, "speeds.csv")).split("\n"); for (int i = Math.max(0, l.length - 10); i < l.length; i++) { String[] c = l[i].split(","); if (c.length > 2) { s += Double.parseDouble(c[2]); n++; } }
        return new JSONObject().put("free", Math.round(os.getFreeMemorySize() / 107374182.4) / 10.0).put("all", Math.round(os.getTotalMemorySize() / 1073741824.0)).put("model", Own.title()).put("room", Own.now == null ? 0 : Own.now.ctx).put("avg", n == 0 ? 0 : Math.round(s / n)).put("eyes", Own.see).toString();
    }
    // ---- comparing with the picture the user sent ----
    /** A game or a page that should be there within four minutes, unless a higher effort was chosen. */
    private static volatile boolean quickBuild;
    private static boolean late(int seconds) { return quickBuild && System.currentTimeMillis() - began > seconds * 1000L; }
    private static final java.util.regex.Pattern CHANGE = java.util.regex.Pattern.compile("(?iu)(תתקן|תשפר|תוסיף|תשנה|תוריד|תעשה|תגדיל|תקטין|תחליף|יותר|לא עובד|fix|add|change|make|improve|better)");
    private static volatile int layer;
    private static volatile int rounds; static volatile String measured = "";
    private static String refer() { JSONObject c = running; if (c == null) return ""; JSONArray v = c.optJSONArray("view"); for (int i = v == null ? -1 : v.length() - 1; i >= 0; i--) { JSONArray p = v.getJSONObject(i).optJSONArray("images"); if (p != null && p.length() > 0) return p.getString(p.length() - 1); } return ""; }
    /** What the page looks like while it is being played: the window plays it for six seconds out of sight and takes a photograph. */
    private static volatile String photoOf = "", photo = "";
    static String shot(String id) throws Exception {
        if (photoOf.equals(id) && photo.length() > 500) { photoOf = ""; return photo; } if (ears.isEmpty()) return "";
        String c = UUID.randomUUID().toString(); CompletableFuture<JSONObject> w = new CompletableFuture<>(); checks.put(c, w); emit("check", new JSONObject().put("n", c).put("url", url(id) + "?spot=" + c).put("wait", 19000));
        try { return w.get(20, TimeUnit.SECONDS).optString("photo"); } catch (TimeoutException e) { return ""; } finally { checks.remove(c); }
    }
    /** When the user worked from a picture and the page runs, the model gets both side by side and mends what differs. A set number of times, so that it ends. */
    /** One line of the diary in the conversation: the picture, what worked and what did not. */
    private static void diary(String title, String pic, List<String> good, List<String> bad) { JSONObject v = new JSONObject().put("k", "round").put("t", title).put("img", pic == null ? "" : pic).put("good", new JSONArray(good)).put("bad", new JSONArray(bad)); view(v); emit("card", new JSONObject().put("item", v)); }
    private static List<String> lines(String said, String from) { List<String> l = new ArrayList<>(); int i = said.indexOf(from); if (i >= 0) for (String x : said.substring(i + from.length()).split("\n")) { x = x.trim(); if (x.startsWith("- ")) l.add(x.substring(2)); else if (x.matches("line \\d+:.*|the page .*")) l.add(Web.cut(x, 220)); else if (!l.isEmpty()) break; } return l; }
    static Agent.Result seen(String name, String said) {
        Agent.Result r = seen1(name, said); if (!logged) { List<String> bad = lines(r.text, "problems:"); boolean ok = bad.isEmpty() && !r.text.contains("Error:"); if (ok) bad = lines(r.text, "Checks while it played:"); diary(ok ? "נשמר ורץ" : "נשמר עם שגיאות", photoOf.equals(idOf(name)) ? small(photo) : "", ok ? List.of("נפתח בלי שגיאות") : List.of(), bad); } logged = false; return r;
    }
    private static volatile boolean logged; private static String small(String p) { return p.length() < 400000 ? p : ""; }
    private static Agent.Result seen1(String name, String said) {
        said = heal(name, said); String ref = refer(), id = idOf(name); java.util.regex.Matcher many = java.util.regex.Pattern.compile("(\\d{1,2})\\s*(סיבוב|סבב|rounds?|פעמים)").matcher(Research.question == null ? "" : Research.question); final boolean told = many.find(); int most = told ? Math.max(1, Integer.parseInt(many.group(1))) : 8, extra = told ? most : 1, give = told ? 5 : 2;
        if (ears.isEmpty() || !said.contains("opens without errors") || stopping) return new Agent.Result(said); File f = fileOf(name); if (f == null) return new Agent.Result(said);
        if (late(165)) return new Agent.Result(said.startsWith("Error") && !late(330) ? said : said + "\nThe time is over. Change nothing more, and finish with one sentence to the user.");
        boolean by = !ref.isEmpty() && Own.see; if (by ? most == 0 || rounds >= most || dull >= give : extra == 0 || polished >= extra || !slurp(f).matches("(?s).*(<canvas|K\\.canvas|K\\.three|THREE\\.).*")) {
            if (!by && polished >= 1 && layer == 0 && !late(135) && slurp(f).matches("(?s).*(keydown|K\\.key|K\\.axis|pointer|mousemove).*")) { layer = 1; emit("stage", new JSONObject().put("t", "משפר את השליטה והתחושה")); return new Agent.Result(said + "\nThe look is done. The last layer is the feel. In one call, with only the functions that change: movement that speeds up and slows down instead of jumping from place to place, controls that answer at once, a clear reaction on screen and in sound when something is hit, collected or lost, a difficulty that grows, and the worst of your // LATER notes. Change nothing that the user asked for. Then finish with one sentence."); }
            return new Agent.Result(said); }
        try {
            emit("stage", new JSONObject().put("t", by ? "משווה לתמונה ב-16 ריבועים" : "בודק גרפיקה ב-16 ריבועים")); JSONObject r = squares(id, by ? ref : "", rounds + 1, by ? most : extra); if (r == null || stopping) return new Agent.Result(said); int s = r.optInt("score"); String text = r.optString("text"); { List<String> good = new ArrayList<>(), bad = new ArrayList<>(); good.add("נפתח בלי שגיאות"); JSONArray w = r.optJSONArray("weak"); if (by && rounds > 0 && s > top) good.add("הדמיון עלה מ-" + top + " ל-" + s); if (by && rounds > 0 && s < top) bad.add("הדמיון ירד מ-" + top + " ל-" + s); if (w != null && w.length() > 0) bad.add("ריבועים חלשים: " + String.join(", ", java.util.stream.IntStream.range(0, w.length()).mapToObj(w::optString).toList())); bad.addAll(lines(said, "Checks while it played:")); diary(by ? "סבב " + (rounds + 1) + ": דמיון " + s + "%" : "בדיקת גרפיקה: " + s + " מתוך 100", r.optString("small"), good, bad); logged = true; }
            if (!by) { polished++; if (polished > 1 && s >= 88) return new Agent.Result(said); if (text.isEmpty()) text = "Nothing is broken. Raise it one level: more depth between near and far, richer surfaces, stronger light, a player and foes with finer shapes."; return new Agent.Result(said + "\nThe page was photographed while it was played and cut into 16 squares (A to D from left to right, 1 to 4 from top to bottom). It got " + s + " of 100:\n" + text + "\nMake the picture better there, once, in one create_app call with only the functions that change: richer shapes, K.surface or K.fade instead of one flat colour, light and shadow, small things near and far. The rules of the game and the keys stay as they are. Mend also what the checks above found.", Own.see ? r.optString("img") : null); }
            rounds++; if (rounds > 1 && s < top - 4 && back(id)) { emit("app", new JSONObject().put("id", id).put("name", name)); dull++; return new Agent.Result("That change made the picture less like it (" + s + " instead of " + top + "), so the version before it was put back. Try another way, for one square only, or finish."); }
            if (s < top + 2 && rounds > 1) dull++; else dull = 0; top = Math.max(top, s); boolean end = s >= 95 || rounds >= most || dull >= give; 
            Agent.Result out = new Agent.Result(said + "\nThe picture that was sent is on the left, the page as it is now on the right, both cut into the same 16 squares. The second picture shows the weakest squares large, one under the other.\n" + text + "\nWrite one short Hebrew line with the likeness and what you mend. Then mend the weakest squares in one create_app call with only the functions that change: first the view and the large shapes, then colours and light, then detail." + TAKE + (end ? " This was the last comparison: finish now with one sentence." : ""), r.optString("img")); if (r.optString("near").startsWith("data:")) out.more = r.optString("near"); return out;
        } catch (Exception e) { log("compare " + e); return new Agent.Result(said); }
    }
    /** A game from the workshop: photographed, looked at in 16 squares, and the weak ones are made better. What breaks something is not kept. */
    static String prettier(String id, File at) throws Exception {
        int k = 1; String ref = refer(), did = ""; int was = -1;
        for (int i = 0; i < k && !stopping && !ears.isEmpty(); i++) { emit("stage", new JSONObject().put("t", "בודק גרפיקה ב-16 ריבועים")); JSONObject r = squares(id, ref, i + 1, k); if (r == null || i > 0 && (r.optInt("score") >= 88 || r.optInt("score") <= was)) break; was = r.optInt("score");
            File f = new File(at, "index.html"); String x = new Studio(llm, place(id, at), level, host).change("Make the picture of the game better, and keep every rule, key and number of the game. A photograph of it, cut into 16 squares (A to D from left to right, 1 to 4 from top to bottom), shows: " + (r.optString("text").isEmpty() ? "nothing broken, raise it one level" : r.optString("text")) + "\nWork on what stands in the weak squares: richer shapes, relief instead of flat colour, light against dark, small things near and far." + TAKE, slurp(f)); if (x.startsWith("Error")) break; did = " Its picture was made better after a look at 16 squares."; }
        return did;
    }
    /** What a picture may be used for: its order, light and colours. Who and what is in it stays with whoever made it. */
    private static final String TAKE = " If the picture shows a game, film or brand of somebody else, take from it the layout, the view, the light, the colours and how rich it is, and give the figures, names, signs and logos a look of your own.";
    private static volatile int top, dull, polished;
    static JSONObject squares(String id, String ref, int at, int of) throws Exception {
        String now = shot(id); if (now.isEmpty()) return null; String n = UUID.randomUUID().toString(); CompletableFuture<JSONObject> w = new CompletableFuture<>(); checks.put(n, w);
        try { emit("pair", new JSONObject().put("n", n).put("ref", ref).put("now", now).put("at", at).put("of", of)); JSONObject r = w.get(14, TimeUnit.SECONDS); return r.optString("img").startsWith("data:image/") ? r : null; } finally { checks.remove(n); }
    }
    // ---- earlier versions: an improvement that breaks the page never costs the page ----
    static void keep(String id, File f) { try { if (!f.isFile()) return; File d = new File(data, "old/" + id); d.mkdirs(); Files.copy(f.toPath(), new File(d, System.currentTimeMillis() + ".html").toPath()); File[] l = d.listFiles(); Arrays.sort(l); for (int i = 0; i < l.length - 12; i++) l[i].delete(); } catch (IOException e) { log("keep " + e); } }
    static boolean back(String id) { JSONArray l = list("apps"); for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).getString("id").equals(id)) { File[] o = new File(data, "old/" + id).listFiles(); if (o == null || o.length == 0) return false; Arrays.sort(o); try { Files.copy(o[o.length - 1].toPath(), new File(home, l.getJSONObject(i).getString("file")).toPath(), StandardCopyOption.REPLACE_EXISTING); o[o.length - 1].delete(); return true; } catch (IOException e) { log("back " + e); } } return false; }
    /** Whole functions that arrive take the place of those with their names, so nothing old has to be written. */
    private static String names() { JSONArray l = list("apps"); StringBuilder b = new StringBuilder(); for (int i = Math.max(0, l.length() - 8); i < l.length(); i++) b.append(b.length() == 0 ? "" : ", ").append(l.getJSONObject(i).optString("name")); return b.toString(); }
    static String swap(String name, String code) throws Exception {
        JSONArray a = list("apps"); File f = null; for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("name").equalsIgnoreCase(name)) f = new File(home, a.getJSONObject(i).getString("file"));
        if (f != null && f.isFile() && !f.getParentFile().equals(home)) { String id = idOf(name), h0 = slurp(f), h1 = Patch.merge(h0, "```js\n" + code.trim().replaceAll("(?s)^```\\w*\\n|\\n?```$", "") + "\n```", new ArrayList<>()); if (h1.equals(h0)) throw new Exception("nothing in the code was changed by this"); keep(id, f); spit(f, h1); fresh(f); JSONObject p = play(id); JSONArray e = p == null ? null : p.optJSONArray("errors"); emit("app", new JSONObject().put("id", id).put("name", name)); return e == null || e.length() == 0 ? "Saved and opens without errors." + (p != null && p.optJSONArray("notes") != null && p.getJSONArray("notes").length() > 0 ? "\nChecks while it played: " + p.getJSONArray("notes") : "") : "Error: saved, but it has problems:\n" + Web.cut(e.toString(), 1200); }
        if (f == null || !f.isFile()) throw new Exception(new File(home, name.replaceAll("[\\\\/:*?\"<>|]", "")).isDirectory() ? name + " is a game made with the tool game. Change it with the tool game, not with create_app" : "there is no saved page named " + name + ". The saved ones: " + names()); List<String[]> l = new ArrayList<>(); String was = slurp(f), now = Patch.merge(was, "```js\n" + code.trim().replaceAll("(?s)^```\\w*\\n|\\n?```$", "") + "\n```", l);
        if (now.equals(was)) throw new Exception("nothing was changed. Send whole functions with the names they have in the page, or use find and put."); return "Changed " + l.size() + " parts. " + page(name, now);
    }
    static String patch(String name, String find, String put) throws Exception { JSONArray a = list("apps"); File f = null; for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("name").equalsIgnoreCase(name) || a.length() == 1) { if (a.getJSONObject(i).getString("file").contains("/")) throw new Exception("this is a game: change it with the tool game, idea = what to change"); f = new File(home, a.getJSONObject(i).getString("file")); } if (f == null || !f.isFile()) throw new Exception("there is no saved page named " + name + ". Send the whole page as html."); return page(name, Patch.edit(slurp(f), find, put)); }
    static final Map<String, CompletableFuture<JSONObject>> checks = new ConcurrentHashMap<>();
    /** What a page of the model needs to open here: its helpers beside it, and no second copy of them. */
    private static String ready(String html) throws Exception {
        html = html.replaceAll("(?is)<script[^>]*src=[\"'][^\"']*/(k|kit)(\\.min)?\\.js[^>]*>\\s*</script>", ""); // the helpers are here already, there is no such address
        { StringBuilder js = new StringBuilder(); java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?is)<script[^>]*>(.*?)</script>").matcher(html); int tags = 0; while (m.find()) { tags++; js.append(m.group(1).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "").trim()); } if (tags > 0 && js.length() < 40 && html.matches("(?is).*(placeholder|<canvas|todo|coming soon).*")) throw new Exception("this page is empty: it has no code in it, so nothing was saved. Write the whole page now in one create_app call, with every function complete. K and THREE are loaded by themselves, without a script src"); }
        html = html.replaceAll("(?m)^\\s*(const|let|var)\\s+K\\s*=\\s*(window\\.K\\s*(\\|\\|\\s*(\\(window\\.K\\s*=\\s*)?\\{\\s*\\}\\)?)?|\\{\\s*\\})\\s*;?[ \\t]*$", "").replaceAll("(?m)^\\s*window\\.K\\s*=\\s*(K|window\\.K\\s*\\|\\|\\s*\\{\\s*\\})\\s*;?[ \\t]*$", "");
        html = Specs.straight(html); if (!html.toLowerCase().contains("charset")) html = html.toLowerCase().startsWith("<!doctype html>") ? html.substring(0, 15) + "<meta charset=utf-8>" + html.substring(15) : "<!doctype html><meta charset=utf-8>" + html;
        if (html.contains("THREE.")) { // the 3D library stands beside the page, so that it works without the internet and in any browser
            html = html.replaceAll("(?is)<script[^>]*src=[^>]*three[^>]*>\\s*</script>", "").replaceAll("(?is)<script[^>]*type=[\"']?importmap[^>]*>.*?</script>", "").replaceAll("(?m)^\\s*import .*three.*$", "").replaceAll("(?i)<script type=[\"']module[\"']>", "<script>");
            int s = html.toLowerCase().indexOf("<script"); html = s < 0 ? html : html.substring(0, s) + "<script src=\"three.js\"></script>" + html.substring(s); spit(new File(home, "three.js"), three());
        }
        if (html.matches("(?s).*\\bK\\.[a-z]\\w*.*") && !html.contains("kit.js") && !html.matches("(?s).*\\b(const|let|var|function|class)\\s+K\\b.*")) { int s = html.toLowerCase().indexOf("<script"); html = s < 0 ? html : html.substring(0, s) + "<script src=\"kit.js\"></script>" + html.substring(s); }
        if (html.contains("kit.js")) spit(new File(home, "kit.js"), kit());
        return html;
    }
    /** A page that is only a test: opened out of sight, played, photographed and marked from 0 to 100 by programs. */
    private static final ConcurrentHashMap<String, Integer> unseen = new ConcurrentHashMap<>();
    /** No window was in sight: it says so and waits, instead of marking a page that nobody saw. */
    static synchronized JSONObject trial(String html) throws Exception { for (int i = 0; ; i++) { JSONObject r = trial1(html); if (!r.optBoolean("hidden")) return r; if (i > 20 || stopping || Learn.halt) throw new InterruptedIOException(); emit("stage", new JSONObject().put("t", "כדי לבדוק משחק, החלון של קיו צריך להיות פתוח על המסך")); Thread.sleep(8000); } }
    private static JSONObject trial1(String html) throws Exception {
        try { html = ready(html); } catch (Exception e) { return new JSONObject().put("score", 0).put("text", String.valueOf(e.getMessage())); } Files.writeString(new File(home, "_trial.html").toPath(), html); photoOf = ""; emit("stage", new JSONObject().put("t", "מריץ ומחפש שגיאות"));
        String c = UUID.randomUUID().toString(); CompletableFuture<JSONObject> w = new CompletableFuture<>(); checks.put(c, w); emit("check", new JSONObject().put("n", c).put("url", url("a0") + "?check=" + c)); StringBuilder t = new StringBuilder(); double cost = 0; String[] own = html.split("\n", -1);
        try { JSONObject r = w.get(20, TimeUnit.SECONDS); if (r.optBoolean("hidden")) return r; JSONArray l = r.optJSONArray("errors") == null ? new JSONArray() : r.getJSONArray("errors"); for (int i = 0; i < Math.min(4, l.length()); i++) { int n = l.getJSONObject(i).optInt("line"); t.append("- mistake: ").append(Web.cut(l.getJSONObject(i).optString("text"), 160)).append(n > 0 && n <= own.length ? " at: " + Web.cut(own[n - 1].trim(), 120) : "").append('\n'); cost += 25; } if (r.optInt("shown") == 0) return new JSONObject().put("score", 0).put("text", "the page is empty"); JSONArray q = r.optJSONArray("found"); for (int i = 0; q != null && i < Math.min(6, q.length()); i++) { t.append("- ").append(Web.cut(q.optString(i), 220)).append('\n'); cost += 4; } photo = r.optString("photo"); photoOf = "a0"; }
        catch (TimeoutException x) { return new JSONObject().put("score", 0).put("text", "the page froze"); } finally { checks.remove(c); }
        String pic = ""; double look = 40; try { JSONObject q = squares("a0", "", 1, 1); if (q != null) { look = q.optDouble("score", 40); pic = q.optString("small"); t.append(q.optString("text")); } } catch (TimeoutException ignored) {} return new JSONObject().put("score", Math.max(0, look - cost)).put("text", t.toString()).put("pic", pic);
    }
    static String page(String name, String html) throws Exception { return page(name, html, true); }
    static String page(String name, String html, boolean test) throws Exception {
        if (name.isEmpty()) throw new Exception("name is missing");
        if (!html.contains("<") || html.length() < 80) throw new Exception("html must be a complete page");
        html = ready(html);
        JSONArray a = list("apps"), k = new JSONArray(); String id = "a" + System.currentTimeMillis(), file = safe(name) + ".html";
        for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("name").equalsIgnoreCase(name)) { id = a.getJSONObject(i).getString("id"); file = a.getJSONObject(i).getString("file"); } else k.put(a.get(i));
        File f = new File(home, file); if (f.isFile() && slurp(f).equals(html)) throw new Exception("this is exactly the page that already failed. Change the lines that are wrong: call create_app with name, find and put.");
        boolean had = f.isFile(); keep(id, f); Files.writeString(f.toPath(), html); setPref("apps", k.put(new JSONObject().put("id", id).put("name", name).put("file", file).put("ts", System.currentTimeMillis())));
        emit("app", new JSONObject().put("id", id).put("name", name)); view(new JSONObject().put("k", "app").put("id", id).put("name", name)); emit("stage", new JSONObject().put("t", "מריץ ומחפש שגיאות"));
        if (!test) return "Saved."; if (ears.isEmpty()) return "Saved. It was not checked, because the window is closed.";
        String c = UUID.randomUUID().toString(); CompletableFuture<JSONObject> w = new CompletableFuture<>(); checks.put(c, w); emit("check", new JSONObject().put("n", c).put("url", "http://127.0.0.1:" + pages + "/" + id + "?check=" + c)); JSONObject r;
        StringBuilder found = new StringBuilder(); List<String> e = new ArrayList<>(); String[] own = html.split("\n", -1);
        try { r = w.get(20, TimeUnit.SECONDS); JSONArray l = r.getJSONArray("errors"); for (int i = 0; i < Math.min(6, l.length()); i++) { int n = l.getJSONObject(i).optInt("line"); String t = l.getJSONObject(i).optString("text"), line = "line " + n + ": " + Web.cut(t, 200) + (n > 0 && n <= own.length ? "   the code there: " + Web.cut(own[n - 1].trim(), 160) : ""); if (!e.contains(line)) e.add(line); } if (e.isEmpty() && r.optInt("shown") == 0) e.add("the page is empty"); photo = r.optString("photo"); photoOf = id; JSONArray q = r.optJSONArray("found"); for (int i = 0; q != null && i < Math.min(8, q.length()); i++) found.append("\n- ").append(Web.cut(q.optString(i), 260)); }
        catch (TimeoutException x) { e.add("the page froze"); } finally { checks.remove(c); }
        if (had && (e.contains("the page froze") || e.contains("the page is empty") || e.toString().contains("SyntaxError")) && back(id)) { emit("app", new JSONObject().put("id", id).put("name", name)); return "Error: this change broke the page, so the version before it was put back and works. Nothing of the change was kept:\n" + String.join("\n", e) + "\nSend the same change again without the mistake."; }
        return e.isEmpty() ? "Saved and opens without errors. It is open beside the conversation, and saved in Documents/Qiu." + (found.length() == 0 || polished > 1 ? "" : "\nChecks while it played:" + found) : "Error: saved, but it has problems:\n" + String.join("\n", e) + "\nFix only what is wrong. Do not write the whole page again: call create_app with the same name, find = the exact lines to change, put = the new lines.";
    }
    /** While the user plays: mistakes, pictures a second, stop and sound. On one line, so that line numbers stay. */
    static final String LIVE = "<script>(function(){if(parent==window)return;var P=parent,R=window.requestAnimationFrame.bind(window),held=false,Q=[],n=0,A=[];function s(o){o.qiuLive=1;P.postMessage(o,'*')}var V=1,b0=0,v0=0,N0=performance.now.bind(performance);function T(t){return v0+(t-b0)*V}performance.now=function(){return T(N0())};['log','warn','error'].forEach(function(k){var f=console[k];console[k]=function(){try{s({log:k+': '+[].slice.call(arguments).map(String).join(' ').slice(0,300)})}catch(e){}f.apply(console,arguments)}});addEventListener('pointermove',function(e){var c=e.target;if(c&&c.tagName=='CANVAS'){var r=c.getBoundingClientRect();s({at:Math.round(e.clientX-r.left)+', '+Math.round(e.clientY-r.top)})}});addEventListener('keydown',function(e){if(e.altKey&&!e.ctrlKey&&/^Key|Period|Digit/.test(e.code)){e.preventDefault();s({key:e.code})}},true);addEventListener('error',function(e){if(e.message)s({text:e.message+' (line '+e.lineno+')'})});addEventListener('unhandledrejection',function(e){s({text:String(e.reason&&e.reason.message||e.reason)})});window.requestAnimationFrame=function(f){if(held){Q.push(f);return 0}return R(function(t){f(T(t))})};(function c(){n++;R(c)})();setInterval(function(){s({fps:n});n=0},1000);var C=window.AudioContext;if(C)window.AudioContext=function(o){var c=new C(o);A.push(c);return c};addEventListener('message',function(e){var d=e.data&&e.data.qiuDo;if(d=='pause')held=true;if(d=='play'){held=false;Q.splice(0).forEach(function(f){R(function(t){f(T(t))})})}if(d=='step'){var z=Q.splice(0);R(function(t){z.forEach(function(f){f(T(t))})})}if(d&&d.speed){var t0=N0();v0=T(t0);b0=t0;V=d.speed}if(d=='clear'){try{localStorage.clear()}catch(x){}location.reload()}if(d=='pic'){var c=[].slice.call(document.querySelectorAll('canvas')).sort(function(a,b){return b.width*b.height-a.width*a.height})[0];if(c)R(function(){R(function(){try{s({pic:c.toDataURL('image/jpeg',.92)})}catch(x){}})})}if(d=='mute'||d=='sound')A.forEach(function(c){d=='mute'?c.suspend():c.resume()})})})()</script>";
    static final String SPY = "<script>(function(){var E=[],P=parent,L={};try{for(var i=0;i<localStorage.length;i++)L[localStorage.key(i)]=localStorage.getItem(localStorage.key(i))}catch(e){}window.alert=function(){};window.confirm=function(){return true};window.prompt=function(){return null};window.open=function(){return null};function poke(){var B=[].slice.call(document.querySelectorAll('button')).filter(function(b){return b.offsetWidth&&!b.disabled}).slice(0,document.querySelector('.cover')?1:4);B.forEach(function(b){b.click()});['ArrowRight','ArrowLeft','ArrowUp','ArrowDown',' ','w','a','s','d','Enter'].forEach(function(k,i){setTimeout(function(){var o={key:k,code:k==' '?'Space':k.length==1?'Key'+k.toUpperCase():k,bubbles:true,cancelable:true},t=document.body;t.dispatchEvent(new KeyboardEvent('keydown',o));setTimeout(function(){t.dispatchEvent(new KeyboardEvent('keyup',o))},90)},i*130)});var c=document.querySelector('canvas');if(c){var r=c.getBoundingClientRect();[.3,.5,.7].forEach(function(x,i){setTimeout(function(){var o={clientX:r.left+r.width*x,clientY:r.top+r.height*.6,bubbles:true,cancelable:true,button:0};['mousedown','mousemove','mouseup','click'].forEach(function(n){c.dispatchEvent(new MouseEvent(n,o))})},200+i*250)})}}function a(l,t){if(E.length<8&&!E.some(function(e){return e.line==l&&e.text==String(t)}))E.push({line:l,text:String(t)})}addEventListener('error',function(e){if(e.message)a(e.lineno,e.message);else if(e.target&&e.target.src)a(0,'did not load: '+e.target.src)},true);addEventListener('unhandledrejection',function(e){a(0,e.reason&&e.reason.message||e.reason)});addEventListener('load',function(){if(window.Tools)Tools.watch();setTimeout(poke,500);setTimeout(poke,2600);setTimeout(function(){try{localStorage.clear();for(var k in L)localStorage.setItem(k,L[k])}catch(e){}var b=document.body;var F=[];try{if(window.Tools)F=Tools.audit().concat(Tools.lint(document.documentElement.outerHTML)).slice(0,8)}catch(e){}P.postMessage({qiu:'checked',n:'@N@',errors:E,found:F,photo:window.PH||'',shown:b?b.innerText.length+document.querySelectorAll('canvas,button,input,svg,img').length:0},'*')},6000);setTimeout(function(){if(window.Tools)Tools.photo().then(function(u){window.PH=u})},4700)})})()</script>";
    static File edge() { for (String q : new String[]{"Google/Chrome/Application/chrome.exe", "Microsoft/Edge/Application/msedge.exe"}) for (String p : new String[]{"ProgramFiles", "ProgramFiles(x86)", "LOCALAPPDATA"}) { String r = System.getenv(p); if (r != null && new File(r, q).isFile()) return new File(r, q); } return null; }
    /** The helpers, together with the light and lens that the games of the stage have too. */
static String kit() throws IOException { return slurp(new File(www, "kit.js")) + "\n" + slurp(new File(www, "more.js")) + "\n" + Learn.code() + "\n" + light(); }
    /** The tools of the window, in one line, so that the lines of the page keep their numbers. */
    static final String LOOK = "<script src=\"/tools.js\"></script>";
    static String three() throws IOException { return slurp(new File(www, "three.js")) + "\n" + light() + "\nGfx.wrap();\n"; }
    private static String light() throws IOException { String s = slurp(new File(www, "stage.js")); int a = s.indexOf("/*gfx-start*/"), b = s.indexOf("/*gfx-end*/"); return a < 0 || b < a ? "" : s.substring(a, b); }
    /** An older game gets the newest engine files; its own code stays as it is. */
    static void fresh(File page) { try { if (page != null && page.getParentFile().equals(home)) { String h = slurp(page); if (h.contains("three.js")) spit(new File(home, "three.js"), three()); if (h.contains("kit.js")) spit(new File(home, "kit.js"), kit()); } if (page != null && page.getName().equals("index.html") && Mind.made(slurp(page))) for (String f : new String[]{"stage.js", "mend.js"}) Files.copy(new File(www, f).toPath(), new File(page.getParentFile(), f).toPath(), StandardCopyOption.REPLACE_EXISTING); if (page != null && page.getName().equals("index.html") && Mind.made(slurp(page))) spit(new File(page.getParentFile(), "kit.js"), kit()); } catch (IOException e) { log("fresh " + e); } }
    static void browser(String u) throws IOException { if (File.separatorChar == '\\') new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", u).start(); else log("open " + u); }
    static Agent.Result document(String name, String html) throws Exception {
        File e = edge(), f = new File(home, safe(name) + ".pdf"), h = File.createTempFile("qiu", ".html"); if (e == null) throw new Exception("no browser on this computer can make a PDF");
        Files.writeString(h.toPath(), "<!doctype html><html dir=rtl><meta charset=utf-8><style>body{font-family:'Segoe UI',Arial,sans-serif;line-height:1.5;margin:24px}table{border-collapse:collapse;width:100%}td,th{border:1px solid #ccc;padding:6px 9px;text-align:right}</style>" + html.replaceAll("(?is)<script.*?</script>", ""));
        Process p = new ProcessBuilder(e.getPath(), "--headless", "--disable-gpu", "--no-pdf-header-footer", "--user-data-dir=" + new File(data, "print").getPath(), "--print-to-pdf=" + f.getPath(), h.toURI().toString()).redirectErrorStream(true).redirectOutput(new File(data, "print.log")).start();
        p.waitFor(40, TimeUnit.SECONDS); h.delete(); if (!f.isFile() || f.length() < 500) throw new Exception("the PDF was not made"); view(card(f)); emit("card", new JSONObject().put("item", card(f))); return new Agent.Result("Done. The PDF is in Documents/Qiu as " + f.getName() + " and the user has a button to open it.");
    }

    // ---- what the screen asks for ----
    static String call(String n, JSONArray a) throws Exception {
        switch (n) {
            case "state": return state().toString();
            case "chat": return (running != null && running.optString("id").equals(chat.optString("id")) ? running : chat).toString();
            case "chats": return history("").toString(); case "seek": return history(a.getString(0)).toString();
            case "open": { String id = a.getString(0); if (id.matches("[a-z0-9]+")) chat = running != null && running.optString("id").equals(id) ? running : new JSONObject(slurp(new File(chats(), id + ".json"))); return ""; }
            case "fresh": chat = fresh(); return "";
            case "drop": { String id = a.getString(0); if (id.matches("[a-z0-9]+")) { new File(chats(), id + ".json").delete(); if (chat.optString("id").equals(id)) chat = fresh(); } return ""; }
            case "name": case "pin": { String id = a.getString(0); if (!id.matches("[a-z0-9]+")) return ""; File f = new File(chats(), id + ".json"); JSONObject j = chat.optString("id").equals(id) ? chat : new JSONObject(slurp(f)); j.put(n.equals("pin") ? "pin" : "title", a.get(1)); spit(f, j.toString()); return ""; }
            case "send": { JSONArray im = new JSONArray(a.optString(1, "[]").isEmpty() ? "[]" : a.optString(1, "[]")); List<String> l = new ArrayList<>(); List<String> z = new ArrayList<>(); for (int i = 0; i < im.length(); i++) if (im.getString(i).startsWith("part:")) z.add(im.getString(i).substring(5)); else l.add(im.getString(i)); if (!busy) parts = z; else late = z; send(a.getString(0), l, a.optString(2, "auto").equals("duo") ? "max" : a.optString(2, "auto")); return ""; }
            case "measured": measured = Web.cut(a.getString(0), 2500); return ""; case "ext": return new JSONObject().put("text", Ext.text()).put("state", Ext.state()).toString(); case "extSave": return Ext.save(a.getString(0));
            case "grade": { final String id = a.getString(0); final boolean mend = a.length() > 1 && Boolean.TRUE.equals(a.opt(1)); final JSONObject o = app(id); if (o == null) return ""; if (busy) { emit("note", new JSONObject().put("t", "קיו באמצע עבודה, נסה עוד רגע")); return ""; } emit("note", new JSONObject().put("t", "מצלם ובודק 16 ריבועים"));
                new Thread(() -> { try { JSONObject r = squares(id, refer(), 1, 1); if (r == null) emit("note", new JSONObject().put("t", "הצילום לא הצליח")); else if (mend && r.optInt("score") < 92 && !r.optString("text").isEmpty()) tiny(id, "Make the picture better in the weak squares and keep all the rules. A photograph cut into 16 squares (A to D from left to right, 1 to 4 from top to bottom) shows: " + r.optString("text") + TAKE, false); else emit("note", new JSONObject().put("t", "ציון " + r.optInt("score") + (r.optString("text").isEmpty() ? ", לא נמצא מה לתקן" : ""))); } catch (Exception e) { log("grade " + e); emit("note", new JSONObject().put("t", "הבדיקה לא הצליחה")); } }).start(); return ""; }
            case "tiny": tiny(a.getString(0), Web.cut(a.getString(1), 3000), a.length() > 2 && Boolean.TRUE.equals(a.opt(2))); return "";
            case "info": return info();
            case "air": { Air.look(); return ""; }
            case "airNow": return Air.last;
            case "airClose": return Air.close(a.getString(0));
            case "mapOf": { File f = appFile(a.getString(0)); if (f == null) return "[]"; String h = slurp(f); JSONArray o = new JSONArray(); for (Look.Part p : Look.parts(h)) o.put(new JSONObject().put("n", p.name()).put("l", Look.line(h, p.from()))); return o.toString(); }
            case "saveSource": { File f = appFile(a.getString(0)); if (f != null && a.getString(1).length() > 80) { keep(a.getString(0), f); Files.writeString(f.toPath(), a.getString(1)); emit("note", new JSONObject().put("t", "נשמר")); emit("app", new JSONObject().put("id", a.getString(0)).put("name", app(a.getString(0)).getString("name"))); } return ""; }
            case "twin": { JSONObject o = app(a.getString(0)); if (o != null && !o.getString("file").contains("/")) { String id = "a" + System.currentTimeMillis(), nm = o.getString("name") + " 2", file = safe(nm) + "-" + id.substring(9) + ".html"; Files.copy(new File(home, o.getString("file")).toPath(), new File(home, file).toPath()); setPref("apps", list("apps").put(new JSONObject().put("id", id).put("name", nm).put("file", file).put("ts", System.currentTimeMillis()))); emit("note", new JSONObject().put("t", "נוצר עותק: " + nm)); emit("app", new JSONObject().put("id", id).put("name", nm)); } return ""; }
            case "learn": learn(0); return ""; case "exam": learn(1); return ""; case "freely": Free.once = false; learn(2); return ""; case "freeNow": return Free.state(); case "freeFiles": return Free.look(""); case "freeFile": return Free.look(a.getString(0)); case "freeOpen": { File d = Free.home != null && Free.home.isDirectory() ? Free.home : new File(Room.dir(), "free"); if (d.isDirectory()) new ProcessBuilder("explorer.exe", d.getPath()).start(); return ""; } case "ownAsk": ownAsk(a.getString(0), a.optJSONArray(1), a.optString(2, "auto")); return ""; case "ownSlim": setPref("ownSlim", a.getBoolean(0)); return ""; case "ownDark": setPref("ownDark", a.getBoolean(0)); return ""; case "ownReady": { Env.ready(); JSONObject o = new JSONObject(); if (prefs.has("ownDark")) o.put("dark", prefs.getBoolean("ownDark")); o.put("slim", flag("ownSlim", false)); return o.toString(); } case "ownNew": new Thread(() -> { synchronized (ownTalk) { while (ownTalk.length() > 0) ownTalk.remove(0); } }).start(); return "";
            case "ownChats": { JSONArray l = new JSONArray(); File[] f = new File(data, "own").listFiles((d, q) -> q.endsWith(".json")); if (f != null) { Arrays.sort(f, (x, y) -> Long.compare(y.lastModified(), x.lastModified())); for (int i = 0; i < Math.min(60, f.length); i++) try { l.put(new JSONObject().put("id", f[i].getName().replace(".json", "")).put("t", new JSONObject(slurp(f[i])).optString("title")).put("ts", f[i].lastModified())); } catch (Exception ignored) {} } return l.toString(); }
            case "ownSave": { String id = a.getString(0); if (!id.matches("\\d{6,16}")) return ""; File d = new File(data, "own"); d.mkdirs(); spit(new File(d, id + ".json"), new JSONObject().put("title", Web.cut(a.optString(1), 60)).put("talk", a.getJSONArray(2)).toString()); return ""; }
            case "ownOpen": { String id = a.getString(0); if (!id.matches("\\d{6,16}")) return ""; JSONObject o = new JSONObject(slurp(new File(new File(data, "own"), id + ".json"))); JSONArray t = o.getJSONArray("talk"), m = new JSONArray(); for (int i = Math.max(0, t.length() - 16); i < t.length(); i++) m.put(new JSONObject().put("role", t.getJSONObject(i).optBoolean("me") ? "user" : "assistant").put("content", t.getJSONObject(i).optString("t"))); new Thread(() -> { synchronized (ownTalk) { while (ownTalk.length() > 0) ownTalk.remove(0); for (int i = 0; i < m.length(); i++) ownTalk.put(m.get(i)); } }).start(); return o.toString(); }
            case "galAll": return Gal.all(); case "galOne": return Gal.one(a.getString(0)); case "galAdd": return Gal.add(a.getJSONObject(0)); case "galDrop": return Gal.drop(a.getString(0));
            case "ownDrop": if (a.getString(0).matches("\\d{6,16}")) new File(new File(data, "own"), a.getString(0) + ".json").delete(); return "";
            case "freeDiff": return Free.diff(a.getInt(0), a.getString(1)); case "ownWindow": ownWindow(); return ""; case "ownLeave": log("a newer version takes over"); Learn.stop(); stopping = true; new Thread(() -> { try { if (ownW != null) ownW.destroy(); Thread.sleep(1500); } catch (InterruptedException ignored) {} System.exit(0); }).start(); return ""; case "wish": setPref("wish", Web.cut(a.getString(0), 400)); return ""; case "exams": return Exam.past(); case "learned": return Learn.state(); case "unlearn": Learn.drop(a.getInt(0)); return ""; case "unhelp": Learn.dropHelper(a.getInt(0)); return ""; case "stop": stopping = true; Learn.stop(); Room.stop(); { Llm h = helper; if (h != null) h.cancel(); } queue.clear(); agent.stop(); Team.stop(); Studio.stop(); { CompletableFuture<Boolean> f = approval; if (f != null) f.complete(false); CompletableFuture<String> q = question; if (q != null) q.complete("(stopped)"); } return "";
            case "approve": { CompletableFuture<Boolean> f = approval; if (f != null) f.complete(a.getBoolean(0)); return ""; } case "answer": { CompletableFuture<String> f = question; if (f != null) f.complete(a.getString(0)); return ""; }
            case "set": if (a.getString(0).matches("q_(accel|ctx|think|temp|eyes|room|cmp|polish|model)") && a.getString(1).matches("[a-z0-9.]{1,8}")) { String k = a.getString(0); setPref(k, a.getString(1)); tune(); if (k.equals("q_model")) { Own.slow = false; if (a.getString(1).equals("fast") && !Own.hasQuick()) emit("note", new JSONObject().put("t", "הקבצים של Ornith 9B לא במחשב")); } if (k.matches("q_(accel|ctx|eyes|room|model)") && !busy) { new Thread(() -> { synchronized (Own.class) { Own.want = false; Own.kill(); } engine = "OFF"; warm(); }).start(); } changed(); return ""; }
                if (a.getString(0).matches("level|about|tone")) { setPref(a.getString(0), a.get(1)); changed(); } return "";
            case "flag": if (a.getString(0).matches("auto|ideas|ownEnv")) { setPref(a.getString(0), a.getBoolean(1)); changed(); } return "";
            case "forget": { JSONArray m = list("memory"); m.remove(a.getInt(0)); setPref("memory", m); changed(); return ""; }
            case "useLocal": if (busy) return ""; setPref("model", a.getString(0)); engine = "OFF"; if (own() && !Own.ready()) Own.fetch(); warm(); changed(); return "";
            case "source": { File f = appFile(a.getString(0)); return f == null ? "" : slurp(f); }
            case "download": Own.fetch(); return ""; case "pause": Own.stop = true; return "";
            case "wake": warm(); return "";
            case "tuneUp": if (busy || starting || !own() || !Own.qwen() || Own.newer() == null) { emit("note", new JSONObject().put("t", "אי אפשר לכייל עכשיו, קיו עסוק")); return ""; } busy = true; stopping = false; work.submit(() -> { try { Own.tuneUp(); } catch (Throwable e) { log("tune " + e); } finally { busy = false; status = ""; engine = "OFF"; changed(); warm(); } }); return "";
            case "undo": { String id = a.getString(0); if (busy) emit("note", new JSONObject().put("t", "קיו באמצע עבודה")); else if (back(id)) { emit("note", new JSONObject().put("t", "חזרתי לגרסה הקודמת")); emit("app", new JSONObject().put("id", id).put("name", app(id) == null ? "" : app(id).getString("name"))); } else emit("note", new JSONObject().put("t", "אין גרסה קודמת")); return ""; }
            case "eyes": if (own() && Own.qwen() && !Own.see) new Thread(() -> { try { Own.look(true); } catch (Exception e) { log("eyes: " + e); } warm(); }).start(); return "";
            case "appUrl": return url(a.getString(0));
            case "appOut": { File f = appFile(a.getString(0)); fresh(f); if (f != null) browser(f.toURI().toString()); return ""; }
            case "appDel": { JSONArray m = list("apps"), k = new JSONArray(); for (int i = 0; i < m.length(); i++) if (!m.getJSONObject(i).getString("id").equals(a.getString(0))) k.put(m.get(i)); setPref("apps", k); changed(); return ""; } // the file itself stays in Documents/Qiu
            case "openFile": { File f = new File(a.getString(0)); if (f.getCanonicalPath().startsWith(home.getCanonicalPath() + File.separator) && f.getName().matches("(?i).*\\.(pdf|txt|md|csv|json|html)")) browser(f.toURI().toString()); return ""; }
            case "linkOpen": try { link.start(); link.open = System.currentTimeMillis() + 180000; return ""; } catch (IOException e) { return "לא הצלחתי לפתוח את החיבור: " + e.getMessage(); }
            case "linkCode": { // for a phone that is anywhere: a picture code with the web address and a secret that works once
                JSONObject o = new JSONObject().put("start", startsWith()).put("road", flag("road", true)); if (!flag("road", true)) return o.toString(); want = System.currentTimeMillis() + 900000; way(); if (!road.online) return o.put("error", road.error).toString();
                if (link.ticket == null || System.currentTimeMillis() > link.till - 60000) { link.ticket = Link.random(32); link.till = System.currentTimeMillis() + 600000; } return o.put("url", "qiu://link?n=" + road.id + "&k=" + Link.hex(link.ticket)).toString(); }
            case "roadUse": setPref("road", a.getBoolean(0)); if (a.getBoolean(0)) way(); else { link.ticket = null; road.kill(); } return "";
            case "startUse": return startWith(a.getBoolean(0));
            case "linkSame": { CompletableFuture<Boolean> f = sameNumber; if (f != null) f.complete(a.getBoolean(0)); return ""; }
            case "phones": { JSONArray o = new JSONArray(), l = list("phones"); for (int i = 0; i < l.length(); i++) o.put(new JSONObject().put("id", l.getJSONObject(i).getString("id")).put("name", l.getJSONObject(i).optString("name"))); return o.toString(); }
            case "phoneDrop": { JSONArray l = list("phones"), left = new JSONArray(); for (int i = 0; i < l.length(); i++) if (!l.getJSONObject(i).getString("id").equals(a.getString(0))) left.put(l.get(i)); setPref("phones", left); return ""; }
            case "problems": return new JSONArray(Problems.all()).toString(); case "problemsClear": Problems.clear(); return "";
            case "problemsFile": { File f = Problems.open; f.mkdirs(); if (!new File(f, "הבעיות של קיו.md").isFile()) Files.writeString(new File(f, "הבעיות של קיו.md").toPath(), Problems.readable()); if (File.separatorChar == '\\') new ProcessBuilder("explorer", f.getPath()).start(); return ""; }
            case "folder": if (File.separatorChar == '\\') new ProcessBuilder("explorer", home.getPath()).start(); return "";
            case "link": if (a.getString(0).matches("(?i)^https?://.*")) browser(a.getString(0)); return "";
            case "checked": { CompletableFuture<JSONObject> f = checks.get(a.getString(0)); if (f != null) { JSONObject r = new JSONObject(a.getString(1)); /* a window that is out of sight cannot look; another one may */ if (r.optBoolean("hidden") && unseen.merge(a.getString(0), 1, Integer::sum) < ears.size() - away.size()) return ""; f.complete(r); } return ""; }
            case "skills": case "lessons": case "projects": case "acts": return "[]";
            default: return "";
        }
    }
    static void reply(HttpExchange x, int code, String type, byte[] b) throws IOException { x.getResponseHeaders().set("Content-Type", type); x.getResponseHeaders().set("Cache-Control", "no-store"); x.getResponseHeaders().set("X-Content-Type-Options", "nosniff"); x.sendResponseHeaders(code, b.length == 0 ? -1 : b.length); if (b.length > 0) x.getResponseBody().write(b); x.close(); }
    static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    /** Another site open in the browser must not reach this program: the address has to be this one, and the key has to be right. */
    static boolean ours(HttpExchange x, int port) { return ("127.0.0.1:" + port).equals(x.getRequestHeaders().getFirst("Host")); }
    static String type(String n) { return n.endsWith(".webm") ? "video/webm" : n.endsWith(".js") ? "text/javascript; charset=utf-8" : n.endsWith(".css") ? "text/css; charset=utf-8" : n.endsWith(".html") ? "text/html; charset=utf-8" : n.endsWith(".woff2") ? "font/woff2" : n.endsWith(".png") ? "image/png" : n.endsWith(".svg") ? "image/svg+xml" : "application/octet-stream"; }

    static volatile CompletableFuture<Boolean> sameNumber; static volatile long phoneAt = System.currentTimeMillis(), askedAt;
    /** The phone uses the engine of this computer. See Link: only after a yes on both screens, only at home, only the engine. */
    static final Link.Computer link = new Link.Computer(new Link.Home() {
        public String name() { String n = System.getenv("COMPUTERNAME"); return n == null || n.isEmpty() ? "המחשב" : n; }
        public JSONArray phones() { return list("phones"); } public void phones(JSONArray l) { setPref("phones", l); changed(); }
        public boolean same(String phone, String number) { sameNumber = new CompletableFuture<>(); emit("link", new JSONObject().put("ask", number).put("name", phone)); try { return sameNumber.get(110, TimeUnit.SECONDS); } catch (Exception e) { return false; } }
        public JSONObject build(boolean on) throws Exception { if (on) Own.build(); else Own.talk(); return engine(); }
        public JSONObject engine() throws Exception { if (!own()) throw new Exception("במחשב נבחר מודל של LM Studio. צריך לבחור שם את Megamix."); String u = Own.ensure(); phoneAt = askedAt = Own.buildAt = System.currentTimeMillis(); if (!engine.equals("ON") && !busy) { engine = "ON"; error = ""; changed(); } return new JSONObject().put("builder", Own.building ? Own.builder : "").put("one", Own.qwen()).put("port", Own.port).put("key", Own.key).put("ctx", Own.now.ctx).put("shift", ONLY ? 0 : 2).put("tps", pref("tps", "")).put("card", Own.now.why.isEmpty() || Own.now.layers.isEmpty() ? "המחשב" : Own.now.why.get(0)); }
        public void used(String phone) { phoneAt = System.currentTimeMillis(); }
        public void joined(String phone) { try { emit("link", new JSONObject().put("joined", phone)); } catch (JSONException ignored) {} changed(); if (ONLY) Link.run(() -> { try { Thread.sleep(7000); } catch (InterruptedException e) { return; } if (small != null) small.destroy(); warm(); }); if (flag("road", true)) way(); }
        public JSONObject window() { phoneAt = System.currentTimeMillis(); return new JSONObject().put("ui", ui).put("pages", pages).put("key", FAR).put("v", new File(System.getProperty("java.class.path", "")).getName()); }
        public String web() { return road.id; }
    });
    /** The way for a phone that is not at home. The key in the file is this computer's name for good, so the phones find it after every restart. */
    static final Road road = new Road(); /** Until when a new phone may still come, while none is paired. */ static volatile long want;
    /** Nothing but the AI: no window, everything on the card is for the phone. */
    static final boolean ONLY = Boolean.getBoolean("qiu.only"); private static Process small;
    /** A small window with the code for the phone. It closes by itself when a phone has joined. */
    /** A window of Windows itself. Where that does not work, the browser without its frame, and at last the browser. */
    static Process window(String url, int w, int h, String name) throws IOException {
        try { return Win.open(url, w, h, name); } catch (Exception x) { log("own window: " + x.getMessage()); }
        File e = edge(); if (e == null) { browser(url); return null; } return new ProcessBuilder(e.getPath(), "--app=" + url, "--window-size=" + w + "," + h, "--user-data-dir=" + new File(data, name).getPath(), "--no-first-run", "--disable-backgrounding-occluded-windows", "--disable-renderer-backgrounding", "--disable-features=CalculateNativeWinOcclusion").start();
    }
    /** Started from Qwen4.bat: the window of what he builds, without the rest of Qiu. */
    static final boolean OWNAPP = Boolean.getBoolean("qiu.own");
    private static File door() { return new File(data, "door.txt"); }
    /** Qiu runs already: it only opens the window there. */
    private static boolean knock() { return say1("ownWindow"); }
    private static boolean say1(String what) { try { String[] l = slurp(door()).trim().split("\\s+"); HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + Integer.parseInt(l[0]) + "/n/" + what).openConnection(java.net.Proxy.NO_PROXY); c.setConnectTimeout(1500); c.setReadTimeout(30000); c.setRequestMethod("POST"); c.setDoOutput(true); c.setRequestProperty("X-Key", l[1]); c.getOutputStream().write(bytes("[]")); return c.getResponseCode() == 200; } catch (Exception e) { return false; } }
    private static volatile Process ownW;
    /** What Qwen4 builds, in a window of its own, beside how it is being built. */
    static void ownWindow() { try { if (ownW != null && ownW.isAlive() || Boolean.getBoolean("qiu.quiet")) return; ownW = window("http://127.0.0.1:" + ui + "/own.html#" + KEY, 1500, 900, "own"); } catch (IOException x) { log("window " + x); } }
    private static final JSONArray ownTalk = new JSONArray();
    private static void own(String k, JSONObject o) { emit("own", o.put("k", k)); }
    /** A line of Qwen's own in the talk: something the user asked for is built. */
    static void ownSay(String t) { own("answer", new JSONObject().put("t", t).put("extra", true)); synchronized (ownTalk) { ownTalk.put(new JSONObject().put("role", "assistant").put("content", t)); } }
    private static void ownReply(String q, Map<String, byte[]> with) {
        JSONArray made = new JSONArray(); String a; long t0 = System.currentTimeMillis();
        try { a = Env.answer(ownTalk, q, with, new Env.Eye() { @Override public void words(String t) { own("words", new JSONObject().put("t", t)); } @Override public void status(String t) { own("status", new JSONObject().put("t", t)); } @Override public void pace(int n, double v) { own("pace", new JSONObject().put("n", n).put("v", Math.round(v * 10) / 10.0)); } @Override public void thought(String t) { own("thought", new JSONObject().put("t", t)); } @Override public void code(String t) { own("code", new JSONObject().put("t", Web.cut(t, 200000))); } @Override public void step(JSONObject o) { own("step", new JSONObject().put("s", o)); } }, made::put); } catch (InterruptedIOException e) { a = "נעצר."; } catch (Exception e) { a = "לא הצלחתי לענות: " + Web.cut(String.valueOf(e.getMessage()), 300); }
        ownTalk.put(new JSONObject().put("role", "user").put("content", q)).put(new JSONObject().put("role", "assistant").put("content", a)); while (ownTalk.length() > 16) ownTalk.remove(0); own("answer", new JSONObject().put("t", a).put("files", made).put("ms", System.currentTimeMillis() - t0));
    }
    /** files: [{name, data}], data in base64. */
    private static Map<String, byte[]> ownFiles(JSONArray l) { Map<String, byte[]> m = new LinkedHashMap<>(); long all = 0; for (int i = 0; l != null && i < Math.min(8, l.length()); i++) { String n = l.getJSONObject(i).optString("name").replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", " ").trim(); if (n.isEmpty() || n.startsWith("_") || n.startsWith(".") || n.matches("(?i)ask|out|(task|answer|status|change|think)\\.txt")) n = "file " + (i + 1) + n.replaceAll("^.*(\\.\\w+)$", "$1"); byte[] b = Base64.getDecoder().decode(l.getJSONObject(i).getString("data")); if ((all += b.length) > 40_000_000) break; m.put(n, b); } return m; }
    private static void ownAsk(String q, JSONArray files, String think) {
        Map<String, byte[]> with = ownFiles(files); if (think.matches("low|medium|high|max")) with.put("think.txt", bytes(think)); if (Learn.on && Free.on) { // the engine has a second place: the answer comes while the building goes on
            new Thread(() -> { synchronized (ownTalk) { for (int i = 0; i < 1200 && Learn.on && !engine.equals("ON") && System.getProperty("qiu.engine") == null; i++) try { Thread.sleep(250); } catch (InterruptedException e) { return; } ownReply(q, with); } }).start(); return; }
        if (busy) { own("answer", new JSONObject().put("t", "קיו עובד עכשיו על משהו אחר. אפשר לשאול שוב כשיסיים.")); return; } busy = true; stopping = false; changed();
        work.submit(() -> { try { synchronized (ownTalk) { ownReply(q, with); } } finally { busy = false; status = ""; stopping = false; changed(); next(); } if (Free.waiting() && !busy) { Free.once = true; learn(2); } });
    }
    static String appId(String name) { JSONArray a = list("apps"); for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("name").equalsIgnoreCase(name)) return a.getJSONObject(i).getString("id"); return ""; }
    static void pairWindow() { try { if (small != null && small.isAlive()) return; small = window("http://127.0.0.1:" + ui + "/?k=" + KEY + "#pair", 560, 860, "pair"); } catch (IOException x) { log("window " + x); } }
    static void way() { try { Own.dir.mkdirs(); road.open(new File(Own.dir, "road.key"), link.web(), Pc::changed); } catch (IOException e) { road.error = String.valueOf(e.getMessage()); } }
    static final String RUN = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    private static int reg(String... c) { try { List<String> l = new ArrayList<>(List.of("reg")); l.addAll(List.of(c)); Process p = new ProcessBuilder(l).redirectErrorStream(true).start(); p.getOutputStream().close(); p.getInputStream().readAllBytes(); return p.waitFor(); } catch (Exception e) { return 1; } }
    /** Does Qiu wait for the phone from the moment Windows starts? Only the user turns this on. */
    static boolean startsWith() { return flag("start", false); }
    static String startWith(boolean on) {
        if (!on) { reg("delete", RUN, "/v", "Qiu", "/f"); setPref("start", false); return ""; } try {
            String java = ProcessHandle.current().info().command().orElse(""), jar = new File(Pc.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getAbsolutePath(); if (!java.toLowerCase().endsWith("javaw.exe")) return "זה עובד רק כשקיו נפתח מ-Qiu.bat";
            String c = "\"" + java + "\" -Xmx300m -Dfile.encoding=UTF-8 -Dqiu.only=true \"-Dqiu.dir=" + www.getAbsoluteFile().getParentFile().getCanonicalPath() + "\" -jar \"" + jar + "\""; if (reg("add", RUN, "/v", "Qiu", "/t", "REG_SZ", "/d", c.replace("\"", "\\\""), "/f") != 0) return "Windows לא שמר את ההגדרה"; setPref("start", true); return "";
        } catch (Exception e) { return "לא הצלחתי: " + e.getMessage(); }
    }
    /** One Qiu at a time: two engines on one graphics card slow each other down. Only what was started from Qiu's own files is closed. */
    static void older() {
        try {
            ProcessHandle me = ProcessHandle.current(); String mine = me.info().command().orElse(""); if (!mine.toLowerCase().contains("runtime")) return; File e = new File(System.getenv("LOCALAPPDATA"), "Qiu"); String eng = e.getPath().toLowerCase();
            ProcessHandle.allProcesses().filter(p -> p.pid() != me.pid()).forEach(p -> { String c = p.info().command().orElse("").toLowerCase(); if (c.equals(mine.toLowerCase()) || c.startsWith(eng) && (c.endsWith("llama-server.exe") || c.endsWith("road.exe"))) p.destroyForcibly(); });
        } catch (Exception x) { log("older " + x); }
    }
    public static void main(String[] z) throws Exception {
        String root = System.getProperty("qiu.home", ""), app = System.getenv("APPDATA"); File me = new File(System.getProperty("qiu.dir", "."));
        data = root.isEmpty() ? new File(app == null ? System.getProperty("user.home") : app, "Qiu") : new File(root, "data"); home = root.isEmpty() ? new File(System.getProperty("user.home"), "Documents/Qiu") : new File(root, "Qiu"); www = new File(me, "www"); String place = System.getProperty("qiu.place", ""); if (!place.isEmpty()) { /* OpenGI: a program of its own, with its own folder for everything */ File at = new File(place).getCanonicalFile(), old = new File(data, "settings.json"); data = new File(at, "data"); home = new File(at, "הקבצים שלי"); data.mkdirs(); File mine = new File(data, "settings.json"); if (!mine.isFile() && old.isFile()) try { /* how the model runs on this computer is known already */ JSONObject o = new JSONObject(slurp(old)), n = new JSONObject(); for (String k : o.keySet()) if (k.matches("q_.*|model|own|qwen|accel|hostRaced|tuned.*|tps|tone|lm.*|looked")) n.put(k, o.get(k)); spit(mine, n.toString(1)); } catch (Exception x) { log("settings " + x); } Room.place = new File(data, "work"); Room.place.mkdirs(); } data.mkdirs(); home.mkdirs();
        if (OWNAPP) { String mine = new File(Pc.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getName(), there = slurp(door()).trim().replaceAll("^\\S+\\s+\\S+\\s*", ""); if (!there.equals(mine)) { /* another version runs, or none: it makes room, and its window too */ if (!there.isEmpty() && say1("ownLeave")) Thread.sleep(4000); String its = new File(Room.place == null ? data : Room.place, "window").getPath().toLowerCase(); ProcessHandle.allProcesses().filter(p -> p.info().command().orElse("").toLowerCase().startsWith(its)).forEach(ProcessHandle::destroy); } else if (knock()) System.exit(0); } older(); String big = System.getenv("LOCALAPPDATA"); Own.dir = new File(root.isEmpty() && big != null ? new File(big, "Qiu") : data, "engine"); Road.bin = new File(me, "road.exe").getAbsoluteFile(); Road.log = Pc::log; Runtime.getRuntime().addShutdownHook(new Thread(() -> { road.kill(); Own.kill(); }));
        try { prefs = new JSONObject(slurp(new File(data, "settings.json"))); } catch (JSONException ignored) {} guard(); Learn.load(); Specs.room = Room.here();
        Specs.lite = true; Specs.pc = true; chat = fresh(); agent = new Agent(llm, tools, host); look(); Own.count(); Problems.file = new File(data, "problems.jsonl"); Problems.open = new File(home, "הבעיות של קיו"); Ext.start(); Runtime.getRuntime().addShutdownHook(new Thread(Ext::stop)); if (pref("looked", "").isEmpty()) { setPref("looked", "1"); new Thread(() -> Problems.look(said())).start(); }
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", Integer.getInteger("qiu.port", 0)), 0), g = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); ui = s.getAddress().getPort(); pages = g.getAddress().getPort();
        ExecutorService many = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; }); s.setExecutor(many); g.setExecutor(many);
        s.createContext("/", x -> { try {
            String p = x.getRequestURI().getPath(), q = String.valueOf(x.getRequestURI().getQuery()); if (!ours(x, ui)) { reply(x, 403, "text/plain", new byte[0]); return; }
            if (p.equals("/")) { final boolean away = q.contains("k=" + FAR); if (!away && !q.contains("k=" + KEY)) { reply(x, 403, "text/plain; charset=utf-8", bytes("פתח את קיו מהקובץ Qiu.bat")); return; }
                String h = slurp(new File(www, "index.html")).replaceAll("<meta http-equiv=\"Content-Security-Policy\"[^>]*>", "").replace("<script src=\"apps.js\">", "<script>window.KEY='" + (away ? FAR : KEY) + "';window.AWAY=" + away + "</script><script src=\"shim.js\"></script><script src=\"apps.js\">").replace("</head>", "<meta name=\"google\" content=\"notranslate\"><link rel=\"stylesheet\" href=\"pc.css\"></head>").replace("</body>", "<script src=\"qr.js\"></script><script src=\"board.js\"></script><script src=\"desk.js\"></script><script src=\"plus.js\"></script><script src=\"labview.js\"></script><script src=\"palette.js\"></script></body>");
                x.getResponseHeaders().set("Content-Security-Policy", "default-src 'self' data:; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; frame-src http://127.0.0.1:" + pages + "; frame-ancestors 'none'"); reply(x, 200, "text/html; charset=utf-8", bytes(h)); return; }
            if (p.startsWith("/n/")) { final boolean away = FAR.equals(x.getRequestHeaders().getFirst("X-Key")); if (away && p.substring(3).matches(HOMEONLY)) { reply(x, 200, "text/plain; charset=utf-8", new byte[0]); return; } if (!away && !KEY.equals(x.getRequestHeaders().getFirst("X-Key")) || !x.getRequestMethod().equals("POST")) { reply(x, 403, "text/plain", new byte[0]); return; }
                seen = System.currentTimeMillis(); String b = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), r; try { r = call(p.substring(3), new JSONArray(b.isEmpty() ? "[]" : b)); } catch (Exception e) { log(p + " " + e); r = ""; } reply(x, 200, "text/plain; charset=utf-8", bytes(r)); return; }
            if (p.equals("/events")) { if (!q.contains("k=" + KEY) && !q.contains("k=" + FAR)) { reply(x, 403, "text/plain", new byte[0]); return; }
                x.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8"); x.getResponseHeaders().set("Cache-Control", "no-store"); x.sendResponseHeaders(200, 0); BlockingQueue<String> l = new LinkedBlockingQueue<>(); if (q.contains("k=" + FAR)) away.add(l); ears.add(l); OutputStream o = x.getResponseBody();
                try { while (true) { String e = l.poll(8, TimeUnit.SECONDS); seen = System.currentTimeMillis(); o.write(bytes(e == null ? ": \n\n" : "data: " + e + "\n\n")); o.flush(); } } catch (IOException | InterruptedException e) { ears.remove(l); away.remove(l); x.close(); } return; }
            File f = new File(www, p.substring(1)); if (!p.matches("/(fonts/)?[\\w.-]+") || !f.isFile()) { reply(x, 404, "text/plain", new byte[0]); return; } reply(x, 200, type(p), Files.readAllBytes(f.toPath()));
        } catch (Throwable e) { log("screen " + e); x.close(); } });
        // the pages that the model writes get an address of their own, so they cannot touch the program
        g.createContext("/", x -> { try {
            String p = x.getRequestURI().getPath().substring(1), q = String.valueOf(x.getRequestURI().getQuery()); if (!ours(x, pages)) { reply(x, 403, "text/plain", new byte[0]); return; }
            if (p.matches("a\\d+/[\\p{L}\\d._ -]+")) { // a game is a folder
                int k = p.indexOf('/'); JSONObject o = app(p.substring(0, k)); File d = o == null || !o.getString("file").contains("/") ? null : new File(home, o.getString("file")).getParentFile(), t = d == null ? null : new File(d, p.substring(k + 1)); if (t != null && t.getName().matches("stage\\.js|mend\\.js|three\\.js|kit\\.js")) { reply(x, 200, type(t.getName()), t.getName().equals("kit.js") ? bytes(kit()) : Files.readAllBytes(new File(www, t.getName()).toPath())); return; } /* every game, old ones too, runs on the newest engine */ if (t == null || !t.isFile() || !t.getCanonicalFile().getParentFile().equals(d.getCanonicalFile())) { reply(x, 404, "text/plain", new byte[0]); return; }
                if (q.matches(".*check=[\\w-]+") && t.getName().equals("index.html")) { reply(x, 200, type("a.html"), bytes(slurp(t) + "<script>addEventListener('load',function(){G.report().then(function(r){parent.postMessage({qiu:'checked',n:'" + q.replaceAll("^.*check=", "") + "',r:r},'*')})})</script>")); return; }
                if (t.getName().equals("index.html")) { String h = slurp(t); int i = h.toLowerCase().indexOf("<script"); String y = q.matches(".*spot=[\\w-]+") ? SPY.replace("@N@", q.replaceAll("^.*spot=", "")) + LOOK : LIVE + LOOK; reply(x, 200, type("a.html"), bytes(i < 0 ? h : h.substring(0, i) + y + h.substring(i))); return; }
                reply(x, 200, type(t.getName()), Files.readAllBytes(t.toPath())); return; }
            if (p.matches("three\\.js|kit\\.js|tools\\.js")) { reply(x, 200, type(p), bytes(p.equals("kit.js") ? kit() : p.equals("tools.js") ? slurp(new File(www, p)) : three())); return; } File f = p.matches("a\\d+") ? appFile(p) : null; if (f == null || !f.isFile()) { reply(x, 404, "text/plain", new byte[0]); return; }
            String h = slurp(f); if (!q.contains("check=") && !q.contains("spot=")) { int i = h.toLowerCase().indexOf("<script"); h = i < 0 ? h + LIVE + LOOK : h.substring(0, i) + LIVE + LOOK + h.substring(i); }
            if (q.matches("(check|spot)=[\\w-]+")) { int i = h.toLowerCase().indexOf("<script"); String y = SPY.replace("@N@", q.replaceFirst("^.*=", "")) + LOOK; h = i < 0 ? h + y : h.substring(0, i) + y + h.substring(i); }
            reply(x, 200, "text/html; charset=utf-8", bytes(h));
        } catch (Throwable e) { log("page " + e); x.close(); } });
        if (!OWNAPP || Room.place == null) try { link.start(); if (list("phones").length() == 0) link.open = System.currentTimeMillis() + 900000; /* the first phone may ask right away; it still needs a yes on both screens */ } catch (IOException e) { log("link " + e); }
        s.start(); g.start(); String url = "http://127.0.0.1:" + ui + "/?k=" + KEY; log("open " + url); spit(door(), ui + " " + KEY + " " + new File(Pc.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getName()); door().deleteOnExit(); Free.home = Room.place != null ? new File(data.getParentFile(), "הקוד שלו") : new File(me.getCanonicalFile(), "Qwen4"); if (own() && !Own.ready() && !Boolean.getBoolean("qiu.still")) Own.fetch(); boolean icon = ONLY && Tray.start(Pc::pairWindow); if (System.getProperty("qiu.lab") == null || !new File(new File(me, System.getProperty("qiu.lab")), "engines.json").isFile()) warm(); if (startsWith()) startWith(true); /* the file name changes between versions */ if (list("phones").length() > 0 && flag("road", true)) way();
        if (System.getProperty("qiu.lab") != null) { final File lab = new File(me, System.getProperty("qiu.lab")); Link.run(() -> Lab.run(lab)); } else if (ONLY) { if (list("phones").length() == 0) pairWindow(); } else if (!Boolean.getBoolean("qiu.quiet")) { if (OWNAPP) ownWindow(); else window(url, 1320, 880, "window"); }
        Link.run(() -> { try { Thread.sleep(20000); } catch (InterruptedException ignored) {} Air.look(); }); Link.run(Air::meter);
        while (true) { Thread.sleep(5000); if (Own.building && !busy && System.currentTimeMillis() - Own.buildAt > 420000) Own.talk(); /* a phone that went away in the middle */ if (icon) Tray.draw(); if (road.running() && list("phones").length() == 0 && System.currentTimeMillis() > want) road.kill(); boolean shut = ears.isEmpty() && !busy && !Own.on && System.currentTimeMillis() - seen > 45000; if (Boolean.getBoolean("qiu.quiet") || !shut) continue;
            if (list("phones").length() == 0) { if (icon) continue; System.exit(0); } // the window was closed
            if (Own.alive() && System.currentTimeMillis() - phoneAt > 600000) { Own.kill(); engine = "OFF"; } } // it stays for the phone, but gives the graphics card back when nobody asks
    }
}
