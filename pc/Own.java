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
    /** Qwen4 35B, the large model. When its files are here it does everything, and Megamix is not started at all. */
    static final String QWEN = "Qwen4-35B-A3B-UD-IQ2_XS-00001-of-00002.gguf", QWEN2 = "Qwen4-35B-A3B-UD-IQ2_XS-00002-of-00002.gguf", QWEND = "dflash-Qwen4-35B-A3B-Q4_K_M.gguf";
    /** Newer engines, the first that its publisher still has. */ static final String TAGS = "b13793|b13741|b13725|b13714|b13708";
    static File newer() { for (String g : TAGS.split("\\|")) { File b = new File(dir, "bin-" + g); if (new File(b, "ok").isFile()) return b; } return null; }
    static boolean qwen() { return Pc.flag("qwen", true) && nvidia() && new File(dir, QWEN).length() > 12_000_000_000L && new File(dir, QWEN2).length() > 11_000_000_000L; }
    /** The quick one: small enough to sit whole on the card, so it writes three times as fast, and makes more mistakes. Pictures and long conversations go to the large one. */
    private static final String ORN = "Ornith-1.5-9B-Q4_K_M.gguf", ORND = "ornith-1.5-9b-dflash2-q4mix-d2t98k-Q4_0.gguf";
    private static final String[] QUICK = {"{n} {f} -ngl 99 -ub 512 -md {o} -ngld 99 --spec-type ngram-mod,draft-dflash2 --spec-draft-n-max 6 --spec-draft-p-min 0 -c 24576", "{f} -ngl 99 -ub 512 -md {o} -ngld 99 --spec-type ngram-mod,draft-dflash2 --spec-draft-n-max 6 --spec-draft-p-min 0 -c 16384", "{n} {f} -ngl 99 -ub 512 --spec-type ngram-mod -c 24576"};
    static volatile boolean heavy, slow; private static volatile boolean quickRuns;
    static boolean hasQuick() { return new File(dir, ORN).length() > 5_700_000_000L && new File(dir, ORND).length() > 1_100_000_000L; }
    /** During an exam: which of the two it is, whatever is chosen. */ static volatile Boolean force;
    static boolean fast() { Boolean f = force; if (f != null) return f && qwen() && !tuning && hasQuick(); return qwen() && Pc.pref("q_model", "fast").equals("fast") && !heavy && !slow && !tuning && hasQuick(); }
    /** Before every question: which of the two takes it. */
    static void choose(int tokens, boolean picture) { synchronized (Own.class) { heavy = picture || tokens > 16000; if (alive() && quickRuns != fast()) { Pc.log("changing model, " + tokens + " tokens, picture " + picture); kill(); } } }
    /** Learning and exams are short conversations: what a long one would take on the card goes to the model. */ static volatile boolean tight; static volatile int tight0 = 20480;
    static String title() { return fast() ? "Ornith 9B" : qwen() ? "Qwen4 35B" : "Megamix 4B"; }
    /** The ways to start it. {n}: a newer engine, when it is here. The model guesses its own next words, and goes on guessing only while it is sure: in code almost every guess is right, in free Hebrew it stops early and loses nothing. */
    private static final String QBASE = "-np 2 --kv-unified -fa on -ctk q8_0 -ctv q8_0 --load-mode mmap --lazy-mode on -t 6 -b 2048 ",
        /* the engine itself counts what the conversation, the guessing and the eyes take, and fills the rest of the card with the model */ FIT = "--fit on --fit-target {room} -c {big} ", HAND = "-ngl 99 -ot per_layer_token_embd=CPU ";
    private static final String DEEP = "--spec-type ngram-mod,draft-mtp --spec-ngram-mod-n-min 12 --spec-ngram-mod-n-max 24 --spec-draft-n-max 5 --spec-draft-p-min 0.75", TWO = "--spec-type ngram-mod,draft-mtp --spec-draft-n-max 2";
    /** Measured on this computer: a fifth quicker than filling the card layer by layer, and it leaves more of the memory free. */
    private static final String KEEP0 = "{n} --load-mode auto -cmoe --moe-cache-fit -fitt 400 -c {big}";
    private static final String[] QWAYS = {KEEP0 + " --spec-type draft-mtp --spec-draft-n-max 3", "{n} -ub 1024 " + FIT + DEEP, "{n} -ub 1024 " + FIT + "-md {d} -ngld 99 --spec-type ngram-mod,draft-dflash2 --spec-draft-n-max 5 --spec-draft-p-min 0", "{n} -ub 1024 " + FIT + TWO, "-ub 512 " + FIT + DEEP, "{n} -ub 1024 " + HAND + "--n-cpu-moe 26 " + DEEP, "-ub 512 " + HAND + "--n-cpu-moe 25 " + TWO, "-ub 512 " + HAND + "--n-cpu-moe 32 -c 16384 --spec-type ngram-mod"};
    /** Words a second in code and in Hebrew: what is expected before there is anything better. */
    private static final double[][] HOPE = {{45, 30}, {35, 28}, {18, 13}, {31, 26}, {33, 27}, {28, 22}, {28, 22}, {18, 14}};
    private static volatile String way = "";
    private static String name(String w) { return (w.startsWith("{n}") && newer() != null ? newer().getName() + " " : "") + w; }
    /** How quick a way is in all, half code and half Hebrew: from the user's own work, else from what was measured once here, else what is expected. */
    private static double score(int k) {
        double c = HOPE[k][0], h = HOPE[k][1]; JSONObject o = Pc.prefs.optJSONObject("ways2"), x = o == null ? null : o.optJSONObject(name(QWAYS[k]));
        if (k == 2 || k == 3) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b" + (k - 2) + ": (\\d+(?:\\.\\d+)?)").matcher(Pc.slurp(new File(dir, "qwen-speed.txt"))); if (m.find()) c = Double.parseDouble(m.group(1)); }
        if (x != null) { c = x.optDouble("c", c); h = x.optDouble("h", h); } return 2 / (1 / Math.max(1, c) + 1 / Math.max(1, h));
    }
    /** Nothing is measured on purpose. Every real answer teaches how quick this way is, and the next start takes the quickest one. */
    private static int slowRow;
    /** Three slow answers in a row with a way that others beat by far: change it as soon as nobody waits. */
    static boolean better() { synchronized (Own.class) { if (slowRow < 3 || !alive() || quickRuns || tuning || way.isEmpty()) return false; slowRow = 0; if (way.equals(Pc.pref("tuned", ""))) Pc.setPref("tuned", ""); Pc.log("this way is slow in real work, another one: " + way); kill(); return true; } }
    static void learn(Llm.Out o) {
        String w = way; if (w.isEmpty() || o.outTokens < 120 || o.tps < 1 || !qwen()) return; String t = o.text + o.think + o.calls; int he = 0, all = 0; for (int i = 0; i < t.length(); i++) { char ch = t.charAt(i); if (ch >= 0x5d0 && ch <= 0x5ea) he++; if (Character.isLetter(ch)) all++; }
        try { File f = new File(Pc.data, "speeds.csv"); if (f.length() > 400000) f.delete(); Files.writeString(f.toPath(), System.currentTimeMillis() + "," + o.outTokens + "," + Math.round(o.tps * 10) / 10.0 + "," + now.ctx + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND); } catch (IOException ignored) {}
        Host.note(o.tps, o.outTokens); String k = he * 10 > all * 4 ? "h" : "c"; if (!quickRuns && k.equals("c") && o.outTokens > 250) slowRow = o.tps < 22 && now != null && now.ctx <= 65536 ? slowRow + 1 : 0; synchronized (Pc.prefs) { JSONObject a = Pc.prefs.optJSONObject("ways2"); if (a == null) a = new JSONObject(); JSONObject x = a.optJSONObject(name(w)); if (x == null) x = new JSONObject(); x.put(k, Math.round((x.has(k) ? x.getDouble(k) * .7 + o.tps * .3 : o.tps) * 10) / 10.0); a.put(name(w), x); Pc.setPref("ways2", a); }
    }
    private static String large() throws Exception {
        if (fast()) try { say("מעלה את Ornith 9B, המהיר"); List<String> q = new ArrayList<>(List.of(QUICK)); String best = Pc.pref("tunedQuick", ""); if (best.contains("{f}")) q.add(0, best); return large(q, 24576); } catch (IOException e) { slow = true; Pc.log("the quick one did not start: " + e.getMessage()); }
        if (newer() == null && !Boolean.getBoolean("qiu.still")) try { say("מוריד את המנוע החדש"); engine(TAGS); } catch (Exception e) { Pc.log("newer engine: " + e); }
        List<Integer> l = new ArrayList<>(); double[] v = new double[QWAYS.length]; for (int k = 0; k < v.length; k++) { v[k] = score(k); l.add(k); } l.sort((a, b) -> Double.compare(v[b], v[a])); List<String> ways = new ArrayList<>(); for (int k : l) ways.add(QWAYS[k]);
        long free = ((com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean()).getFreeMemorySize() >> 20; say("מעלה את Qwen4 35B" + (free < 8000 ? ". פנויים " + Math.round(free / 102.4) / 10.0 + " GB זיכרון, סגירת Chrome ומשחקים תאיץ אותו" : "")); if (Pc.ONLY && eyes()) want = true;
        String acc = Pc.pref("q_accel", "auto"); if (acc.equals("dflash")) { acc = "auto"; Pc.setPref("q_accel", "auto"); Pc.log("DFlash2 is slower here, back to automatic"); } if (!acc.equals("auto")) { String mark = acc.equals("mtp") ? DEEP : acc.equals("dflash") ? "{d}" : "none"; List<String> f = new ArrayList<>(); if (acc.equals("off")) f.add("{n} -ub 1024 " + FIT); for (String w : ways) if (w.contains(mark)) f.add(w); for (String w : ways) if (!f.contains(w)) f.add(w); ways = f; }
        if (Pc.pref("q_eyes", "auto").equals("on") && eyes()) want = true;
        if (acc.equals("auto") && Pc.pref("tuned", "").matches("\\{n}.*moe-cache-fit.*") && newer() != null) { ways.remove(Pc.pref("tuned", "")); ways.add(0, Pc.pref("tuned", "")); }
        if (want && eyes()) { List<String> e = new ArrayList<>(); for (String w : ways) e.add(more(w) + SEE); e.add(ways.get(0) + SEE + " --no-mmproj-offload"); e.addAll(ways); ways = e; } return large(ways, Math.min(room, most()));
    }
    private static void say(String s) { Pc.status = s; Pc.changed(); }
    // ---- finding the quickest settings for this very computer: one change at a time, what helps stays ----

    /** The parts of the model that are used most stay on the card and move with the work; what is missing is computed by the processor or sent over. */
    private static final String KEEP = "{n} --load-mode auto -cmoe --moe-cache-fit -fitt 400 -c {big}";
    /** One group after another: the best of a group is the ground for the next one. */
    private static final String[][] STEPS = {{"", "-t 4"}, {"--spec-type draft-mtp --spec-draft-n-max 1", "--spec-type draft-mtp --spec-draft-n-max 2", "--spec-type draft-mtp --spec-draft-n-max 3", "--spec-type ngram-mod,draft-mtp --spec-draft-n-max 3 --spec-draft-p-min 0.6", "--spec-type ngram-mod"}, {"-t 5 -tb 6", "-t 8 -tb 8", "-t 10 -tb 10"}, {"-fitt 250", "-np 1", "-ub 1024", "-b 4096"}, {"--load-mode mmap --moe-cache-host-mib 3000", "--load-mode mmap"}};
    private static String seenLine = "";
    static String card() { try { Process p = new ProcessBuilder("nvidia-smi", "--query-gpu=memory.used,memory.total,pcie.link.gen.current,pcie.link.width.current", "--format=csv,noheader").redirectErrorStream(true).start(); String t = new String(p.getInputStream().readAllBytes()).trim(); return Web.cut(t, 90); } catch (IOException e) { return ""; } }
    /** Seconds for a usual piece of work, turned into words a second: much code, some Hebrew and some reading. */
    private static double work(String way) {
        seenLine = ""; try { kill(); large(List.of(way), 32768); pace("Write a Python program that keeps a list of tasks in a file.", 220); double c = pace("Write a JavaScript snake game on a canvas with a grid, an apple, a score and touch control. Only code.", 420)[0], h = pace("ספר לי בקצרה איך עובד מנוע של מכונית.", 170)[0]; StringBuilder m = new StringBuilder(); for (int i = 0; i < 100; i++) m.append("Line ").append(i * 7919 % 1000).append(" of the list tells about the ").append(i % 7).append(" boxes near the old gate. "); double r = pace(m + "\nAnswer only OK.", 2)[1];
            StringBuilder l = new StringBuilder(); for (String x : Pc.slurp(new File(dir, "engine.log")).split("\n")) if (x.matches("(?i).*(moe.?cache|expert).*") && l.length() < 700) l.append(" | ").append(Web.cut(x.trim().replaceFirst("^[\\d.]+ \\w +", ""), 170)); long free = ((com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean()).getFreeMemorySize() >> 20;
            seenLine = "code " + Math.round(c * 10) / 10.0 + ", Hebrew " + Math.round(h * 10) / 10.0 + ", reading " + Math.round(r) + ", card " + card() + ", free RAM " + free + l; return 700 / (600 / c + 100 / h + 300 / r); } catch (Exception e) { seenLine = "failed: " + e.getMessage(); Pc.log("tune " + way + ": " + e); return 0; }
    }
    /** The way the chosen model starts now, and a race between it and another one: [before, after, kept]. */
    static String ground() { boolean q = fast(); String t = Pc.pref(q ? "tunedQuick" : "tuned", ""); return q ? t.contains("{f}") ? t : QUICK[0] : t.matches("\\{n}.*moe-cache-fit.*") ? t : QWAYS[0]; }
    static double[] race(String was, String next) {
        boolean q = was.contains("{f}"); tuning = true; try { synchronized (Own.class) { double a = work(was); if (Learn.halt) return new double[]{0, 0, 0}; double b = work(next); boolean keep = a > 0 && b > a * 1.04; if (keep && !Learn.halt) { double c = work(next); keep = c > a * 1.04; b = (b + c) / 2; } if (Learn.halt) return new double[]{0, 0, 0}; if (keep) Pc.setPref(q ? "tunedQuick" : "tuned", next); return new double[]{a, b, keep ? 1 : 0}; } }
        finally { synchronized (Own.class) { kill(); } tuning = false; Pc.engine = "OFF"; }
    }
    /** The answers stay the same whatever wins: only how they are computed changes. */
    static void tuneUp() {
        tuning = true; Air.look(); StringBuilder b = new StringBuilder(new Date() + "\n"); File out = new File(dir, "tune.txt"); String was = Pc.pref("tuned", ""); if (!was.startsWith("{n}")) was = QWAYS[0]; double first = 0, top = 0; String best = was; int n = 1, k = 0; for (String[] g : STEPS) n += g.length;
        try {
            say("כיול מהירות, 1 מתוך " + n); synchronized (Own.class) { first = top = work(was); } b.append("before = ").append(Math.round(first * 10) / 10.0).append(" (").append(seenLine).append(") ").append(was).append('\n'); Pc.spit(out, b.toString()); String ground = KEEP; double mine = 0;
            for (int g = 0; g < STEPS.length && !Pc.stopping; g++) { String next = ground; for (String x : STEPS[g]) { if (Pc.stopping) break; k++; say("כיול מהירות, " + (k + 1) + " מתוך " + n + ". הכי מהיר עד עכשיו: " + Math.round(top * 10) / 10.0 + " טוקנים לשנייה"); String w = (ground + " " + x).trim(); double v; synchronized (Own.class) { v = work(w); } b.append(g).append(' ').append(x.isEmpty() ? "cache" : x).append(" = ").append(Math.round(v * 10) / 10.0).append(" (").append(seenLine).append(")\n"); Pc.spit(out, b.toString()); if (v > mine * 1.04) { mine = v; next = w; } if (v > top) { top = v; best = w; } } ground = next; if (g == 0 && mine == 0) break; }
            if (hasQuick() && !Pc.stopping) { String q = QUICK[0], old = Pc.pref("tunedQuick", ""); if (old.contains("{f}")) q = old; String qb = q; double q0 = 0; for (String x : new String[]{"", "-c 16384", "-c 12288 -np 1", "-c 16384 --spec-draft-n-max 3", "-c 16384 --spec-type draft-dflash2", "-c 16384 -ub 256"}) { if (Pc.stopping) break; say("כיול של Ornith" + (q0 > 0 ? ". הכי מהיר: " + Math.round(q0 * 10) / 10.0 + " טוקנים לשנייה" : "")); String w = (q + " " + x).trim(); double v; synchronized (Own.class) { v = work(w); } b.append("ornith ").append(x.isEmpty() ? "now" : x).append(" = ").append(Math.round(v * 10) / 10.0).append(" (").append(seenLine).append(")\n"); Pc.spit(out, b.toString()); if (v > q0 * 1.05) { q0 = v; qb = w; } } if (q0 > 0) { Pc.setPref("tunedQuick", qb); b.append("ornith best ").append(qb).append('\n'); } }
            if (first > 0 && top > first * 1.04) { Pc.setPref("tuned", best); Pc.log("tuned " + first + " -> " + top + ": " + best); } else best = was;
            Pc.spit(out, b + "best " + best + "\ndone\n"); Pc.emit("note", new JSONObject().put("t", first <= 0 && top <= 0 ? "הכיול לא הצליח, המנוע לא עלה" : "הכיול נגמר: " + Math.round(first * 10) / 10.0 + " לפני, " + Math.round(Math.max(first, top) * 10) / 10.0 + " אחרי"));
        } catch (Exception e) { Pc.spit(out, b + "stopped: " + e + "\n"); } finally { synchronized (Own.class) { kill(); } tuning = false; }
    }
    /** A large room takes the card away from the model and makes every word two or three times slower. So it starts small and grows only when the conversation needs it, up to what the user chose. */
    static final int SMALL = Boolean.getBoolean("qiu.own") ? 40960 : 32768; static volatile int room = SMALL;
    /** It runs, and with the same room that learning needs: then it is not started again, and what it has close at hand stays there. */
    static boolean warm() { synchronized (Own.class) { return alive() && !quickRuns && !died() && now != null && now.ctx >= 32768; } }
    static int most() { String s = Pc.pref("q_ctx", "auto"); return s.matches("\\d+") ? Integer.parseInt(s) : 131072; }
    static void fitRoom(int tokens, boolean cold) {
        if (fast()) return;
        int max = most(), want = Math.min(SMALL, max); while (want < max && tokens * 4L > want * 3L) want *= 2;
        synchronized (Own.class) { if (want > room || want < room && cold) { boolean up = alive(); room = want; Pc.log("room " + want + " for " + tokens + " tokens"); if (up && now != null && now.ctx != want) { boolean w = Own.want; kill(); Own.want = w; } } }
    }
    /** It went down by itself, nobody closed it. */
    static boolean died() { Process p = engine; return p != null && !p.isAlive(); }
    // ---- seeing: the eyes are a file of their own. They take room on the card, so they come in only with the first picture ----
    static final String QWENE = "qwen4-eyes.gguf"; private static final String SEE = " --mmproj {m} --image-max-tokens 1400"; static volatile boolean see, want, waiting; private static volatile long eyeAll; private static final Object EYE = new Object();
    private static String more(String w) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("--n-cpu-moe (\\d+)").matcher(w); return m.find() ? w.replace(m.group(), "--n-cpu-moe " + (Integer.parseInt(m.group(1)) + 5)) : w; }
    static boolean eyes() { File f = new File(dir, QWENE); return f.isFile() && f.length() == Pc.prefs.optLong("eyesize", -1); }
    /** How much of the eyes has come, in percent, or -1 when nothing is on its way. */
    static int eyeDone() { long n = eyeAll; return n <= 0 ? -1 : (int) Math.min(99, new File(dir, QWENE + ".part").length() * 100 / n); }
    static void bringEyes() throws Exception {
        synchronized (EYE) {
            if (eyes()) return; Part p = null; Exception bad = null;
            for (int go = 0; go < 3 && p == null; go++) for (String[] r : new String[][]{{"ggml-org/Qwen4-35B-A3B-GGUF", "(?i)mmproj.*q8_0\\.gguf"}, {"unsloth/Qwen4-35B-A3B-GGUF", "(?i)mmproj-F16\\.gguf"}}) try {
                JSONArray l = new JSONArray(Pc.get("https://huggingface.co/api/models/" + r[0] + "/tree/main", 20000));
                for (int i = 0; i < l.length() && p == null; i++) { JSONObject f = l.getJSONObject(i), g = f.optJSONObject("lfs"); if (f.optString("path").matches(r[1]) && g != null && g.optString("oid").matches("[0-9a-f]{64}")) p = new Part(QWENE, H + r[0] + "/resolve/main/" + f.getString("path"), f.getLong("size"), g.getString("oid")); } if (p != null) break;
            } catch (Exception e) { Pc.log("eyes " + r[0] + " " + e); bad = e; }
            if (p == null) throw new IOException("קובץ הראייה לא נמצא" + (bad == null ? "." : ": " + bad.getMessage()));
            try { eyeAll = p.size(); Pc.changed(); bring(p); Pc.setPref("eyesize", p.size()); Pc.log("eyes are here: " + p.url()); } finally { eyeAll = 0; Pc.changed(); }
        }
    }
    /** From now on it can see. early: nobody waits yet, so an answer in the middle is not disturbed. */
    static void look(boolean early) throws Exception {
        if (!qwen() || see && alive()) return; waiting = true; try { bringEyes(); } finally { waiting = false; }
        synchronized (Own.class) { if (see && alive() || early && Pc.busy) return; want = true; kill(); }
    }
    private static String large(List<String> ways, int big) throws Exception {
        String why = ""; Own.way = ""; now = plan(); now.ctx = 24576; for (String way : ways) {
            File bin = newer(); if (way.startsWith("{n}") && bin == null) continue; if (!way.startsWith("{n}")) bin = new File(dir, "bin"); if (way.contains("{d}") && !new File(dir, QWEND).isFile()) continue; boolean quick = way.contains("{f}");
            try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) { port = s.getLocalPort(); } List<String> a = new ArrayList<>(List.of(new File(bin, "llama-server.exe").getPath(), "--host", "127.0.0.1", "--port", "" + port, "--jinja", "--prio", tuning ? "-1" : Pc.OWNAPP ? "1" : "0", "--ctx-checkpoints", "4", "--cache-ram", "200", "-m", new File(dir, quick ? ORN : QWEN).getPath()));
            String line = QBASE + way.replace("{host}", "" + Math.max(3000, Math.min(10200, (((com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean()).getFreeMemorySize() >> 20) - 2400))).replace("{n}", "").replace("{f}", "").replace("{big}", "" + big).replace("{room}", Pc.pref("q_room", "0").equals("1") ? "1800" : "450"); if (!line.contains("-c ")) line += " -c 24576"; line += Host.more(way); if (tight && !quick) line += " -c " + tight0; now.ctx = Integer.parseInt(line.replaceAll("^.*[ ]-c (\\d+).*$", "$1"));
            for (String x : line.trim().split("\\s+")) a.add(x.equals("{o}") ? new File(dir, ORND).getPath() : x.equals("{d}") ? new File(dir, QWEND).getPath() : x.equals("{m}") ? new File(dir, QWENE).getPath() : x);
            File log = new File(dir, "engine.log"); try { if (log.length() > 3000 && !tuning) Files.copy(log.toPath(), new File(dir, "engine-before.log").toPath(), StandardCopyOption.REPLACE_EXISTING); } catch (IOException ignored) {} ProcessBuilder pb = new ProcessBuilder(a).directory(bin).redirectErrorStream(true).redirectOutput(log); pb.environment().put("LLAMA_API_KEY", key); Process p = engine = pb.start(); p.getOutputStream().close();
            for (int i = 0; i < 600 && p.isAlive(); i++) { Thread.sleep(250); try { Pc.get("http://127.0.0.1:" + port + "/health", 1500); Own.way = way; see = way.contains("{m}"); want = see; quickRuns = quick; Pc.log("Qwen4 on, room " + now.ctx + ": " + way); card = "RTX"; return "http://127.0.0.1:" + port; } catch (IOException ignored) {} }
            why = Web.cut(Pc.slurp(log).replaceAll("(?s)^.*(.{400})$", "$1").replaceAll("\\s+", " "), 400); Pc.log("Qwen4 did not start: " + why); kill();
        }
        throw new IOException("Qwen4 לא עלה. כנראה אין מספיק זיכרון פנוי. כדאי לסגור את Chrome ומשחקים ולנסות שוב. " + why);
    }
    static List<Part> parts() { if (qwen()) return List.of(CUDA, CUDART); List<Part> l = new ArrayList<>(nvidia() ? List.of(CUDA, CUDART) : List.of(VULKAN)); l.add(MEGA); l.add(AHEAD); l.add(EYES); return l; }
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
    private static void one(Part p) throws IOException { one(p, new File(dir, "bin")); }
    private static void one(Part p, File bin) throws IOException {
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
        phase = "verify"; Pc.changed(); if (!p.sha().isEmpty() && !print(f).equals(p.sha())) { f.delete(); phase = ""; throw new IOException("the file arrived damaged"); }
        if (zip(p)) {
            bin.mkdirs();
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
    /** The llama.cpp of one release, with the fingerprint that GitHub gives for it. The libraries of the graphics card are taken from the engine that is here. */
    static File engine(String tags) throws Exception { if (newer() != null) return newer(); Exception bad = null; for (String g : tags.split("\\|")) try { return engine1(g); } catch (Exception e) { Pc.log(String.valueOf(e)); bad = e; } throw bad; }
    private static File engine1(String tag) throws Exception {
        File b = new File(dir, "bin-" + tag);
        String n = "llama-" + tag + "-bin-win-cuda-12.4-x64.zip", u = "https://github.com/ggml-org/llama.cpp/releases/download/" + tag + "/" + n; Part p = null;
        try { HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/ggml-org/llama.cpp/releases/tags/" + tag).openConnection(); c.setConnectTimeout(20000); c.setReadTimeout(20000); c.setRequestProperty("User-Agent", "Qiu"); JSONArray l = new JSONObject(Web.readAll(c.getInputStream(), 20_000_000)).getJSONArray("assets"); for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).getString("name").equals(n)) p = new Part(n, u, l.getJSONObject(i).getLong("size"), l.getJSONObject(i).optString("digest").replace("sha256:", "")); Pc.log("engine " + tag + ": " + l.length() + " files, " + p); } catch (Exception e) { Pc.log("engine list " + e); }
        if (p == null) { HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection(); c.setRequestMethod("HEAD"); c.setConnectTimeout(20000); c.setReadTimeout(20000); c.setRequestProperty("User-Agent", "Qiu"); long size = c.getContentLengthLong(); if (c.getResponseCode() != 200 || size < 100_000_000L) throw new IOException("the engine " + tag + " is not there (" + c.getResponseCode() + ", " + size + ")"); p = new Part(n, u, size, ""); }
        for (int i = 0; ; i++) try { one(p, b); break; } catch (IOException e) { Pc.log(n + " " + e); if (i >= 12) throw e; Thread.sleep(1000L << Math.min(i, 4)); }
        for (String f : new String[]{"cublas64_12.dll", "cublasLt64_12.dll", "cudart64_12.dll"}) if (!new File(b, f).isFile()) Files.copy(new File(dir, "bin/" + f).toPath(), new File(b, f).toPath()); Files.writeString(new File(b, "ok").toPath(), tag); return b;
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
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + port + "/v1/chat/completions").openConnection(Proxy.NO_PROXY); c.setDoOutput(true); c.setReadTimeout(180000); c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer " + key);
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
    static void kill() { see = false; Process p = engine; engine = null; if (p != null) { p.destroy(); try { if (!p.waitFor(4, TimeUnit.SECONDS)) p.destroyForcibly(); } catch (InterruptedException ignored) {} } }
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
        if (qwen()) return large();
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
