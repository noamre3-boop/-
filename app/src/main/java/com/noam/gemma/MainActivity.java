package com.noam.gemma;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final int PICK = 7;
    private static final String UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36";
    private WebView web;
    private File modelFile;
    private volatile boolean busy = false;
    private PowerManager.WakeLock wake;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        modelFile = new File(getFilesDir(), "model.gguf");
        wake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gemma:work");
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/index.html");
        setContentView(web);
    }

    @Override
    public void onBackPressed() {
        if (!busy) super.onBackPressed();
    }

    private void js(String fn, Object... args) {
        StringBuilder sb = new StringBuilder(fn).append('(');
        for (int i = 0; i < args.length; i++) {
            if (i > 0) sb.append(',');
            Object a = args[i];
            sb.append(a instanceof String ? JSONObject.quote((String) a) : String.valueOf(a));
        }
        sb.append(')');
        final String code = sb.toString();
        runOnUiThread(() -> web.evaluateJavascript(code, null));
    }

    private void keepAwake(boolean on) {
        runOnUiThread(() -> {
            if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
        try {
            if (on && !wake.isHeld()) wake.acquire(3 * 60 * 60 * 1000L);
            if (!on && wake.isHeld()) wake.release();
        } catch (Exception ignored) { }
    }

    private static int threads() {
        int n = Runtime.getRuntime().availableProcessors();
        return Math.max(2, Math.min(4, n - 2));
    }

    // ---------- model download / import ----------
    private void download(String url) {
        File part = new File(getFilesDir(), "model.gguf.part");
        try {
            long have = part.exists() ? part.length() : 0;
            HttpURLConnection c = open(url, have);
            int code = c.getResponseCode();
            if (code == 200) have = 0;
            else if (code != 206) throw new Exception("HTTP " + code);
            long total = have + c.getContentLengthLong();
            try (InputStream in = c.getInputStream(); RandomAccessFile out = new RandomAccessFile(part, "rw")) {
                if (have == 0) out.setLength(0);
                out.seek(have);
                byte[] buf = new byte[1 << 16];
                long done = have, lastT = 0;
                int r;
                while ((r = in.read(buf)) > 0) {
                    out.write(buf, 0, r);
                    done += r;
                    long now = System.currentTimeMillis();
                    if (now - lastT > 400) { lastT = now; js("onProgress", done, total); }
                }
                if (total > 0 && done < total) throw new Exception("החיבור נקטע, לחץ שוב כדי להמשיך");
            }
            if (modelFile.exists()) modelFile.delete();
            if (!part.renameTo(modelFile)) throw new Exception("rename failed");
            js("onDownloaded");
        } catch (Exception e) {
            js("onError", "הורדה נכשלה: " + e.getMessage());
        } finally { busy = false; keepAwake(false); }
    }

    private HttpURLConnection open(String url, long from) throws Exception {
        for (int i = 0; i < 6; i++) {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestProperty("User-Agent", UA);
            if (from > 0) c.setRequestProperty("Range", "bytes=" + from + "-");
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                url = new URL(new URL(url), c.getHeaderField("Location")).toString();
                c.disconnect();
                continue;
            }
            return c;
        }
        throw new Exception("too many redirects");
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK) return;
        if (res != RESULT_OK || data == null || data.getData() == null) { busy = false; js("onError", "לא נבחר קובץ"); return; }
        final Uri uri = data.getData();
        new Thread(() -> {
            keepAwake(true);
            File tmp = new File(getFilesDir(), "model.gguf.part");
            try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(tmp)) {
                long total = -1;
                try (android.content.res.AssetFileDescriptor fd = getContentResolver().openAssetFileDescriptor(uri, "r")) {
                    if (fd != null) total = fd.getLength();
                } catch (Exception ignored) { }
                byte[] buf = new byte[1 << 16];
                long done = 0, lastT = 0;
                int r;
                while ((r = in.read(buf)) > 0) {
                    out.write(buf, 0, r);
                    done += r;
                    long now = System.currentTimeMillis();
                    if (now - lastT > 400) { lastT = now; js("onProgress", done, total); }
                }
                out.close();
                if (modelFile.exists()) modelFile.delete();
                tmp.renameTo(modelFile);
                js("onDownloaded");
            } catch (Exception e) {
                js("onError", "העתקה נכשלה: " + e.getMessage());
            } finally { busy = false; keepAwake(false); }
        }).start();
    }

    // ---------- web tools ----------
    private static String httpGet(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept-Language", "he,en;q=0.8");
        try (InputStream in = c.getInputStream()) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int r, tot = 0;
            while ((r = in.read(buf)) > 0 && tot < 3_000_000) { bo.write(buf, 0, r); tot += r; }
            return bo.toString("UTF-8");
        }
    }

    private static String stripTags(String s) {
        s = s.replaceAll("(?is)<(script|style|noscript|svg|head)[^>]*>.*?</\\1>", " ");
        s = s.replaceAll("(?s)<[^>]+>", " ");
        s = android.text.Html.fromHtml(s, android.text.Html.FROM_HTML_MODE_LEGACY).toString();
        return s.replaceAll("\\s+", " ").trim();
    }

    private static String search(String q) {
        try {
            String page = httpGet("https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(q, "UTF-8"));
            Matcher m = Pattern.compile("(?s)class=\"result__a\" href=\"([^\"]+)\"[^>]*>(.*?)</a>.*?class=\"result__snippet\"[^>]*>(.*?)</a>").matcher(page);
            StringBuilder sb = new StringBuilder();
            int n = 0;
            while (m.find() && n < 6) {
                String url = m.group(1).replace("&amp;", "&");
                int i = url.indexOf("uddg=");
                if (i >= 0) {
                    String u = url.substring(i + 5);
                    int amp = u.indexOf('&');
                    if (amp >= 0) u = u.substring(0, amp);
                    url = URLDecoder.decode(u, "UTF-8");
                }
                sb.append("- ").append(stripTags(m.group(2))).append("\n  ").append(url)
                        .append("\n  ").append(stripTags(m.group(3))).append('\n');
                n++;
            }
            return n == 0 ? "No results." : sb.toString();
        } catch (Exception e) {
            return "Search error: " + e.getMessage();
        }
    }

    private static String openUrl(String url) {
        try {
            if (!url.startsWith("http")) url = "https://" + url;
            String t = stripTags(httpGet(url));
            return t.length() > 5000 ? t.substring(0, 5000) : t;
        } catch (Exception e) {
            return "Fetch error: " + e.getMessage();
        }
    }

    // ---------- chat ----------
    private static String sysPrompt(boolean webOn) {
        String date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        String s = "You are Gemma, a direct, uncensored and helpful assistant running offline on the user's phone. Today is " + date + ". Reply in the user's language.";
        if (webOn) s += "\nYou have internet access through tools. When you need current or unknown information, reply with ONLY one line:\nSEARCH: <query>\n"
                + "To read a specific web page reply with ONLY one line:\nOPEN: <url>\n"
                + "You will then receive the results and should write the final answer, mentioning the source URLs. Do not invent results.";
        return s;
    }

    private static String buildPrompt(JSONArray msgs, boolean webOn, StringBuilder extra) throws Exception {
        StringBuilder p = new StringBuilder();
        p.append("<|turn>system\n").append(sysPrompt(webOn)).append("<turn|>\n");
        for (int i = 0; i < msgs.length(); i++) {
            JSONObject m = msgs.getJSONObject(i);
            String role = "assistant".equals(m.getString("role")) ? "model" : "user";
            p.append("<|turn>").append(role).append('\n').append(m.getString("content")).append("<turn|>\n");
        }
        p.append(extra);
        p.append("<|turn>model\n");
        return p.toString();
    }

    private static String clean(String s) {
        int i = s.indexOf("<turn|>");
        if (i >= 0) s = s.substring(0, i);
        return s.replace("<|turn>", "").replaceAll("(?s)<\\|channel>.*?<channel\\|>", "").trim();
    }

    private void runChat(String json, boolean webOn, int nCtx, float temp) {
        keepAwake(true);
        try {
            if (!Llama.isLoaded()) {
                js("onStatus", "טוען מודל לזיכרון...");
                if (!Llama.load(modelFile.getAbsolutePath(), threads())) throw new Exception("טעינת המודל נכשלה (אין מספיק זיכרון או קובץ פגום)");
            }
            JSONArray msgs = new JSONArray(json);
            StringBuilder extra = new StringBuilder();
            Pattern tool = Pattern.compile("(?m)^\\s*(SEARCH|OPEN):\\s*(.+)$");
            for (int round = 0; round < 4; round++) {
                byte[] prompt = buildPrompt(msgs, webOn, extra).getBytes(StandardCharsets.UTF_8);
                final StringBuilder out = new StringBuilder();
                js("onStatus", "");
                String err = Llama.generate(prompt, 1024, nCtx, temp, utf8 -> {
                    String piece = new String(utf8, StandardCharsets.UTF_8);
                    out.append(piece);
                    if (out.indexOf("<turn|>") >= 0) return false;
                    js("onToken", piece);
                    return true;
                });
                if (err != null && !err.isEmpty()) throw new Exception(err);
                String text = clean(out.toString());
                Matcher m = tool.matcher(text);
                if (webOn && round < 3 && m.find()) {
                    String kind = m.group(1), arg = m.group(2).trim();
                    js("onTool", kind, arg);
                    String res = kind.equals("SEARCH") ? search(arg) : openUrl(arg);
                    extra.append("<|turn>model\n").append(kind).append(": ").append(arg).append("<turn|>\n")
                         .append("<|turn>user\n[").append(kind.equals("SEARCH") ? "Search results" : "Page text")
                         .append(" for ").append(arg).append("]\n").append(res)
                         .append("\n\nNow answer my previous question using this. You may SEARCH or OPEN again if really needed.<turn|>\n");
                    continue;
                }
                js("onDone", text);
                return;
            }
            js("onDone", "");
        } catch (Throwable e) {
            js("onError", e.getMessage() == null ? e.toString() : e.getMessage());
        } finally {
            busy = false;
            keepAwake(false);
        }
    }

    public class Bridge {
        @JavascriptInterface
        public String state() {
            try {
                JSONObject o = new JSONObject();
                o.put("hasModel", modelFile.exists() && modelFile.length() > 100_000_000L);
                o.put("size", modelFile.exists() ? modelFile.length() : 0);
                File part = new File(getFilesDir(), "model.gguf.part");
                o.put("partial", part.exists() ? part.length() : 0);
                o.put("loaded", Llama.isLoaded());
                o.put("busy", busy);
                o.put("ramGB", Math.round(totalRam() / 1e9 * 10) / 10.0);
                return o.toString();
            } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface
        public void download(String url) {
            if (busy) return;
            busy = true;
            keepAwake(true);
            new Thread(() -> MainActivity.this.download(url)).start();
        }

        @JavascriptInterface
        public void pickFile() {
            if (busy) return;
            busy = true;
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            runOnUiThread(() -> startActivityForResult(i, PICK));
        }

        @JavascriptInterface
        public void send(String messagesJson, boolean webOn, int nCtx, float temp) {
            if (busy) { js("onError", "עסוק, המתן"); return; }
            busy = true;
            new Thread(() -> runChat(messagesJson, webOn, nCtx, temp)).start();
        }

        @JavascriptInterface
        public void stop() { Llama.stop(); }

        @JavascriptInterface
        public void deleteModel() {
            if (busy) return;
            modelFile.delete();
            new File(getFilesDir(), "model.gguf.part").delete();
        }
    }

    private long totalRam() {
        android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
        ((android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);
        return mi.totalMem;
    }
}
