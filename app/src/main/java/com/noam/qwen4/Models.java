package com.noam.qwen4;

import android.content.Context;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** The model's files: what is needed, a resumable parallel download, and a hash check at the end. */
public class Models {
    static final String V2 = "https://huggingface.co/RTorney/Qwen4-35B-A3B-Tarkh-Mobile-v2/resolve/main/", V1 = "https://huggingface.co/RTorney/Qwen4-35B-A3B-Tarkh-Mobile-GGUF/resolve/main/";
    static final String M = "Qwen4-35B-A3B-Tarkh-v2-M.tarkh", L = "Qwen4-35B-A3B-Tarkh-v2-L.tarkh";
    static final String PLE = "qwen4_ple.tarkh", DRAFT = "qwen4-35b-dflash2-prexon-v9-tarkh-sel-q4.pack", EYES = "mmproj-Qwen4-35B-A3B-Q8_0.gguf";
    static final String S4 = "Qwen3.5-4B-Q4_K_M.gguf", S4E = "Qwen3.5-4B-mmproj-F16.gguf", S2 = "Qwen3.5-2B-Q4_K_M.gguf", S2E = "Qwen3.5-2B-mmproj-F16.gguf";
    static final String G4 = "gemma-4-E4B-it-Q4_K_M.gguf", G4E = "gemma-4-E4B-mmproj-F16.gguf", G2 = "gemma-4-E2B-it-Q4_K_M.gguf", G2E = "gemma-4-E2B-mmproj-F16.gguf";
    /** The part of Qwen3.5 4B that guesses ahead. Most versions people made of the model lost it; it fits all of them. */
    static final String Q5T = "qwen3.5-4b-dflash2-ahead.gguf";
    static final String G4T = "gemma-4-E4B-mtp.gguf", G2T = "gemma-4-E2B-mtp.gguf";
    /** The same Gemma E4B, trained by Google to be squeezed to 4 bits: smaller, and about as good in our own test. */
    static final String G5 = "gemma-4-E4B-qat-Q4.gguf", G5E = "gemma-4-E4B-qat-mmproj-F16.gguf", G5T = "gemma-4-E4B-qat-mtp.gguf";
    /** Makes pictures from words: SDXS, one step, about 680 MB. */
    static final String SDX = "sdxs-512-tinySDdistilled_Q8_0.gguf";
    /** Guesses ahead for every Qwen4 35B file. */
    static final String QD = "qwen4-dflash2-q4.pack";
    static final int CHUNK = 16 << 20, LANES = 5;

    final File dir;
    volatile boolean running, stop;
    volatile String error = "", phase = "";
    final AtomicLong done = new AtomicLong();
    volatile long total;
    volatile double speed;

    Models(Context c) { dir = new File(c.getFilesDir(), "model"); dir.mkdirs(); }

    static String main(String tier) { switch (tier) { case "L": return L; case "G5": return G5; case "G4": return G4; case "G2": return G2; case "S4": return S4; case "S2": return S2; default: return M; } }
    /** Qwen4 runs on its own engine, every .gguf file runs on llama.cpp. */
    static boolean gguf(String tier) { return tier.matches("[SG]\\d") || tier.equals("local") && !Library.second(arch()); }
    private static String archOf = "", archIs = ""; private static int typeIs;
    /** Formats that pack tighter but that phone processors read about three times slower. */
    static boolean slow() { arch(); return typeIs == 22 || typeIs == 23 || typeIs == 24 || typeIs >= 26 && typeIs <= 31; }
    /** The family of the imported model, read once from the file itself. */
    static synchronized String arch() {
        String p = Core.pref("localPath", "");
        if (p.isEmpty()) return "";
        if (!p.equals(archOf)) { Library.Meta m = Library.read(new File(p)); archIs = m == null ? "" : m.arch; typeIs = m == null ? 0 : m.type; if (m != null) archOf = p; }
        return archIs;
    }
    static String title(String tier) { switch (tier) { case "G5": return "Gemma 4 E4B QAT"; case "G4": return "Gemma 4 E4B"; case "G2": return "Gemma 4 E2B"; case "S4": return "Qwen3.5 4B"; case "S2": return "Qwen3.5 2B"; case "local": return Core.pref("localName", "מודל מהטלפון"); default: return "Qwen4 35B"; } }
    String title2(String tier) { return (title(tier) + (tier.equals("local") ? " " + arch() : "")).toLowerCase(Locale.ROOT); }
    File weights(String tier) { return tier.equals("local") ? new File(Core.pref("localPath", "/none")) : file(main(tier)); }
    File eyes(String tier) { return tier.equals("local") ? new File(Core.pref("localEyes", "/none")) : file(tier.equals("G5") ? G5E : tier.equals("G4") ? G4E : tier.equals("G2") ? G2E : tier.equals("S4") ? S4E : tier.equals("S2") ? S2E : EYES); }
    static long size(String f) { // to show progress before the server is asked; the real size comes from the server
        if (Core.prefs != null && !Core.pref("xs_" + f, "").isEmpty()) return Long.parseLong(Core.pref("xs_" + f, "0"));
        switch (f) {
            case Q5T: return 525104800L; case SDX: return 682847200L; case QD: return 222298112L;
            case M: return 8544550912L; case L: return 12160714432L; case PLE: return 5443871211L; case DRAFT: return 222718361L; case G5: return 4215695776L; case G5E: return 990372672L; case G5T: return 59678016L; case G4: return 4980000000L; case G4T: return 98700000L; case G2T: return 97800000L; case G4E: return 990000000L; case G2: return 3110000000L; case G2E: return 986000000L; case S4: return 2740000000L; case S4E: return 672000000L; case S2: return 1280000000L; case S2E: return 668000000L; default: return 614151782L;
        }
    }
    static List<String> files(String tier) {
        switch (tier) { case "X": { String x = Core.pref("xfiles", ""); return x.isEmpty() ? Collections.emptyList() : Arrays.asList(x.split("\\|")); } case "IMG": return Collections.singletonList(SDX); case "local": return Collections.emptyList(); case "G5": return Arrays.asList(G5, G5E, G5T); case "G4": return Arrays.asList(G4, G4E, G4T); case "G2": return Arrays.asList(G2, G2E, G2T); case "S4": return Arrays.asList(S4, S4E); case "S2": return Arrays.asList(S2, S2E); default: return Arrays.asList(DRAFT, main(tier), PLE, EYES); }
    }
    static String url(String f) {
        if (!Core.pref("xu_" + f, "").isEmpty()) return Core.pref("xu_" + f, "");
        if (f.equals(Q5T)) return "https://huggingface.co/oneiron-dev/Qwen3.5-4B-DFlash2-GGUF/resolve/main/qwen3.5-4b-dflash2-Q4_0-mix.gguf";
        if (f.equals(SDX)) return "https://huggingface.co/concedo/sdxs-512-tinySDdistilled-GGUF/resolve/main/" + SDX;
        if (f.startsWith("gemma-4-E4B-qat")) return "https://huggingface.co/unsloth/gemma-4-E4B-it-qat-GGUF/resolve/main/" + (f.equals(G5E) ? "mmproj-F16.gguf" : f.equals(G5T) ? "mtp-gemma-4-E4B-it.gguf" : "gemma-4-E4B-it-qat-UD-Q4_K_XL.gguf");
        if (f.startsWith("gemma-4-")) return "https://huggingface.co/unsloth/" + f.substring(0, 11) + "-it-GGUF/resolve/main/" + (f.contains("mmproj") ? "mmproj-F16.gguf" : f.contains("-mtp") ? "mtp-" + f.substring(0, 11) + "-it.gguf" : f);
        if (f.startsWith("Qwen3.5-")) return "https://huggingface.co/unsloth/Qwen3.5-" + f.substring(8, 10) + "-GGUF/resolve/main/" + (f.contains("mmproj") ? "mmproj-F16.gguf" : f);
        return (f.equals(EYES) || f.equals(QD) ? V1 : V2) + f;
    }
    File file(String f) { return new File(dir, f); }
    /** Which small helper fits the imported model, or "". */
    static String boost() {
        if (!Core.pref("tier", "").equals("local")) return "";
        if (arch().equals("qwen4exp")) return QD;
        String n = (Core.pref("localName", "") + " " + Core.pref("localPath", "")).toLowerCase(java.util.Locale.ROOT).replaceAll("[ _]", "-");
        if (Library.family(n).equals("qwen3.5-4b") && arch().startsWith("qwen35") && roomy()) return Q5T;
        if (!n.contains("gemma-4") && !n.contains("gemma4")) return "";
        return n.contains("e2b") ? G2T : n.contains("e4b") ? n.contains("qat") ? G5T : G4T : "";
    }
    /** It takes half a GB of memory beside the model. */
    static boolean roomy() { android.app.ActivityManager.MemoryInfo m = new android.app.ActivityManager.MemoryInfo(); Core.c.getSystemService(android.app.ActivityManager.class).getMemoryInfo(m); return m.totalMem >> 20 > 10500; }
    volatile boolean boosting;
    /** About 100 MB, only over Wi-Fi. The model's answers stay its own: the helper only guesses ahead, and the model checks every guess. */
    void fetchBoost(Runnable done) {
        String b = boost();
        if (b.isEmpty() || file(b).isFile() || !b.equals(QD) && helper("local") != null || boosting || running) return;
        boosting = true;
        new Thread(() -> { try { stop = false; fetch(b, b.equals(G2T) ? "G2" : b.equals(G5T) ? "G5" : "G4"); done.run(); } catch (Exception ignored) {} finally { boosting = false; } }).start();
    }
    /** The small helper model that guesses ahead and makes the big one faster, or null. */
    File helper(String tier) {
        if (tier.equals("G5")) return file(G5T);
        if (tier.equals("G4")) return file(G4T);
        if (tier.equals("G2")) return file(G2T);
        if (!tier.equals("local")) return null;
        File dir = weights(tier).getParentFile();
        if (dir == null || Library.second(arch())) return null;
        java.util.List<Library.Meta> all = Library.scanOwn(dir);
        for (Library.Meta m : all) if (m.path.equals(weights(tier).getPath())) { Library.Meta h = Library.pair(m, all, "mtp"); if (h != null && h.bytes < 400_000_000L) return new File(h.path); }
        String b = boost(); // an imported Gemma works with the helper of the original it was made from
        return !b.isEmpty() && file(b).isFile() && !Core.pref(Engine.proof(tier), "").equals("no") ? file(b) : null;
    }
    boolean ready(String tier) { if (tier.equals("X") && files(tier).isEmpty()) return false; if (tier.equals("local")) return weights(tier).canRead(); for (String f : files(tier)) if (!f.contains("-mtp") && !file(f).isFile()) return false; return true; }
    long have(String tier) {
        long n = 0;
        for (String f : files(tier)) n += file(f).isFile() ? file(f).length() : partial(f);
        return n;
    }
    long need(String tier) { long n = 0; for (String f : files(tier)) n += file(f).isFile() ? file(f).length() : size(f); return n; }
    long partial(String f) {
        try { return new JSONObject(Core.slurp(new File(dir, f + ".json"))).getJSONArray("ok").length() * (long) CHUNK; } catch (Exception e) { return 0; }
    }
    void delete(String tier) { for (String f : files(tier)) wipe(f); }
    void wipe(String f) { file(f).delete(); new File(dir, f + ".part").delete(); new File(dir, f + ".json").delete(); }

    /** Runs on the caller's thread until everything is here. */
    void download(String tier, Runnable tick) {
        if (running) return;
        running = true; stop = false; error = ""; phase = "download";
        total = need(tier);
        done.set(have(tier));
        Thread meter = new Thread(() -> {
            long last = done.get();
            while (running) {
                try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
                long n = done.get();
                speed = speed * .7 + Math.max(0, n - last) * .3;
                last = n;
                tick.run();
            }
        });
        meter.start();
        try {
            if (dir.getUsableSpace() < total - done.get() + 2_000_000_000L) throw new IOException("אין מספיק מקום פנוי. צריך עוד " + ((total - done.get() + 2_000_000_000L - dir.getUsableSpace()) / 1_000_000_000L + 1) + " ג'יגה.");
            for (String f : files(tier)) if (!file(f).isFile()) fetch(f, tier);
        } catch (Exception e) {
            if (!stop) error = e instanceof UnknownHostException || e instanceof SocketException || e instanceof SocketTimeoutException ? "החיבור לאינטרנט נפל. ההורדה תמשיך מאותה נקודה." : String.valueOf(e.getMessage());
        } finally {
            running = false; phase = ""; speed = 0;
            tick.run();
        }
    }

    void fetch(String f, String tier) throws Exception {
        // the redirect answer carries the real size and SHA-256
        HttpURLConnection h = (HttpURLConnection) new URL(url(f)).openConnection();
        h.setRequestMethod("HEAD");
        h.setInstanceFollowRedirects(false);
        h.setConnectTimeout(15000); h.setReadTimeout(20000);
        h.setRequestProperty("Accept-Encoding", "identity");
        int code = h.getResponseCode();
        if (code >= 400) throw new IOException("השרת של המודל ענה " + code + ". נסה שוב מאוחר יותר.");
        String ls = h.getHeaderField("X-Linked-Size"), et = h.getHeaderField("X-Linked-ETag");
        if (ls == null) ls = h.getHeaderField("Content-Length");
        h.disconnect();
        long size = Long.parseLong(ls);
        String sha = et == null ? "" : et.replace("\"", "").toLowerCase();
        if (f.equals(M)) sha = "40df844620a50790f3983e105ff438803292861cb5e63d3a58d6c293631d3993";
        if (f.equals(DRAFT)) sha = "7201f47412428bf4321fd2eeeb5278b2cbb1b9b444a746683919db4274294999";
        if (!sha.matches("[0-9a-f]{64}")) throw new IOException("השרת לא שלח חתימה לקובץ, אז ההורדה נעצרה.");
        total += size - size(f);

        File part = new File(dir, f + ".part"), meta = new File(dir, f + ".json");
        int n = (int) ((size + CHUNK - 1) / CHUNK);
        boolean[] ok = new boolean[n];
        try {
            JSONObject m = new JSONObject(Core.slurp(meta));
            if (m.getString("sha").equals(sha) && part.length() == size) { JSONArray a = m.getJSONArray("ok"); for (int i = 0; i < a.length(); i++) ok[a.getInt(i)] = true; }
        } catch (Exception ignored) {}
        long before = 0;
        for (String x : files(tier)) if (!x.equals(f)) before += file(x).isFile() ? file(x).length() : partial(x);
        long mine = 0;
        for (int i = 0; i < n; i++) if (ok[i]) mine += len(i, size);
        done.set(before + mine);
        try (RandomAccessFile r = new RandomAccessFile(part, "rw")) { r.setLength(size); }

        AtomicInteger next = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(LANES);
        List<Future<?>> fs = new ArrayList<>();
        final String fsha = sha;
        AtomicBoolean fail = new AtomicBoolean();
        for (int k = 0; k < LANES; k++) fs.add(pool.submit(() -> {
            try (RandomAccessFile r = new RandomAccessFile(part, "rw")) {
                int i;
                while ((i = next.getAndIncrement()) < n) {
                    if (ok[i]) continue;
                    chunk(f, r, i, size, fail);
                    synchronized (ok) {
                        ok[i] = true;
                        JSONArray a = new JSONArray();
                        for (int q = 0; q < n; q++) if (ok[q]) a.put(q);
                        r.getFD().sync();
                        Core.spit(meta, new JSONObject().put("sha", fsha).put("ok", a).toString());
                    }
                }
                return null;
            } catch (Exception e) { fail.set(true); throw e; }
        }));
        pool.shutdown();
        Exception first = null;
        for (Future<?> x : fs) try { x.get(); } catch (ExecutionException e) { if (first == null || first instanceof InterruptedIOException) first = (Exception) e.getCause(); }
        if (stop) throw new InterruptedIOException("paused");
        if (first != null) throw first;

        phase = "verify";
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(part)) {
            byte[] b = new byte[1 << 20];
            int q;
            while ((q = in.read(b)) > 0) { d.update(b, 0, q); if (stop) throw new InterruptedIOException("paused"); }
        }
        StringBuilder hex = new StringBuilder();
        for (byte x : d.digest()) hex.append(String.format("%02x", x));
        phase = "download";
        if (!hex.toString().equals(sha)) { wipe(f); throw new IOException("הקובץ ירד פגום ונמחק. לחץ שוב כדי להוריד אותו מחדש."); }
        if (!part.renameTo(file(f))) throw new IOException("לא הצלחתי לשמור את הקובץ");
        meta.delete();
    }
    static long len(int i, long size) { return Math.min(CHUNK, size - (long) i * CHUNK); }

    void chunk(String f, RandomAccessFile r, int i, long size, AtomicBoolean fail) throws Exception {
        long from = (long) i * CHUNK, want = len(i, size);
        for (int t = 0; ; t++) {
            long got = 0;
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url(f)).openConnection();
                c.setConnectTimeout(15000); c.setReadTimeout(25000);
                c.setRequestProperty("Range", "bytes=" + from + "-" + (from + want - 1));
                c.setRequestProperty("Accept-Encoding", "identity");
                int code = c.getResponseCode();
                if (code != 206) throw new IOException("השרת ענה " + code);
                try (InputStream in = c.getInputStream()) {
                    byte[] b = new byte[1 << 16];
                    r.seek(from);
                    int q;
                    while (got < want && (q = in.read(b, 0, (int) Math.min(b.length, want - got))) > 0) {
                        if (stop || fail.get()) throw new InterruptedIOException("paused");
                        r.write(b, 0, q);
                        got += q;
                        done.addAndGet(q);
                    }
                }
                if (got != want) throw new IOException("חיבור נקטע");
                return;
            } catch (IOException e) {
                done.addAndGet(-got);
                if (stop || fail.get() || t >= 7) throw e;
                Thread.sleep(Math.min(30000, 1500L << t));
            } finally { if (c != null) c.disconnect(); }
        }
    }
}
