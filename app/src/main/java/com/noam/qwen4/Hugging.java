package com.noam.qwen4;

import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;

/** Any open model from Hugging Face: finds it by name and picks the one file that this phone can run fast. */
final class Hugging {
    private static String get(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(12000); h.setReadTimeout(20000); h.setRequestProperty("Accept", "application/json");
        try { if (h.getResponseCode() != 200) throw new IOException("Hugging Face ענה " + h.getResponseCode()); return Web.readAll(h.getInputStream(), 6 << 20); } finally { h.disconnect(); }
    }
    static JSONArray search(String q) throws Exception {
        q = q.trim().replaceAll("https?://huggingface\\.co/", "").replaceAll("[?#].*$", "").replaceAll("/(tree|blob|resolve)/.*$", "");
        JSONArray a = new JSONArray(get("https://huggingface.co/api/models?filter=gguf&sort=downloads&direction=-1&limit=14&search=" + URLEncoder.encode(q, "UTF-8"))), o = new JSONArray();
        for (int i = 0; i < a.length(); i++) { JSONObject m = a.getJSONObject(i); o.put(new JSONObject().put("id", m.optString("id")).put("n", m.optLong("downloads"))); }
        return o;
    }
    /** The best file for a phone with this much memory: small enough to stay in it, and in a format its processor reads fast. */
    static JSONObject pick(String repo, long ram) throws Exception {
        if (!repo.matches("[\\w.-]+/[\\w.-]+")) throw new IOException("שם לא תקין");
        JSONArray s = new JSONObject(get("https://huggingface.co/api/models/" + repo + "?blobs=true")).optJSONArray("siblings");
        String[] order = {"Q4_K_M", "Q4_K_S", "Q4_K_XL", "Q4_0", "Q4_K", "Q5_K_M", "Q5_K_S", "Q3_K_L", "Q3_K_M", "Q3_K_S", "Q6_K", "Q8_0", "IQ4_NL", "IQ4_XS", "Q2_K", ""};
        String best = null, eyes = null; long size = 0, es = 0; int rank = 99; boolean any = false;
        for (int i = 0; s != null && i < s.length(); i++) {
            String f = s.getJSONObject(i).optString("rfilename"), n = f.substring(f.lastIndexOf('/') + 1), u = n.toUpperCase(Locale.ROOT); long z = s.getJSONObject(i).optLong("size");
            if (!u.endsWith(".GGUF")) continue;
            if (u.contains("MMPROJ")) { boolean ok = u.contains("Q8_0") || u.contains("F16") && !u.contains("BF16"); if (eyes == null || ok && z < es) { eyes = f; es = z; } continue; }
            if (Library.isMtpFile(n.toLowerCase(Locale.ROOT), z) || Library.isPleFile(n.toLowerCase(Locale.ROOT)) || u.matches(".*-\\d{5}-OF-\\d{5}.*") || u.contains("DRAFT")) continue;
            any = true;
            if (z > ram * 62 / 100) continue;
            int r = 0; while (!u.contains(order[r])) r++;
            if (r < rank) { rank = r; best = f; size = z; }
        }
        String eyesUrl = "";
        if (eyes == null && Library.family(repo).equals("qwen3.5-4b")) { eyesUrl = "https://huggingface.co/mradermacher/Huihui-Qwen3.5-4B-abliterated-GGUF/resolve/main/Huihui-Qwen3.5-4B-abliterated.mmproj-Q8_0.gguf"; eyes = "mmproj-Q8_0.gguf"; es = 366894720L; }
        else if (eyes == null && Library.family(repo).matches("qwen3\\.5-(2b|9b)")) { String z = Library.family(repo).endsWith("2b") ? "2B" : "9B"; eyesUrl = "https://huggingface.co/unsloth/Qwen3.5-" + z + "-GGUF/resolve/main/mmproj-F16.gguf"; eyes = "mmproj-F16.gguf"; es = z.equals("2B") ? 668000000L : 918000000L; }
        if (best == null) throw new IOException(any ? "המודל הזה גדול מדי לזיכרון של הטלפון" : "אין כאן קובץ GGUF שלם");
        return new JSONObject().put("repo", repo).put("file", best).put("size", size).put("eyes", eyes == null ? "" : eyes).put("eyesSize", es).put("eyesUrl", eyesUrl);
    }
    /** What to download, written down so that a cut connection goes on from the same point. */
    static void want(JSONObject p) throws JSONException {
        String r = p.getString("repo"), f = p.getString("file"), e = p.optString("eyes"), base = r.substring(r.indexOf('/') + 1).replaceAll("(?i)-?GGUF$", ""), n = f.substring(f.lastIndexOf('/') + 1);
        if (!n.toLowerCase(Locale.ROOT).startsWith(base.toLowerCase(Locale.ROOT).substring(0, Math.min(6, base.length())))) n = base + "-" + n;
        String en = "mmproj-" + n;
        String root = "https://huggingface.co/" + r + "/resolve/main/";
        Core.setPref("xu_" + n, root + f); Core.setPref("xs_" + n, "" + p.getLong("size"));
        if (!e.isEmpty()) { Core.setPref("xu_" + en, p.optString("eyesUrl").isEmpty() ? root + e : p.getString("eyesUrl")); Core.setPref("xs_" + en, "" + p.getLong("eyesSize")); }
        Core.setPref("xfiles", e.isEmpty() ? n : en + "|" + n); // the big one last: once it is here everything is
    }
    static volatile boolean on;
    static void fetch() {
        if (on || Core.models.running) return;
        on = true;
        CoreService.start(Core.c);
        new Thread(() -> {
            try {
                for (int i = 0; i < 80; i++) {
                    Core.models.download("X", Core::changed);
                    if (Core.models.stop || Core.models.error.isEmpty() || !Core.models.error.startsWith("החיבור")) break;
                    Thread.sleep(8000);
                    if (Core.models.stop) break;
                }
                if (!Core.models.ready("X")) return;
                File local = new File(Core.c.getFilesDir(), "local"), main = null; local.mkdirs();
                for (String f : Models.files("X")) { File t = new File(local, f); if (!Core.models.file(f).renameTo(t)) throw new IOException("לא הצלחתי לשמור את הקובץ"); main = t; }
                Core.setPref("xfiles", "");
                JSONObject m = Library.register(local, main);
                if (m != null) { Core.useLocal(m.getString("path"), m.optString("eyes"), m.getString("name")); Core.alert(m.getString("name") + " ירד ומוכן", "אפשר להתחיל לדבר עם קיו."); }
            } catch (Exception e) { Core.models.error = String.valueOf(e.getMessage()); }
            finally { on = false; Core.changed(); if (!Core.busy && Core.engine.state == Engine.S.OFF) CoreService.stop(Core.c); }
        }).start();
    }
}
