package com.noam.qwen4;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import org.json.*;

/** Qiu's own engine on a computer: llama.cpp on the graphics card, Megamix, its eyes, and a small helper that guesses ahead. Every file is checked against the fingerprint its publisher gives. */
final class Own {
    static final String G = "https://github.com/ggml-org/llama.cpp/releases/download/b13368/", H = "https://huggingface.co/";
    record Part(String file, String url, long size, String sha) {}
    static final Part MEGA = new Part("Qwen3.5-4B-MultiDistill-Megamix-8xMerge-Q4_K_M.gguf", H + "xtools-at/Qwen3.5-4B-MultiDistill-Megamix-8xMerge-GGUF/resolve/main/Qwen3.5-4B-MultiDistill-Megamix-8xMerge-Q4_K_M.gguf", 2783446688L, "1428f1fed1902acaff9b38ed65b726b42b0db6c008e0b5d159cd362ccea21fb0"),
        AHEAD = new Part("ahead.gguf", H + "oneiron-dev/Qwen3.5-4B-DFlash2-GGUF/resolve/main/qwen3.5-4b-dflash2-Q4_K_M-d2t98k-Q4_0.gguf", 607237888L, "e6a4d0bafd3d2597e614107e1dd89ae7aad7f68fc022930a558757bcaacbbde2"),
        EYES = new Part("eyes.gguf", H + "mradermacher/Huihui-Qwen3.5-4B-abliterated-GGUF/resolve/main/Huihui-Qwen3.5-4B-abliterated.mmproj-Q8_0.gguf", 366894720L, "650e2af8754b8b10e21debdbaf352cab43cd2435ec8ed56b893b9b581ae4a95c"),
        CUDA = new Part("engine-cuda.zip", G + "llama-b13368-bin-win-cuda-12.4-x64.zip", 389543210L, "3295675782a69300436556f588fc56c3bd09200c6c9a259aca1114c0bcd56654"),
        CUDART = new Part("engine-cudart.zip", G + "cudart-llama-bin-win-cuda-12.4-x64.zip", 391443627L, "8c79a9b226de4b3cacfd1f83d24f962d0773be79f1e7b75c6af4ded7e32ae1d6"),
        VULKAN = new Part("engine-vulkan.zip", G + "llama-b13368-bin-win-vulkan-x64.zip", 30696248L, "77549767d85ad0fa04d8c5823394baad7b24ee032e2f444b065c65d51e125a07");
    static File dir; static volatile boolean on, stop; static volatile String phase = "", error = "", card = ""; static volatile long done, total, speed;
    static Process engine; static int port; /** Without it any page in the browser could use the engine. */ static final String key = UUID.randomUUID().toString(); static volatile boolean ahead;

    static boolean nvidia() { if (Boolean.getBoolean("qiu.cuda")) return true; String r = System.getenv("SystemRoot"); return r != null && new File(r, "System32/nvcuda.dll").isFile(); }
    static List<Part> parts() { List<Part> l = new ArrayList<>(nvidia() ? List.of(CUDA, CUDART) : List.of(VULKAN)); l.add(MEGA); l.add(AHEAD); l.add(EYES); return l; }
    static boolean zip(Part p) { return p.file().endsWith(".zip"); }
    /** Where the file is, or null when it still has to come. An engine that was unpacked leaves a mark with its fingerprint. */
    static File have(Part p) {
        if (zip(p)) { File m = new File(dir, "bin/" + p.file() + ".ok"); return Pc.slurp(m).trim().equals(p.sha()) ? m : null; }
        File f = new File(dir, p.file()); if (f.isFile() && f.length() == p.size()) return f;
        String k = Pc.pref("file_" + p.file(), ""); File o = new File(k); return !k.isEmpty() && o.isFile() && o.length() == p.size() ? o : null;
    }
    static boolean ready() { for (Part p : parts()) if (have(p) == null) return false; return true; }
    static long size() { long n = 0; for (Part p : parts()) n += p.size(); return n; }
    /** Megamix may already be here from LM Studio. */
    static void borrow() {
        if (have(MEGA) != null) return; String h = System.getProperty("user.home");
        for (String d : new String[]{".lmstudio/models", ".cache/lm-studio/models"}) try (var s = Files.walk(Path.of(h, d), 4)) {
            for (Path p : (Iterable<Path>) s::iterator) if (Files.isRegularFile(p) && Files.size(p) == MEGA.size()) { phase = "verify"; Pc.changed(); if (print(p.toFile()).equals(MEGA.sha())) { Pc.setPref("file_" + MEGA.file(), p.toString()); return; } }
        } catch (IOException | UncheckedIOException ignored) {} finally { phase = ""; }
    }
    static String print(File f) throws IOException {
        try (InputStream i = new FileInputStream(f)) { MessageDigest d = MessageDigest.getInstance("SHA-256"); byte[] b = new byte[1 << 20]; int r; while ((r = i.read(b)) > 0) d.update(b, 0, r); return HexFormat.of().formatHex(d.digest()); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IOException(e); }
    }
    static void count() { long n = 0; for (Part p : parts()) n += have(p) != null ? p.size() : new File(dir, p.file() + ".part").length(); done = n; total = size(); }

    /** Brings what is missing. It goes on from where it stopped. */
    static void fetch() {
        synchronized (Own.class) { if (on) return; on = true; stop = false; error = ""; }
        new Thread(() -> {
            try {
                dir.mkdirs(); borrow(); count(); Pc.changed();
                if (dir.getUsableSpace() < total - done + 1_500_000_000L) throw new IOException("צריך לפנות " + (total - done + 1_500_000_000L) / 1_000_000_000 + " ג׳יגה בדיסק.");
                for (Part p : parts()) { if (have(p) != null) continue; for (int i = 0; ; i++) try { one(p); break; } catch (IOException e) { Pc.log(p.file() + " " + e); if (stop) return; if (i >= 30) throw e; Thread.sleep(Math.min(15000, 1000L << Math.min(i, 4))); } }
                count(); on = false; Pc.changed(); Pc.warm();
            } catch (Exception e) { if (!stop) error = "ההורדה נעצרה: " + e.getMessage(); }
            finally { on = false; phase = ""; speed = 0; Pc.changed(); }
        }).start();
    }
    private static void one(Part p) throws IOException {
        File f = new File(dir, p.file() + ".part"); long at = f.length();
        if (at < p.size()) {
            HttpURLConnection c = null; String u = p.url();
            for (int i = 0; i < 6; i++) { c = (HttpURLConnection) new URL(u).openConnection(); c.setInstanceFollowRedirects(false); c.setConnectTimeout(20000); c.setReadTimeout(40000); c.setRequestProperty("User-Agent", "Qiu"); if (at > 0) c.setRequestProperty("Range", "bytes=" + at + "-"); int s = c.getResponseCode(); if (s < 300 || s >= 400) break; u = new URL(new URL(u), c.getHeaderField("Location")).toString(); if (!u.startsWith("https://")) throw new IOException("address is not safe"); }
            int s = c.getResponseCode(); if (s != 200 && s != 206) throw new IOException("HTTP " + s); if (s == 200) at = 0;
            try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(f, at > 0)) {
                byte[] b = new byte[1 << 18]; int r; long t = System.currentTimeMillis(), n = 0; count();
                while ((r = in.read(b)) > 0) { if (stop) throw new IOException("stopped"); o.write(b, 0, r); done += r; n += r; long k = System.currentTimeMillis(); if (k - t > 900) { speed = speed == 0 ? n * 1000 / (k - t) : (speed * 3 + n * 1000 / (k - t)) / 4; t = k; n = 0; Pc.changed(); } }
            }
            if (f.length() < p.size()) throw new IOException("the connection was cut");
        }
        phase = "verify"; Pc.changed(); if (!print(f).equals(p.sha())) { f.delete(); phase = ""; throw new IOException("the file arrived damaged"); }
        if (zip(p)) {
            File bin = new File(dir, "bin"); bin.mkdirs();
            try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(new FileInputStream(f)))) { ZipEntry e; while ((e = z.getNextEntry()) != null) { String n = new File(e.getName().replace('\\', '/')).getName(); if (!e.isDirectory() && n.matches("[\\w.+-]+\\.(dll|exe)")) Files.copy(z, new File(bin, n).toPath(), StandardCopyOption.REPLACE_EXISTING); } }
            Files.writeString(new File(bin, p.file() + ".ok").toPath(), p.sha()); f.delete();
        } else Files.move(f.toPath(), new File(dir, p.file()).toPath(), StandardCopyOption.REPLACE_EXISTING);
        phase = ""; Pc.changed();
    }

    /** The size and the fingerprint of a file, asked from its publisher's own server. */
    static Part ask(String file, String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(); c.setRequestMethod("HEAD"); c.setInstanceFollowRedirects(false); c.setConnectTimeout(20000); c.setReadTimeout(20000); c.setRequestProperty("User-Agent", "Qiu"); int s = c.getResponseCode(); String n = c.getHeaderField("X-Linked-Size"), e = String.valueOf(c.getHeaderField("X-Linked-ETag")).replace("\"", "");
        if (s >= 400 || n == null || !e.matches("[0-9a-f]{64}")) throw new IOException("no fingerprint for " + file + " (" + s + ")"); return new Part(file, url, Long.parseLong(n), e);
    }
    /** Brings one more file, and goes on from where it stopped. */
    static File bring(Part p) throws Exception {
        for (int i = 0; have(p) == null; i++) { if (dir.getUsableSpace() < p.size() - new File(dir, p.file() + ".part").length() + 3_000_000_000L) throw new IOException("no room on the disk: " + (dir.getUsableSpace() >> 20) + " MB free"); try { one(p); } catch (IOException e) { Pc.log(p.file() + " " + e); if (i >= 30) throw e; Thread.sleep(Math.min(15000, 1000L << Math.min(i, 4))); } }
        return have(p);
    }
    /** What the graphics card has and what other programs left of it. */
    static Device.Plan plan() {
        String name = ""; long all = -1, free = -1;
        try { Process p = new ProcessBuilder(new File(System.getenv("SystemRoot"), "System32/nvidia-smi.exe").getPath(), "--query-gpu=name,memory.total,memory.free", "--format=csv,noheader,nounits").redirectErrorStream(true).start(); String o = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).trim(); p.waitFor(6, TimeUnit.SECONDS); String[] x = o.split("\n")[0].split(","); if (x.length == 3) { name = x[0].trim().replace("NVIDIA GeForce ", ""); all = Long.parseLong(x[1].trim()); free = Long.parseLong(x[2].trim()); } } catch (Exception e) { Pc.log("nvidia-smi " + e); }
        long ram = ((com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean()).getTotalMemorySize() >> 20; return Device.pc(name, all, free, ram);
    }
    /** How the engine is set up on this card: how many words the helper guesses at once, how sure it has to be, the exactness of the memory of the conversation, and how much it reads in one go. */
    record Set(int n, double sure, String kv, int read) {
        static Set of(String t) { String[] x = t.split(","); return new Set(Integer.parseInt(x[0]), Double.parseDouble(x[1]), x[2], Integer.parseInt(x[3])); }
        public String toString() { return n + "," + sure + "," + kv + "," + read; }
    }
    private static final String PLACE = "b13368-dflash2-b"; private static volatile Set trying; static volatile boolean tuning;
    static Set set() { if (trying != null) return trying; String[] t = Pc.pref("tuned", "").split(" "); try { if (t.length == 2 && t[0].equals(PLACE)) return Set.of(t[1]); } catch (RuntimeException ignored) {} return new Set(7, 0, "", 512); }
    /** Writing and reading speed for one request: {written per second, read per second}. */
    private static double[] pace(String ask, int max) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + port + "/v1/chat/completions").openConnection(Proxy.NO_PROXY); c.setDoOutput(true); c.setReadTimeout(60000); c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer " + key);
        c.getOutputStream().write(new JSONObject().put("max_tokens", max).put("temperature", 0.2).put("cache_prompt", false).put("chat_template_kwargs", new JSONObject().put("enable_thinking", false)).put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", ask))).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        JSONObject t = new JSONObject(Web.readAll(c.getInputStream(), 400_000)).optJSONObject("timings"); return t == null ? new double[]{1, 1} : new double[]{Math.max(1, t.optDouble("predicted_per_second", 1)), Math.max(1, t.optDouble("prompt_per_second", 1))};
    }
    static double[] speeds() throws IOException { pace("Say hello.", 8); StringBuilder much = new StringBuilder(); for (int i = 0; i < 90; i++) much.append("Line ").append(i * 7919 % 1000).append(" of the list tells about the ").append(i % 7).append(" boxes near the old gate. "); double r = pace(much + "\nAnswer only OK.", 2)[1]; return new double[]{pace("Write a JavaScript snake game on a canvas with a grid, an apple, a score and touch control. Only code.", 700)[0], pace("ספר לי בקצרה איך עובד מנוע של מכונית.", 160)[0], r}; }
    /** Once on every computer: the same Hebrew, the same code and the same long text with one change at a time. What makes a usual piece of work quicker stays. */
    private static void tune() {
        if (tuning || building || Pc.pref("tuned", "").startsWith(PLACE + " ")) return; tuning = true;
        Link.run(() -> { try {
            StringBuilder say = new StringBuilder(), much = new StringBuilder(); for (int i = 0; i < 170; i++) much.append("Line ").append(i * 7919 % 1000).append(" of the list tells about the ").append(i % 7).append(" boxes near the old gate. "); Set best = set(); double low = 1e9; double[] top = new double[3]; boolean first = true;
            for (int k = 0; k < 6; k++) {
                Set t = k == 0 ? best : k == 1 ? new Set(7, .3, best.kv, best.read) : k == 2 ? new Set(7, .55, best.kv, best.read) : k == 3 ? new Set(best.n, best.sure, "f16", best.read) : k == 4 ? new Set(best.n, best.sure, best.kv, 1024) : new Set(best.n, best.sure, best.kv, 2048);
                synchronized (Own.class) { if (Pc.busy || building || System.currentTimeMillis() - Pc.askedAt < 30000) return; /* somebody is waiting for an answer: another time */ if (!first) { trying = t; kill(); ensure(); } first = false; if (!ahead) { if (k == 0) return; continue; } }
                pace("שלום", 4); double he = (pace("כתוב שלוש פסקאות קצרות על הים בחורף.", 220)[0] + pace("ספר לי בקצרה איך עובד מנוע של מכונית.", 220)[0]) / 2, code = pace("Write a JavaScript function that draws a snake on a canvas, with a grid and an apple. Only code.", 320)[0], read = pace(much + "\nAnswer only OK.", 2)[1];
                double time = 300 / he + 1300 / code + 7000 / read; say.append(String.format(Locale.US, "%s: Hebrew %.0f, code %.0f, reading %.0f, work %.1f s\n", t, he, code, read, time)); if (time < low * .985) { low = time; best = t; top = new double[]{he, code, read}; }
            }
            Pc.setPref("tuned", PLACE + " " + best); Pc.setPref("tps", Math.round(top[0]) + "/" + Math.round(top[1])); boolean same = best.equals(trying); trying = null; Pc.log("tuned " + best); Files.writeString(new File(dir, "speed.txt").toPath(), new Date() + "\n" + card + "\n" + say + "best " + best + "\n"); if (!same) synchronized (Own.class) { kill(); ensure(); }
        } catch (Exception e) { Pc.log("tune " + e); trying = null; } finally { trying = null; tuning = false; Pc.changed(); } });
    }
    static volatile Device.Plan now;
    static boolean alive() { return engine != null && engine.isAlive(); }
    static void kill() { Process p = engine; engine = null; if (p != null) { p.destroy(); try { if (!p.waitFor(4, TimeUnit.SECONDS)) p.destroyForcibly(); } catch (InterruptedException ignored) {} } }
    /** A larger model that is there only for building games. It is used when its files are here, and Megamix comes back right after. The first way that starts is taken. */
    record Builder(String name, String[] files, int ctx, String... ways) {}
    static final Builder[] BUILDERS = {};
    static volatile boolean building; static volatile String builder = ""; static volatile long buildAt; private static volatile boolean broken;
    static Builder larger() { if (broken || !Pc.flag("builder", true)) return null; for (Builder b : BUILDERS) { boolean all = true; for (String f : b.files) all &= new File(dir, f).isFile(); if (all) return b; } return null; }
    /** Puts the larger model on the card. Without one, or when it does not start, Megamix builds. */
    static synchronized String build() throws Exception {
        Builder b = larger(); buildAt = System.currentTimeMillis(); if (b == null || alive() && building) return ensure(); kill(); building = true; now = now == null ? plan() : now;
        for (String way : b.ways) {
            try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) { port = s.getLocalPort(); } List<String> a = new ArrayList<>(List.of(new File(dir, "bin/llama-server.exe").getPath(), "--host", "127.0.0.1", "--port", "" + port, "--jinja", "--prio", "2", "-c", "" + b.ctx)); for (String x : way.trim().split("\\s+")) a.add(x.startsWith("{") ? new File(dir, b.files[x.charAt(1) - '0']).getPath() : x);
            File log = new File(dir, "builder.log"); ProcessBuilder pb = new ProcessBuilder(a).directory(new File(dir, "bin")).redirectErrorStream(true).redirectOutput(log); pb.environment().put("LLAMA_API_KEY", key); Process p = engine = pb.start(); p.getOutputStream().close(); builder = b.name;
            for (int i = 0; i < 480 && p.isAlive(); i++) { Thread.sleep(250); try { Pc.get("http://127.0.0.1:" + port + "/health", 1500); Pc.log("builder " + b.name + " on"); return "http://127.0.0.1:" + port; } catch (IOException ignored) {} } Pc.log("builder did not start: " + Web.cut(Pc.slurp(log).replaceAll("(?s)^.*(.{400})$", "$1"), 400)); kill();
        }
        building = false; broken = true; builder = ""; return ensure();
    }
    /** The game is done: the quick model for talking comes back. */
    static synchronized void talk() { if (!building) return; building = false; builder = ""; kill(); try { ensure(); } catch (Exception e) { Pc.log("talk " + e); } }
    /** Starts it: everything on the card with the helper, then without the helper, then on the processor. */
    static synchronized String ensure() throws Exception {
        if (alive()) return "http://127.0.0.1:" + port;
        if (!ready()) throw new IOException("המודל עוד לא ירד. ההורדה ממשיכה, ואפשר לראות אותה במסך הראשון.");
        String why = ""; Device.Plan plan = now = plan(); Pc.log("plan " + plan.say());
        for (int way = 0; way < 3; way++) {
            try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) { port = s.getLocalPort(); }
            List<String> a = new ArrayList<>(List.of(new File(dir, "bin/llama-server.exe").getPath(), "--host", "127.0.0.1", "--port", "" + port, "-m", have(MEGA).getPath(), "--mmproj", have(EYES).getPath(), "-c", "" + plan.ctx, "-np", Pc.ONLY ? "2" : "4", "--prio", Pc.ONLY ? "2" : "0", "--ctx-checkpoints", "8", "--kv-unified", "--no-cache-idle-slots", "--jinja", "-fa", "on", "--cache-ram", "1500")); if (way == 2) a.addAll(List.of("-ngl", "0")); else if (!plan.layers.isEmpty()) a.addAll(List.of("-ngl", plan.layers)); Set set = set(); String kv = set.kv.isEmpty() ? plan.packed ? "q8_0" : "f16" : set.kv; a.addAll(List.of("-ctk", kv, "-ctv", kv, "-b", "2048", "-ub", "" + set.read)); if (!plan.eyesOnCard) a.add("--no-mmproj-offload"); if (way == 0 && !plan.helper) continue;
            if (way == 0) a.addAll(List.of("-md", have(AHEAD).getPath(), "-ngld", "99", "--spec-type", "ngram-mod,draft-dflash2", "--spec-draft-n-max", "" + set.n, "--spec-draft-p-min", "" + set.sure)); else a.addAll(List.of("--spec-type", "ngram-mod"));
            File log = new File(dir, "engine.log"); ProcessBuilder pb = new ProcessBuilder(a).directory(new File(dir, "bin")).redirectErrorStream(true).redirectOutput(log); pb.environment().put("LLAMA_API_KEY", key); Process p = engine = pb.start(); p.getOutputStream().close();
            for (int i = 0; i < 480 && p.isAlive(); i++) { Thread.sleep(250); try { Pc.get("http://127.0.0.1:" + port + "/health", 1500); ahead = way == 0; tune(); for (String l : Pc.slurp(log).split("\n")) if (l.matches(".*(CUDA0|Vulkan0).*(RTX|GTX|Intel|Radeon|NVIDIA).*")) { card = l.replaceAll("^.*?((NVIDIA |Intel|AMD )[^,\\[(]*).*$", "$1").trim(); break; } Pc.log("engine on, way " + way + " " + card); return "http://127.0.0.1:" + port; } catch (IOException ignored) {} }
            why = Web.cut(Pc.slurp(log).replaceAll("(?s)^.*(.{400})$", "$1").replaceAll("\\s+", " "), 400); Pc.log("engine way " + way + " did not start: " + why); kill();
        }
        throw new IOException("המנוע לא עלה. הסיבה כתובה בקובץ " + new File(dir, "engine.log") + ".");
    }
    static JSONObject state() { return new JSONObject().put("on", on).put("done", done).put("total", total).put("speed", speed).put("phase", phase).put("error", error); }
}
