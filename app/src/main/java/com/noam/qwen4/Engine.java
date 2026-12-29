package com.noam.qwen4;

import android.app.ActivityManager;
import android.content.Context;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.util.*;

/** Starts and watches the native engine process. */
public class Engine {
    enum S { OFF, STARTING, ON, FAILED }
    final Context c;
    final Llm llm;
    volatile S state = S.OFF;
    volatile String error = "";
    private Process proc;
    final ArrayDeque<String> log = new ArrayDeque<>();
    volatile long loadedAt;

    Engine(Context c, Llm l) { this.c = c; llm = l; }

    /** The fast cores, less one or two that stay free for the screen. With every core taken the whole phone stutters, and the engine gains almost nothing. */
    static int threads(int asked) {
        if (asked > 0) return asked;
        int n = 0, all = Runtime.getRuntime().availableProcessors();
        long max = 0;
        List<Long> f = new ArrayList<>();
        for (int i = 0; i < all; i++) try {
            long v = Long.parseLong(Core.slurp(new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq")).trim());
            f.add(v); max = Math.max(max, v);
        } catch (Exception ignored) {}
        for (long v : f) if (v * 10 >= max * 6) n++; // skip only the slow efficiency cores
        return Math.max(2, Math.min(6, Math.min(n == 0 ? all - 2 : n, all - 2)));
    }
    static int ctx(String tier) { return Integer.parseInt(Core.pref("ctx", Models.gguf(tier) ? "16384" : "32768")); }

    synchronized void ensure() throws Exception {
        String remote = Core.pref("engineUrl", "");
        if (!remote.isEmpty()) { // developer option: an engine on another machine
            llm.base = remote; llm.key = "";
            if (!healthy()) throw new IOException("אין תשובה מ-" + remote);
            state = S.ON;
            return;
        }
        if (state == S.ON && proc != null && proc.isAlive()) return;
        String tier = Core.tier();
        if (!Core.models.ready(tier)) throw new IOException(tier.equals("local") ? "קובץ המודל לא נמצא בטלפון. בחר מודל אחר בהגדרות." : "המודל עוד לא ירד לטלפון. ההורדה נמצאת בהגדרות.");
        boolean gpu = Core.flag("gpu", true);
        if (Models.gguf(tier)) {
            String way = Core.pref(tuned(tier), "");
            if (way.equals("gpu") && graphics() || way.equals("arm") && kernels()) try { start(tier, way, true); return; }
                catch (InterruptedIOException e) { throw e; }
                catch (Exception e) { if (Core.stopping) throw e; Core.setPref(tuned(tier), "cpu"); } // it stopped working: the ordinary way from now on
            try { start(tier, false, true); }
            catch (InterruptedIOException e) { throw e; }
            catch (Exception e) { if (Core.stopping || Core.models.helper(tier) == null) throw e; start(tier, false, false); } // once more without the helper
            return;
        }
        try { start(tier, gpu, true); }
        catch (InterruptedIOException e) { throw e; }
        catch (Exception first) { // some phones reject the graphics path or the fastest CPU build: step down once each
            if (Core.stopping) throw first;
            try { start(tier, false, true); Core.setFlag("gpu", false); }
            catch (Exception second) { if (Core.stopping) throw second; start(tier, false, false); }
        }
    }

    boolean graphics() { return new File(c.getApplicationInfo().nativeLibraryDir, "libllama_gpu.so").isFile(); }
    /** The engine with Arm's own fast arithmetic. It keeps the weights in memory in another order, so the phone needs room for that. */
    boolean kernels() {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        c.getSystemService(ActivityManager.class).getMemoryInfo(m);
        return m.totalMem >> 20 > 10500 && new File(c.getApplicationInfo().nativeLibraryDir, "libllama_arm.so").isFile() && Core.slurp(new File("/proc/cpuinfo")).contains(" i8mm");
    }
    static String tuned(String tier) { return tuned(tier, false); }
    private static String tuned(String tier, boolean kept) { File w = Core.models.weights(tier); return (kept ? "way_" : "way2_") + Integer.toHexString((w.getPath() + w.length()).hashCode()); }
    volatile boolean tuning;
    /** Once for each model: the same short job on the processor and on the graphics chip. The faster one that also answers correctly is kept. */
    void tune(String tier) throws Exception {
        if (!Models.gguf(tier) || !graphics() && !kernels() || !Core.pref(tuned(tier), "").isEmpty() || !Core.pref("engineUrl", "").isEmpty()) return;
        tuning = true;
        try {
            java.util.Map<String, Double> took = new java.util.HashMap<>();
            StringBuilder note = new StringBuilder();
            List<String> ways = new ArrayList<>(Arrays.asList("cpu"));
            if (graphics() && !Core.pref(tuned(tier, true), "").equals("cpu")) ways.add("gpu"); // an earlier version already found it slower here
            if (kernels()) ways.add("arm"); // last, because it usually wins and then stays loaded
            String last = "";
            for (String g : ways) {
                String he = g.equals("gpu") ? "גרפי" : g.equals("arm") ? "מעבד מואץ" : "מעבד";
                try {
                    long t0 = System.currentTimeMillis();
                    last = g;
                    start(tier, g, true);
                    double load = (System.currentTimeMillis() - t0) / 1000.0;
                    if (Core.busy) return;
                    llm.arm();
                    StringBuilder q = new StringBuilder("Here is a list of words.\n");
                    for (int i = 0; i < 24; i++) q.append("apple river stone cloud table green ");
                    q.append("\nIgnore the list. Write the numbers from 1 to 20 separated by commas. Nothing else.");
                    Llm.Out o = llm.chat(new org.json.JSONArray().put(new JSONObject().put("role", "user").put("content", q.toString())), null, false, 0, false, 60, 0.0, null);
                    if (Core.busy) return;
                    boolean sane = o.text.replaceAll("\\s", "").contains("1,2,3,4,5,6,7,8,9,10,11,12");
                    if (o.tps <= 0 || o.pps <= 0 || !sane) { note.append(he).append(": לא ענה נכון. "); continue; }
                    took.put(g, 500 / o.pps + 150 / o.tps + load / 16);
                    note.append(he).append(" ").append(Math.round(o.tps)).append(" לשנייה בכתיבה, ").append(Math.round(o.pps)).append(" בקריאה. ");
                } catch (InterruptedIOException e) { return; }
                catch (Exception e) { if (Core.busy) return; if (!g.equals("cpu")) note.append(he).append(": לא עלה בטלפון הזה. "); }
            }
            double cpu = took.getOrDefault("cpu", 1e9), arm = took.getOrDefault("arm", 1e9), gpu = took.getOrDefault("gpu", 1e9);
            // the screen is drawn by the same graphics chip, so it has to be much faster to be worth it
            String way = gpu < Math.min(cpu, arm) * .7 ? "gpu" : arm < cpu * .96 ? "arm" : "cpu";
            Core.setPref("way_note", note.toString());
            Core.setPref(tuned(tier), way);
            if (!way.equals(last)) kill(); // the last one started is not the one that won
        } finally { tuning = false; }
    }

    private void start(String tier, boolean gpu, boolean fast) throws Exception { start(tier, gpu ? "gpu" : "cpu", fast); }
    private void start(String tier, String way, boolean fast) throws Exception {
        boolean gpu = way.equals("gpu");
        kill(); ready = null;
        state = S.STARTING; error = "";
        Core.changed();
        File lib = new File(c.getApplicationInfo().nativeLibraryDir);
        String feat = Core.slurp(new File("/proc/cpuinfo"));
        File bin = new File(lib, fast && (feat.contains(" i8mm")) ? "libquanta_core_i8mm.so" : "libquanta_core.so");
        int port;
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) { port = s.getLocalPort(); }
        String key = UUID.randomUUID().toString();
        File work = new File(c.getFilesDir(), "engine"), kv = new File(work, "kv"), spill = new File(work, "spill"), slots = new File(work, "slots");
        kv.mkdirs(); spill.mkdirs(); slots.mkdirs();
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        c.getSystemService(ActivityManager.class).getMemoryInfo(mi);
        int mib = (int) (mi.totalMem >> 20);
        int ctx = ctx(tier);
        Core.agent.ctx = ctx;
        List<String> a = new ArrayList<>(Arrays.asList(bin.getPath(), "--server", "--host", "127.0.0.1", "--port", "" + port,
            "--model", Core.models.file(Models.main(tier)).getPath(), "--alias", "qwen4", "--ctx-size", "" + ctx,
            "--threads", "" + threads(Integer.parseInt(Core.pref("threads", "0"))), "--slot-save-path", slots.getPath(), "--log-progress",
            "--ram-reserve-mib", "" + Math.max(1024, Math.min(6656, mib * 68 / 100 - 1600)),
            "--kv-cache-dir", kv.getPath(), "--kv-k4v4", "--kv-binkv-q4", "--kv-binkv-adaptive",
            "--ple-file", Core.models.file(Models.PLE).getPath(),
            "--dflash2", Core.models.file(Models.DRAFT).getPath(), "--moe-spec-budget", "0", "--spec-k", "7", "--draft-conf", "0.35",
            "--mmproj", Core.models.file(Models.EYES).getPath()));
        if (Models.gguf(tier)) {
            a = new ArrayList<>(Arrays.asList(new File(lib, gpu ? "libllama_gpu.so" : way.equals("arm") ? "libllama_arm.so" : "libllama_server.so").getPath(), "--host", "127.0.0.1", "--port", "" + port, "-m", Core.models.weights(tier).getPath(), "--alias", "qwen4",
                "-c", "" + ctx, "-t", "" + threads(Integer.parseInt(Core.pref("threads", "0"))), "-tb", "" + Math.max(2, Math.min(7, Runtime.getRuntime().availableProcessors() - 2)), "-np", "2", "--kv-unified", "--no-cache-idle-slots", "--jinja", "-fa", "on",
                // memory: the engine may otherwise keep gigabytes of old conversations and 32 snapshots, and Android starts closing apps
                "--cache-ram", mib > 11000 ? "1000" : "500", "--ctx-checkpoints", "6", "--prio", "-1", "--poll", "50"));
            Library.Meta m = Library.read(Core.models.weights(tier));
            if (m != null && !m.hasTemplate) { // converted files often lose the conversation format; without it the engine assumes Qwen's
                if (m.arch.equals("gemma4")) a.addAll(Arrays.asList("--chat-template-file", asset("templates/gemma4.jinja", work).getPath()));
                else if (m.arch.startsWith("gemma")) a.addAll(Arrays.asList("--chat-template", "gemma"));
                else if (m.arch.equals("llama")) a.addAll(Arrays.asList("--chat-template", "llama3"));
            }
            a.addAll(gpu ? Arrays.asList("-ngl", "99", "--no-mmproj-offload") : Arrays.asList("-ngl", "0"));
            a.addAll(Arrays.asList("--slot-save-path", slots.getPath()));
            File h = Core.models.helper(tier);
            if (fast && h != null && h.canRead()) a.addAll(Arrays.asList("-md", h.getPath(), "--spec-type", "draft-mtp", "--spec-draft-n-max", "3", "-ngld", gpu ? "99" : "0"));
            if (Core.models.eyes(tier).canRead()) a.addAll(Arrays.asList("--mmproj", Core.models.eyes(tier).getPath()));
        } else {
        if (!Core.pref("mode", "fast").equals("best")) a.addAll(Arrays.asList("--moe-eq4", "--k", "6"));
        if (ctx >= 32768) a.addAll(Arrays.asList("--kv-mflash", "--kv-spill-dir", spill.getPath()));
        if (!gpu) a.addAll(Arrays.asList("--compute-mode", "cpu"));
        }
        ProcessBuilder b = new ProcessBuilder(a).directory(work).redirectErrorStream(true);
        b.environment().put("TMPDIR", work.getPath());
        b.environment().put("LLAMA_API_KEY", key);
        b.environment().put("QUANTA_GPU_CAP_PCT", gpu ? "100" : "0");
        b.environment().put("QUANTA_SPEC_ADAPTIVE", "1");
        b.environment().put("QUANTA_THERMAL_ADAPTIVE", "1");
        Process p = b.start();
        proc = p;
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String l;
                while ((l = r.readLine()) != null) synchronized (log) { if (log.size() > 300) log.removeFirst(); log.add(Web.cut(l, 300)); }
            } catch (IOException ignored) {}
            if (proc == p && state == S.ON) {
                state = S.OFF;
                if (way.equals("arm") && !tuning) { // closed twice for lack of memory: the engine that needs less, from now on
                    int n = Integer.parseInt(Core.pref("arm_closed", "0")) + 1;
                    Core.setPref("arm_closed", "" + n);
                    if (n >= 2) Core.setPref(tuned(tier), "cpu");
                }
                Core.changed();
            } // Android closed it to free memory
        });
        t.setDaemon(true);
        t.start();
        llm.base = "http://127.0.0.1:" + port;
        llm.key = key;
        llm.sides = Models.gguf(tier);
        long t0 = System.currentTimeMillis();
        while (System.currentTimeMillis() - t0 < 150000) {
            Thread.sleep(200);
            if (Core.stopping) { kill(); throw new InterruptedIOException("cancelled"); }
            if (!p.isAlive()) break;
            if (healthy()) { state = S.ON; loadedAt = System.currentTimeMillis(); Core.changed(); return; }
        }
        kill();
        state = S.FAILED;
        error = tail(4);
        Core.changed();
        throw new IOException("המנוע לא עלה. " + error);
    }

    private File asset(String name, File dir) throws IOException {
        File f = new File(dir, name.replaceAll("^.*/", ""));
        try (InputStream i = c.getAssets().open(name)) { Core.spit(f, Web.readAll(i, 1 << 20)); }
        return f;
    }

    /** Reads the instructions ahead of the first question. For .gguf models the result is kept on disk, so next time it loads in a moment. */
    void prime() throws Exception { prime(Level.of(Core.pref("level", "low")).thinks()); }
    private Boolean ready; // which of the two starts is in the engine now
    /** A level that thinks begins with other instructions. Both beginnings are kept on disk, so changing the level costs a moment and not a full reading. */
    void prime(boolean think) throws Exception {
        String tier = Core.tier();
        if (ready != null && ready == think) return;
        ready = think;
        if (!Models.gguf(tier) || !Core.pref("engineUrl", "").isEmpty()) { Core.agent.prime(think); return; }
        File w = Core.models.weights(tier), slots = new File(c.getFilesDir(), "engine/slots");
        String id = "s" + Integer.toHexString((w.getPath() + w.length() + ctx(tier) + BuildConfig.VERSION_CODE + Core.pref(tuned(tier), "") + Core.agent.fixedText()).hashCode()), other = id + (think ? "a" : "b") + ".bin";
        id += (think ? "b" : "a") + ".bin";
        if (new File(slots, id).isFile() && slot("restore", id)) return;
        File[] old = slots.listFiles();
        if (old != null) for (File f : old) if (!f.getName().equals(other)) f.delete();
        Core.agent.prime(think);
        slot("save", id);
    }
    volatile boolean reading;
    private String saved(boolean think) {
        String tier = Core.tier(); File w = Core.models.weights(tier);
        return "s" + Integer.toHexString((w.getPath() + w.length() + ctx(tier) + BuildConfig.VERSION_CODE + Core.pref(tuned(tier), "") + Core.agent.fixedText()).hashCode()) + (think ? "b" : "a") + ".bin";
    }
    /** Is the beginning for hard questions on the disk? Without it a hard question would first wait a minute. */
    boolean deepReady() { return Models.gguf(Core.tier()) && new File(c.getFilesDir(), "engine/slots/" + saved(true)).isFile(); }
    void second() throws Exception {
        if (!Models.gguf(Core.tier()) || deepReady() || !Core.pref("engineUrl", "").isEmpty()) return;
        reading = true;
        try { prime(true); } finally { reading = false; if (!Core.busy) prime(false); }
    }
    private boolean slot(String act, String file) {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(llm.base + "/slots/0?action=" + act).openConnection();
            h.setConnectTimeout(1500); h.setReadTimeout(60000);
            h.setRequestMethod("POST"); h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json");
            h.setRequestProperty("Authorization", "Bearer " + llm.key);
            h.getOutputStream().write(("{\"filename\":\"" + file + "\"}").getBytes());
            boolean ok = h.getResponseCode() == 200;
            h.disconnect();
            return ok;
        } catch (IOException e) { return false; }
    }

    String tail(int n) {
        synchronized (log) {
            List<String> l = new ArrayList<>(log);
            return String.join("\n", l.subList(Math.max(0, l.size() - n), l.size()));
        }
    }
    boolean healthy() {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(llm.base + "/health").openConnection();
            h.setConnectTimeout(700); h.setReadTimeout(2500);
            boolean ok = h.getResponseCode() == 200;
            h.disconnect();
            return ok;
        } catch (Exception e) { return false; }
    }
    synchronized void kill() {
        Process p = proc;
        proc = null;
        if (p != null) { p.destroy(); try { if (!p.waitFor(1500, java.util.concurrent.TimeUnit.MILLISECONDS)) p.destroyForcibly(); } catch (InterruptedException ignored) {} }
        if (state != S.OFF) { state = S.OFF; Core.changed(); }
    }
}
