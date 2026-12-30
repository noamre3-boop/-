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
    private static String memory() { String g = ""; try { Process p = new ProcessBuilder(new File(System.getenv("SystemRoot"), "System32/nvidia-smi.exe").getPath(), "--query-gpu=memory.used,memory.free,pcie.link.gen.current,pcie.link.width.current", "--format=csv,noheader").redirectErrorStream(true).start(); g = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim(); p.waitFor(6, TimeUnit.SECONDS); } catch (Exception e) { g = String.valueOf(e); } var os = (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean(); return "card " + g + ", RAM free " + (os.getFreeMemorySize() >> 20) + " of " + (os.getTotalMemorySize() >> 20) + " MB"; }
    /** Tries other models for the same work: brings their files, starts each with every way of setting it up, and goes on with the quickest. */
    static void engines(JSONArray list, JSONArray asks, File out) throws Exception {
        PrintStream log = new PrintStream(new FileOutputStream(new File(out, "engines.txt")), true, "UTF-8"); Map<String, CompletableFuture<Own.Part>> files = new LinkedHashMap<>(); Own.on = true; log.println(new Date() + ", disk free " + (Own.dir.getUsableSpace() >> 30) + " GB, " + memory());
        try {
            ExecutorService one = Executors.newSingleThreadExecutor(r -> { Thread x = new Thread(r); x.setDaemon(true); return x; });
            for (int i = 0; i < list.length(); i++) { JSONArray f = list.getJSONObject(i).getJSONArray("files"); for (int k = 0; k < f.length(); k++) { String u = f.getString(k); if (!files.containsKey(u)) { CompletableFuture<Own.Part> c = new CompletableFuture<>(); files.put(u, c); one.submit(() -> { Throwable bad = null; for (String v : u.split("\\|")) try { String n = v.substring(v.lastIndexOf('/') + 1); long t = System.nanoTime(); Own.Part p = new File(Own.dir, n).isFile() ? new Own.Part(n, v, new File(Own.dir, n).length(), "") : Own.ask(n, v); log.println(n + " " + p.size() + " " + p.sha()); Own.bring(p); log.println(n + " is here after " + (System.nanoTime() - t) / 1000000000 + " s"); c.complete(p); return; } catch (Throwable e) { log.println(v + " FAILED " + e); bad = e; } c.completeExceptionally(bad); }); } } }
            for (int i = 0; i < list.length(); i++) {
                JSONObject e = list.getJSONObject(i); String name = e.getString("name"); JSONArray f = e.getJSONArray("files"); List<String> here = new ArrayList<>(); try { for (int k = 0; k < f.length(); k++) here.add(new File(Own.dir, files.get(f.getString(k)).get().file()).getPath()); } catch (ExecutionException x) { continue; }
                String all = e.getJSONArray("ways").toString(); for (int k = 0; k < here.size(); k++) all = all.replace("{f" + k + "}", here.get(k).replace("\\", "/")); JSONArray ways = new JSONArray(all); double top = 0; JSONArray best = null; if (!e.optString("engine").isEmpty()) try { long t = System.nanoTime(); bin = Own.engine(e.getString("engine")); log.println("engine " + bin.getName() + " after " + (System.nanoTime() - t) / 1000000000 + " s"); Process h = new ProcessBuilder(new File(bin, "llama-server.exe").getPath(), "--help").directory(bin).redirectErrorStream(true).redirectOutput(new File(out, "help.txt")).start(); h.waitFor(20, TimeUnit.SECONDS); } catch (Throwable x) { log.println("engine FAILED " + x); bin = new File(Own.dir, "bin"); } for (int k = 0; k < ways.length() + 1; k++) {
                    boolean last = k == ways.length(); if (last && best == null) break; JSONArray a = last ? best : ways.getJSONArray(k); if (last && ways.length() == 1) a = best; Own.kill(); Thread.sleep(800); if (!last || Own.engine == null) { File el = new File(out, "engine-" + name + "-" + (last ? "best" : "" + k) + ".log"); long t = System.nanoTime(); if (!start(a, el)) { log.println(name + " way " + k + " did not start: " + Web.cut(Pc.slurp(el).replaceAll("(?s)^.*(.{500})$", "$1").replaceAll("\\s+", " "), 500)); continue; } log.println(name + " way " + k + " up after " + (System.nanoTime() - t) / 1000000000 + " s, " + memory()); }
                    Pc.llm.base = "http://127.0.0.1:" + Own.port; Pc.llm.key = Own.key; Pc.llm.sides = true; Pc.llm.calm = false;
                    if (!last) { double[] s = Own.speeds(); log.println(String.format(Locale.US, "%s way %d: code %.1f, Hebrew %.1f, reading %.0f a second, %s | %s", name, k, s[0], s[1], s[2], memory(), a.join(" ").replace("\"", ""))); if (s[0] > top) { top = s[0]; best = a; } }
                    else if (e.has("build")) { File o = new File(out, "build-" + name); o.mkdirs(); StringBuilder q = new StringBuilder(); Pc.llm.sides = e.optBoolean("pair"); builds(e.getJSONArray("build"), o, q); log.println(name + " built\n" + q); }
                    else { JSONArray l = new JSONArray(); String only = e.optString("only", ".*"); for (int q = 0; q < asks.length(); q++) if (asks.getJSONObject(q).getString("name").matches(only)) l.put(asks.getJSONObject(q)); raw(l, new File(out, "raw-" + name), out, "-" + name, e.optBoolean("pair")); log.println(name + " asked " + l.length() + ", " + memory()); }
                }
            }
            log.println("ENGINES FINISHED");
        } finally { Own.on = false; Own.kill(); }
    }
    private static File bin;
    private static boolean start(JSONArray a, File log) throws Exception { if (bin == null) bin = new File(Own.dir, "bin");
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) { Own.port = s.getLocalPort(); } List<String> c = new ArrayList<>(List.of(new File(bin, "llama-server.exe").getPath(), "--host", "127.0.0.1", "--port", "" + Own.port, "--jinja")); for (int i = 0; i < a.length(); i++) c.add(a.get(i).toString().replace("{d}", Own.dir.getPath()));
        ProcessBuilder pb = new ProcessBuilder(c).directory(bin).redirectErrorStream(true).redirectOutput(log); pb.environment().put("LLAMA_API_KEY", Own.key); Process p = Own.engine = pb.start(); p.getOutputStream().close(); for (int i = 0; i < 720 && p.isAlive(); i++) { Thread.sleep(250); try { Pc.get("http://127.0.0.1:" + Own.port + "/health", 1500); return true; } catch (IOException ignored) {} } Own.kill(); return false;
    }
    /** Asks the model the questions of raw.json, two at a time, and keeps the answers as they are: this is how one sees which way of asking gives the best games. */
    static void raw(JSONArray l, File out, File sumTo, String tag, boolean pair) throws Exception {
        out.mkdirs(); java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger(); StringBuffer sum = new StringBuffer(); long t0 = System.nanoTime();
        Agent.Host h = (Agent.Host) java.lang.reflect.Proxy.newProxyInstance(Lab.class.getClassLoader(), new Class<?>[]{Agent.Host.class}, (p, m, a) -> { Class<?> r = m.getReturnType(); return r == boolean.class ? false : r == int.class ? 0 : r == String.class ? "" : null; });
        Studio.Place at = new Studio.Place() { public void write(String f, String t) {} public JSONObject play() { return null; } public String picture(String a, String b, boolean c) { return ""; } public String about(String n) { return ""; } public void step(String x) {} public void changed(String a, JSONArray x) {} public boolean stopped() { return false; } };
        Studio one = new Studio(Pc.llm, at, "low", h), two = one.twin(); Thread[] w = new Thread[pair ? 2 : 1];
        for (int k = 0; k < w.length; k++) { final Studio s = k == 0 ? one : two; w[k] = new Thread(() -> { for (int i; (i = next.getAndIncrement()) < l.length(); ) try {
            JSONObject j = l.getJSONObject(i); long t = System.nanoTime(); String first = ""; if (j.has("first")) { JSONObject f = j.getJSONObject("first"); first = s.ask(f.getString("sys"), f.getString("user"), f.optInt("max", 900), f.optDouble("temp", .7), null, false, f.optInt("think", 0)); Pc.spit(new File(out, j.getString("name") + ".first.txt"), first); }
            double a = (System.nanoTime() - t) / 1e9; String r = s.ask(j.getString("sys"), j.getString("user").replace("{{first}}", first), j.optInt("max", 7000), j.optDouble("temp", .6), null, false, j.optInt("think", 0)); Pc.spit(new File(out, j.getString("name") + ".txt"), r);
            sum.append(String.format(Locale.US, "%s | first %.1f s | all %.1f s | %d letters | %.0f a second | full %s | at %.0f s%n", j.getString("name"), a, (System.nanoTime() - t) / 1e9, r.length(), s.last, s.full, (System.nanoTime() - t0) / 1e9)); Pc.spit(new File(sumTo, "raw" + tag + ".txt"), sum.toString());
        } catch (Throwable e) { sum.append(e).append('\n'); } }); w[k].start(); }
        for (Thread x : w) x.join(); sum.append("RAW FINISHED\n"); Pc.spit(new File(sumTo, "raw" + tag + ".txt"), sum.toString());
    }
    static void builds(JSONArray jobs, File out, StringBuilder sum) throws Exception {
        for (int i = 0; i < jobs.length(); i++) {
            JSONObject j = jobs.getJSONObject(i); File d = new File(out, j.getString("name")); d.mkdirs(); PrintStream log = new PrintStream(new FileOutputStream(new File(d, "log.txt")), true, "UTF-8"); long t0 = System.nanoTime(); Eye[] eye = {null};
            Pc.spit(new File(d, "kit.js"), Pc.kit()); for (String f : new String[]{"three.js", "stage.js", "mend.js"}) Files.copy(new File(Pc.www, f).toPath(), new File(d, f).toPath(), StandardCopyOption.REPLACE_EXISTING); final int[] turn = {0};
            Studio.Place at = new Studio.Place() {
                public void write(String f, String t) throws Exception { Pc.spit(new File(d, f), t); if (f.equals("index.html")) Pc.spit(new File(d, "v" + ++turn[0] + ".html"), t); }
                public JSONObject play() throws Exception { if (eye[0] == null) eye[0] = new Eye(System.getProperty("qiu.eye") == null ? Pc.edge() : new File(System.getProperty("qiu.eye")), new File(Pc.data, "lab-browser-" + System.currentTimeMillis()), System.getProperty("qiu.eyeargs", "--disable-extensions").split(" ")); JSONObject r = Lab.play(eye[0], new File(d, "index.html")); log.println("PLAYED " + r); return r; }
                public String picture(String a, String b, boolean c) { return ""; } public String about(String n) throws Exception { return ""; } public void step(String l) { log.println(String.format(Locale.US, "[%.1f s] %s", (System.nanoTime() - t0) / 1e9, l)); }
                public void changed(String a, JSONArray h) { log.println("CHANGED " + a + " " + h.length()); } public boolean stopped() { return false; } };
            Agent.Host h = (Agent.Host) java.lang.reflect.Proxy.newProxyInstance(Lab.class.getClassLoader(), new Class<?>[]{Agent.Host.class}, (p, m, a) -> { Class<?> r = m.getReturnType(); return r == boolean.class ? false : r == int.class ? 0 : r == String.class ? "" : null; });
            final PrintStream asks = new PrintStream(new FileOutputStream(new File(d, "asks.txt")), true, "UTF-8"); Studio.spy = asks::println; String say; Studio s = new Studio(Pc.llm, at, j.optString("level", "low"), h); try { File was = j.has("change") ? new File(new File(out, j.getString("change")), "index.html") : null; say = was != null ? s.change(j.getString("ask"), Pc.slurp(was)) : s.build(j.getString("ask")); } catch (Throwable e) { StringWriter w = new StringWriter(); e.printStackTrace(new PrintWriter(w)); say = "FAILED " + w; }
            double sec = (System.nanoTime() - t0) / 1e9; log.println("PLAN " + s.plan); log.println("TOKENS PER SECOND " + Math.round(s.last)); log.println("SAID " + say); log.println("NOTES " + s.notes); String line = String.format(Locale.US, "%s | %.0f s | %s | %s", j.getString("name"), sec, s.result, Web.cut(say.replace('\n', ' '), 260)); sum.append(line).append('\n'); Pc.spit(new File(out, "summary.txt"), sum.toString());
            if (eye[0] != null) try { Eye e = eye[0]; e.open(new File(d, "index.html")); Thread.sleep(700); e.shot(new File(d, "0.jpg")); e.js("G.play()", 5); for (int k = 1; k <= 3; k++) { long end = System.currentTimeMillis() + 3600; while (System.currentTimeMillis() < end) { e.js("G.poke()", 5); Thread.sleep(320); } e.shot(new File(d, k + ".jpg")); } } catch (Exception e) { log.println("shots " + e); } finally { eye[0].close(); }
            log.close(); Pc.log("lab " + line);
        }
    }
    static void run(File dir) {
        File out = new File(dir, "out"); out.mkdirs(); File exe = Pc.edge(); if (System.getProperty("qiu.eye") != null) exe = new File(System.getProperty("qiu.eye")); StringBuilder sum = new StringBuilder();
        try {
            if (new File(dir, "engines.json").isFile()) { engines(new JSONArray(Pc.slurp(new File(dir, "engines.json"))), new JSONArray(Pc.slurp(new File(dir, "raw.json"))), out); return; }
            JSONArray jobs = new JSONArray(Pc.slurp(new File(dir, "jobs.json"))); if (System.getProperty("qiu.stand") != null) { Pc.llm.base = System.getProperty("qiu.stand"); Pc.llm.sides = true; } else { for (int i = 0; i < 600 && !Own.ready(); i++) Thread.sleep(1000); String b = Own.ensure(); Pc.llm.base = b; Pc.llm.key = Own.key; Pc.llm.sides = true; for (int i = 0; i < 120 && Own.tuning; i++) Thread.sleep(1000); Pc.llm.base = Own.ensure(); }
            if (new File(dir, "raw.json").isFile()) raw(new JSONArray(Pc.slurp(new File(dir, "raw.json"))), new File(out, "raw"), out, "", true);
            builds(jobs, out, sum);
        } catch (Throwable e) { StringWriter w = new StringWriter(); e.printStackTrace(new PrintWriter(w)); sum.append("LAB FAILED ").append(w); }
        sum.append("FINISHED ").append(new Date()).append("\nspeed ").append(Pc.pref("tps", "")).append('\n'); try { Pc.spit(new File(out, "summary.txt"), sum.toString()); } catch (Exception ignored) {}
    }
}
