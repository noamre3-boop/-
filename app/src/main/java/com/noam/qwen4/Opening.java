package com.noam.qwen4;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** The fixed instructions and the tool list are thousands of words long, and some models need minutes to read them for the first time.
 *  They are read in small bites: a question that arrives in the middle never waits for the end, and the reading goes on afterwards.
 *  What was read is kept on disk, for every model apart, so next time it is there at once. When only a little changed, only that part is read. */
public final class Opening {
    static final String MARK = "QIUBEGINS";
    final Llm llm; final File dir; final String model;
    /** Someone is waiting for an answer: stop after the current bite. */
    public volatile boolean wait;
    /** How much was read, in percent. 100 when nothing is being read. */
    public volatile int done = 100;
    private String in = "", lastBody = ""; private int[] held = {}, last = {}; private int still;
    public Runnable tick = () -> {};

    public Opening(Llm llm, File dir, String model) { this.llm = llm; this.dir = dir; this.model = "m" + Integer.toHexString(model.hashCode()); dir.mkdirs(); File[] old = dir.listFiles((d, n) -> n.matches("s[0-9a-f]+[ab]?\\.bin")); if (old != null) for (File f : old) f.delete(); }

    public static JSONObject body(String system, JSONArray tools, boolean think) throws JSONException {
        return new JSONObject().put("messages", new JSONArray().put(new JSONObject().put("role", "system").put("content", system)).put(new JSONObject().put("role", "user").put("content", MARK)))
            .put("tools", tools).put("reasoning_effort", think ? Llm.pick("medium") : "none").put("chat_template_kwargs", new JSONObject().put("enable_thinking", think));
    }

    JSONObject post(String path, JSONObject b) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(llm.base + path).openConnection();
        try {
            h.setConnectTimeout(3000); h.setReadTimeout(600000); h.setRequestMethod("POST"); h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json");
            if (!llm.key.isEmpty()) h.setRequestProperty("Authorization", "Bearer " + llm.key);
            h.getOutputStream().write(b.toString().getBytes(StandardCharsets.UTF_8));
            int code = h.getResponseCode();
            InputStream i = code == 200 ? h.getInputStream() : h.getErrorStream();
            String s = i == null ? "" : Web.readAll(i, 8 << 20);
            if (code != 200) throw new IOException("engine " + code + ": " + Web.cut(s, 300));
            return new JSONObject(s);
        } finally { h.disconnect(); }
    }
    private int[] cut(String text) throws Exception {
        JSONArray t = post("/tokenize", new JSONObject().put("content", text).put("add_special", true).put("parse_special", true)).getJSONArray("tokens");
        int[] o = new int[Math.max(0, t.length() - 2)]; // the last pieces may join with what the user writes
        for (int i = 0; i < o.length; i++) o[i] = t.getInt(i);
        return o;
    }
    /** The beginning exactly as the engine itself writes it for a conversation. */
    private int[] tokens(JSONObject body) throws Exception {
        String key = body.toString();
        if (key.equals(lastBody)) return last;
        String p = post("/apply-template", body).getString("prompt");
        int at = p.lastIndexOf(MARK);
        if (at < 0) throw new IOException("no beginning");
        int s = p.indexOf("\n<cwd>");
        int[] t = cut(p.substring(0, at));
        still = s < 0 ? 0 : same(cut(p.substring(0, s)), t); // up to here nothing depends on the user
        lastBody = key; last = t;
        return t;
    }
    private static int same(int[] a, int[] b) { int i = 0; while (i < a.length && i < b.length && a[i] == b[i]) i++; return i; }
    private String id(int[] t) { return model + "_" + Integer.toHexString(Arrays.hashCode(t)) + "_" + t.length; }
    private boolean slot(String act, String file) { try { post("/slots/0?action=" + act, new JSONObject().put("filename", file)); return true; } catch (Exception e) { return false; } }

    /** Already read, now or in the past. */
    public synchronized boolean known(JSONObject body) { try { int[] t = tokens(body); return id(t).equals(in) || new File(dir, id(t) + ".bin").isFile(); } catch (Exception e) { return false; } }

    /** Makes the engine ready to go on from this beginning. read = false: only when it takes a moment. Returns whether it is ready. */
    public synchronized boolean ready(JSONObject body, boolean read) throws Exception {
        int[] t = tokens(body);
        String id = id(t);
        if (id.equals(in)) return true;
        File f = new File(dir, id + ".bin");
        if (f.isFile() && slot("restore", f.getName())) { f.setLastModified(System.currentTimeMillis()); in = id; held = t; return true; }
        // after conversations the engine no longer remembers the middle of the beginning, but the file on disk does
        File best = null; int have = in.isEmpty() ? same(held, t) : 0;
        File[] all = dir.listFiles((d, n) -> n.startsWith(model + "_") && n.endsWith(".tok"));
        if (all != null) for (File x : all) { int[] o = load(x); int k = same(o, t); if (k > have + 64) { have = k; best = x; } }
        if (!read && t.length - have > 400) return false;
        if (best != null) { String n = best.getName().replace(".tok", ".bin"); if (slot("restore", n)) { held = load(best); in = ""; } else { best.delete(); have = 0; } }
        double speed = 40; int at = have;
        try {
            while (at < t.length) {
                if (wait) { held = Arrays.copyOf(t, at); in = ""; return false; }
                int next = Math.min(t.length, at + (int) Math.max(48, Math.min(512, speed * 6)));
                if (at < still && next > still) next = still; // a resting point where the part that may change begins
                JSONArray p = new JSONArray(); for (int i = 0; i < next; i++) p.put(t[i]);
                long t0 = System.nanoTime();
                JSONObject r = post("/completion", new JSONObject().put("prompt", p).put("n_predict", 0).put("cache_prompt", true).put("id_slot", 0).put("temperature", 0));
                JSONObject m = r.optJSONObject("timings"); double pps = m == null ? 0 : m.optDouble("prompt_per_second", 0);
                speed = pps > 1 ? pps : Math.max(4, (next - at) / ((System.nanoTime() - t0) / 1e9));
                at = next; held = Arrays.copyOf(t, at); in = "";
                done = Math.min(99, at * 100 / t.length); tick.run();
            }
        } finally { if (at >= t.length || !wait) done = 100; tick.run(); }
        in = id; held = t;
        if (slot("save", id + ".bin")) save(new File(dir, id + ".tok"), t);
        File[] o = dir.listFiles((d, n) -> n.endsWith(".bin"));
        if (o != null && o.length > 5) { Arrays.sort(o, (a, b) -> Long.compare(b.lastModified(), a.lastModified())); for (int i = 5; i < o.length; i++) { new File(dir, o[i].getName().replace(".bin", ".tok")).delete(); o[i].delete(); } }
        return true;
    }
    private static void save(File f, int[] t) { try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f)))) { o.writeInt(t.length); for (int v : t) o.writeInt(v); } catch (IOException ignored) {} }
    private static int[] load(File f) { try (DataInputStream i = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) { int[] t = new int[Math.min(200000, i.readInt())]; for (int k = 0; k < t.length; k++) t[k] = i.readInt(); return t; } catch (IOException e) { return new int[0]; } }
}
