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
    private WebView web, testWeb;
    private final java.util.List<String> testErrors = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
    // id, name, url, GB, prompt format, vision-encoder url ("" = none), role in the auto router
    static final String Q08 = "https://huggingface.co/mradermacher/Huihui-Qwen3.5-0.8B-abliterated-GGUF/resolve/main/Huihui-Qwen3.5-0.8B-abliterated.";
    static final String Q2B = "https://huggingface.co/mradermacher/Huihui-Qwen3.5-2B-abliterated-GGUF/resolve/main/Huihui-Qwen3.5-2B-abliterated.";
    static final String[][] MODELS = {
        {"flash_lfm", "⚡ Flash · LFM2.5 230M (הכי מהיר, אנגלית)", "https://huggingface.co/unsloth/LFM2.5-230M-GGUF/resolve/main/LFM2.5-230M-Q4_0.gguf", "0.15"},
        {"qwen08", "🚀 Fast · Qwen3.5 0.8B ללא צנזורה + ראייה", Q08 + "Q4_K_S.gguf", "0.50"},
        {"qwen2b", "🧠 Smart · Qwen3.5 2B ללא צנזורה + ראייה", Q2B + "Q4_K_S.gguf", "1.21"},
        {"e4b_q40", "Gemma 4 E4B · Q4_0 (מהיר, מומלץ)", "https://huggingface.co/BernTheCreator/Gemma-4-E4B-it-abliterated/resolve/main/Gemma-4-E4B-it-abliterated-q4_0.gguf", "5.19"},
        {"e2b_q4km", "Gemma 4 E2B · Q4_K_M (הכי מהיר)", "https://huggingface.co/llmfan46/gemma-4-E2B-it-ultra-uncensored-heretic-GGUF/resolve/main/gemma-4-E2B-it-ultra-uncensored-heretic-Q4_K_M.gguf", "3.43"},
        {"e4b_q4km", "Gemma 4 E4B · Q4_K_M (איכותי, איטי יותר)", "https://huggingface.co/llmfan46/gemma-4-E4B-it-ultra-uncensored-heretic-GGUF/resolve/main/gemma-4-E4B-it-ultra-uncensored-heretic-Q4_K_M.gguf", "5.34"},
        {"turbo_e2b", "⚡ טורבו GPU · Gemma 4 E2B (רשמי, הכי מהיר)", "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it-gpu.litertlm", "2.34"},
        {"qwen4", "🧪 Qwen4 35B-A3B · ניסיוני (12GB הורדה, ~6GB זיכרון)", "https://huggingface.co/RTorney/Qwen4-35B-A3B-Tarkh-Mobile-GGUF/resolve/main/Qwen4-35B-A3B-Tarkh-Mobile-128E-Turbo-Q4Core-Q2-PV.gguf", "11.16"},
        {"turbo_e4b", "⚡ טורבו GPU · Gemma 4 E4B (רשמי)", "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it-gpu.litertlm", "3.31"},
    };
    // 8-bit vision encoders: ~half the size of BF16 and much faster on phone CPUs (int8 dot-product kernels)
    static final String MMPROJ_E4B = "https://huggingface.co/ggml-org/gemma-4-E4B-it-GGUF/resolve/main/mmproj-gemma-4-E4B-it-Q8_0.gguf";
    static final String MMPROJ_E2B = "https://huggingface.co/ggml-org/gemma-4-E2B-it-GGUF/resolve/main/mmproj-gemma-4-E2B-it-Q8_0.gguf";
    static final String MTP_E4B = "https://huggingface.co/ggml-org/gemma-4-E4B-it-GGUF/resolve/main/mtp-gemma-4-E4B-it-Q4_0.gguf";
    static final String Q4M = "https://huggingface.co/RTorney/Qwen4-35B-A3B-Tarkh-Mobile-GGUF/resolve/main/";
    static final String MTP_E2B = "https://huggingface.co/ggml-org/gemma-4-E2B-it-GGUF/resolve/main/mtp-gemma-4-E2B-it-Q4_0.gguf";
    private volatile boolean inForeground = true;
    private volatile boolean dlRunning = false;
    private String mtpNote = "";
    private int visionTokensLoaded = 0;
    private boolean mtpTried = false;
    private String visionPathLoaded = "";
    private final java.util.Map<String, byte[]> images = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int PICK_IMG = 8;
    private static final int PICK_FILE = 7713;
    private static final int SAVE_FILE = 9;
    private byte[] pendingSave = null;
    private File modelFile;
    private JSONObject libCache = new JSONObject(), libCfg = new JSONObject();
    private java.util.List<Library.Meta> lib = new java.util.ArrayList<>();
    private long libAt = 0;
    private String loadedPath = null;
    private int loadedCtx = 0;
    private android.content.SharedPreferences prefs;
    private volatile boolean busy = false;
    private PowerManager.WakeLock wake;

    /** a WebView renderer that dies (a tested game that eats memory) must not take the whole app down */
    android.webkit.WebViewClient rendererGuard(String who) {
        return new android.webkit.WebViewClient() {
            // keep the old behaviour: links leave the app (browser), the app page itself never navigates away
            @Override public boolean shouldOverrideUrlLoading(WebView v, android.webkit.WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (u.startsWith("file:///android_asset/") || u.startsWith("about:") || u.startsWith("data:") || u.startsWith("blob:")) return false;
                if (v == web) try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (Exception ignored) { }
                return true;
            }
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                try { prefs.edit().putString("crumb", "page renderer crashed in " + who + (d != null && d.didCrash() ? " (crash)" : " (killed for memory)") + " @0").commit(); } catch (Exception ignored) { }
                runOnUiThread(MainActivity.this::recreate);
                return true;
            }
        };
    }

    /** what the app was doing right now — survives a native crash, read on the next start */
    void crumb(String what) { try { prefs.edit().putString("crumb", what + " @" + System.currentTimeMillis()).commit(); } catch (Exception ignored) { } }
    void crumbOk() { try { prefs.edit().remove("crumb").apply(); } catch (Exception ignored) { } }
    String lastExitInfo = "";
    void readLastExit() {
        try {
            String c = prefs.getString("crumb", "");
            StringBuilder sb = new StringBuilder();
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
                java.util.List<android.app.ApplicationExitInfo> l = am.getHistoricalProcessExitReasons(getPackageName(), 0, 1);
                if (!l.isEmpty()) {
                    android.app.ApplicationExitInfo e = l.get(0);
                    long seen = prefs.getLong("exitSeen", 0);
                    int r = e.getReason();
                    boolean bad = r == android.app.ApplicationExitInfo.REASON_CRASH || r == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE
                        || r == android.app.ApplicationExitInfo.REASON_LOW_MEMORY || r == android.app.ApplicationExitInfo.REASON_ANR || r == android.app.ApplicationExitInfo.REASON_SIGNALED;
                    if (bad && e.getTimestamp() != seen) {
                        prefs.edit().putLong("exitSeen", e.getTimestamp()).apply();
                        String why = r == android.app.ApplicationExitInfo.REASON_LOW_MEMORY ? "low-memory" : r == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE ? "native-crash"
                            : r == android.app.ApplicationExitInfo.REASON_CRASH ? "java-crash" : r == android.app.ApplicationExitInfo.REASON_ANR ? "not-responding" : "killed";
                        sb.append("reason=").append(why).append(" ").append(e.getDescription() == null ? "" : e.getDescription())
                          .append(" pss=").append(e.getPss() / 1024).append("MB rss=").append(e.getRss() / 1024).append("MB");
                        if (r == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE) try (java.io.InputStream in = e.getTraceInputStream()) {
                            if (in != null) { byte[] buf = new byte[6000]; int n = in.read(buf); if (n > 0) { String t = new String(buf, 0, n, "UTF-8");
                                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(signal [^\\n]*|#0[0-9] pc [^\\n]*)").matcher(t); int k = 0;
                                while (m.find() && k++ < 8) sb.append("\n").append(m.group(1)); } }
                        } catch (Exception ignored) { }
                    }
                }
            }
            if (sb.length() > 0 || !c.isEmpty()) lastExitInfo = (c.isEmpty() ? "" : "doing=" + c.replaceAll(" @\\d+$", "") + "\n") + sb;
            crumbOk();
        } catch (Throwable ignored) { }
    }

    /** a project opened from its home-screen icon */
    private volatile String pendingPlay = null;

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        String p = i == null ? null : i.getStringExtra("play");
        if (p != null) js("onPlayApp", p);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("gemma", MODE_PRIVATE);
        try { pendingPlay = getIntent() != null ? getIntent().getStringExtra("play") : null; } catch (Throwable ignored) { }
        readLastExit();
        migrateOldModel();
        try { libCache = new JSONObject(prefs.getString("libcache", "{}")); libCfg = new JSONObject(prefs.getString("libcfg", "{}")); } catch (Exception ignored) { }
        modelFile = new File(activePath());
        wake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gemma:work");
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(rendererGuard("the app screen"));
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl(ONLY.isEmpty() ? "file:///android_asset/index.html" : "file:///android_asset/code.html");   // Gami Code: its own clean front end
        web.postDelayed(this::resumePendingDownload, 1500);
        new Thread(this::migrateToPublic).start();
        // crash guard: if the app died while MTP was being loaded/used, turn MTP off automatically
        if (prefs.getBoolean("mtp_guard", false)) {
            prefs.edit().putBoolean("mtp", false).putBoolean("mtp_guard", false).apply();
            mtpNote = "MTP כובה אוטומטית אחרי קריסה";
        }
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 11);
        // hidden test runner: plays the generated app, records errors and takes a screenshot (behind the chat)
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        float dp = getResources().getDisplayMetrics().density;
        testWeb = new WebView(this);
        WebSettings ts = testWeb.getSettings();
        ts.setJavaScriptEnabled(true);
        ts.setDomStorageEnabled(true);
        ts.setMediaPlaybackRequiresUserGesture(false);
        testWeb.setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null);   // hardware WebViews draw black into a bitmap
        testWeb.setWebViewClient(rendererGuard("the game being tested (it used too much memory)"));
        testWeb.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage m) {
                if (m.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR && testErrors.size() < 20)
                    testErrors.add(m.message() + (m.lineNumber() > 0 && !m.message().contains("(line ") ? " (line " + m.lineNumber() + ")" : ""));
                return true;
            }
            @Override public boolean onJsAlert(WebView v, String u, String msg, android.webkit.JsResult r) { r.confirm(); return true; }
            @Override public boolean onJsConfirm(WebView v, String u, String msg, android.webkit.JsResult r) { r.confirm(); return true; }
            @Override public boolean onJsPrompt(WebView v, String u, String msg, String d, android.webkit.JsPromptResult r) { r.confirm(""); return true; }
        });
        root.addView(testWeb, new android.widget.FrameLayout.LayoutParams((int) (360 * dp), (int) (640 * dp)));
        root.addView(web, new android.widget.FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume(); inForeground = true;
        if (allFiles() && !prefs.getBoolean("migrated", false)) {
            prefs.edit().putBoolean("migrated", true).apply();
            new Thread(() -> { migrateToPublic(); js("onStorage", true); }).start();
        }
    }
    @Override protected void onPause() { super.onPause(); inForeground = false; }

    @Override
    public void onBackPressed() {
        // the page closes its own sheets / full screen first; otherwise go to the background (the model stays loaded)
        web.evaluateJavascript("(window.onBack&&window.onBack())?1:0", v -> { if (!"1".equals(v)) moveTaskToBack(true); });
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
            else if (!taskActive) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
        try {
            if (on && !wake.isHeld()) wake.acquire(3 * 60 * 60 * 1000L);
            if (!on && wake.isHeld()) wake.release();
        } catch (Exception ignored) { }
    }

    private File extDir() { File d = getExternalFilesDir(null); return d != null ? d : getFilesDir(); }
    /** public folder Download/GemmaCode: kept when the app is uninstalled, reused after reinstall */
    private File pubDir() { return new File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "GemmaCode"); }
    private boolean allFiles() {
        if (android.os.Build.VERSION.SDK_INT >= 30) return android.os.Environment.isExternalStorageManager();
        return checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }
    private File storeDir() { if (allFiles()) { File d = pubDir(); d.mkdirs(); if (d.canWrite()) return d; } return extDir(); }
    /** move models downloaded before into the public folder (same volume: instant rename) */
    private void migrateToPublic() {
        if (!allFiles()) return;
        File pub = pubDir(); pub.mkdirs();
        for (File dir : new File[]{extDir(), getFilesDir()}) {
            File[] fs = dir.listFiles();
            if (fs == null) continue;
            for (File f : fs) {
                String n = f.getName();
                if (!n.startsWith("model_") || n.endsWith(".dl") || n.endsWith(".part")) continue;
                File dst = new File(pub, n);
                if (dst.exists()) { if (dst.length() == f.length()) f.delete(); continue; }
                if (!f.renameTo(dst) && dir.equals(getFilesDir()) && f.length() < 1_500_000_000L) {
                    try (java.io.InputStream in = new java.io.FileInputStream(f); OutputStream o = new FileOutputStream(dst)) {
                        byte[] b = new byte[1 << 20]; int r; while ((r = in.read(b)) > 0) o.write(b, 0, r);
                        f.delete();
                    } catch (Exception e) { dst.delete(); }
                }
            }
        }
        libAt = 0;
        modelFile = new File(activePath());
    }
    private static boolean isTurbo(String id) { return id.startsWith("turbo"); }
    private static String ext(String id) { return isTurbo(id) ? ".litertlm" : ".gguf"; }
    private File fileFor(String id) {
        String n = id.contains(".") ? id : "model_" + id + ext(id);
        if (allFiles()) { File p = new File(pubDir(), n); if (p.exists()) return p; }
        File in = new File(getFilesDir(), n);
        if (in.exists()) return in;
        File ex = new File(extDir(), n);
        if (ex.exists()) return ex;
        return new File(storeDir(), n);
    }
    private File partFor(String id) { return new File(storeDir(), (id.contains(".") ? id : "model_" + id + ext(id)) + ".dl"); }
    private static String fam(String id) { return id.startsWith("e2b") || id.endsWith("e2b") ? "e2b" : "e4b"; }
    private static boolean isGemma(String id) { return id.startsWith("e4b") || id.startsWith("e2b") || id.equals("custom"); }
    static String fmt(String id) { return isGemma(id) || isTurbo(id) ? "gemma" : "chatml"; }
    private static String mtpFor(String id) { return "mtp_" + fam(id); }
    private static String mtpUrl(String mtp) { return mtp.endsWith("e2b") ? MTP_E2B : MTP_E4B; }
    /** vision encoder: the 8-bit one, or an older BF16 one that is already on the phone (never re-download) */
    private File visionFile() {
        String p = modelFile.getAbsolutePath();
        String chosen = cfgFor(p).optString("mm", "auto");
        if (chosen.equals("none")) return new File("/nonexistent");
        if (!chosen.equals("auto") && new File(chosen).exists()) return new File(chosen);
        Library.Meta m = metaOf(p);
        if (m != null) { Library.Meta v = Library.pair(m, lib(false), "mmproj"); if (v != null) return new File(v.path);
            if (!m.arch.startsWith("gemma")) return new File("/nonexistent"); }   // never borrow another family's vision file
        if (mmFor(activeId()).isEmpty()) return new File("/nonexistent");
        File q8 = fileFor(mmFor(activeId()));
        if (q8.exists()) return q8;
        File old = fileFor("mmproj_" + fam(activeId()));
        return old.exists() ? old : q8;
    }
    private File copyTmp() { return new File(getFilesDir(), "model_custom.gguf.part"); }

    private void migrateOldModel() {
        File old = new File(getFilesDir(), "model.gguf");
        if (old.exists()) {
            File dst = fileFor("custom");
            if (!dst.exists()) old.renameTo(dst); else old.delete();
            if (!prefs.contains("active")) prefs.edit().putString("active", "custom").apply();
        }
        new File(getFilesDir(), "model.gguf.part").delete();
    }

    /** number of performance cores (big + prime), detected from max CPU frequencies */
    static int perfCores() {
        int n = Runtime.getRuntime().availableProcessors();
        long[] f = new long[n];
        long max = 0;
        for (int i = 0; i < n; i++) {
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq"))) {
                f[i] = Long.parseLong(r.readLine().trim());
                max = Math.max(max, f[i]);
            } catch (Exception ignored) { }
        }
        if (max == 0) return Math.max(2, Math.min(4, n - 2));
        int c = 0;
        for (long x : f) if (x >= max * 0.75) c++;
        return Math.max(2, Math.min(6, c));
    }

    private int threads() {
        int t = prefs.getInt("threads", 0);
        return t > 0 ? t : Math.min(perfCores(), 4);
    }

    /** Qwen4 GSQ-RCO and similar: the MTP layer is inside the model file, no drafter to download */
    private boolean selfMtp() {
        Library.Meta m = metaOf(modelFile.getAbsolutePath());
        // off unless turned on: in tests it gave no speed-up on 4 CPU cores and took ~1.2 GB more RAM; the speed test can confirm it on the phone
        return selfMtpAvail(m) && prefs.getBoolean(selfKey(), m.arch.startsWith("qwen4") && prefs.getBoolean("mtp_self", false));
    }
    /** the model carries its own MTP layer that this engine can use (Qwen4 MoE, and dense hybrid Qwen3.5 like Ornith 9B) */
    private static boolean selfMtpAvail(Library.Meta m) { return m != null && m.nextn > 0 && (m.arch.startsWith("qwen4") || m.arch.equals("qwen35")); }
    /** per model: the speed test turns it on only for the model it helped */
    private String selfKey() { return "mtpself_" + modelFile.getName() + "_" + modelFile.length(); }
    /** the speed test's MTP choice for this model: -1 not measured, 0 off, n = draft length */
    private String mtpKey() { return "mtpbest_" + modelFile.getName() + "_" + modelFile.length(); }
    private boolean mtpWanted() { return prefs.getBoolean("mtp", true) && (mtpFile().exists() || selfMtp()); }

    private synchronized void ensureLoaded(int nCtx) throws Exception {
        String path = modelFile.getAbsolutePath();
        if (turboActive()) {
            if (TurboEngine.isLoaded() && path.equals(loadedPath)) return;
            if (!modelFile.exists()) throw new Exception("אין מודל");
            Llama.unload();
            js("onLoadProgress", 10);
            String err = TurboEngine.load(path, getCacheDir().getAbsolutePath(), prefs.getBoolean("mtp", true));
            if (err != null && !err.isEmpty()) { loadedPath = null; throw new Exception(err); }
            loadedPath = path;
            js("onLoaded", 0);
            return;
        }
        boolean wantMtp = mtpWanted();
        if (Llama.isLoaded() && path.equals(loadedPath) && nCtx <= loadedCtx && (Llama.hasMtp() || !wantMtp || mtpTried)) return;   // a smaller request never reloads the model
        if (!modelFile.exists()) throw new Exception("אין מודל");
        TurboEngine.close();
        js("onLoadProgress", 0);
        int th = threads();
        boolean self = wantMtp && selfMtp();
        Llama.wantMtp(wantMtp, prefs.getInt("mtpN", 3));
        Llama.selfMtp(self);
        if (self) prefs.edit().putBoolean("mtp_guard", true).commit();   // a crash while loading the MTP layer turns MTP off next time
        crumb("load " + new File(path).getName() + " ctx=" + nCtx);
        Llama.setShard(pleFile());
        String err = Llama.load(path, th, th, nCtx, p -> js("onLoadProgress", (int) (p * 100)));
        crumbOk();
        if (err != null && !err.isEmpty()) { loadedPath = null; if (self) prefs.edit().putBoolean("mtp_guard", false).commit(); throw new Exception(err); }
        loadedPath = path;
        loadedCtx = nCtx;
        mtpTried = false;
        if (wantMtp) {
            mtpTried = true;
            prefs.edit().putBoolean("mtp_guard", true).commit();
            String me = Llama.loadMtp(self ? "" : mtpFile().getAbsolutePath());
            prefs.edit().putBoolean("mtp_guard", false).commit();
            mtpNote = me == null || me.isEmpty() ? "" : me;
            int b = prefs.getInt(mtpKey(), -1);
            if (b >= 0 && Llama.hasMtp()) Llama.mtpUse(b > 0, b);
        }
        try { int n = Llama.loadCkpts(ckptFile().getAbsolutePath()); if (n > 0) crumb("ckpts restored " + n); } catch (Throwable ignored) { }
        visionTokensLoaded = 0;
        if (visionFile().exists()) { try { js("onLoadProgress", 100); ensureVision(); } catch (Exception ignored) { } }
        js("onLoaded", th);
    }

    // ---------- downloads (model + vision together, via Android DownloadManager) ----------
    /** vision encoder id for a model ("" if the model has none) */
    private static String mmFor(String id) {
        if (id.equals("qwen08")) return "mm_qwen08";
        if (id.equals("qwen2b")) return "mm_qwen2b";
        if (id.equals("qwen4")) return "mm_qwen4";
        if (id.startsWith("flash") || isTurbo(id)) return "";
        return id.startsWith("e2b") ? "mmq8_e2b" : "mmq8_e4b";
    }
    private static String mmUrl(String mm) {
        switch (mm) {
            case "mm_qwen08": return Q08 + "mmproj-Q8_0.gguf";
            case "mm_qwen2b": return Q2B + "mmproj-Q8_0.gguf";
            case "mm_qwen4": return Q4M + "mmproj-Qwen4-35B-A3B-Q8_0.gguf";
            case "mmq8_e2b": return MMPROJ_E2B;
            default: return MMPROJ_E4B;
        }
    }
    /** all files a model needs: model + vision encoder + (Gemma) MTP drafter */
    private java.util.List<String[]> parts(String id, String url) {
        java.util.List<String[]> l = new java.util.ArrayList<>();
        l.add(new String[]{id, url});
        String mm = mmFor(id);
        if (!mm.isEmpty()) l.add(new String[]{mm, mmUrl(mm)});
        if (isGemma(id) && !id.equals("custom")) l.add(new String[]{mtpFor(id), mtpUrl(mtpFor(id))});
        // Qwen4 MTP drafter is not downloaded: on CPU it measured slower (6.7 vs 9.4 tok/s), see eval/T8.java
        return l;
    }
    private String urlOf(String id) { for (String[] m : MODELS) if (m[0].equals(id)) return m[2]; return ""; }

    private void downloadSet(String[] ids, String[] urls) {
        GenService.start(MainActivity.this, "מוריד קבצי מודל...");
        android.app.DownloadManager dm = (android.app.DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        try {
            StringBuilder set = new StringBuilder();
            for (int i = 0; i < ids.length; i++) {
                String id = ids[i];
                if (fileFor(id).exists()) continue;
                long dlId = prefs.getLong("dl_" + id, -1);
                if (dlId < 0 || status(dm, dlId)[0] < 0) {
                    File part = partFor(id);
                    if (part.exists()) part.delete();
                    android.app.DownloadManager.Request r = new android.app.DownloadManager.Request(Uri.parse(urls[i]));
                    if (part.getParentFile().equals(pubDir())) r.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, "GemmaCode/" + part.getName());
                    else r.setDestinationInExternalFilesDir(MainActivity.this, null, part.getName());
                    r.setTitle(isAux(id) ? "Gami · רכיב" : "Gami · מודל");
                    r.setDescription(id);
                    r.addRequestHeader("User-Agent", UA);
                    r.setAllowedOverMetered(true);
                    r.setAllowedOverRoaming(true);
                    r.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    dlId = dm.enqueue(r);
                    prefs.edit().putLong("dl_" + id, dlId).apply();
                }
                if (set.length() > 0) set.append(',');
                set.append(id);
            }
            String main = null;
            for (String id : ids) if (!isAux(id)) main = id;
            prefs.edit().putString("dl_set", set.toString()).putString("dl_main", main == null ? "" : main).apply();
            watchSet(dm);
        } catch (Exception e) {
            js("onError", "הורדה נכשלה: " + e.getMessage());
            dlRunning = false; keepAwake(false);
        }
    }

    /** {status, done, total, reason}; status -1 if unknown */
    private static long[] status(android.app.DownloadManager dm, long dlId) {
        try (android.database.Cursor c = dm.query(new android.app.DownloadManager.Query().setFilterById(dlId))) {
            if (c == null || !c.moveToFirst()) return new long[]{-1, 0, 0, 0};
            return new long[]{
                c.getInt(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_STATUS)),
                c.getLong(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                c.getLong(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                c.getInt(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_REASON))};
        } catch (Exception e) { return new long[]{-1, 0, 0, 0}; }
    }

    private void watchSet(android.app.DownloadManager dm) {
        try {
            java.util.Map<String, long[]> fin = new java.util.HashMap<>();
            while (true) {
                String setStr = prefs.getString("dl_set", "");
                String[] ids = setStr.isEmpty() ? new String[0] : setStr.split(",");
                long done = 0, total = 0;
                boolean allDone = true, unknownTotal = false;
                String note = "";
                for (String id : ids) {
                    if (fin.containsKey(id)) { done += fin.get(id)[0]; total += fin.get(id)[0]; continue; }
                    long dlId = prefs.getLong("dl_" + id, -1);
                    long[] st = status(dm, dlId);
                    int s = (int) st[0];
                    if (s == android.app.DownloadManager.STATUS_SUCCESSFUL) {
                        File part = partFor(id), target = new File(part.getParentFile(), id.contains(".") ? id : "model_" + id + ext(id));
                        if (target.exists()) target.delete();
                        if (!part.renameTo(target)) throw new Exception("שמירת הקובץ נכשלה");
                        prefs.edit().remove("dl_" + id).apply();
                        fin.put(id, new long[]{target.length()});
                        done += target.length(); total += target.length();
                        continue;
                    }
                    if (s == android.app.DownloadManager.STATUS_FAILED || s < 0) {
                        for (String o : ids) { long x = prefs.getLong("dl_" + o, -1); if (x >= 0) dm.remove(x); prefs.edit().remove("dl_" + o).apply(); }
                        prefs.edit().remove("dl_set").apply();
                        throw new Exception(s < 0 ? "ההורדה בוטלה" : reasonText((int) st[3]));
                    }
                    allDone = false;
                    done += st[1];
                    if (st[2] > 0) total += st[2]; else unknownTotal = true;
                    if (s == android.app.DownloadManager.STATUS_PAUSED) note = st[3] == 2 ? "ממתין לרשת..." : st[3] == 3 ? "ממתין ל-Wi-Fi..." : "מושהה, ימשיך אוטומטית...";
                    if (s == android.app.DownloadManager.STATUS_PENDING && note.isEmpty()) note = "מתחיל...";
                }
                if (allDone) {
                    if (!busy) GenService.stop(MainActivity.this);
                    String main = prefs.getString("dl_main", "");
                    prefs.edit().remove("dl_set").remove("dl_main").apply();
                    if (!main.isEmpty()) setActive(main);
                    dlRunning = false;
                    libAt = 0;
                    if (!modelFile.exists()) { modelFile = new File(activePath()); }
                    js("onDownloaded");
                    return;
                }
                js("onProgress", done, unknownTotal ? -1 : total, (ids.length > 1 ? "מודל + ראייה · " : "") + note);
                Thread.sleep(700);
            }
        } catch (Exception e) {
            dlRunning = false;
            GenService.stop(MainActivity.this);
            js("onError", "הורדה נכשלה: " + e.getMessage());
        } finally { keepAwake(false); }
    }

    private static String reasonText(int r) {
        switch (r) {
            case 1006: return "אין מספיק מקום פנוי בטלפון";
            case 1001: return "שגיאת קובץ";
            case 1002: case 1004: return "שגיאת רשת, נסה שוב";
            case 1008: return "השרת לא תומך בהמשך הורדה, נסה שוב";
            case 1009: return "הקובץ כבר קיים";
            default: return r >= 400 && r < 600 ? "השרת החזיר שגיאה " + r : "קוד " + r;
        }
    }

    private void resumePendingDownload() {
        if (prefs.getString("dl_set", "").isEmpty()) return;
        dlRunning = true;
        keepAwake(true);
        android.app.DownloadManager dm = (android.app.DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        new Thread(() -> watchSet(dm)).start();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == SAVE_FILE) {
            final byte[] content = pendingSave;
            pendingSave = null;
            if (res != RESULT_OK || data == null || data.getData() == null || content == null) return;
            final Uri uri = data.getData();
            new Thread(() -> {
                try (OutputStream o = getContentResolver().openOutputStream(uri)) {
                    o.write(content);
                    js("onSaved", "נשמר ✓");
                } catch (Exception e) { js("onSaved", "השמירה נכשלה: " + e.getMessage()); }
            }).start();
            return;
        }
        if (req == PICK_FILE) {
            // a model or vision (mmproj) file chosen from anywhere on the phone: copy it next to the models
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            final Uri uri = data.getData();
            new Thread(() -> {
                try {
                    String name = "imported.gguf";
                    try (android.database.Cursor c = getContentResolver().query(uri, null, null, null, null)) {
                        if (c != null && c.moveToFirst()) { int i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME); if (i >= 0) name = c.getString(i); }
                    }
                    name = name.replaceAll("[\\\\/:*?\"<>|]", "_");
                    if (!name.toLowerCase(Locale.ROOT).endsWith(".gguf")) throw new Exception("צריך קובץ ‎.gguf");
                    File d = storeDir(); d.mkdirs();
                    File out = new File(d, name), tmp = new File(d, name + ".copy");
                    try (InputStream in = getContentResolver().openInputStream(uri); OutputStream o = new java.io.FileOutputStream(tmp)) {
                        byte[] b = new byte[1 << 20]; int n; long tot = 0, last = 0;
                        while ((n = in.read(b)) > 0) { o.write(b, 0, n); tot += n; if (tot - last > 50L << 20) { last = tot; js("onImportProgress", name, (double) tot / (1 << 20)); } }
                    }
                    if (out.exists()) out.delete();
                    if (!tmp.renameTo(out)) throw new Exception("rename failed");
                    js("onImported", name, "");
                } catch (Exception e) { js("onImported", "", e.getMessage() == null ? e.toString() : e.getMessage()); }
            }).start();
            return;
        }
        if (req == PICK_IMG) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            final Uri uri = data.getData();
            new Thread(() -> {
                try {
                    android.graphics.Bitmap bm;
                    try (InputStream in = getContentResolver().openInputStream(uri)) { bm = android.graphics.BitmapFactory.decodeStream(in); }
                    if (bm == null) throw new Exception("לא ניתן לפתוח את התמונה");
                    int w = bm.getWidth(), h = bm.getHeight(), max = 896;
                    if (Math.max(w, h) > max) {
                        float sc = (float) max / Math.max(w, h);
                        bm = android.graphics.Bitmap.createScaledBitmap(bm, Math.round(w * sc), Math.round(h * sc), true);
                    }
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, bo);
                    byte[] jpg = bo.toByteArray();
                    String id = "img" + System.nanoTime();
                    images.put(id, jpg);
                    js("onImage", id, "data:image/jpeg;base64," + android.util.Base64.encodeToString(jpg, android.util.Base64.NO_WRAP));
                } catch (Exception e) { js("onError", e.getMessage()); }
            }).start();
            return;
        }
        if (req != PICK) return;
        if (res != RESULT_OK || data == null || data.getData() == null) { busy = false; js("onError", "לא נבחר קובץ"); return; }
        final Uri uri = data.getData();
        new Thread(() -> {
            keepAwake(true);
            File tmp = copyTmp();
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
                File dst = new File(getFilesDir(), "model_custom.gguf");
                if (dst.exists()) dst.delete();
                tmp.renameTo(dst);
                setActive("custom");
                js("onDownloaded");
            } catch (Exception e) {
                js("onError", "העתקה נכשלה: " + e.getMessage());
            } finally { busy = false; keepAwake(false); }
        }).start();
    }

    /** dedicated build (Gami Code): one model only, e.g. "qwen4" ("" = full app) */
    static final String ONLY = BuildConfig.ONLY;
    static boolean onlyOk(String id) { return ONLY.isEmpty() || id.startsWith(ONLY) || id.startsWith("mm_" + ONLY) || id.startsWith("mtp_" + ONLY); }
    /** a library model the dedicated build may use */
    static boolean onlyLib(Library.Meta m) { return ONLY.isEmpty() || !(m.kind.equals("llm") || m.kind.equals("litert")) || m.arch.startsWith(ONLY); }
    private String activeId() {
        String a = prefs.getString("active", ONLY.isEmpty() ? MODELS[0][0] : "qwen4");
        return ONLY.isEmpty() || onlyOk(a) ? a : "qwen4";
    }

    // ---------- model library (path based) ----------
    private synchronized java.util.List<Library.Meta> lib(boolean force) {
        if (force || lib.isEmpty() || System.currentTimeMillis() - libAt > 15000) {
            lib = Library.scan(this, libCache);
            libAt = System.currentTimeMillis();
            prefs.edit().putString("libcache", libCache.toString()).apply();
        }
        return lib;
    }
    private Library.Meta metaOf(String path) { for (Library.Meta m : lib(false)) if (m.path.equals(path)) return m; return null; }
    private String activePath() {
        String p = prefs.getString("activePath", "");
        if (!ONLY.isEmpty()) { Library.Meta pm = metaOf(p); if (pm == null || !onlyLib(pm)) p = ""; }
        if (!p.isEmpty() && new File(p).exists()) return p;
        File legacy = fileFor(activeId());
        if (legacy.exists()) return legacy.getAbsolutePath();
        for (Library.Meta m : lib(false)) if ((m.kind.equals("llm") || m.kind.equals("litert")) && onlyLib(m)) return m.path;
        if (!ONLY.isEmpty()) return fileFor(activeId()).getAbsolutePath();
        return p;
    }
    private JSONObject cfgFor(String path) {
        JSONObject c = libCfg.optJSONObject(path);
        if (c == null) { c = new JSONObject(); try { libCfg.put(path, c); } catch (Exception ignored) { } }
        return c;
    }
    private void saveCfg() { prefs.edit().putString("libcfg", libCfg.toString()).apply(); }
    private static boolean isLitert(File f) { return f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".litertlm"); }
    private boolean turboActive() { return isLitert(modelFile); }
    private boolean gemmaActive() { Library.Meta m = metaOf(modelFile.getAbsolutePath()); return m != null ? m.arch.startsWith("gemma") : isGemma(activeId()); }
    // ---------- voice ----------
    private android.speech.SpeechRecognizer recognizer;
    private android.speech.tts.TextToSpeech tts;
    private boolean ttsReady = false;
    private volatile boolean taskActive = false;
    private String pendingListen = null;
    private String listenLang = "he-IL";
    private String ttsEngine = "";

    private void startListening(String lang) {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingListen = lang;
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 13);
            return;
        }
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) { js("onVoiceErr", "אין זיהוי דיבור בטלפון (צריך את אפליקציית Google)"); return; }
        if (recognizer == null) {
            // Samsung/Bixby recognizers often have no Hebrew: prefer Google's recognition service when it exists
            android.content.ComponentName g = new android.content.ComponentName("com.google.android.googlequicksearchbox", "com.google.android.voicesearch.serviceapi.GoogleRecognitionService");
            boolean hasG = false;
            try { getPackageManager().getServiceInfo(g, 0); hasG = true; } catch (Exception ignored) { }
            recognizer = hasG ? android.speech.SpeechRecognizer.createSpeechRecognizer(this, g) : android.speech.SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new android.speech.RecognitionListener() {
                long lastLevel = 0;
                @Override public void onReadyForSpeech(Bundle p) { js("onVoiceState", "ready"); }
                @Override public void onBeginningOfSpeech() { js("onVoiceState", "speech"); }
                @Override public void onRmsChanged(float v) { long n = System.currentTimeMillis(); if (n - lastLevel > 120) { lastLevel = n; js("onVoiceLevel", v); } }
                @Override public void onBufferReceived(byte[] b) { }
                @Override public void onEndOfSpeech() { js("onVoiceState", "end"); }
                @Override public void onError(int e) {
                    if ((e == 12 || e == 13) && !listenLang.startsWith("iw")) { String l = listenLang.replace("he", "iw"); runOnUiThread(() -> startListening(l)); return; }   // older recognizers only know "iw"
                    if (e == android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY || e == android.speech.SpeechRecognizer.ERROR_CLIENT) { try { recognizer.destroy(); } catch (Exception ignored) { } recognizer = null; }
                    String m;
                    switch (e) {
                        case 6: case 7: m = ""; break;   // silence / nothing recognised
                        case 1: case 2: m = "אין חיבור לאינטרנט לזיהוי הדיבור"; break;
                        case 3: m = "המיקרופון תפוס על ידי אפליקציה אחרת"; break;
                        case 8: m = "זיהוי הדיבור עסוק, נסה שוב"; break;
                        case 9: m = "צריך הרשאת מיקרופון"; break;
                        case 12: case 13: m = "אין זיהוי דיבור בעברית בטלפון: התקן את Google והורד עברית בהגדרות ← Google ← קול"; break;
                        default: m = "שגיאת זיהוי דיבור (" + e + ")";
                    }
                    js("onVoiceErr", m);
                }
                @Override public void onResults(Bundle r) { js("onVoiceFinal", first(r)); }
                @Override public void onPartialResults(Bundle r) { js("onVoicePartial", first(r)); }
                @Override public void onEvent(int t, Bundle p) { }
                private String first(Bundle r) {
                    java.util.ArrayList<String> l = r == null ? null : r.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                    return l == null || l.isEmpty() ? "" : l.get(0);
                }
            });
        }
        listenLang = lang == null || lang.isEmpty() ? "he-IL" : lang;
        Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, listenLang);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, listenLang);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        i.putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L);
        try { recognizer.startListening(i); } catch (Exception e) { js("onVoiceErr", "זיהוי הדיבור לא נפתח: " + e.getMessage()); }
    }

    private boolean say(String text, String lang) {
        if (tts == null) {
            final String t0 = text, l0 = lang;
            ttsEngine = "";
            try { getPackageManager().getPackageInfo("com.google.android.tts", 0); ttsEngine = "com.google.android.tts"; } catch (Exception ignored) { }   // Google TTS speaks Hebrew; Samsung TTS often not
            android.speech.tts.TextToSpeech.OnInitListener onInit = st -> {
                ttsReady = st == android.speech.tts.TextToSpeech.SUCCESS;
                if (ttsReady) {
                    tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                        @Override public void onStart(String id) { js("onSpeak", "start"); }
                        @Override public void onDone(String id) { js("onSpeak", "done"); }
                        @Override public void onError(String id) { js("onSpeak", "done"); }
                    });
                    say(t0, l0);
                } else js("onVoiceErr", "אין מנוע הקראה בטלפון");
            };
            tts = ttsEngine.isEmpty() ? new android.speech.tts.TextToSpeech(this, onInit) : new android.speech.tts.TextToSpeech(this, onInit, ttsEngine);
            return true;
        }
        if (!ttsReady) return false;
        boolean en = lang != null && lang.startsWith("en");
        if (en) tts.setLanguage(Locale.US);
        else {
            android.speech.tts.Voice v = hebrewVoice();
            if (v != null) tts.setVoice(v);
            else if (tts.setLanguage(new Locale("he", "IL")) < 0 && tts.setLanguage(new Locale("iw", "IL")) < 0) {
                js("onVoiceErr", "אין קול עברי במנוע ההקראה — פותח התקנה של קול עברי");
                try {
                    Intent ins = new Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
                    if (!ttsEngine.isEmpty()) ins.setPackage(ttsEngine);
                    ins.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(ins);
                } catch (Exception ignored) { }
                return false;
            }
        }
        tts.setSpeechRate(1.05f);
        return tts.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "g" + System.nanoTime()) == android.speech.tts.TextToSpeech.SUCCESS;
    }

    /** best installed Hebrew voice (offline first, then quality) or null */
    private android.speech.tts.Voice hebrewVoice() {
        try {
            java.util.Set<android.speech.tts.Voice> vs = tts.getVoices();
            if (vs == null) return null;
            android.speech.tts.Voice best = null;
            for (android.speech.tts.Voice v : vs) {
                String l = v.getLocale().getLanguage();
                if (!(l.equals("he") || l.equals("iw"))) continue;
                if (v.getFeatures() != null && v.getFeatures().contains(android.speech.tts.TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                if (best == null || (best.isNetworkConnectionRequired() && !v.isNetworkConnectionRequired()) ||
                    (best.isNetworkConnectionRequired() == v.isNetworkConnectionRequired() && v.getQuality() > best.getQuality())) best = v;
            }
            return best;
        } catch (Exception e) { return null; }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == 13) {
            boolean ok = res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
            if (ok && pendingListen != null) startListening(pendingListen); else if (!ok) js("onVoiceErr", "צריך הרשאת מיקרופון כדי לדבר עם המודל");
            pendingListen = null;
        }
    }

    /** saved system-prompt state for the loaded model + context size (instant first answer after a restart) */
    private File ckptFile() {
        File m = modelFile;
        return new File(getCacheDir(), "ckpt_" + Integer.toHexString((m.getAbsolutePath() + "|" + m.length() + "|" + loadedCtx).hashCode()) + ".bin");
    }
    private File mtpFile() {
        Library.Meta m = metaOf(modelFile.getAbsolutePath());
        if (m == null || !(m.arch.startsWith("gemma") || m.arch.startsWith("qwen4"))) return new File("/nonexistent");
        if (m.arch.startsWith("qwen4") && m.nextn > 0) return new File("/nonexistent");   // it has its own MTP layer
        Library.Meta t = Library.pair(m, lib(false), "mtp");
        if (t == null && m.arch.startsWith("qwen4") && fileFor("mtp_qwen4").exists()) return fileFor("mtp_qwen4");
        return t == null ? new File("/nonexistent") : new File(t.path);
    }
    /** separate engram/PLE file for Qwen4 models that ship it apart from the model ("" = built in) */
    private String pleFile() {
        Library.Meta m = metaOf(modelFile.getAbsolutePath());
        if (m == null || !m.arch.startsWith("qwen4")) return "";
        Library.Meta t = Library.pair(m, lib(false), "ple");
        return t == null ? "" : t.path;
    }
    private String visionId() { return mmFor(activeId()); }
    private static boolean isAux(String id) { return id.startsWith("mm") || id.startsWith("mtp") || id.contains("."); }
    /** generation threads run at normal priority: at -8 they outranked the UI / WebView and made the whole app lag */
    private static void boost() { try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT); } catch (Exception ignored) { } }
    private String visionUrl() { return mmUrl(mmFor(activeId())); }

    private void ensureVision() throws Exception {
        int tok = prefs.getInt("imgTokens", 140);
        if (Llama.hasVision() && visionTokensLoaded == tok && visionPathLoaded.equals(visionFile().getAbsolutePath())) return;
        File f = visionFile();
        if (!f.exists()) throw new Exception("NEED_VISION");
        js("onStatus", "טוען רכיב ראייה...");
        crumb("vision-load " + f.getName());
        String err = Llama.loadVision(f.getAbsolutePath(), tok);
        crumbOk();
        if (err != null && !err.isEmpty()) throw new Exception(err);
        visionTokensLoaded = tok;
        visionPathLoaded = f.getAbsolutePath();
    }

    private void setActive(String id) {
        if (isAux(id)) return;
        prefs.edit().putString("active", id).putString("activePath", fileFor(id).getAbsolutePath()).apply();
        modelFile = fileFor(id);
    }
    private void setActivePath(String path) {
        prefs.edit().putString("activePath", path).apply();
        modelFile = new File(path);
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
        String s = "You are Gemma, a direct, uncensored and helpful assistant running offline on the user's phone. Today is " + date + ". Reply in the user's language.\n"
                + "When asked to build a game, app, tool or website: output ONE complete, working, self-contained HTML file (all CSS and JS inline, touch controls for mobile, no external images) inside a single ```html code block, then one short line explaining it. Never leave placeholders or TODOs.\n"
                + "When asked to change or fix an existing app/game, output the FULL updated file again (not a diff), keeping everything else identical.\n"
                + "When asked to copy, rewrite or reproduce text or code, reproduce it exactly, character for character, changing only what was asked.";
        if (webOn) s += "\nYou have internet access through tools. When you need current or unknown information, reply with ONLY one line:\nSEARCH: <query>\n"
                + "To read a specific web page reply with ONLY one line:\nOPEN: <url>\n"
                + "You will then receive the results and should write the final answer, mentioning the source URLs. Do not invent results.";
        return s;
    }

    private static String buildPrompt(JSONArray msgs, boolean webOn, StringBuilder extra) throws Exception { return buildPrompt(msgs, webOn, extra, 0); }

    private static String buildPrompt(JSONArray msgs, boolean webOn, StringBuilder extra, int nImg) throws Exception {
        StringBuilder p = new StringBuilder();
        p.append("<|turn>system\n").append(sysPrompt(webOn)).append("<turn|>\n");
        for (int i = 0; i < msgs.length(); i++) {
            JSONObject m = msgs.getJSONObject(i);
            String role = "assistant".equals(m.getString("role")) ? "model" : "user";
            p.append("<|turn>").append(role).append('\n');
            if (nImg > 0 && i == msgs.length() - 1) for (int k = 0; k < nImg; k++) p.append("<__media__>\n");
            p.append(m.getString("content")).append("<turn|>\n");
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

    private void runChat(String json, String imgJson, boolean webOn, int nCtx, float temp, int maxTok, int draft) {
        keepAwake(true);
        try {
            ensureLoaded(nCtx);
            JSONArray imgIds = new JSONArray(imgJson == null || imgJson.isEmpty() ? "[]" : imgJson);
            byte[][] imgs = null;
            if (imgIds.length() > 0 && !turboActive()) {
                ensureVision();
                imgs = new byte[imgIds.length()][];
                for (int k = 0; k < imgs.length; k++) {
                    imgs[k] = images.get(imgIds.getString(k));
                    if (imgs[k] == null) throw new Exception("התמונה אבדה, צרף שוב");
                }
            }
            JSONArray msgs = new JSONArray(json);
            StringBuilder extra = new StringBuilder();
            Pattern tool = Pattern.compile("(?m)^\\s*(SEARCH|OPEN):\\s*(.+)$");
            int totalGen = 0, totalDrafted = 0, totalAcc = 0; double totalGenMs = 0;
            for (int round = 0; round < 4; round++) {
                byte[] prompt = buildPrompt(msgs, webOn, extra, round == 0 && imgs != null ? imgs.length : 0).getBytes(StandardCharsets.UTF_8);
                byte[][] roundImgs = round == 0 ? imgs : null;
                final StringBuilder out = new StringBuilder();
                final long[] lastTick = {0};
                final int[] count = {0};
                final long startGen[] = {0};
                final long[] lastFlush = {0};
                final StringBuilder uiBuf = new StringBuilder();
                crumb("generate " + modelFile.getName() + (roundImgs != null && roundImgs.length > 0 ? " +" + roundImgs.length + " image(s)" : "") + " draft=" + draft);
                String res = Llama.generate(prompt, roundImgs, maxTok, temp, draft, new Llama.GenCallback() {
                    @Override public boolean onToken(byte[] utf8) {
                        String piece = new String(utf8, StandardCharsets.UTF_8);
                        out.append(piece);
                        if (out.indexOf("<turn|>") >= 0) return false;
                        long now = System.nanoTime();
                        if (startGen[0] == 0) startGen[0] = now;
                        count[0]++;
                        uiBuf.append(piece);
                        if (now - lastFlush[0] > 80_000_000L) { lastFlush[0] = now; js("onToken", uiBuf.toString()); uiBuf.setLength(0); }
                        if (now - lastTick[0] > 500_000_000L && count[0] > 1) {
                            lastTick[0] = now;
                            js("onSpeed", (count[0] - 1) * 1e9 / (now - startGen[0]));
                        }
                        return true;
                    }
                    @Override public void onPrefill(int done, int total) {
                        js("onPrefill", done, total);
                    }
                });
                if (uiBuf.length() > 0) { String rest = uiBuf.toString(); int cut = rest.indexOf("<turn|>"); js("onToken", cut >= 0 ? rest.substring(0, cut) : rest); uiBuf.setLength(0); }
                if (res == null || res.startsWith("ERR:")) throw new Exception(res == null ? "error" : res.substring(4));
                crumbOk();
                String[] st = res.split(",");
                int pTok = Integer.parseInt(st[0]), gTok = Integer.parseInt(st[2]), reused = Integer.parseInt(st[4]);
                double pMs = Double.parseDouble(st[1]), gMs = Double.parseDouble(st[3]);
                totalDrafted += Integer.parseInt(st[5]); totalAcc += Integer.parseInt(st[6]);
                totalGen += gTok; totalGenMs += gMs;
                String text = clean(out.toString());
                Matcher m = tool.matcher(text);
                if (webOn && round < 3 && m.find()) {
                    String kind = m.group(1), arg = m.group(2).trim();
                    js("onTool", kind, arg);
                    String r = kind.equals("SEARCH") ? search(arg) : openUrl(arg);
                    extra.append("<|turn>model\n").append(kind).append(": ").append(arg).append("<turn|>\n")
                         .append("<|turn>user\n[").append(kind.equals("SEARCH") ? "Search results" : "Page text")
                         .append(" for ").append(arg).append("]\n").append(r)
                         .append("\n\nNow answer my previous question using this. You may SEARCH or OPEN again if really needed.<turn|>\n");
                    continue;
                }
                JSONObject stats = new JSONObject();
                stats.put("tps", totalGenMs > 0 ? totalGen * 1000.0 / totalGenMs : 0);
                stats.put("pps", pMs > 0 ? pTok * 1000.0 / pMs : 0);
                stats.put("prefill", pTok);
                stats.put("reused", reused);
                stats.put("threads", threads());
                stats.put("accepted", totalAcc);
                stats.put("drafted", totalDrafted);
                js("onDone", text, stats.toString());
                return;
            }
            js("onDone", "", "{}");
        } catch (Throwable e) {
            String msg = e.getMessage() == null ? e.toString() : e.getMessage();
            if ("NEED_VISION".equals(msg)) js("onNeedVision");
            else js("onError", msg);
        } finally {
            busy = false;
            keepAwake(false);
        }
    }

    /** Turbo engine (LiteRT-LM GPU): same contract as runRaw, but takes structured messages. */
    private void runTurbo(String msgsJson, String imgJson, String stopsJson, float temp) throws Exception {
        JSONObject mj = new JSONObject(msgsJson);
        JSONArray arr = mj.getJSONArray("msgs");
        String[] roles = new String[arr.length()], texts = new String[arr.length()];
        for (int i = 0; i < arr.length(); i++) { roles[i] = arr.getJSONObject(i).getString("role"); texts[i] = arr.getJSONObject(i).getString("text").replace("<__media__>\n", ""); }
        JSONArray imgIds = new JSONArray(imgJson == null || imgJson.isEmpty() ? "[]" : imgJson);
        byte[] img = imgIds.length() > 0 ? images.get(imgIds.getString(0)) : null;
        JSONArray sj = new JSONArray(stopsJson == null || stopsJson.isEmpty() ? "[]" : stopsJson);
        final String[] stops = new String[sj.length()];
        for (int k = 0; k < sj.length(); k++) stops[k] = sj.getString(k);
        final StringBuilder out = new StringBuilder(), uiBuf = new StringBuilder();
        final long[] t = {0, 0, 0};
        final String[] hit = {null};
        js("onPrefill", 0, 1);
        long t0 = System.nanoTime();
        String err = TurboEngine.generate(mj.getString("system"), roles, texts, img, temp, piece -> {
            int before = out.length();
            out.append(piece);
            for (String st : stops) {
                int i = out.indexOf(st, Math.max(0, before - 16));
                if (i >= 0) { hit[0] = st; out.setLength(i + st.length()); if (out.length() > before) uiBuf.append(out.substring(before)); return false; }
            }
            uiBuf.append(piece);
            long now = System.nanoTime();
            if (t[1] == 0) { t[1] = now; js("onPrefill", 1, 1); }
            t[2] += Math.max(1, piece.length() / 3);
            if (now - t[0] > 80_000_000L) {
                t[0] = now;
                js("onToken", uiBuf.toString());
                uiBuf.setLength(0);
                if (now > t[1]) js("onSpeed", t[2] * 1e9 / (now - t[1]));
            }
            return true;
        });
        if (uiBuf.length() > 0) js("onToken", uiBuf.toString());
        if (err != null && !err.isEmpty() && hit[0] == null) throw new Exception(err);
        long t2 = System.nanoTime();
        JSONObject stats = new JSONObject();
        double genS = t[1] > 0 ? (t2 - t[1]) / 1e9 : 0;
        stats.put("tps", genS > 0 ? t[2] / genS : 0);
        stats.put("pps", 0);
        stats.put("gen", t[2]);
        stats.put("engine", "turbo " + TurboEngine.backend());
        stats.put("stop", hit[0] == null ? "" : hit[0]);
        busy = false;
        js("onRaw", out.toString(), stats.toString());
    }

    private final java.util.HashMap<String, com.google.mlkit.nl.translate.Translator> translators = new java.util.HashMap<>();
    private com.google.mlkit.nl.translate.Translator translator(String src, String dst) {
        String k = src + ">" + dst;
        com.google.mlkit.nl.translate.Translator t = translators.get(k);
        if (t == null) {
            t = com.google.mlkit.nl.translate.Translation.getClient(new com.google.mlkit.nl.translate.TranslatorOptions.Builder()
                .setSourceLanguage(src).setTargetLanguage(dst).build());
            translators.put(k, t);
        }
        return t;
    }

    private final java.util.concurrent.ExecutorService fastExec = java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile String fastPath = null;

    private void runFast(String path, String msgsJson, String stopsJson, int nCtx, int maxTok, float temp, String tag) {
        try {
            if (!Llama.fastLoaded() || !path.equals(fastPath)) {
                crumb("helper-load " + new File(path).getName());
                String e = Llama.fastLoad(path, 2, Math.max(4096, Math.min(nCtx, 12288)));
                crumbOk();
                if (!e.isEmpty()) throw new Exception(e);
                fastPath = path;
            }
            Llama.fastThreads(busy ? 2 : Math.min(perfCores(), 4));   // share the cores while the main model runs
            JSONObject mj = new JSONObject(msgsJson);
            JSONArray arr = mj.getJSONArray("msgs");
            byte[][] roles = new byte[arr.length() + 1][], contents = new byte[arr.length() + 1][];
            roles[0] = "system".getBytes(StandardCharsets.UTF_8);
            contents[0] = mj.optString("system", "").getBytes(StandardCharsets.UTF_8);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject m = arr.getJSONObject(i);
                roles[i + 1] = ("model".equals(m.getString("role")) ? "assistant" : "user").getBytes(StandardCharsets.UTF_8);
                contents[i + 1] = m.getString("text").getBytes(StandardCharsets.UTF_8);
            }
            byte[] r = Llama.fastTemplate(roles, contents, false);
            if (r == null || r.length == 0) throw new Exception("no chat template");
            JSONArray sj = new JSONArray(stopsJson == null || stopsJson.isEmpty() ? "[]" : stopsJson);
            final String[] stops = new String[sj.length() + 3];
            for (int k = 0; k < sj.length(); k++) stops[k] = sj.getString(k);
            stops[sj.length()] = "<turn|>"; stops[sj.length() + 1] = "<|im_end|>"; stops[sj.length() + 2] = "<|endoftext|>";
            final StringBuilder out = new StringBuilder(), ui = new StringBuilder();
            final long[] last = {0};
            String res = Llama.fastGenerate(r, maxTok, temp, new Llama.GenCallback() {
                @Override public boolean onToken(byte[] utf8) {
                    String piece = new String(utf8, StandardCharsets.UTF_8);
                    int before = out.length();
                    out.append(piece);
                    for (String st : stops) {
                        int i = out.indexOf(st, Math.max(0, before - 16));
                        if (i >= 0) { out.setLength(st.startsWith("<") ? i : i + st.length()); if (out.length() > before) ui.append(out.substring(before)); return false; }
                    }
                    ui.append(piece);
                    long now = System.nanoTime();
                    if (now - last[0] > 150_000_000L) { last[0] = now; js("onFastToken", tag, ui.toString()); ui.setLength(0); }
                    return true;
                }
                @Override public void onPrefill(int done, int total) { }
            });
            if (ui.length() > 0) js("onFastToken", tag, ui.toString());
            if (res == null || res.startsWith("ERR:")) throw new Exception(res == null ? "error" : res.substring(4));
            String[] st = res.split(",");
            JSONObject stats = new JSONObject();
            double gMs = Double.parseDouble(st[3]), pMs = Double.parseDouble(st[1]);
            stats.put("tps", gMs > 0 ? Integer.parseInt(st[2]) * 1000.0 / gMs : 0);
            stats.put("pps", pMs > 0 ? Integer.parseInt(st[0]) * 1000.0 / pMs : 0);
            stats.put("gen", Integer.parseInt(st[2]));
            stats.put("engine", "fast");
            js("onFastRaw", tag, out.toString(), stats.toString());
        } catch (Throwable e) {
            js("onFastError", tag, e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    /** Raw generation for the JS agent loop: prompt is fully built by JS, stops on any stop string. */
    private void runRaw(String prompt, String msgsJson, String imgJson, String stopsJson, int nCtx, int maxTok, float temp, int draft) {
        boost();
        keepAwake(true);
        try {
            ensureLoaded(nCtx);
            if (turboActive()) { runTurbo(msgsJson, imgJson, stopsJson, temp); return; }
            // render with the model's own chat template (works for any GGUF); fall back to the JS-built prompt
            try {
                JSONObject mj = new JSONObject(msgsJson);
                JSONArray arr = mj.getJSONArray("msgs");
                byte[][] roles = new byte[arr.length() + 1][], contents = new byte[arr.length() + 1][];
                roles[0] = "system".getBytes(StandardCharsets.UTF_8);
                contents[0] = mj.getString("system").getBytes(StandardCharsets.UTF_8);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject m = arr.getJSONObject(i);
                    roles[i + 1] = ("model".equals(m.getString("role")) ? "assistant" : "user").getBytes(StandardCharsets.UTF_8);
                    contents[i + 1] = m.getString("text").getBytes(StandardCharsets.UTF_8);
                }
                Llama.setReasoningEffort(mj.optString("effort", ""));
                Llama.setPreserveThinking(mj.optBoolean("keepThink", false));
                byte[] r = Llama.applyTemplate(roles, contents, mj.optBoolean("think", false));
                if (r != null && r.length > 0) prompt = new String(r, StandardCharsets.UTF_8);
            } catch (Exception ignored) { }
            // continue the answer from a given start (thinking budget: the thinking so far + its forced end)
            try {
                String pre = new JSONObject(msgsJson).optString("prefill", "");
                if (!pre.isEmpty()) {
                    if (prompt.endsWith("<think>\n") || prompt.endsWith("<think>")) pre = pre.replaceFirst("^\\s*<think>\\n?", "");
                    prompt = prompt + pre;
                }
            } catch (Exception ignored) { }
            String gram = "";
            try { gram = new JSONObject(msgsJson).optString("grammar", ""); } catch (Exception ignored) { }
            Llama.setGrammar(gram);
            try {
                JSONObject so = new JSONObject(msgsJson).optJSONObject("sampling");
                if (so == null) so = new JSONObject();
                Llama.setSampling(so.optInt("topK", -1), (float) so.optDouble("topP", -1), (float) so.optDouble("minP", -1),
                        (float) so.optDouble("presence", -1), (float) so.optDouble("repeat", -1), so.optInt("lastN", -1), so.optInt("seed", -1));
            } catch (Throwable ignored) { }
            boolean guard = Llama.hasMtp();
            if (guard) prefs.edit().putBoolean("mtp_guard", true).commit();
            JSONArray imgIds = new JSONArray(imgJson == null || imgJson.isEmpty() ? "[]" : imgJson);
            byte[][] imgs = null;
            if (imgIds.length() > 0 && !turboActive()) {
                ensureVision();
                imgs = new byte[imgIds.length()][];
                for (int k = 0; k < imgs.length; k++) {
                    imgs[k] = images.get(imgIds.getString(k));
                    if (imgs[k] == null) throw new Exception("התמונה אבדה, צרף שוב");
                }
            }
            JSONArray sj = new JSONArray(stopsJson == null || stopsJson.isEmpty() ? "[]" : stopsJson);
            final String[] stops = new String[sj.length() + 3];
            for (int k = 0; k < sj.length(); k++) stops[k] = sj.getString(k);
            stops[sj.length()] = "<turn|>";
            stops[sj.length() + 1] = "<|im_end|>";
            stops[sj.length() + 2] = "<|endoftext|>";
            final StringBuilder out = new StringBuilder();
            final StringBuilder uiBuf = new StringBuilder();
            final long[] t = {0, 0, 0};   // lastFlush, startGen, count
            final String[] hit = {null};
            String res = Llama.generate(prompt.getBytes(StandardCharsets.UTF_8), imgs, maxTok, temp, draft, new Llama.GenCallback() {
                @Override public boolean onToken(byte[] utf8) {
                    String piece = new String(utf8, StandardCharsets.UTF_8);
                    int before = out.length();
                    out.append(piece);
                    int from = Math.max(0, before - 16);
                    for (String st : stops) {
                        int i = out.indexOf(st, from);
                        if (i >= 0) {
                            hit[0] = st;
                            int end = st.startsWith("<turn|") || st.startsWith("<|") ? i : i + st.length();
                            out.setLength(end);
                            if (end > before) uiBuf.append(out.substring(before));
                            return false;
                        }
                    }
                    uiBuf.append(piece);
                    long now = System.nanoTime();
                    if (t[1] == 0) t[1] = now;
                    t[2]++;
                    if (now - t[0] > 80_000_000L) {
                        t[0] = now;
                        js("onToken", uiBuf.toString());
                        uiBuf.setLength(0);
                        if (t[2] > 1) js("onSpeed", (t[2] - 1) * 1e9 / (now - t[1]));
                    }
                    return true;
                }
                @Override public void onPrefill(int done, int total) { js("onPrefill", done, total); }
            });
            if (uiBuf.length() > 0) js("onToken", uiBuf.toString());
            if (guard) prefs.edit().putBoolean("mtp_guard", false).apply();
            if (res == null || res.startsWith("ERR:")) throw new Exception(res == null ? "error" : res.substring(4));
            String[] st = res.split(",");
            JSONObject stats = new JSONObject();
            stats.put("engine", Llama.hasMtp() ? "MTP" : "");
            double pMs = Double.parseDouble(st[1]), gMs = Double.parseDouble(st[3]);
            stats.put("tps", gMs > 0 ? Integer.parseInt(st[2]) * 1000.0 / gMs : 0);
            stats.put("pps", pMs > 0 ? Integer.parseInt(st[0]) * 1000.0 / pMs : 0);
            stats.put("prefill", Integer.parseInt(st[0]));
            stats.put("gen", Integer.parseInt(st[2]));
            stats.put("reused", Integer.parseInt(st[4]));
            stats.put("drafted", Integer.parseInt(st[5]));
            stats.put("accepted", Integer.parseInt(st[6]));
            stats.put("stop", hit[0] == null || hit[0].equals("<turn|>") || hit[0].startsWith("<|") ? "" : hit[0]);
            stats.put("model", modelFile.getAbsolutePath());
            busy = false;
            js("onRaw", out.toString(), stats.toString());
            try { Llama.saveCkpts(ckptFile().getAbsolutePath()); } catch (Throwable ignored) { }   // cheap: only when a new snapshot exists
        } catch (Throwable e) {
            busy = false;
            String msg = e.getMessage() == null ? e.toString() : e.getMessage();
            if ("NEED_VISION".equals(msg)) js("onNeedVision");
            else js("onError", msg);
        } finally {
            busy = false;
            keepAwake(false);
        }
    }

    private String benchOnce(String prompt, int maxTok, int draft) {
        Llama.resetCache();
        return Llama.generate(prompt.getBytes(StandardCharsets.UTF_8), null, maxTok, 0f, draft, new Llama.GenCallback() {
            @Override public boolean onToken(byte[] utf8) { return true; }
            @Override public void onPrefill(int done, int total) { }
        });
    }
    private static double tps(String r) { String[] st = r.split(","); return Double.parseDouble(st[2]) * 1000 / Math.max(1, Double.parseDouble(st[3])); }
    private static double pps(String r) { String[] st = r.split(","); return Double.parseDouble(st[0]) * 1000 / Math.max(1, Double.parseDouble(st[1])); }

    /** Speed test + automatic CPU-thread tuning (picks the fastest thread count for this phone). */
    private void bench(int nCtx) {
        boost();
        keepAwake(true);
        try {
            if (turboActive()) throw new Exception("במנוע טורבו המהירות מוצגת למעלה בזמן הכתיבה");
            ensureLoaded(nCtx);
            int cores = Runtime.getRuntime().availableProcessors();
            String shortP = "<|turn>user\nWrite a long story about a fox in a forest.<turn|>\n<|turn>model\n";
            js("onBenchStep", "מחמם...");
            benchOnce(shortP, 16, 0);
            boolean hasM = Llama.hasMtp();
            if (hasM) Llama.mtpUse(false, 0);   // threads first, on plain decoding
            int best = threads(); double bestT = 0;
            for (int t = 2; t <= Math.min(cores, 8); t++) {
                Llama.setThreads(t, t);
                js("onBenchStep", "בודק " + t + " ליבות...");
                String r = benchOnce(shortP, 40, 0);
                if (r == null || r.startsWith("ERR:")) continue;
                double v = tps(r);
                js("onBenchStep", t + " ליבות: " + String.format(java.util.Locale.US, "%.1f", v) + " tok/s");
                if (v > bestT * 1.03) { bestT = v; best = t; }
            }
            Llama.setThreads(best, best);
            prefs.edit().putInt("threads", best).apply();
            // MTP: on a big MoE (Qwen4) checking the guesses can cost as much as it saves, so measure and keep the faster one
            String mtpRes = "";
            // a model with its own MTP layer that is switched off: load it once for the test (reloading takes seconds)
            Library.Meta am = metaOf(modelFile.getAbsolutePath());
            boolean tempSelf = false;
            if (!hasM && selfMtpAvail(am) && !selfMtp() && prefs.getBoolean("mtp", true)) {
                js("onBenchStep", "טוען MTP לבדיקה…");
                prefs.edit().putBoolean(selfKey(), true).apply();
                loadedPath = null;
                ensureLoaded(nCtx);
                Llama.setThreads(best, best);
                hasM = Llama.hasMtp();
                tempSelf = true;
                if (!hasM) { prefs.edit().putBoolean(selfKey(), false).apply(); loadedPath = null; ensureLoaded(nCtx); tempSelf = false; }
            }
            if (hasM) {
                byte[][] rr = {"user".getBytes(StandardCharsets.UTF_8)}, cc = {"Write a JavaScript function drawGrid(ctx, w, h, size) that draws grid lines on a 2D canvas, then a function drawChecker(ctx, n, size) that fills a checkerboard.".getBytes(StandardCharsets.UTF_8)};
                byte[] tp = Llama.applyTemplate(rr, cc, false);
                String cp = tp != null && tp.length > 0 ? new String(tp, StandardCharsets.UTF_8) : shortP;
                js("onBenchStep", "בודק MTP…");
                String r0 = benchOnce(cp, 96, 0);
                double base = r0 == null || r0.startsWith("ERR:") ? 0 : tps(r0), bestV = base;
                int bestN = 0;
                for (int n = 1; n <= Math.max(1, prefs.getInt("mtpN", 3)); n++) {
                    Llama.mtpUse(true, n);
                    String r1 = benchOnce(cp, 96, 0);
                    if (r1 == null || r1.startsWith("ERR:")) continue;
                    double v = tps(r1);
                    js("onBenchStep", "MTP " + n + ": " + String.format(java.util.Locale.US, "%.1f", v) + " tok/s · בלי MTP: " + String.format(java.util.Locale.US, "%.1f", base));
                    if (v > bestV * 1.04) { bestV = v; bestN = n; }
                }
                Llama.mtpUse(bestN > 0, bestN);
                prefs.edit().putInt(mtpKey(), bestN).apply();   // 0 = off for this model
                if (tempSelf && bestN == 0) {   // it did not help: give its memory back
                    prefs.edit().putBoolean(selfKey(), false).apply();
                    loadedPath = null;
                    ensureLoaded(nCtx);
                }
                mtpRes = bestN > 0 ? "MTP " + bestN + " (פי " + String.format(java.util.Locale.US, "%.2f", bestV / Math.max(0.01, base)) + ")" : "MTP כבוי (בלי מהיר יותר)";
                if (bestV > bestT) bestT = bestV;
            }
            StringBuilder p = new StringBuilder("<|turn>user\nRepeat this text exactly:\n");
            for (int i = 0; i < 30; i++) p.append("The quick brown fox jumps over the lazy dog number ").append(i).append(". ");
            p.append("<turn|>\n<|turn>model\n");
            js("onBenchStep", "בודק קריאה וניחוש מראש...");
            String rNo = benchOnce(p.toString(), 120, 0);
            String rDr = benchOnce(p.toString(), 120, prefs.getInt("draft", 10));
            Llama.resetCache();
            js("onBench", bestT, pps(rNo), best, tps(rNo), tps(rDr), mtpRes);
        } catch (Throwable e) {
            js("onError", "בדיקה נכשלה: " + e.getMessage());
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
                String active = activeId();
                o.put("active", active);
                if (!modelFile.exists()) modelFile = new File(activePath());
                o.put("hasModel", modelFile.exists() && modelFile.length() > 50_000_000L);
                o.put("activePath", modelFile.getAbsolutePath());
                o.put("fmt", MainActivity.fmt(active));
                o.put("storage", allFiles());
                o.put("loaded", Llama.isLoaded() && modelFile.getAbsolutePath().equals(loadedPath));
                o.put("busy", busy);
                o.put("ramGB", Math.round(totalRam() / 1e9 * 10) / 10.0);
                o.put("threads", threads());
                o.put("autoThreads", perfCores());
                o.put("cores", Runtime.getRuntime().availableProcessors());
                JSONArray ms = new JSONArray();
                for (String[] m : MODELS) if (onlyOk(m[0])) ms.put(modelJson(m[0], m[1], m[2], m[3]));
                if (ONLY.isEmpty() && fileFor("custom").exists()) ms.put(modelJson("custom", "קובץ מהטלפון", "", ""));
                o.put("only", ONLY);
                o.put("models", ms);
                return o.toString();
            } catch (Exception e) { return "{}"; }
        }

        // ---------- library API ----------
        @JavascriptInterface
        public String library(boolean rescan) {
            try {
                java.util.List<Library.Meta> all = lib(rescan);
                JSONObject o = new JSONObject();
                JSONArray ms = new JSONArray(), ex = new JSONArray();
                String act = modelFile.getAbsolutePath();
                for (Library.Meta m : all) {
                    if (!onlyLib(m)) continue;
                    JSONObject j = Library.toJson(m);
                    if (m.kind.equals("llm") || m.kind.equals("litert")) {
                        JSONObject c = cfgFor(m.path);
                        j.put("cfg", c);
                        Library.Meta v = m.kind.equals("litert") ? null : Library.pair(m, all, "mmproj");
                        String chosen = c.optString("mm", "auto");
                        String vis = chosen.equals("none") ? "" : !chosen.equals("auto") && new File(chosen).exists() ? chosen : v != null ? v.path : "";
                        j.put("vision", m.kind.equals("litert") || !vis.isEmpty());
                        j.put("visionFile", vis);
                        Library.Meta t = m.arch.startsWith("gemma") ? Library.pair(m, all, "mtp") : null;
                        j.put("mtp", t != null ? t.path : "");
                        j.put("active", m.path.equals(act));
                        j.put("loaded", m.path.equals(loadedPath) && (Llama.isLoaded() || TurboEngine.isLoaded()));
                        ms.put(j);
                    } else ex.put(j);
                }
                o.put("models", ms); o.put("extras", ex);
                o.put("storage", allFiles());
                o.put("activePath", act);
                o.put("dl", dlRunning);
                return o.toString();
            } catch (Exception e) { return "{\"models\":[],\"extras\":[]}"; }
        }

        @JavascriptInterface
        public boolean useModel(String path) {
            if (busy || !new File(path).exists()) return false;
            setActivePath(path);
            return true;
        }

        @JavascriptInterface
        public void setModelCfg(String path, String json) {
            try {
                JSONObject n = new JSONObject(json), c = cfgFor(path);
                java.util.Iterator<String> it = n.keys();
                while (it.hasNext()) { String k = it.next(); c.put(k, n.get(k)); }
                saveCfg();
                if (path.equals(loadedPath) && n.has("mm")) visionTokensLoaded = -1;   // reload vision on next use
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public void deleteFile(String path) {
            if (busy) return;
            if (path.equals(loadedPath)) { Llama.unload(); TurboEngine.close(); loadedPath = null; }
            new File(path).delete();
            libAt = 0;
        }

        /** speed test of one model: loads it and generates a short answer */
        @JavascriptInterface
        public void measure(String path, int nCtx) {
            if (busy) return;
            busy = true;
            new Thread(() -> {
                boost(); keepAwake(true);
                String prev = modelFile.getAbsolutePath();
                try {
                    setActivePath(path);
                    if (turboActive()) throw new Exception("מנוע טורבו נמדד בזמן כתיבה");
                    ensureLoaded(nCtx);
                    String r = benchOnce("<|im_start|>user\nWrite a short story about a fox.<|im_end|>\n<|im_start|>assistant\n", 48, 0);
                    Llama.resetCache();
                    if (r == null || r.startsWith("ERR:")) throw new Exception(r);
                    double t = tps(r);
                    cfgFor(path).put("tps", Math.round(t * 10) / 10.0);
                    saveCfg();
                    js("onMeasured", path, t);
                } catch (Throwable e) {
                    js("onMeasured", path, -1);
                } finally {
                    setActivePath(prev);
                    busy = false; keepAwake(false);
                }
            }).start();
        }

        /** download any file (catalog) straight into the models folder */
        @JavascriptInterface
        public void downloadFiles(String json) {
            if (dlRunning) return;
            try {
                JSONArray a = new JSONArray(json);
                String[] names = new String[a.length()], urls = new String[a.length()];
                for (int i = 0; i < a.length(); i++) { names[i] = a.getJSONObject(i).getString("file"); urls[i] = a.getJSONObject(i).getString("url"); }
                dlRunning = true;
                keepAwake(true);
                new Thread(() -> downloadSet(names, urls)).start();
            } catch (Exception e) { js("onError", e.getMessage()); }
        }

        private JSONObject modelJson(String id, String name, String url, String gb) throws Exception {
            JSONObject j = new JSONObject();
            j.put("id", id); j.put("name", name); j.put("url", url); j.put("gb", gb);
            j.put("fmt", MainActivity.fmt(id));
            j.put("vision", isTurbo(id) || (!mmFor(id).isEmpty() && (fileFor(mmFor(id)).exists() || (isGemma(id) && fileFor("mmproj_" + fam(id)).exists()))));
            j.put("hasVision", isTurbo(id) || !mmFor(id).isEmpty());
            j.put("have", fileFor(id).exists());
            j.put("partial", partFor(id).exists() ? partFor(id).length() : 0);
            return j;
        }

        @JavascriptInterface
        public void download(String id, String url) {
            if (dlRunning) return;
            dlRunning = true;
            keepAwake(true);
            java.util.List<String[]> ps = parts(id, url);
            String[] ids = new String[ps.size()], urls = new String[ps.size()];
            for (int i = 0; i < ps.size(); i++) { ids[i] = ps.get(i)[0]; urls[i] = ps.get(i)[1]; }
            new Thread(() -> downloadSet(ids, urls)).start();
        }

        /** download several models (and all their parts) in one go — e.g. the auto-router pack */
        @JavascriptInterface
        public void downloadPack(String idsJson) {
            if (dlRunning) return;
            try {
                JSONArray a = new JSONArray(idsJson);
                java.util.List<String> ids = new java.util.ArrayList<>(), urls = new java.util.ArrayList<>();
                for (int k = 0; k < a.length(); k++) for (String[] p : parts(a.getString(k), urlOf(a.getString(k)))) {
                    if (!fileFor(p[0]).exists() && !ids.contains(p[0])) { ids.add(p[0]); urls.add(p[1]); }
                }
                if (ids.isEmpty()) { js("onDownloaded"); return; }
                dlRunning = true;
                keepAwake(true);
                // keep the currently active model; the pack's first model becomes active only if none is installed
                new Thread(() -> downloadSet(ids.toArray(new String[0]), urls.toArray(new String[0]))).start();
            } catch (Exception e) { js("onError", e.getMessage()); }
        }

        @JavascriptInterface
        public String promptFormat() { return MainActivity.fmt(activeId()); }

        @JavascriptInterface
        public boolean storageOk() { return allFiles(); }

        @JavascriptInterface
        public void requestStorage() {
            runOnUiThread(() -> {
                try {
                    if (android.os.Build.VERSION.SDK_INT >= 30) {
                        Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()));
                        startActivity(i);
                    } else requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 12);
                    prefs.edit().putBoolean("migrated", false).apply();
                } catch (Exception e) {
                    try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); } catch (Exception ignored) { }
                }
            });
        }

        /** projects backup in the public folder, so chats & files survive reinstall too */
        @JavascriptInterface
        public void backup(String json) {
            if (!allFiles()) return;
            new Thread(() -> {
                try { File d = pubDir(); d.mkdirs(); File t = new File(d, "projects.json.tmp");
                    try (OutputStream o = new FileOutputStream(t)) { o.write(json.getBytes(StandardCharsets.UTF_8)); }
                    t.renameTo(new File(d, "projects.json"));
                } catch (Exception ignored) { }
            }).start();
        }

        @JavascriptInterface
        public String restore() {
            try {
                File f = new File(pubDir(), "projects.json");
                if (!allFiles() || !f.exists()) return "";
                byte[] b = new byte[(int) f.length()];
                try (java.io.InputStream in = new java.io.FileInputStream(f)) { int o = 0, r; while (o < b.length && (r = in.read(b, o, b.length - o)) > 0) o += r; }
                return new String(b, StandardCharsets.UTF_8);
            } catch (Exception e) { return ""; }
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
        public void select(String id) {
            if (busy) return;
            if (new File(id).exists()) { setActivePath(id); return; }
            if (!fileFor(id).exists()) return;
            setActive(id);
        }

        @JavascriptInterface
        public void preload(int nCtx) {
            if (!modelFile.exists()) return;
            new Thread(() -> {
                boost();
                for (int i = 0; i < 100 && busy; i++) { try { Thread.sleep(100); } catch (InterruptedException ignored) { } }
                synchronized (MainActivity.this) { if (busy) { js("onError", "עסוק, נסה שוב"); return; } busy = true; }
                keepAwake(true);
                try { ensureLoaded(nCtx); } catch (Throwable e) { js("onError", e.getMessage()); }
                finally { busy = false; keepAwake(false); }
            }).start();
        }

        @JavascriptInterface
        public void send(String messagesJson, String imgJson, boolean webOn, int nCtx, float temp, int maxTok, int draft) {
            if (busy) { js("onError", "עסוק, המתן"); return; }
            busy = true;
            prefs.edit().putInt("draft", draft).apply();
            new Thread(() -> runChat(messagesJson, imgJson, webOn, nCtx, temp, maxTok, draft)).start();
        }

        @JavascriptInterface
        public void importFile() {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            runOnUiThread(() -> startActivityForResult(i, PICK_FILE));
        }

        @JavascriptInterface
        public void pickImage() {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            runOnUiThread(() -> startActivityForResult(Intent.createChooser(i, "בחר תמונה"), PICK_IMG));
        }

        @JavascriptInterface
        public void dropImage(String id) { images.remove(id); }

        @JavascriptInterface
        public void saveFile(String name, String mime, String content) {
            pendingSave = content.getBytes(StandardCharsets.UTF_8);
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType(mime == null || mime.isEmpty() ? "text/plain" : mime);
            i.putExtra(Intent.EXTRA_TITLE, name);
            runOnUiThread(() -> startActivityForResult(i, SAVE_FILE));
        }

        @JavascriptInterface
        public void share(String name, String content) {
            try {
                File dir = new File(getCacheDir(), "share");
                dir.mkdirs();
                File f = new File(dir, name);
                try (OutputStream o = new FileOutputStream(f)) { o.write(content.getBytes(StandardCharsets.UTF_8)); }
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, content);
                runOnUiThread(() -> startActivity(Intent.createChooser(i, name)));
            } catch (Exception e) { js("onSaved", e.getMessage()); }
        }

        @JavascriptInterface
        public void downloadVision() {
            if (dlRunning) return;
            dlRunning = true;
            keepAwake(true);
            String id = visionId(), url = visionUrl();
            new Thread(() -> downloadSet(new String[]{id}, new String[]{url})).start();
        }

        @JavascriptInterface
        public boolean visionReady() { return turboActive() || visionFile().exists(); }

        @JavascriptInterface
        public void copy(String text) {
            runOnUiThread(() -> {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("gemma", text));
            });
        }

        /** second, small model generating at the same time as the main one (plans, drafts, racing fixes) */
        @JavascriptInterface
        public void fastRun(String path, String msgsJson, String stopsJson, int nCtx, int maxTok, float temp, String tag) {
            fastExec.submit(() -> runFast(path, msgsJson, stopsJson, nCtx, maxTok, temp, tag));
        }

        @JavascriptInterface
        public void fastStop() { Llama.fastStop(); }

        /** the project to open full screen because the app was started from its home-screen icon ("" = none) */
        @JavascriptInterface
        public String takePlay() { String p = pendingPlay; pendingPlay = null; return p == null ? "" : p; }

        /** put a built app on the home screen: its icon opens the app full screen inside Gami Code */
        @JavascriptInterface
        public boolean pinApp(String id, String label, String pngDataUrl) {
            try {
                android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
                if (sm == null || !sm.isRequestPinShortcutSupported()) return false;
                byte[] png = android.util.Base64.decode(pngDataUrl.replaceFirst("^data:image/\\w+;base64,", ""), android.util.Base64.DEFAULT);
                android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeByteArray(png, 0, png.length);
                Intent it = new Intent(MainActivity.this, MainActivity.class).setAction(Intent.ACTION_VIEW).putExtra("play", id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                String l = label == null || label.trim().isEmpty() ? "App" : label.trim();
                android.content.pm.ShortcutInfo si = new android.content.pm.ShortcutInfo.Builder(MainActivity.this, "app_" + id)
                        .setShortLabel(l.length() > 12 ? l.substring(0, 12) : l).setLongLabel(l.length() > 25 ? l.substring(0, 25) : l)
                        .setIcon(bmp != null ? android.graphics.drawable.Icon.createWithAdaptiveBitmap(bmp)
                                             : android.graphics.drawable.Icon.createWithResource(MainActivity.this, R.drawable.ic_launcher))
                        .setIntent(it).build();
                return sm.requestPinShortcut(si, null);
            } catch (Throwable e) { return false; }
        }

        /** load the small companion model in the background, so its first answer (talk, voice) is instant */
        @JavascriptInterface
        public void fastPreload(String path, int nCtx) {
            fastExec.submit(() -> {
                try {
                    if (Llama.fastLoaded() && path.equals(fastPath)) return;
                    if (!new File(path).exists()) return;
                    crumb("helper-preload " + new File(path).getName());
                    String e = Llama.fastLoad(path, 2, Math.max(4096, Math.min(nCtx, 12288)));
                    crumbOk();
                    if (e.isEmpty()) fastPath = path;
                } catch (Throwable ignored) { }
            });
        }

        /** on-device translation (ML Kit): Hebrew <-> English for English-only models */
        @JavascriptInterface
        public void translate(String id, String text, String src, String dst) {
            runOnUiThread(() -> {
                try {
                    com.google.mlkit.nl.translate.Translator t = translator(src, dst);
                    t.downloadModelIfNeeded()
                        .addOnSuccessListener(v -> t.translate(text)
                            .addOnSuccessListener(r -> js("onTranslated", id, r))
                            .addOnFailureListener(e -> js("onTranslated", id, "")))
                        .addOnFailureListener(e -> js("onTranslated", id, ""));
                } catch (Throwable e) { js("onTranslated", id, ""); }
            });
        }

        @JavascriptInterface
        public void prepareTranslate() {
            runOnUiThread(() -> {
                try { translator("he", "en").downloadModelIfNeeded(); translator("en", "he").downloadModelIfNeeded(); } catch (Throwable ignored) { }
            });
        }

        @JavascriptInterface
        public void run(String prompt, String msgsJson, String imgJson, String stopsJson, int nCtx, int maxTok, float temp, int draft) {
            if (busy) { js("onError", "עסוק, המתן"); return; }
            busy = true;
            new Thread(() -> runRaw(prompt, msgsJson, imgJson, stopsJson, nCtx, maxTok, temp, draft)).start();
        }

        @JavascriptInterface
        public String engineInfo() {
            try {
                JSONObject o = new JSONObject();
                String a = activeId();
                o.put("turbo", turboActive());
                o.put("backend", TurboEngine.backend());
                o.put("mtp", Llama.hasMtp());
                o.put("mtpFile", mtpFile().exists());
                o.put("mtpOn", prefs.getBoolean("mtp", true));
                o.put("mtpN", prefs.getInt("mtpN", 3));
                Library.Meta am = metaOf(modelFile.getAbsolutePath());
                o.put("selfMtpAvail", selfMtpAvail(am));
                o.put("selfMtp", selfMtp());
                o.put("note", mtpNote);
                o.put("vision", turboActive() || visionFile().exists());
                o.put("dl", dlRunning);
                return o.toString();
            } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface
        public void setSelfMtp(boolean on) {
            prefs.edit().putBoolean(selfKey(), on).apply();
            loadedPath = null;   // reload with (or without) the model's own MTP layer on next use
        }

        @JavascriptInterface
        public void setMtp(boolean on, int n) {
            prefs.edit().putBoolean("mtp", on).putInt("mtpN", n).apply();
            loadedPath = null;   // reload with the new setting on next use
        }

        /** small extra components (MTP drafter, vision) download quietly in the background */
        @JavascriptInterface
        public boolean downloadExtras() {
            if (dlRunning) return false;
            String a = activeId();
            if (turboActive() || !isGemma(a) || !modelFile.equals(fileFor(a))) return false;
            java.util.ArrayList<String> ids = new java.util.ArrayList<>(), urls = new java.util.ArrayList<>();
            if (isGemma(a) && !a.equals("custom") && !fileFor(mtpFor(a)).exists()) { ids.add(mtpFor(a)); urls.add(mtpUrl(mtpFor(a))); }
            if (!mmFor(a).isEmpty() && !visionFile().exists()) { ids.add(mmFor(a)); urls.add(mmUrl(mmFor(a))); }
            if (ids.isEmpty()) return false;
            dlRunning = true;
            new Thread(() -> downloadSet(ids.toArray(new String[0]), urls.toArray(new String[0]))).start();
            return true;
        }

        /**
         * Runs the generated app in the hidden test WebView: loads it, waits, simulates key/touch input,
         * collects JS errors, checks the screen is not blank and takes a screenshot (stored as an image id).
         */
        /**
         * Play-test: after the start input, actually PLAY for ~2.4 s — hold arrows, jump, drag across the
         * screen, tap — and measure what changed (player moved? score? things on screen?). For apps:
         * type into inputs and press the buttons, then check that the page changed.
         */
        /** test taps send touch events like a real finger (with e.touches), so touch code is tested and does not fail on fake events */
        static final String TOUCHJS = "window.__TE=function(t,x,y,el){var a,c,e;try{var p=new Touch({identifier:0,target:el,clientX:x,clientY:y,pageX:x,pageY:y,screenX:x,screenY:y});a=t=='touchend'?[]:[p];var v=new TouchEvent(t,{bubbles:true,cancelable:true,touches:a,targetTouches:a,changedTouches:[p]});if(v.touches&&v.changedTouches)return v}catch(_){}"
            + "var q={identifier:0,target:el,clientX:x,clientY:y,pageX:x,pageY:y,screenX:x,screenY:y};a=t=='touchend'?[]:[q];e=new Event(t,{bubbles:true,cancelable:true});"
            + "try{Object.defineProperty(e,'touches',{value:a});Object.defineProperty(e,'targetTouches',{value:a});Object.defineProperty(e,'changedTouches',{value:[q]})}catch(_){}return e};";
        // app pages: buttons are pressed like a finger (hold-to-move game buttons listen to pointerdown / touchstart, not click), then clicked
        static final String PLAYTEST = "(function(){var P={};window.__play=P;var g=window.Gami&&Gami.g;"
            + "function T(){var b=document.body;return b?(b.innerText||'').length+':'+b.getElementsByTagName('*').length+':'+(b.innerText||'').slice(0,400):''}"
            + "if(g&&g.first){var pl=function(){try{return g.first('player')}catch(e){return null}},p0=pl(),x0=p0?p0.x:0,y0=p0?p0.y:0,s0=g.score||0,mx=0,mv=0;"
            + "var cv=document.querySelector('canvas'),R=cv?cv.getBoundingClientRect():{left:0,top:0,width:innerWidth,height:innerHeight};"
            + "function K(t,k){try{var e=new KeyboardEvent(t,{key:k,code:k==' '?'Space':k,bubbles:true});document.dispatchEvent(e);window.dispatchEvent(e)}catch(e){}}"
            + "function Q(t,fx,fy){var x=R.left+R.width*fx,y=R.top+R.height*fy,el=cv||document.body;try{el.dispatchEvent(new PointerEvent(t,{bubbles:true,clientX:x,clientY:y,pointerId:1,isPrimary:true,pointerType:'touch'}))}catch(e){}"
            + "try{el.dispatchEvent(new MouseEvent(t.replace('pointer','mouse'),{bubbles:true,clientX:x,clientY:y}))}catch(e){}"
            + "var tt={pointerdown:'touchstart',pointermove:'touchmove',pointerup:'touchend'}[t];if(tt&&window.__TE)try{el.dispatchEvent(__TE(tt,x,y,el))}catch(e){}}"
            + "var iv=setInterval(function(){try{mx=Math.max(mx,(window.__gami&&__gami.ents)||0);var p=pl();if(p&&p0)mv=Math.max(mv,Math.hypot(p.x-x0,p.y-y0))}catch(e){}},80);"
            + "var A=[[0,function(){K('keydown','ArrowRight');K('keydown','d')}],[450,function(){K('keyup','ArrowRight');K('keyup','d');K('keydown','ArrowLeft');K('keydown','a')}],"
            + "[900,function(){K('keyup','ArrowLeft');K('keyup','a');K('keydown','ArrowUp');K('keydown',' ')}],[1100,function(){K('keyup','ArrowUp');K('keyup',' ');K('keydown','ArrowDown')}],"
            + "[1250,function(){K('keyup','ArrowDown');Q('pointerdown',0.5,0.7)}],[1400,function(){Q('pointermove',0.25,0.6)}],[1550,function(){Q('pointermove',0.15,0.5)}],[1700,function(){Q('pointermove',0.8,0.4)}],"
            + "[1850,function(){Q('pointerup',0.8,0.4)}],[1950,function(){Q('pointerdown',0.3,0.3);Q('pointerup',0.3,0.3)}],[2050,function(){Q('pointerdown',0.7,0.5);Q('pointerup',0.7,0.5)}],"
            + "[2350,function(){clearInterval(iv);P.game=true;P.player=!!p0;P.moved=Math.round(mv);P.dscore=(g.score||0)-s0;P.maxEnts=mx;P.state=g.state;P.done=true}]];"
            + "A.forEach(function(a){setTimeout(function(){try{a[1]()}catch(e){}},a[0])})}"
            + "else{var mut=0;try{new MutationObserver(function(l){mut+=l.length}).observe(document.body,{subtree:true,childList:true,characterData:true,attributes:true})}catch(e){}var t0=T(),ins=document.querySelectorAll('input:not([type=checkbox]):not([type=radio]):not([type=button]),textarea');"
            + "ins.forEach(function(i){try{i.value='test 12';i.dispatchEvent(new Event('input',{bubbles:true}));i.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',bubbles:true}))}catch(e){}});"
            + "var bs=[].slice.call(document.querySelectorAll('button,[onclick],.btn')).slice(0,10);"
            + "function H(b,t){var r=b.getBoundingClientRect(),x=r.left+r.width/2,y=r.top+r.height/2;try{b.dispatchEvent(new PointerEvent(t,{bubbles:true,clientX:x,clientY:y,pointerId:2,isPrimary:true,pointerType:'touch'}))}catch(e){}"
            + "try{b.dispatchEvent(new MouseEvent(t.replace('pointer','mouse'),{bubbles:true,clientX:x,clientY:y}))}catch(e){}var tt={pointerdown:'touchstart',pointerup:'touchend'}[t];if(tt&&window.__TE)try{b.dispatchEvent(__TE(tt,x,y,b))}catch(e){}}"
            + "bs.forEach(function(b,i){setTimeout(function(){H(b,'pointerdown');setTimeout(function(){H(b,'pointerup');try{b.click()}catch(e){}},90)},120+i*160)});"
            + "setTimeout(function(){P.app=true;P.buttons=bs.length;P.inputs=ins.length;P.changed=mut>0||T()!==t0;P.done=true},1900)}})();";

        @JavascriptInterface
        public String lastExit() { String s = lastExitInfo; lastExitInfo = ""; return s; }

        @JavascriptInterface
        public void testApp(String id, String html, int waitMs) {
            final String probe = "(function(){var blank=true,fill=-1,fa=0,cv=document.querySelectorAll('canvas');for(var i=0;i<cv.length;i++){var c=cv[i];try{if(!c.width||!c.height)continue;var o=document.createElement('canvas');o.width=o.height=48;var x=o.getContext('2d');x.drawImage(c,0,0,48,48);"
                + "var d=x.getImageData(0,0,48,48).data,s={},n=0,mx=0;for(var k=0;k<d.length;k+=4){var v=(d[k]>>4)+','+(d[k+1]>>4)+','+(d[k+2]>>4);if(!s[v]){s[v]=0;n++}s[v]++;if(s[v]>mx)mx=s[v]}if(n>1)blank=false;"
                + "var rr=c.getBoundingClientRect(),ar=rr.width*rr.height;if(ar>=innerWidth*innerHeight*0.4){fa=Math.max(fa,ar);fill=Math.max(fill,1-mx/2304)}}catch(e){blank=false}}"
                + "var b=document.body,els=b?b.getElementsByTagName('*').length:0,txt=b?(b.innerText||'').trim().length:0;if(!cv.length)blank=(els<3&&txt<3);else if(blank&&(txt>200||els>40))blank=false;"
                + "var gm=window.__gami||null;"
                + "var snap='';try{var big=null,ba=0;for(var j=0;j<cv.length;j++){var r=cv[j].getBoundingClientRect(),a=r.width*r.height;if(a>ba){ba=a;big=cv[j]}}"
                + "if(big&&ba>innerWidth*innerHeight*0.4&&big.width&&big.height){var sc=Math.min(1,540/Math.max(big.width,big.height)),o2=document.createElement('canvas');o2.width=Math.max(1,Math.round(big.width*sc));o2.height=Math.max(1,Math.round(big.height*sc));"
                + "var g=o2.getContext('2d');g.fillStyle=getComputedStyle(document.body).backgroundColor||'#000';g.fillRect(0,0,o2.width,o2.height);g.drawImage(big,0,0,o2.width,o2.height);snap=o2.toDataURL('image/jpeg',0.8)}}catch(e){}"
                + "return JSON.stringify({blank:blank,fill:fill,canvas:cv.length,els:els,txt:txt,title:document.title,gami:gm?{frames:gm.frames,state:gm.state,t:gm.t||0,overAt:gm.overAt,ents:gm.ents,custom:gm.custom}:null,play:window.__play||null,snap:snap})})()";
            final String poke = TOUCHJS + "(function(){function k(t,key){try{var e=new KeyboardEvent(t,{key:key,code:key==' '?'Space':key,bubbles:true});document.dispatchEvent(e);window.dispatchEvent(e)}catch(e){}}"
                + "['Enter',' ','ArrowRight','ArrowUp','ArrowLeft'].forEach(function(x){k('keydown',x);k('keyup',x)});"
                + "var x=innerWidth/2,y=innerHeight*0.6,el=(document.elementFromPoint&&document.elementFromPoint(x,y))||document.body;['pointerdown','mousedown','touchstart','pointerup','mouseup','touchend','click'].forEach(function(t){try{var ev=t.indexOf('touch')==0?__TE(t,x,y,el):new MouseEvent(t,{bubbles:true,clientX:x,clientY:y});el.dispatchEvent(ev)}catch(e){}});"
                + "var bt=document.querySelector('button');if(bt)try{bt.click()}catch(e){}" + PLAYTEST + "return 1})()";
            runOnUiThread(() -> {
                testErrors.clear();
                testWeb.loadDataWithBaseURL("https://gami.local/", "<script>window.onerror=function(m,s,l,c,e){console.error((/^Uncaught/.test(m)?'':'Uncaught ')+m+(l?' (line '+l+')':''));};window.addEventListener('unhandledrejection',function(e){console.error('Unhandled promise: '+(e.reason&&e.reason.message||e.reason))});</script>" + html, "text/html", "utf-8", null);
                testWeb.postDelayed(() -> testWeb.evaluateJavascript(poke, v1 -> testWeb.postDelayed(() -> testWeb.evaluateJavascript(probe, res -> {
                    String shot = "";
                    JSONObject probeObj = new JSONObject();
                    try {
                        String pr0 = res;
                        if (pr0 != null && pr0.startsWith("\"")) pr0 = new JSONArray("[" + pr0 + "]").getString(0);
                        if (pr0 != null && !pr0.equals("null")) probeObj = new JSONObject(pr0);
                    } catch (Exception ignored) { }
                    String snap = probeObj.optString("snap", "");
                    probeObj.remove("snap");
                    try {
                        int w = testWeb.getWidth(), h = testWeb.getHeight();
                        if (w > 0 && h > 0) {
                            android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
                            testWeb.draw(new android.graphics.Canvas(bm));
                            float sc = 540f / Math.max(w, h);
                            android.graphics.Bitmap small = android.graphics.Bitmap.createScaledBitmap(bm, Math.round(w * sc), Math.round(h * sc), true);
                            // a hardware canvas can come out empty in a software capture: then use the canvas' own pixels
                            java.util.HashSet<Integer> cols = new java.util.HashSet<>();
                            for (int yy = 0; yy < 16; yy++) for (int xx = 0; xx < 16; xx++)
                                cols.add(small.getPixel(Math.min(small.getWidth() - 1, xx * small.getWidth() / 16), Math.min(small.getHeight() - 1, yy * small.getHeight() / 16)) & 0xF0F0F0);
                            byte[] jpg;
                            if (cols.size() <= 2 && snap.startsWith("data:image/jpeg;base64,")) {
                                jpg = android.util.Base64.decode(snap.substring(23), android.util.Base64.DEFAULT);
                            } else {
                                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                                small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, bo);
                                jpg = bo.toByteArray();
                            }
                            images.put("shot_" + id, jpg);
                            shot = "data:image/jpeg;base64," + android.util.Base64.encodeToString(jpg, android.util.Base64.NO_WRAP);
                        } else if (snap.startsWith("data:image/jpeg;base64,")) {
                            images.put("shot_" + id, android.util.Base64.decode(snap.substring(23), android.util.Base64.DEFAULT));
                            shot = snap;
                        }
                    } catch (Throwable ignored) { }
                    try {
                        JSONObject o = new JSONObject();
                        o.put("probe", probeObj);
                        o.put("errors", new JSONArray(new java.util.ArrayList<>(testErrors)));
                        o.put("shot", shot);
                        o.put("shotId", shot.isEmpty() ? "" : "shot_" + id);
                        js("onTested", id, o.toString());
                    } catch (Exception e) { js("onTested", id, "{\"errors\":[],\"probe\":{},\"shot\":\"\"}"); }
                    testWeb.loadUrl("about:blank");
                }), 2600)), Math.max(800, waitMs));
            });
        }

        /** keep a user image available for later comparison rounds */
        @JavascriptInterface
        public boolean hasImage(String id) { return images.containsKey(id); }

        // ---------- voice: speech to text (Android recognizer) + text to speech ----------
        @JavascriptInterface
        public void listen(String lang) { runOnUiThread(() -> startListening(lang)); }

        @JavascriptInterface
        public void stopListening() { runOnUiThread(() -> { if (recognizer != null) recognizer.stopListening(); }); }

        @JavascriptInterface
        public boolean speak(String text, String lang) { return say(text, lang); }

        @JavascriptInterface
        public void stopSpeaking() { if (tts != null) tts.stop(); }

        /** {"tempC":..,"charging":..,"level":..,"freeGB":..,"totalGB":..} for the header and the model picker */
        @JavascriptInterface
        public String device() {
            try {
                Intent b = registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                JSONObject o = new JSONObject();
                if (b != null) {
                    o.put("tempC", b.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0);
                    o.put("charging", b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0);
                    int lv = b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1), sc = b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
                    o.put("level", lv >= 0 ? lv * 100 / Math.max(1, sc) : -1);
                }
                o.put("freeGB", Math.round(mi.availMem / 1e8) / 10.0);
                o.put("totalGB", Math.round(mi.totalMem / 1e8) / 10.0);
                o.put("lowMem", mi.lowMemory);
                return o.toString();
            } catch (Exception e) { return "{}"; }
        }

        /** {"stt":bool,"google":bool,"mic":bool,"tts":engine,"heVoice":bool} for the self-check */
        @JavascriptInterface
        public String voiceInfo() {
            try {
                JSONObject o = new JSONObject();
                o.put("stt", android.speech.SpeechRecognizer.isRecognitionAvailable(MainActivity.this));
                boolean g = false;
                try { getPackageManager().getPackageInfo("com.google.android.googlequicksearchbox", 0); g = true; } catch (Exception ignored) { }
                o.put("google", g);
                o.put("mic", checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED);
                o.put("tts", tts == null ? "(לא נטען עדיין)" : ttsEngine.isEmpty() ? "ברירת מחדל" : ttsEngine);
                o.put("heVoice", tts != null && ttsReady && hebrewVoice() != null);
                return o.toString();
            } catch (Exception e) { return "{}"; }
        }

        /** full-screen play: turn the screen to landscape and back */
        @JavascriptInterface
        public void rotate(boolean landscape) {
            runOnUiThread(() -> setRequestedOrientation(landscape ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
        }

        @JavascriptInterface
        public void taskBegin(String text) {
            GenService.start(MainActivity.this, text);
            taskActive = true;
            runOnUiThread(() -> getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
        }

        @JavascriptInterface
        public void taskEnd(String summary) {
            taskActive = false;
            runOnUiThread(() -> getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
            GenService.stop(MainActivity.this);
            if (!inForeground) GenService.done(MainActivity.this, summary);
        }

        @JavascriptInterface
        public void setImageTokens(int n) { prefs.edit().putInt("imgTokens", n).apply(); }

        @JavascriptInterface
        public int imageTokens() { return prefs.getInt("imgTokens", 140); }

        @JavascriptInterface
        public void webSearch(String id, String q) {
            new Thread(() -> js("onWeb", id, search(q))).start();
        }

        @JavascriptInterface
        public void webOpen(String id, String url) {
            new Thread(() -> js("onWeb", id, openUrl(url))).start();
        }

        /** write a project's files as real files: Download/GemmaCode/Projects/<name>/ (or the app's own folder without storage access). Returns the folder. */
        @JavascriptInterface
        public String syncFiles(String name, String filesJson) {
            try {
                String safe = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
                if (safe.isEmpty()) safe = "project";
                File root = allFiles() ? new File(pubDir(), "Projects") : new File(getExternalFilesDir(null), "Projects");
                File dir = new File(root, safe);
                JSONObject files = new JSONObject(filesJson);
                java.util.Iterator<String> it = files.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    if (k.contains("..")) continue;
                    File f = new File(dir, k);
                    File par = f.getParentFile();
                    if (par != null) par.mkdirs();
                    byte[] b = files.getString(k).getBytes(StandardCharsets.UTF_8);
                    if (f.exists() && f.length() == b.length && java.util.Arrays.equals(java.nio.file.Files.readAllBytes(f.toPath()), b)) continue;
                    try (OutputStream o = new FileOutputStream(f)) { o.write(b); }
                }
                return dir.getAbsolutePath();
            } catch (Exception e) { return ""; }
        }

        @JavascriptInterface
        public void exportZip(String name, String filesJson) {
            try {
                JSONObject files = new JSONObject(filesJson);
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(bo)) {
                    java.util.Iterator<String> it = files.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        z.putNextEntry(new java.util.zip.ZipEntry(name + "/" + k));
                        z.write(files.getString(k).getBytes(StandardCharsets.UTF_8));
                        z.closeEntry();
                    }
                }
                pendingSave = bo.toByteArray();
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/zip");
                i.putExtra(Intent.EXTRA_TITLE, name + ".zip");
                runOnUiThread(() -> startActivityForResult(i, SAVE_FILE));
            } catch (Exception e) { js("onSaved", "ייצוא נכשל: " + e.getMessage()); }
        }

        @JavascriptInterface
        public void benchmark(int nCtx) {
            if (busy) return;
            busy = true;
            new Thread(() -> bench(nCtx)).start();
        }

        @JavascriptInterface
        public void setThreads(int t) {
            prefs.edit().putInt("threads", t).apply();
            if (Llama.isLoaded()) Llama.setThreads(t, t);
        }

        @JavascriptInterface
        public void newChat() { if (!busy) new Thread(Llama::resetCache).start(); }

        @JavascriptInterface
        public void stop() { Llama.stop(); }

        @JavascriptInterface
        public void cancelDownload() {
            android.app.DownloadManager dm = (android.app.DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            for (String id : prefs.getString("dl_set", "").split(",")) {
                long dlId = prefs.getLong("dl_" + id, -1);
                if (dlId >= 0) dm.remove(dlId);
            }
        }

        @JavascriptInterface
        public void openInBrowser(String url) {
            runOnUiThread(() -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))));
        }

        @JavascriptInterface
        public String downloading() { return prefs.getString("dl_set", ""); }

        @JavascriptInterface
        public void deleteModel(String id) {
            if (busy) return;
            if (fileFor(id).getAbsolutePath().equals(loadedPath)) { Llama.unload(); loadedPath = null; }
            fileFor(id).delete();
            partFor(id).delete();
        }
    }

    private long totalRam() {
        android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
        ((android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);
        return mi.totalMem;
    }
}
