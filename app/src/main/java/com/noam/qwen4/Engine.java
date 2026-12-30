package com.noam.qwen4;

import android.app.ActivityManager;
import android.content.Context;
import org.json.JSONObject;
import org.json.JSONArray;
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

    Engine(Context c, Llm l) { this.c = c; llm = l; Road.bin = new File(c.getApplicationInfo().nativeLibraryDir, "libroad.so"); }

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
    static int ctx(String tier) { return Integer.parseInt(Core.pref("ctx", Models.gguf(tier) ? "" + plan().ctx : "32768")); }
    /** How this phone is set up, from its own numbers. */
    static Device.Plan plan() { ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo(); Core.c.getSystemService(ActivityManager.class).getMemoryInfo(m); return Device.phone(m.totalMem >> 20); }

    private Link.Door door; private volatile String far = ""; private long looked, sure;
    /** Does the model run on the user's computer right now? */
    boolean far() { return !far.isEmpty() && state == S.ON; }
    String farCard() { return far; }
    static JSONObject pair() { try { String t = Core.pref("pc", ""); return t.isEmpty() || !Core.flag("pcOn", true) ? null : new JSONObject(t); } catch (org.json.JSONException e) { return null; } }
    private void home() { far = ""; Llm.shift = 0; llm.exact = llm.one = false; llm.sides = true; if (door != null) { door.close(); door = null; } }
    private boolean ears; private volatile JSONObject found; private volatile long foundAt;
    /** Without this the way to the computer would only notice a new network when it stops answering. */
    private void moved() { if (ears) return; ears = true; try { c.getSystemService(android.net.ConnectivityManager.class).registerDefaultNetworkCallback(new android.net.ConnectivityManager.NetworkCallback() { @Override public void onAvailable(android.net.Network n) { sure = 0; new Thread(() -> Link.road.tell("net")).start(); } }); } catch (RuntimeException ignored) {} }
    /** Moves to the computer when it is there, and back to the phone when it is not. */
    private boolean computer() {
        JSONObject pc = pair(); long now = System.currentTimeMillis(); if (pc != null) moved(); if (pc == null) { if (door != null) { home(); state = S.OFF; } return false; }
        if (door != null && state == S.ON && now - sure < 15000) return true;
        JSONObject here = now - foundAt < 60000 ? found : null; found = null;
        if (door == null && state == S.ON && here == null) { // the phone's own model is working, so nobody waits: the computer is looked for on the side
            if (now - looked > 30000) { looked = now; final JSONObject to = pc; new Thread(() -> { JSONObject f = Link.reach(to, 14000); if (f == null) return; foundAt = System.currentTimeMillis(); found = f; Core.work.submit(() -> { try { if (!Core.busy) ensure(); } catch (Exception ignored) {} }); }).start(); } return false; }
        try {
            JSONObject p = here != null ? here : Link.reach(pc, 12000); if (p == null) throw new IOException("המחשב לא עונה, לא בבית ולא דרך האינטרנט"); if (!p.toString().equals(pc.toString())) Core.setPref("pc", p.toString()); pc = p;
            if (door == null) { Core.status = "מתחבר למחשב"; Core.changed(); } JSONObject e = Link.say(pc, "engine", 2500, 110000); if (e.has("error")) throw new IOException(e.getString("error"));
            if (door == null) { kill(); state = S.STARTING; door = new Link.Door(pc); } else door.to = pc;
            llm.base = "http://127.0.0.1:" + door.port(); llm.key = e.getString("key"); llm.sides = true; Llm.shift = e.optInt("shift", 2); llm.exact = llm.one = e.optBoolean("one"); Core.agent.ctx = e.optInt("ctx", 24576); opening = null; far = e.optString("card", "המחשב"); state = S.ON; sure = System.currentTimeMillis(); error = ""; Core.setPref("pcWhy", ""); Core.setPref("pcTps", e.optString("tps")); Core.changed(); return true;
        } catch (Exception e) { Core.setPref("pcWhy", String.valueOf(e.getMessage())); if (door != null || state == S.STARTING) { home(); state = S.OFF; Core.changed(); } return false; }
    }

    /** Asks the computer for the larger model while a game is built. An older Qiu there does not know the question, then it stays as it is. Returns its name, or "". */
    String larger(boolean on) {
        JSONObject pc = pair(); if (pc == null || door == null || !far()) return ""; try { JSONObject e = Link.say(door.to, on ? "build" : "talk", 3000, 120000); if (e.has("error")) return ""; llm.key = e.optString("key", llm.key); String n = e.optString("builder"); llm.sides = n.isEmpty(); sure = System.currentTimeMillis(); return n; } catch (Exception e) { return ""; }
    }

    synchronized void ensure() throws Exception {
        String remote = Core.pref("engineUrl", "");
        if (!remote.isEmpty()) { // developer option: an engine on another machine
            llm.base = remote; llm.key = "";
            if (!healthy()) throw new IOException("אין תשובה מ-" + remote);
            state = S.ON;
            return;
        }
        if (computer()) return;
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
    private static String tuned(String tier, boolean kept) { File w = Core.models.weights(tier); return (kept ? "way_" : "way3_") + Integer.toHexString((w.getPath() + w.length()).hashCode()); }
    volatile boolean tuning, asked;
    /** Does this processor have Arm's matrix unit? In the Galaxy S26 it has. */
    static boolean matrix() { return Core.slurp(new File("/proc/cpuinfo")).contains(" sme"); }
    /** How the engine sits on the cores: t = how many, b = held on the fastest ones, u = the phone decides, s = how many of them use the matrix unit (- = the engine decides). */
    static String shape(String tier) { return Core.pref("shape_" + tuned(tier), ""); }
    private String trial = "";
    /** The fastest n cores as a mask. */
    static String mask(int n) {
        int all = Runtime.getRuntime().availableProcessors(); List<long[]> l = new ArrayList<>();
        for (int i = 0; i < all; i++) { long v = 0; try { v = Long.parseLong(Core.slurp(new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq")).trim()); } catch (Exception ignored) {} l.add(new long[]{v, i}); }
        l.sort((a, b) -> a[0] != b[0] ? Long.compare(b[0], a[0]) : Long.compare(b[1], a[1]));
        long m = 0; for (int i = 0; i < Math.min(n, l.size()); i++) m |= 1L << l.get(i)[1];
        return "0x" + Long.toHexString(m);
    }
    /** One short job: seconds for a usual question, words a second written and read. null: did not start or answered nonsense. */
    private double[] job(String tier, String way, String shape, StringBuilder note, String he) throws Exception {
        try {
            long t0 = System.currentTimeMillis(); trial = shape;
            start(tier, way, true);
            double load = (System.currentTimeMillis() - t0) / 1000.0;
            if (Core.busy) throw new InterruptedIOException("busy");
            llm.arm();
            StringBuilder q = new StringBuilder("Here is a list of words.\n");
            for (int i = 0; i < 24; i++) q.append("apple river stone cloud table green ");
            q.append("\nIgnore the list. Write the numbers from 1 to 20 separated by commas. Nothing else.");
            Llm.Out o = llm.chat(new org.json.JSONArray().put(new JSONObject().put("role", "user").put("content", q.toString())), null, false, 0, false, 60, 0.0, null);
            if (Core.busy) throw new InterruptedIOException("busy");
            if (o.tps <= 0 || o.pps <= 0 || !o.text.replaceAll("\\s", "").contains("1,2,3,4,5,6,7,8,9,10,11,12")) { note.append(he).append(": לא ענה נכון. "); return null; }
            note.append(he).append(" ").append(Math.round(o.tps)).append(" לשנייה בכתיבה, ").append(Math.round(o.pps)).append(" בקריאה. ");
            return new double[]{500 / o.pps + 150 / o.tps + load / 16, o.tps, o.pps};
        } catch (InterruptedIOException e) { throw e; }
        catch (Exception e) { if (Core.busy) throw new InterruptedIOException("busy"); if (!way.equals("cpu")) note.append(he).append(": לא עלה בטלפון הזה. "); return null; }
        finally { trial = ""; }
    }
    static String proof(String tier) { return "help_" + tuned(tier); }
    boolean unproven(String tier) { if (far()) return false; File h = Core.models.helper(tier); return h != null && h.getName().equals(Models.Q5T) && Core.pref(proof(tier), "").isEmpty() && Core.pref("engineUrl", "").isEmpty(); }
    /** Does guessing a whole block ahead pay on this phone? The same piece of code is written with it and without it. If it does not pay, the helper leaves the memory. */
    void prove(String tier) {
        try {
            double[] v = new double[2]; String q = "Write a small complete HTML page with a canvas breakout game: paddle, ball, bricks, score, touch control. Only the code.";
            for (int i = 0; i < 2; i++) { if (Core.busy) return; llm.arm(); llm.guess = i == 0; Llm.Out o = llm.chat(new org.json.JSONArray().put(new JSONObject().put("role", "user").put("content", q)), null, false, 0, false, 220, 0.2, null); v[i] = o.tps; }
            if (v[0] <= 0 || v[1] <= 0) return; boolean yes = v[0] > v[1] * 1.08;
            Core.setPref("way_note", Core.pref("way_note", "") + "ניחוש קדימה בקוד: " + Math.round(v[0]) + " לשנייה במקום " + Math.round(v[1]) + (yes ? ". " : ", לא משתלם, אז כבוי. "));
            Core.setPref(proof(tier), yes ? "yes" : "no"); if (!yes) kill();
        } catch (Exception ignored) {} finally { llm.guess = true; }
    }
    /** Once for each model: the same short job in every way this phone can run it, and then the winner on different numbers of cores. The fastest one that also answers correctly is kept. */
    void tune(String tier) throws Exception {
        if (!Models.gguf(tier) || !graphics() && !kernels() || !Core.pref(tuned(tier), "").isEmpty() || !Core.pref("engineUrl", "").isEmpty()) return;
        tuning = true;
        try {
            StringBuilder note = new StringBuilder();
            Core.setPref("shape_" + tuned(tier), "");
            double cpu = 1e9, arm = 1e9, gpu = 1e9, best; double[] r;
            r = job(tier, "cpu", "", note, "מעבד"); if (r != null) cpu = r[0];
            if (graphics() && (asked || Core.models.title2(tier).contains("gemma")) && !Core.pref(tuned(tier, true), "").equals("cpu")) { r = job(tier, "gpu", "", note, "גרפי"); if (r != null) gpu = r[0]; }
            if (kernels()) { r = job(tier, "arm", "", note, "מעבד מואץ"); if (r != null) arm = r[0]; }
            // the screen is drawn by the same graphics chip, so it has to be much faster to be worth it
            String way = gpu < Math.min(cpu, arm) * .7 ? "gpu" : arm < cpu * .96 ? "arm" : "cpu", shape = "", last = kernels() ? "arm" : "";
            best = way.equals("gpu") ? gpu : way.equals("arm") ? arm : cpu;
            if (!way.equals("gpu") && best < 1e8 && Core.pref("threads", "0").equals("0")) {
                boolean m = way.equals("arm") && matrix(); String[] tries = m ? new String[]{"t4bs-", "t4bs2", "t4bs0", "t8bs-"} : new String[]{"t4bs-", "t8bs-"};
                for (String x : tries) {
                    r = job(tier, way, x, note, x.charAt(1) + " ליבות" + (x.endsWith("s2") ? " עם יחידת AI כפולה" : x.endsWith("s0") ? " בלי יחידת AI" : "")); last = "";
                    if (r != null && r[0] < best * .97) { best = r[0]; shape = x; last = way + x; }
                }
            }
            if (way.equals("arm") && matrix()) note.append("יחידת ה-AI של המעבד זמינה. ");
            Core.setPref("way_note", note.toString()); Core.setPref("shape_" + tuned(tier), shape); Core.setPref(tuned(tier), way);
            if (!(way + shape).equals(last)) kill(); // the last one started is not the one that won
        } catch (InterruptedIOException e) { kill(); }
        finally { tuning = false; asked = false; }
    }

    private void start(String tier, boolean gpu, boolean fast) throws Exception { start(tier, gpu ? "gpu" : "cpu", fast); }
    private void start(String tier, String way, boolean fast) throws Exception {
        boolean gpu = way.equals("gpu");
        kill(); opening = null;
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
        boolean mine = tier.equals("local"); // a Qwen4 file the user brought: one .gguf that already holds everything
        if (mine && !Models.gguf(tier)) {
            for (String k : new String[]{"--model", "--ple-file", "--dflash2", "--mmproj", "--spec-k", "--draft-conf"}) { int i = a.indexOf(k); a.remove(i); a.remove(i); }
            a.addAll(Arrays.asList("--model", Core.models.weights(tier).getPath()));
            File d = Core.models.file(Models.QD);
            if (d.isFile() && Models.arch().equals("qwen4exp")) a.addAll(Arrays.asList("--dflash2", d.getPath(), "--spec-k", "4", "--draft-conf", "0.45"));
            if (Core.models.eyes(tier).canRead()) a.addAll(Arrays.asList("--mmproj", Core.models.eyes(tier).getPath()));
        }
        String sh = trial.isEmpty() ? shape(tier) : trial; int held = gpu || !Core.pref("threads", "0").equals("0") || !sh.matches("t\\d[bu]s[-\\d]") ? 0 : sh.charAt(1) - '0';
        if (Models.gguf(tier)) {
            a = new ArrayList<>(Arrays.asList(new File(lib, gpu ? "libllama_gpu.so" : way.equals("arm") ? "libllama_arm.so" : "libllama_server.so").getPath(), "--host", "127.0.0.1", "--port", "" + port, "-m", Core.models.weights(tier).getPath(), "--alias", "qwen4",
                "-c", "" + ctx, "-t", "" + (held > 0 ? held : threads(Integer.parseInt(Core.pref("threads", "0")))), "-tb", "" + Math.max(held, Math.max(2, Math.min(7, Runtime.getRuntime().availableProcessors() - 2))), "-np", "2", "--kv-unified", "--no-cache-idle-slots", "--jinja", "-fa", "on",
                // memory: the engine may otherwise keep gigabytes of old conversations and 32 snapshots, and Android starts closing apps
                "--cache-ram", mib > 11000 ? "1000" : "500", "--ctx-checkpoints", "6", "--prio", "0", "--poll", "50"));
            if (fast && ctx > 16384) a.addAll(Arrays.asList("-ctk", "q8_0", "-ctv", "q8_0")); // twice the conversation in the same memory
            Library.Meta m = Library.read(Core.models.weights(tier));
            if (m != null && !m.hasTemplate) { // converted files often lose the conversation format; without it the engine assumes Qwen's
                if (m.arch.equals("gemma4")) a.addAll(Arrays.asList("--chat-template-file", asset("templates/gemma4.jinja", work).getPath()));
                else if (m.arch.startsWith("gemma")) a.addAll(Arrays.asList("--chat-template", "gemma"));
                else if (m.arch.equals("llama")) a.addAll(Arrays.asList("--chat-template", "llama3"));
            }
            if (held > 0 && sh.charAt(2) == 'b') a.addAll(Arrays.asList("--cpu-mask", mask(held), "--cpu-mask-batch", mask(Math.max(held, Math.min(7, Runtime.getRuntime().availableProcessors() - 2)))));
            a.addAll(gpu ? Arrays.asList("-ngl", "99", "--no-mmproj-offload") : Arrays.asList("-ngl", "0"));
            a.addAll(Arrays.asList("--slot-save-path", slots.getPath()));
            File h = Core.models.helper(tier);
            if (fast && h != null && h.canRead()) a.addAll(h.getName().equals(Models.Q5T) ? Arrays.asList("-md", h.getPath(), "--spec-type", "ngram-mod,draft-dflash2", "--spec-draft-n-max", "7", "--spec-draft-p-min", "0.4", "-ngld", gpu ? "99" : "0") : Arrays.asList("-md", h.getPath(), "--spec-type", "ngram-mod,draft-mtp", "--spec-draft-n-max", "3", "-ngld", gpu ? "99" : "0"));
            else if (fast) a.addAll(Arrays.asList("--spec-type", "ngram-mod")); // changing a page repeats most of it: what was already written once is guessed for free, twice as fast
            if (Core.models.eyes(tier).canRead()) a.addAll(Arrays.asList("--mmproj", Core.models.eyes(tier).getPath()));
        } else {
        if (!mine && !Core.pref("mode", "fast").equals("best")) a.addAll(Arrays.asList("--moe-eq4", "--k", "6"));
        if (ctx >= 32768) a.addAll(Arrays.asList("--kv-mflash", "--kv-spill-dir", spill.getPath()));
        if (!gpu) a.addAll(Arrays.asList("--compute-mode", "cpu"));
        }
        ProcessBuilder b = new ProcessBuilder(a).directory(work).redirectErrorStream(true);
        b.environment().put("TMPDIR", work.getPath());
        b.environment().put("LLAMA_API_KEY", key);
        b.environment().put("QUANTA_GPU_CAP_PCT", gpu ? "100" : "0");
        if (held > 0 && way.equals("arm") && sh.charAt(4) != '-') b.environment().put("GGML_KLEIDIAI_SME", sh.substring(4));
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
            if (healthy()) {
                if (Models.gguf(tier)) { File w = Core.models.weights(tier); Opening o = new Opening(llm, slots, w.getPath() + w.length() + "/" + ctx); o.tick = Core::changed; opening = o; }
                state = S.ON; loadedAt = System.currentTimeMillis(); Core.changed(); return; }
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

    volatile Opening opening;
    /** Someone is waiting: whatever is being read stops after the current bite. */
    void hurry(boolean on) { Opening o = opening; if (o != null) o.wait = on; }
    /** How much of the instructions was read, in percent; 100 when nothing is being read. */
    int percent() { Opening o = opening; return o == null || state != S.ON ? 100 : o.done; }
    private boolean bites() { return !far() && Models.gguf(Core.tier()) && Core.pref("engineUrl", "").isEmpty(); }
    /** Reads the instructions ahead of the first question. Returns false when a question came in the middle. */
    boolean prime() throws Exception { return prime(Level.of(Core.pref("level", "low")).thinks()); }
    boolean prime(boolean think) throws Exception { return prime(think, true); }
    boolean prime(boolean think, boolean read) throws Exception {
        if (!bites()) { if (read) Core.agent.prime(think); return true; }
        Opening o = opening;
        if (o == null) return true;
        try { return o.ready(Core.agent.opening(think), read); }
        catch (InterruptedIOException e) { throw e; }
        catch (IOException e) { if (!healthy()) throw e; if (read) Core.agent.prime(think); return true; } // an engine that cannot be read to in bites: the old way
    }
    volatile boolean reading;
    /** Is the beginning for hard questions ready? Without it a hard question would first wait a minute. */
    boolean deepReady() { Opening o = opening; try { return bites() && state == S.ON && o != null && o.known(Core.agent.opening(true)); } catch (Exception e) { return false; } }
    void second() throws Exception {
        if (!bites() || !prime(false) || deepReady()) return;
        reading = true;
        try { prime(true); } finally { reading = false; if (!Core.busy) prime(false); }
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
        home();
        if (p != null) { p.destroy(); try { if (!p.waitFor(1500, java.util.concurrent.TimeUnit.MILLISECONDS)) p.destroyForcibly(); } catch (InterruptedException ignored) {} }
        if (state != S.OFF) { state = S.OFF; Core.changed(); }
    }
}
