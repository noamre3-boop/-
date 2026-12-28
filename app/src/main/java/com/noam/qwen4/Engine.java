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

    static int threads(int asked) {
        if (asked > 0) return asked;
        int n = 0;
        long max = 0;
        List<Long> f = new ArrayList<>();
        for (int i = 0; i < Runtime.getRuntime().availableProcessors(); i++) try {
            long v = Long.parseLong(Core.slurp(new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq")).trim());
            f.add(v); max = Math.max(max, v);
        } catch (Exception ignored) {}
        for (long v : f) if (v * 10 >= max * 6) n++; // skip only the slow efficiency cores
        return Math.max(4, Math.min(6, n == 0 ? 6 : n));
    }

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

    private void start(String tier, boolean gpu, boolean fast) throws Exception {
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
        int ctx = Integer.parseInt(Core.pref("ctx", "32768"));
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
            a = new ArrayList<>(Arrays.asList(new File(lib, "libllama_server.so").getPath(), "--host", "127.0.0.1", "--port", "" + port, "-m", Core.models.weights(tier).getPath(), "--alias", "qwen4",
                "-c", "" + ctx, "-t", "" + threads(Integer.parseInt(Core.pref("threads", "0"))), "-tb", "" + Math.max(4, Math.min(8, Runtime.getRuntime().availableProcessors())), "-np", "1", "--jinja", "-fa", "on")); // reading uses every core, writing only the fast ones
            Library.Meta m = Library.read(Core.models.weights(tier));
            if (m != null && !m.hasTemplate) { // converted files often lose the conversation format; without it the engine assumes Qwen's
                if (m.arch.equals("gemma4")) a.addAll(Arrays.asList("--chat-template-file", asset("templates/gemma4.jinja", work).getPath()));
                else if (m.arch.startsWith("gemma")) a.addAll(Arrays.asList("--chat-template", "gemma"));
                else if (m.arch.equals("llama")) a.addAll(Arrays.asList("--chat-template", "llama3"));
            }
            a.addAll(Arrays.asList("--slot-save-path", slots.getPath()));
            File h = Core.models.helper(tier);
            if (fast && h != null && h.canRead()) a.addAll(Arrays.asList("-md", h.getPath(), "--spec-type", "draft-mtp", "--spec-draft-n-max", "3"));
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
            if (proc == p && state == S.ON) { state = S.OFF; Core.changed(); } // Android closed it to free memory
        });
        t.setDaemon(true);
        t.start();
        llm.base = "http://127.0.0.1:" + port;
        llm.key = key;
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
    void prime() throws Exception { prime(Level.of(Core.pref("level", "medium")).thinks()); }
    private Boolean ready; // which of the two starts is in the engine now
    /** A level that thinks begins with other instructions. Both beginnings are kept on disk, so changing the level costs a moment and not a full reading. */
    void prime(boolean think) throws Exception {
        String tier = Core.tier();
        if (ready != null && ready == think) return;
        ready = think;
        if (!Models.gguf(tier) || !Core.pref("engineUrl", "").isEmpty()) { Core.agent.prime(think); return; }
        File w = Core.models.weights(tier), slots = new File(c.getFilesDir(), "engine/slots");
        String id = "s" + Integer.toHexString((w.getPath() + w.length() + Core.pref("ctx", "") + BuildConfig.VERSION_CODE + Core.agent.fixedText()).hashCode()), other = id + (think ? "a" : "b") + ".bin";
        id += (think ? "b" : "a") + ".bin";
        if (new File(slots, id).isFile() && slot("restore", id)) return;
        File[] old = slots.listFiles();
        if (old != null) for (File f : old) if (!f.getName().equals(other)) f.delete();
        Core.agent.prime(think);
        slot("save", id);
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
