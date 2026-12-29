package com.noam.qwen4;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Builds a list of games with the real model on this computer, plays each on the screen of a phone in a browser nobody sees, and keeps the code, the pictures and the times. Started only with -Dqiu.lab=<folder>. */
final class Lab {
    /** A browser without a window, driven over its own debugging line. */
    static final class Eye implements AutoCloseable {
        private final Process p; private final WebSocket ws; private final Map<Integer, CompletableFuture<JSONObject>> wait = new ConcurrentHashMap<>(); private int n; private final StringBuilder part = new StringBuilder(); final File dir;
        Eye(File exe, File profile, String... more) throws Exception {
            dir = profile; profile.mkdirs(); File port = new File(profile, "DevToolsActivePort"); port.delete(); List<String> a = new ArrayList<>(List.of(exe.getPath(), "--headless=new", "--remote-debugging-port=0", "--user-data-dir=" + profile.getAbsolutePath(), "--no-first-run", "--hide-scrollbars", "--mute-audio", "--allow-file-access-from-files", "--window-size=390,844")); a.addAll(List.of(more)); a.add("about:blank"); p = new ProcessBuilder(a).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            for (int i = 0; i < 100 && !port.isFile(); i++) Thread.sleep(100); Thread.sleep(200); int no = Integer.parseInt(Files.readAllLines(port.toPath()).get(0).trim()); JSONArray l = new JSONArray(Pc.get("http://127.0.0.1:" + no + "/json/list", 4000)); String u = ""; for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).optString("type").equals("page")) u = l.getJSONObject(i).getString("webSocketDebuggerUrl");
            ws = HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(URI.create(u), new WebSocket.Listener() {
                @Override public CompletionStage<?> onText(WebSocket w, CharSequence d, boolean last) { part.append(d); if (last) { JSONObject o = new JSONObject(part.toString()); part.setLength(0); CompletableFuture<JSONObject> f = wait.remove(o.optInt("id", -1)); if (f != null) f.complete(o); } w.request(1); return null; }
            }).get(10, TimeUnit.SECONDS);
            call("Page.enable", "{}"); call("Runtime.enable", "{}"); call("Emulation.setDeviceMetricsOverride", "{\"width\":390,\"height\":844,\"deviceScaleFactor\":2,\"mobile\":true}"); call("Emulation.setTouchEmulationEnabled", "{\"enabled\":true}");
        }
        JSONObject call(String m, String args) throws Exception { return call(m, new JSONObject(args), 20); }
        JSONObject call(String m, JSONObject args, int sec) throws Exception { int id; CompletableFuture<JSONObject> f = new CompletableFuture<>(); synchronized (this) { id = ++n; wait.put(id, f); ws.sendText(new JSONObject().put("id", id).put("method", m).put("params", args).toString(), true).get(10, TimeUnit.SECONDS); } JSONObject o = f.get(sec, TimeUnit.SECONDS); return o.optJSONObject("result") == null ? o : o.getJSONObject("result"); }
        Object js(String code, int sec) throws Exception { JSONObject r = call("Runtime.evaluate", new JSONObject().put("expression", code).put("awaitPromise", true).put("returnByValue", true), sec); JSONObject v = r.optJSONObject("result"); return v == null ? null : v.opt("value"); }
        void open(File f) throws Exception { call("Page.navigate", new JSONObject().put("url", f.toURI().toString().replaceFirst("^file:/(?!/)", "file:///")), 20); for (int i = 0; i < 60; i++) { Thread.sleep(100); Object s = js("document.readyState", 10); if ("complete".equals(s)) break; } Thread.sleep(400); }
        void shot(File f) throws Exception { Files.write(f.toPath(), Base64.getDecoder().decode(call("Page.captureScreenshot", new JSONObject().put("format", "jpeg").put("quality", 82), 30).getString("data"))); }
        @Override public void close() { try { ws.abort(); } catch (Exception ignored) {} p.destroy(); }
    }
    static JSONObject play(Eye e, File page) throws Exception { try { e.open(page); Object r = e.js("(async()=>JSON.stringify(await G.report()))()", 40); return r == null ? null : new JSONObject(String.valueOf(r)); } catch (TimeoutException x) { return new JSONObject().put("frozen", true).put("errors", new JSONArray()); } }
    static void run(File dir) {
        File out = new File(dir, "out"); out.mkdirs(); File exe = Pc.edge(); if (System.getProperty("qiu.eye") != null) exe = new File(System.getProperty("qiu.eye")); StringBuilder sum = new StringBuilder();
        try {
            JSONArray jobs = new JSONArray(Pc.slurp(new File(dir, "jobs.json"))); if (System.getProperty("qiu.stand") != null) { Pc.llm.base = System.getProperty("qiu.stand"); Pc.llm.sides = true; } else { for (int i = 0; i < 600 && !Own.ready(); i++) Thread.sleep(1000); String b = Own.ensure(); Pc.llm.base = b; Pc.llm.key = Own.key; Pc.llm.sides = true; for (int i = 0; i < 120 && Own.tuning; i++) Thread.sleep(1000); Pc.llm.base = Own.ensure(); }
            for (int i = 0; i < jobs.length(); i++) {
                JSONObject j = jobs.getJSONObject(i); File d = new File(out, j.getString("name")); d.mkdirs(); PrintStream log = new PrintStream(new FileOutputStream(new File(d, "log.txt")), true, "UTF-8"); long t0 = System.nanoTime(); Eye[] eye = {null};
                for (String f : new String[]{"three.js", "play.js"}) Files.copy(new File(Pc.www, f).toPath(), new File(d, f).toPath(), StandardCopyOption.REPLACE_EXISTING); final int[] turn = {0};
                Studio.Place at = new Studio.Place() {
                    public void write(String f, String t) throws Exception { Pc.spit(new File(d, f), t); if (f.equals("index.html")) Pc.spit(new File(d, "v" + ++turn[0] + ".html"), t); }
                    public JSONObject play() throws Exception { if (eye[0] == null) eye[0] = new Eye(System.getProperty("qiu.eye") == null ? Pc.edge() : new File(System.getProperty("qiu.eye")), new File(Pc.data, "lab-browser"), System.getProperty("qiu.eyeargs", "--disable-extensions").split(" ")); JSONObject r = Lab.play(eye[0], new File(d, "index.html")); log.println("PLAYED " + r); return r; }
                    public String picture(String a, String b, boolean c) { return ""; } public String about(String n) throws Exception { return ""; } public void step(String l) { log.println(String.format(Locale.US, "[%.1f s] %s", (System.nanoTime() - t0) / 1e9, l)); }
                    public void changed(String a, JSONArray h) { log.println("CHANGED " + a + " " + h.length()); } public boolean stopped() { return false; } };
                Agent.Host h = (Agent.Host) java.lang.reflect.Proxy.newProxyInstance(Lab.class.getClassLoader(), new Class<?>[]{Agent.Host.class}, (p, m, a) -> { Class<?> r = m.getReturnType(); return r == boolean.class ? false : r == int.class ? 0 : r == String.class ? "" : null; });
                String say; Studio s = new Studio(Pc.llm, at, j.optString("level", "low"), h); try { File was = j.has("change") ? new File(new File(out, j.getString("change")), "index.html") : null; say = was != null ? s.change(j.getString("ask"), Pc.slurp(was)) : s.build(j.getString("ask")); } catch (Throwable e) { StringWriter w = new StringWriter(); e.printStackTrace(new PrintWriter(w)); say = "FAILED " + w; }
                double sec = (System.nanoTime() - t0) / 1e9; log.println("PLAN " + s.plan); log.println("TOKENS PER SECOND " + Math.round(s.last)); log.println("SAID " + say); log.println("NOTES " + s.notes); String line = String.format(Locale.US, "%s | %.0f s | %s | %s", j.getString("name"), sec, s.result, Web.cut(say.replace('\n', ' '), 260)); sum.append(line).append('\n'); Pc.spit(new File(out, "summary.txt"), sum.toString());
                if (eye[0] != null) try { Eye e = eye[0]; e.open(new File(d, "index.html")); Thread.sleep(700); e.shot(new File(d, "0.jpg")); e.js("document.querySelector('.scr button').click()", 5); for (int k = 1; k <= 3; k++) { long end = System.currentTimeMillis() + 3600; while (System.currentTimeMillis() < end) { e.js("(()=>{if(G.me&&G.me.move=='drag'){G.me.tx=G.rnd(40,G.W-40)}else{const a=Math.random()*6.28;G.pad.x=G.three&&G.me&&G.me.move=='drive'?Math.sin(a)*.4:Math.cos(a);G.pad.y=G.three?-1:Math.sin(a)}document.querySelectorAll('.gb:not(.sm)').forEach(b=>{if(Math.random()<.5){b.dispatchEvent(new PointerEvent('pointerdown',{cancelable:true}));setTimeout(()=>b.dispatchEvent(new PointerEvent('pointerup')),90)}});for(let i=0;i<2;i++){const x=40+Math.random()*(innerWidth-80),y=130+Math.random()*(innerHeight-330),t=document.querySelector('canvas');if(document.querySelector('.scr'))return;t.dispatchEvent(new PointerEvent('pointerdown',{clientX:x,clientY:y,pointerId:5,bubbles:true}));t.dispatchEvent(new PointerEvent('pointerup',{clientX:x,clientY:y,pointerId:5,bubbles:true}))}})()", 5); Thread.sleep(320); } e.shot(new File(d, k + ".jpg")); } } catch (Exception e) { log.println("shots " + e); } finally { eye[0].close(); }
                log.close(); Pc.log("lab " + line);
            }
        } catch (Throwable e) { StringWriter w = new StringWriter(); e.printStackTrace(new PrintWriter(w)); sum.append("LAB FAILED ").append(w); }
        sum.append("FINISHED ").append(new Date()).append("\nspeed ").append(Pc.pref("tps", "")).append('\n'); try { Pc.spit(new File(out, "summary.txt"), sum.toString()); } catch (Exception ignored) {}
    }
}
