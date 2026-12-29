package com.noam.qwen4;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Finds every model file on the phone (Download, Download/GemmaCode, app folders), reads its GGUF
 * header (architecture, name, size label) and pairs language models with their vision encoder
 * (mmproj) and MTP drafter files automatically.
 */
final class Library {
    static final class Meta {
        String path, file, arch = "", name = "", sizeLabel = "", kind = "llm"; // llm | mmproj | mtp | ple | litert
        long bytes;
        boolean hasTemplate;
        int type;    // how the weights are packed
        int nextn;   // >0: the model has its own MTP (NextN) layer
    }

    // ---------- GGUF header reader ----------
    private static long u32(DataInputStream in) throws IOException { byte[] b = new byte[4]; in.readFully(b); return (b[0] & 0xffL) | (b[1] & 0xffL) << 8 | (b[2] & 0xffL) << 16 | (b[3] & 0xffL) << 24; }
    private static long u64(DataInputStream in) throws IOException { long lo = u32(in), hi = u32(in); return lo | hi << 32; }
    private static String str(DataInputStream in) throws IOException {
        long n = u64(in);
        if (n < 0 || n > 1 << 24) throw new IOException("bad string");
        byte[] b = new byte[(int) n]; in.readFully(b); return new String(b, StandardCharsets.UTF_8);
    }
    private static final int[] SZ = {1, 1, 2, 2, 4, 4, 4, 1, -1, -1, 8, 8, 8}; // gguf value type sizes (8=string, 9=array)
    private static void skipN(DataInputStream in, long n) throws IOException { while (n > 0) { long k = in.skip(n); if (k <= 0) { in.readByte(); k = 1; } n -= k; } }
    private static Object val(DataInputStream in, int t, boolean keep) throws IOException {
        switch (t) {
            case 8: { if (keep) return str(in); long n = u64(in); skipN(in, n); return null; }
            case 9: {
                int et = (int) u32(in); long n = u64(in);
                if (et == 8) { for (long i = 0; i < n; i++) { long l = u64(in); skipN(in, l); } }
                else if (et >= 0 && et < SZ.length && SZ[et] > 0) skipN(in, n * SZ[et]);
                else throw new IOException("bad array");
                return null;
            }
            case 4: return u32(in);
            case 5: return (long) (int) u32(in);
            case 10: case 11: return u64(in);
            default:
                if (t >= 0 && t < SZ.length && SZ[t] > 0) { skipN(in, SZ[t]); return null; }
                throw new IOException("bad type " + t);
        }
    }

    /** MTP / draft-head side files are helpers of a model, never a model of their own (e.g. mtp-Qwen4-35B-A3B-Q8_0.gguf, 2 GB) */
    static boolean isMtpFile(String low, long bytes) {
        return low.startsWith("mtp-") || low.startsWith("mtp_") || low.startsWith("model_mtp_") || low.contains("-mtp-q") || low.contains(".mtp.") || low.contains("dspark") || (low.contains("mtp") && bytes < 400_000_000L);
    }

    /** Qwen4 n-gram "engram" (PLE) table kept in its own file: a helper of the model, loaded with it */
    static boolean isPleFile(String low) {
        return low.endsWith(".gguf_file") || low.contains("engram") || low.contains("ngram-table") || low.contains("ngram_table") || low.contains("-ngram-") || low.startsWith("model_ple_");
    }

    /** Families that only the second engine can run. A file of this kind that is given to llama.cpp never loads. */
    static boolean second(String arch) { return arch.equals("qwen4exp") || arch.equals("inkling2") || arch.equals("nanbeige") || arch.equals("minicpm5_moe"); }
    static Meta read(File f) {
        Meta m = new Meta();
        m.path = f.getAbsolutePath(); m.file = f.getName(); m.bytes = f.length();
        String low = m.file.toLowerCase(Locale.ROOT);
        if (low.endsWith(".litertlm")) { m.kind = "litert"; m.arch = "litert"; m.name = m.file; return m; }
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f), 1 << 16))) {
            byte[] magic = new byte[4]; in.readFully(magic);
            if (magic[0] != 'G' || magic[1] != 'G' || magic[2] != 'U' || magic[3] != 'F') return null;
            u32(in); u64(in); long kvs = u64(in);
            for (long i = 0; i < kvs && i < 4000; i++) {
                String key = str(in); int t = (int) u32(in);
                boolean keep = key.equals("general.architecture") || key.equals("general.name") || key.equals("general.size_label") || key.equals("general.type");
                if (key.equals("tokenizer.chat_template")) { m.hasTemplate = true; val(in, t, false); continue; }
                Object v = val(in, t, keep);
                if (v instanceof String) {
                    if (key.equals("general.architecture")) m.arch = (String) v;
                    else if (key.equals("general.name")) m.name = (String) v;
                    else if (key.equals("general.size_label")) m.sizeLabel = (String) v;
                    else if (key.equals("general.type") && "mmproj".equals(v)) m.kind = "mmproj";
                }
                if (key.equals("general.file_type") && v instanceof Long) m.type = (int) (long) (Long) v;
                if (key.endsWith(".nextn_predict_layers") && v instanceof Long) m.nextn = (int) (long) (Long) v;
                if (key.startsWith("clip.")) m.kind = "mmproj";
                if (key.startsWith("tokenizer.ggml.tokens")) break;   // everything we need comes before the vocab
            }
        } catch (Exception e) {
            if (m.arch.isEmpty()) return null;
        }
        if (m.arch.equals("clip") || low.contains("mmproj") || low.startsWith("model_mm")) m.kind = "mmproj";
        else if (isMtpFile(low, m.bytes)) m.kind = "mtp";
        else if (isPleFile(low)) m.kind = "ple";
        // some converters store a hash as the model name; use the file name then
        if (m.name.isEmpty() || m.name.matches("^[0-9a-fA-F]{16,}$")) m.name = m.file.replaceAll("\\.gguf$", "");
        return m;
    }

    // ---------- scanning ----------
    /** Every .gguf in the shared storage and in the app's own folder. Hidden folders and app data are skipped. */
    static List<Meta> scanOwn(File own) {
        List<Meta> out = new ArrayList<>();
        File[] fs = own.listFiles();
        if (fs != null) for (File f : fs) if (f.getName().toLowerCase(Locale.ROOT).endsWith(".gguf")) { Meta m = read(f); if (m != null) out.add(m); }
        return out;
    }
    static List<Meta> scan(File own) {
        List<Meta> out = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        java.util.ArrayDeque<File> dirs = new java.util.ArrayDeque<>();
        dirs.add(own);
        if (android.os.Environment.isExternalStorageManager()) dirs.add(android.os.Environment.getExternalStorageDirectory());
        for (int visited = 0; !dirs.isEmpty() && visited < 4000; visited++) {
            File[] fs = dirs.poll().listFiles();
            if (fs == null) continue;
            for (File f : fs) {
                String n = f.getName().toLowerCase(Locale.ROOT);
                if (f.isDirectory()) { if (!n.startsWith(".") && !n.equals("android") && !n.equals("dcim")) dirs.add(f); continue; }
                if (!n.endsWith(".gguf") || f.length() < 5_000_000L || !seen.add(n + "/" + f.length())) continue;
                Meta m = read(f);
                if (m != null) out.add(m);
            }
        }
        return out;
    }

    // ---------- pairing (model <-> vision encoder / MTP drafter) ----------
    static String key(String file) {
        String s = file.toLowerCase(Locale.ROOT).replaceAll("\\.(gguf_file|gguf|litertlm)$", "");
        s = s.replaceAll("^model_", "").replaceAll("(^|[._-])(mmproj|mmq8|mm|mtp|ple|engram|ngram-table)([._-]|$)", "$1$3");
        s = s.replaceAll("[._-](i?q\\d[\\w]*|f16|bf16|q40|q4km|ud[\\w-]*|it|gpu|abliterated|heretic|uncensored|ultra)(?=[._-]|$)", "");
        s = s.replaceAll("[^a-z0-9]+", "");
        return s;
    }
    /** The model a file was made from, such as qwen3.5-4b, or "". Every version of it sees with the same eyes. */
    static String family(String n) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)(qwen|gemma)[-_ .]?(\\d(?:[.p]\\d)?)(?=[-_ .]).*?(?<![\\da-z])(e?\\d+b)(?![a-z0-9])").matcher(n);
        return m.find() ? (m.group(1) + m.group(2).replace('p', '.') + "-" + m.group(3)).toLowerCase(Locale.ROOT) : "";
    }
    private static int common(String a, String b) { int i = 0; while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i)) i++; return i; }

    /** best companion file of the given kind for a model, or null */
    static Meta pair(Meta model, List<Meta> all, String kind) {
        String k = key(model.file);
        Meta best = null; int bestScore = 0;
        for (Meta m : all) {
            if (!m.kind.equals(kind)) continue;
            String mk = key(m.file);
            int sc = common(k, mk);
            if (mk.equals(k) || k.startsWith(mk) || mk.startsWith(k)) sc += 100;
            else if (mk.length() >= 3 && (k.endsWith(mk) || k.contains(mk))) sc += 60;   // e.g. "gemma4e4b" <-> "e4b"
            else if (k.length() >= 3 && (mk.endsWith(k) || mk.contains(k))) sc += 60;
            if (!m.arch.isEmpty() && !model.arch.isEmpty() && (kind.equals("mtp") || kind.equals("ple")) && !m.arch.equals(model.arch)) sc -= 50;
            // a vision file must really belong to the model (a wrong one fails to load or answers garbage)
            if (kind.equals("mmproj") && sc < 60 && !family(model.file + " " + model.name).isEmpty() && family(model.file + " " + model.name).equals(family(m.file))) sc = 60; // a version of the same model, made by someone else
            if (sc > bestScore && sc >= (kind.equals("mmproj") ? 60 : 3)) { bestScore = sc; best = m; }
        }
        return best;
    }

    /** Writes down every model in the folder with its vision file, and returns the one that was asked about. */
    static JSONObject register(File dir, File f) throws Exception {
        List<Meta> all = scanOwn(dir); JSONArray mine = new JSONArray(); JSONObject me = null;
        for (Meta x : all) if (x.kind.equals("llm")) {
            Meta e = pair(x, all, "mmproj");
            JSONObject o = new JSONObject().put("path", x.path).put("name", x.name).put("gb", x.bytes / 1e9).put("eyes", e == null ? "" : e.path);
            mine.put(o); if (x.path.equals(f.getPath())) me = o;
        }
        Core.saveList("mine", mine);
        return me;
    }

    static JSONObject toJson(Meta m) throws Exception {
        return new JSONObject().put("path", m.path).put("file", m.file).put("arch", m.arch).put("name", m.name)
            .put("size", m.sizeLabel).put("kind", m.kind).put("gb", Math.round(m.bytes / 1e7) / 100.0).put("tpl", m.hasTemplate).put("nextn", m.nextn);
    }
}
