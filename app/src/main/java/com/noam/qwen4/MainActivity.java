package com.noam.qwen4;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.speech.*;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity implements Core.Ui {
    WebView w;
    boolean loaded;
    final List<String> early = new ArrayList<>();
    SpeechRecognizer ear;
    TextToSpeech mouth;
    boolean mouthReady;

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        w = new WebView(this);
        w.setBackgroundColor(0xFF000000);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setTextZoom(100);
        s.setAllowFileAccess(true); s.setAllowContentAccess(false);
        w.addJavascriptInterface(bridge, "N");
        w.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String u) { loaded = true; for (String x : early) v.evaluateJavascript(x, null); early.clear(); }
            // the bridge is only for our own page: any link opens in the real browser
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (r.getUrl().getScheme() != null && r.getUrl().getScheme().startsWith("http")) try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (Exception ignored) {}
                return true;
            }
        });
        FrameLayout all = new FrameLayout(this);
        all.setBackgroundColor(0xFF000000);
        web = new LinearLayout(this);
        web.setOrientation(LinearLayout.VERTICAL); web.setBackgroundColor(0xFF000000); web.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout top = new LinearLayout(this);
        float d = getResources().getDisplayMetrics().density;
        top.setPadding((int) (14 * d), (int) (6 * d), (int) (14 * d), (int) (6 * d)); top.setGravity(Gravity.CENTER_VERTICAL);
        Button ok = new Button(this); back = ok;
        ok.setAllCaps(false); ok.setTextColor(0xFF04201B); ok.setTextSize(15); ok.setMinHeight(0); ok.setMinimumHeight(0); ok.setStateListAnimator(null);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setColor(0xFF4FD1B5); g.setCornerRadius(22 * d); ok.setBackground(g);
        ok.setPadding((int) (20 * d), (int) (9 * d), (int) (20 * d), (int) (9 * d));
        ok.setOnClickListener(v -> { if (Browser.hand != null) Browser.done(true); web(false); });
        site = new TextView(this); site.setTextColor(0xFFAAB6B3); site.setTextSize(14); site.setMaxLines(2); site.setEllipsize(android.text.TextUtils.TruncateAt.END); site.setPadding((int) (12 * d), 0, (int) (12 * d), 0);
        top.addView(ok, new LinearLayout.LayoutParams(-2, -2)); top.addView(site, new LinearLayout.LayoutParams(0, -2, 1));
        FrameLayout stage = new FrameLayout(this);
        web.addView(top, new LinearLayout.LayoutParams(-1, -2)); web.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        all.addView(web, new FrameLayout.LayoutParams(-1, -1));
        all.addView(w, new FrameLayout.LayoutParams(-1, -1)); // our page lies on top; the browser keeps working under it
        setContentView(all);
        web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        Browser.stage = stage; Browser.place();
        w.loadUrl("file:///android_asset/www/index.html");
        Core.ui = this;
        take(getIntent());
        new Thread(this::update).start();
    }
    LinearLayout web; TextView site; Button back;
    @Override public void web(Boolean show) {
        runOnUiThread(() -> {
            if (isDestroyed()) return;
            boolean on = show == null ? Browser.shown : show;
            if (show != null && show && Browser.w == null) return;
            Browser.shown = on;
            back.setText(Browser.hand != null ? "סיימתי" : "חזרה לקיו");
            JSONObject p = Core.pending;
            site.setText(p != null && p.has("hand") ? p.optString("hand") : Browser.w == null || Browser.w.getUrl() == null ? "" : String.valueOf(Uri.parse(Browser.w.getUrl()).getHost()));
            if (show == null) return;
            w.setVisibility(on ? View.INVISIBLE : View.VISIBLE);
            web.setImportantForAccessibility(on ? View.IMPORTANT_FOR_ACCESSIBILITY_YES : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            if (on) Browser.w.requestFocus(); else { w.requestFocus(); getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(w.getWindowToken(), 0); }
        });
    }
    @Override public void glance() { runOnUiThread(() -> { try { startActivityForResult(getSystemService(android.media.projection.MediaProjectionManager.class).createScreenCaptureIntent(), 9); } catch (Exception e) { java.util.concurrent.CompletableFuture<Boolean> f = Glance.wait; if (f != null) f.complete(false); } }); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); take(i); }
    void take(Intent i) {
        if (i == null) return;
        // a page can open this address too, so it only asks; the yes is given inside the app
        if (Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null && "qiu".equals(i.getData().getScheme())) { js("Q.link({sure:" + JSONObject.quote(i.getData().toString()) + "})"); i.setData(null); }
        String id = i.getStringExtra("chat");
        if (id != null) { Core.open(id); js("Q.reload()"); }
        if (Intent.ACTION_ASSIST.equals(i.getAction())) { if (!Core.busy) Core.chat = Core.fresh(); js("Q.reload();Q.talk()"); }
        CharSequence sel = i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        if (Intent.ACTION_PROCESS_TEXT.equals(i.getAction()) && sel != null) js("Q.about(" + JSONObject.quote(Web.cut(sel.toString(), 6000)) + ")");
        if ("com.noam.qwen4.NEW".equals(i.getAction())) { if (!Core.busy) Core.chat = Core.fresh(); js("Q.reload()"); }
        if ("com.noam.qwen4.TASKS".equals(i.getAction())) js("Q.page('idea')");
        android.net.Uri im = Intent.ACTION_SEND.equals(i.getAction()) && String.valueOf(i.getType()).startsWith("image/") ? i.getParcelableExtra(Intent.EXTRA_STREAM) : null;
        if (im != null) new Thread(() -> { try (java.io.InputStream in = getContentResolver().openInputStream(im)) { Bitmap b = BitmapFactory.decodeStream(in); if (b != null) js("Q.image(" + JSONObject.quote(Eye.jpeg(b, 1600)) + ")"); } catch (Exception e) { js("Q.toast('התמונה לא נפתחה')"); } }).start();
        if (Intent.ACTION_SEND.equals(i.getAction()) && i.getStringExtra(Intent.EXTRA_TEXT) != null) js("Q.fill(" + JSONObject.quote(i.getStringExtra(Intent.EXTRA_TEXT)) + ")");
    }
    @Override protected void onResume() { super.onResume(); boolean back = !Core.uiVisible; Core.uiVisible = true; w.onResume(); lastState = ""; if (back && Core.busy) js("Q.reload()"); Core.ui = this; Core.bar(null, false); Core.changed(); Core.warm(); }
    @Override protected void onPause() { super.onPause(); Core.uiVisible = false; w.onPause(); if (Core.busy) Core.bar(Core.status, Core.approval != null); }
    @Override protected void onDestroy() {
        if (Core.ui == this) { Core.ui = null; Browser.stage = null; Browser.shown = false; Browser.place(); }
        if (ear != null) ear.destroy();
        if (mouth != null) mouth.shutdown();
        w.destroy();
        super.onDestroy();
        aside.shutdown();
    }
    @Override public void onBackPressed() {
        if (Browser.shown) { if (Browser.w != null && Browser.w.canGoBack()) Browser.w.goBack(); else web(false); return; } w.evaluateJavascript("Q.back()", v -> { if (!"true".equals(v)) moveTaskToBack(true); }); }

    void js(String x) { runOnUiThread(() -> { if (isDestroyed()) return; if (loaded) w.evaluateJavascript(x, null); else early.add(x); }); }
    private final java.util.concurrent.ScheduledExecutorService aside = java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
    private final java.util.concurrent.atomic.AtomicBoolean due = new java.util.concurrent.atomic.AtomicBoolean();
    private final Bridge bridge = new Bridge();
    private String lastState = "";
    /** Many changes in a moment become one, and one that changed nothing is not sent at all. */
    private void pushState() {
        if (aside.isShutdown() || !due.compareAndSet(false, true)) return;
        aside.schedule(() -> { due.set(false); if (!Core.uiVisible) return; String s = bridge.state(); if (!s.equals(lastState)) { lastState = s; js("Q.on({type:'state',s:" + s.replace("\u2028", "\\u2028").replace("\u2029", "\\u2029") + "})"); } }, 120, java.util.concurrent.TimeUnit.MILLISECONDS);
    }
    @Override public void send(JSONObject e) { if (e.optString("type").equals("state")) { pushState(); return; } js("Q.on(" + e.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029") + ")"); }

    void update() {
        try {
            JSONArray a = new JSONArray(Web.get("https://api.github.com/repos/noamre3-boop/-/releases?per_page=40", null)[2]);
            for (int i = 0; i < a.length(); i++) {
                String t = a.getJSONObject(i).getString("tag_name");
                if (!t.startsWith("qwen4-v")) continue;
                if (Integer.parseInt(t.substring(7)) > BuildConfig.VERSION_CODE)
                    js("Q.update(" + JSONObject.quote("https://github.com/noamre3-boop/-/releases/download/" + t + (BuildConfig.LITE ? "/Qiu-lite.apk" : "/Qiu.apk")) + "," + JSONObject.quote(t.substring(7)) + ")");
                return;
            }
        } catch (Exception ignored) {}
    }

    boolean has(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }
    JSONArray perms() throws JSONException {
        String[][] l = {
            {"eye", "שליטה במסך", "לקרוא, ללחוץ ולהקליד בכל אפליקציה"},
            {"notifs", "התראות", "לקרוא התראות ולענות עליהן"},
            {"post", "הודעות מקיו", "תוצאות של אוטומציות ובקשות אישור"},
            {"battery", "עבודה ברקע", "שאנדרואיד לא יעצור משימה באמצע"},
            {"mic", "מיקרופון", "לדבר במקום להקליד"},
            {"contacts", "אנשי קשר", "למצוא מספר לפי שם"},
            {"sms", "SMS", "לשלוח הודעות אחרי אישור שלך"},
            {"call", "שיחות", "לחייג אחרי אישור שלך"},
            {"calendar", "יומן", "לקרוא ולהוסיף אירועים"},
            {"location", "מיקום", "מפות וחיפוש בסביבה"},
            {"files", "קבצים", "לקרוא ולשמור קבצים בטלפון"},
            {"bright", "בהירות", "לשנות את בהירות המסך"},
            {"dnd", "נא לא להפריע", "להשתיק ולהחזיר צלצול"}};
        JSONArray o = new JSONArray();
        for (String[] p : l) if (!BuildConfig.LITE || !p[0].matches("eye|notifs|sms|call")) o.put(new JSONObject().put("id", p[0]).put("name", p[1]).put("why", p[2]).put("on", granted(p[0])));
        return o;
    }
    boolean granted(String id) { return Core.granted(id); }
    @SuppressLint("BatteryLife")
    @Override public void grant(String id) {
        Uri me = Uri.parse("package:" + getPackageName());
        Intent i = null; String[] p = null;
        switch (id) {
            case "eye": i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS); break;
            case "info": i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me); break;
            case "notifs": i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, new ComponentName(this, Notifs.class).flattenToString()); break;
            case "post": p = new String[]{Manifest.permission.POST_NOTIFICATIONS}; break;
            case "battery": i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, me); break;
            case "mic": p = new String[]{Manifest.permission.RECORD_AUDIO}; break;
            case "contacts": p = new String[]{Manifest.permission.READ_CONTACTS}; break;
            case "sms": p = new String[]{Manifest.permission.SEND_SMS}; break;
            case "call": p = new String[]{Manifest.permission.CALL_PHONE}; break;
            case "calendar": p = new String[]{Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR}; break;
            case "location": p = new String[]{Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION}; break;
            case "files": i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, me); break;
            case "bright": i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, me); break;
            case "dnd": i = new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS); break;
        }
        if (p != null) {
            if (granted(id)) return;
            asked = id; askedAt = SystemClock.uptimeMillis();
            requestPermissions(p, 5);
        } else if (i != null) try { startActivity(i); } catch (Exception e) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me)); }
    }
    volatile String docFor = "";
    String asked = ""; long askedAt;
    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) {
        // Android stops showing the question after two refusals: then only the app's settings page can turn it on
        if (g.length > 0 && g[0] != PackageManager.PERMISSION_GRANTED && SystemClock.uptimeMillis() - askedAt < 400) grant("info");
        else Core.permAnswer = true;
        Core.changed();
        if (asked.equals("mic") && granted("mic") && wantTalk) { wantTalk = false; listen(); }
    }
    boolean wantTalk;

    void listen() {
        if (!granted("mic")) { wantTalk = true; grant("mic"); return; }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { js("Q.heard('',true,'אין זיהוי דיבור בטלפון הזה')"); return; }
        if (mouth != null) mouth.stop();
        if (ear != null) ear.destroy();
        ear = SpeechRecognizer.createSpeechRecognizer(this);
        ear.setRecognitionListener(new RecognitionListener() {
            String best(Bundle b) { ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION); return l == null || l.isEmpty() ? "" : l.get(0); }
            public void onReadyForSpeech(Bundle b) {} public void onBeginningOfSpeech() {} public void onBufferReceived(byte[] b) {} public void onEndOfSpeech() {} public void onEvent(int t, Bundle b) {}
            public void onRmsChanged(float v) { js("Q.level(" + v + ")"); }
            public void onPartialResults(Bundle b) { js("Q.heard(" + JSONObject.quote(best(b)) + ",false)"); }
            public void onResults(Bundle b) { js("Q.heard(" + JSONObject.quote(best(b)) + ",true)"); }
            public void onError(int e) { js("Q.heard('',true," + JSONObject.quote(e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "לא שמעתי כלום. נסה שוב." : "זיהוי הדיבור לא זמין כרגע (" + e + ")") + ")"); }
        });
        ear.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL").putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true));
    }
    void speak(String t) {
        Runnable go = () -> {
            mouth.setLanguage(t.matches("(?s).*[\\u0590-\\u05ff].*") ? new Locale("he", "IL") : Locale.US);
            mouth.speak(Web.cut(t.replaceAll("https?://\\S+", "").replaceAll("[*#`_|]", ""), 3500), TextToSpeech.QUEUE_FLUSH, null, "a");
        };
        if (mouth == null) mouth = new TextToSpeech(this, s -> { mouthReady = s == TextToSpeech.SUCCESS; if (mouthReady) go.run(); });
        else if (mouthReady) go.run();
    }

    @Override protected void onActivityResult(int r, int code, Intent d) {
        if (r == 9) {
            boolean ok = code == RESULT_OK && d != null;
            if (ok) startForegroundService(new Intent(this, Glance.class).putExtra("code", code).putExtra("data", d));
            java.util.concurrent.CompletableFuture<Boolean> f = Glance.wait;
            if (f != null) f.complete(ok);
            return;
        }
        if (r == 11) {
            if (code != RESULT_OK || d == null || d.getData() == null) return;
            Uri f = d.getData();
            js("Q.toast('קורא את הקובץ')");
            new Thread(() -> {
                try {
                    java.util.List<String> pages = new java.util.ArrayList<>();
                    String t = Docs.read(this, f, pages), n = Docs.name(this, f);
                    if (t.isEmpty() && pages.isEmpty()) throw new Exception("לא מצאתי טקסט בקובץ הזה");
                    if (!docFor.isEmpty()) { if (t.isEmpty()) throw new Exception("הקובץ סרוק, אין בו טקסט"); Project.doc(docFor, n, t); js("Q.projDraw()"); return; }
                    if (!t.isEmpty()) { Docs.name = n; Docs.text = t; js("Q.doc(" + JSONObject.quote(n) + ")"); }
                    for (String p : pages) js("Q.image(" + JSONObject.quote(p) + ")");
                } catch (Exception e) { js("Q.toast(" + JSONObject.quote(Web.cut(String.valueOf(e.getMessage()), 90)) + ")"); }
            }).start();
            return;
        }
        if (r == 12) { // a photograph or screenshot of the code on the computer
            if (code != RESULT_OK || d == null || d.getData() == null) return; Uri f = d.getData(); js("Q.toast('מחפש את הקוד בתמונה')");
            new Thread(() -> { try { Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), f), (x, i, s) -> { x.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE); int m = Math.max(i.getSize().getWidth(), i.getSize().getHeight()); if (m > 4200) x.setTargetSampleSize(Math.max(2, m / 3000)); }); String t = Cut.link(b); if (t.isEmpty()) js("Q.link({error:'לא מצאתי בתמונה את הקוד של קיו. צריך לראות בה את כל הריבוע, חד וישר.'})"); else js("N.linkCode(" + JSONObject.quote(t) + ")"); } catch (Exception e) { js("Q.toast('לא הצלחתי לפתוח את התמונה')"); } }).start(); return;
        }
        if (r == 8 && code == RESULT_OK && d != null && d.getData() != null) { copyModel(d.getData()); return; }
        if (r != 7 || code != RESULT_OK || d == null || d.getData() == null) return;
        Uri u = d.getData();
        new Thread(() -> {
            try {
                Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), u), (x, i, s) -> { // also applies the photo's rotation
                    x.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    int m = Math.max(i.getSize().getWidth(), i.getSize().getHeight());
                    if (m > 1600) x.setTargetSampleSize(Math.max(1, m / 1100));
                });
                js("Q.image(" + JSONObject.quote(Eye.jpeg(b, 1024)) + ")");
            } catch (Exception e) { js("Q.toast('לא הצלחתי לפתוח את התמונה')"); }
        }).start();
    }

    static volatile String impName = "", impError = ""; static volatile long impDone, impTotal; static volatile boolean impStop;

    interface Source { InputStream open() throws IOException; }
    /** Copies a model into the app's own storage: it loads faster from there and stays even if the original is deleted. */
    File bring(Source src, String name, long size) throws Exception {
        File dir = new File(getFilesDir(), "local"), t = new File(dir, "copy.part");
        dir.mkdirs();
        if (size > 0 && dir.getUsableSpace() < size + 1_000_000_000L) throw new IOException("אין מספיק מקום פנוי לייבוא");
        try (InputStream in = src.open(); FileOutputStream o = new FileOutputStream(t)) {
            byte[] b = new byte[4 << 20];
            int q;
            long tick = 0;
            while ((q = in.read(b)) > 0) {
                if (impStop) throw new IOException("הייבוא בוטל");
                o.write(b, 0, q);
                impDone += q;
                if (SystemClock.uptimeMillis() - tick > 400) { tick = SystemClock.uptimeMillis(); Core.changed(); }
            }
            o.getFD().sync();
        } catch (Exception e) { t.delete(); throw e; }
        if (size > 0 && t.length() != size) { t.delete(); throw new IOException("ההעתקה לא הושלמה"); }
        if (Library.read(t) == null) { t.delete(); throw new IOException("זה לא קובץ מודל תקין"); }
        File f = new File(dir, name.replaceAll("[^\\w.\\-]", "_"));
        if (!t.renameTo(f)) throw new IOException("ההעתקה נכשלה");
        return f;
    }
    void importing(String name, long total, java.util.concurrent.Callable<Void> work) {
        if (!impName.isEmpty()) { js("Q.toast('ייבוא אחר עוד רץ')"); return; }
        impName = name; impError = ""; impDone = 0; impTotal = total; impStop = false;
        CoreService.start(this);
        Core.changed();
        new Thread(() -> {
            try { work.call(); } catch (Exception e) { impError = e.getMessage() == null ? "הייבוא נכשל" : e.getMessage(); js("Q.toast(" + JSONObject.quote(impError) + ")"); }
            impName = "";
            Core.changed();
        }).start();
    }
    void copyModel(Uri u) {
        String n = "model.gguf"; long size = 0;
        try (android.database.Cursor c = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) { if (c.getString(0) != null) n = c.getString(0); size = c.getLong(1); }
        }
        if (n.toLowerCase().endsWith(".litertlm") || n.toLowerCase().endsWith(".task")) { js("Q.toast('זה קובץ LiteRT. קיו עובד כרגע רק עם GGUF.')"); return; }
        if (!n.toLowerCase().endsWith(".gguf")) { js("Q.toast('צריך קובץ שמסתיים ב-gguf')"); return; }
        final String name = n; final long sz = size;
        importing(name, sz, () -> { adopt(bring(() -> getContentResolver().openInputStream(u), name, sz)); return null; });
    }
    /** Registers an imported file. A vision file joins the models it fits. */
    void adopt(File f) throws Exception {
        JSONObject use = Library.register(new File(getFilesDir(), "local"), f);
        if (use != null) { Core.useLocal(use.getString("path"), use.optString("eyes"), use.getString("name")); js("Q.imported(" + JSONObject.quote(use.getString("name")) + "," + !use.optString("eyes").isEmpty() + ")"); }
        else js("Q.toast('קובץ הראייה יובא וחובר למודל')");
    }

    class Bridge {
        @JavascriptInterface public String state() {
            try {
                String tier = Core.tier();
                Models m = Core.models;
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                getSystemService(ActivityManager.class).getMemoryInfo(mi);
                return new JSONObject().put("ready", m.ready(tier) || !Core.pref("engineUrl", "").isEmpty() || Engine.pair() != null).put("link", linkState()).put("tier", tier).put("model", Models.title(tier)).put("have", haveTiers()).put("ram", Math.round(mi.totalMem / 1e9))
                    .put("dl", new JSONObject().put("on", m.running).put("phase", m.phase).put("done", m.running ? m.done.get() : m.have(tier)).put("total", m.running ? m.total : m.need(tier)).put("speed", m.speed).put("error", m.error))
                    .put("free", m.dir.getUsableSpace() / 50000000L * 50000000L).put("engine", Core.engine.state.name()).put("prep", Core.engine.percent()).put("engineError", Core.engine.error).put("busy", Core.busy).put("status", Core.status)
                    .put("runChat", Core.running == null ? "" : Core.running.optString("id")).put("tps", Core.tps).put("used", Core.ctxUsed)
                    .put("perms", perms()).put("auto", Core.flag("auto", false)).put("speak", Core.flag("speak", false)).put("ideas", Core.flag("ideas", true)).put("level", Core.pref("level", "auto")).put("way", Core.pref(Engine.tuned(Core.tier()), "")).put("pics", !Artist.bin().isFile() ? "" : Artist.ready() ? "on" : Artist.fetching ? "now" : "off").put("picsAt", Artist.fetching ? Artist.percent() : 0).put("about", Core.pref("about", "")).put("tone", Core.pref("tone", "")).put("wayNote", Core.pref("way_note", "")).put("canGpu", Core.engine.graphics() || Core.engine.kernels()).put("boost", Models.boost().isEmpty() ? "" : Core.models.file(Models.boost()).isFile() || Core.models.helper("local") != null ? "on" : Core.models.boosting ? "now" : "wifi").put("gpu", Core.flag("gpu", true)).put("boostMb", Models.boost().isEmpty() ? 0 : Math.round(Models.size(Models.boost()) / 1e6)).put("slow", tier.equals("local") && Models.gguf(tier) && Models.slow()).put("xGet", m.running ? "" : Core.pref("xfiles", "")).put("duo", Duo.other() != null).put("second", tier.equals("local") && !Models.gguf(tier))
                    .put("mode", Core.pref("mode", "fast")).put("ctx", "" + Engine.ctx(Core.tier())).put("plan", Engine.plan().say()).put("threads", Core.pref("threads", "0")).put("idle", Core.pref("idle", "20")).put("engineUrl", Core.pref("engineUrl", ""))
                    .put("setup", Core.flag("setup", false)).put("memory", Core.list("memory")).put("autos", Core.list("autos")).put("mcp", mcpSafe()).put("version", BuildConfig.VERSION_NAME).put("lite", BuildConfig.LITE).put("feed", Core.list("feed")).put("apps", Core.list("apps")).put("fresh", Core.flag("fresh", false)).put("mine", Core.list("mine")).put("hubApps", Core.list("hubApps")).put("hub", Hub.server() != null).put("localPath", Core.pref("localPath", "")).put("mail", new JSONObject().put("user", Post.conf().optString("user")).put("send", Post.conf().optBoolean("send"))).put("imp", new JSONObject().put("name", impName).put("done", impDone).put("total", impTotal))
                    .put("pending", Core.pending == null ? JSONObject.NULL : Core.pending).toString();
            } catch (JSONException e) { return "{}"; }
        }
        JSONArray haveTiers() { JSONArray a = new JSONArray(); for (String t : new String[]{"G5", "G4", "G2", "S4", "S2", "M", "L"}) if (Core.models.ready(t)) a.put(t); return a; }
        JSONArray mcpSafe() throws JSONException { // the page never needs the keys
            JSONArray a = Core.list("mcp");
            for (int i = 0; i < a.length(); i++) { a.getJSONObject(i).put("hasKey", !a.getJSONObject(i).optString("token").isEmpty()); for (String k : new String[]{"token", "session", "refresh", "clientSecret", "clientId", "tokenUrl"}) a.getJSONObject(i).remove(k); }
            return a;
        }
        @JavascriptInterface public String chat() { JSONObject c = Core.chat; synchronized (c) { return new JSONObject(Map.of("id", c.optString("id"), "title", c.optString("title"), "project", c.optString("project"), "projectName", Project.ok(c.optString("project")) ? Project.meta(c.optString("project")).optString("name") : "", "view", c.optJSONArray("view"))).toString(); } }
        @JavascriptInterface public String chats() { return Core.chats().toString(); }
        @JavascriptInterface public void open(String id) { Core.open(id); }
        @JavascriptInterface public void fresh() { Core.chat = Core.fresh(); }
        @JavascriptInterface public void drop(String id) { if (id.matches("[a-z0-9]+")) new File(Core.dir(), id + ".json").delete(); if (Core.chat.optString("id").equals(id)) Core.chat = Core.fresh(); }
        @JavascriptInterface public void send(String t, String images, String effort) {
            List<String> l = new ArrayList<>();
            try { JSONArray a = new JSONArray(images); for (int i = 0; i < a.length(); i++) l.add(a.getString(i)); } catch (JSONException ignored) {}
            Core.send(t, l, effort);
        }
        @JavascriptInterface public void stop() { Core.stopAll(); }
        @JavascriptInterface public void approve(boolean y) { Core.answerApproval(y); }
        @JavascriptInterface public void answer(String s) { Core.answerQuestion(s); }
        @JavascriptInterface public void pick() { runOnUiThread(() -> startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 7)); }
        @JavascriptInterface public void listen() { runOnUiThread(MainActivity.this::listen); }
        @JavascriptInterface public void hush() { runOnUiThread(() -> { if (ear != null) ear.stopListening(); if (mouth != null) mouth.stop(); }); }
        @JavascriptInterface public void speak(String t) { runOnUiThread(() -> MainActivity.this.speak(t)); }
        @JavascriptInterface public void grant(String id) { runOnUiThread(() -> MainActivity.this.grant(id)); }
        @JavascriptInterface public void download() { if (!Core.models.running) Core.download(); }
        @JavascriptInterface public void pause() { Core.models.stop = true; }
        /** Looks for model files on the phone and pairs each with its vision file. */
        @JavascriptInterface public void scan() {
            if (!Environment.isExternalStorageManager()) { js("Q.found(null)"); return; }
            new Thread(() -> {
                JSONArray o = new JSONArray();
                try {
                    List<Library.Meta> all = Library.scan(new File(getFilesDir(), "local"));
                    for (Library.Meta m : all) if (m.kind.equals("llm")) {
                        Library.Meta e = Library.pair(m, all, "mmproj");
                        o.put(new JSONObject().put("path", m.path).put("name", m.name).put("file", m.file).put("gb", m.bytes / 1e9).put("eyes", e == null ? "" : e.path));
                    }
                } catch (Exception ignored) {}
                js("Q.found(" + o + ")");
            }).start();
        }
        @JavascriptInterface public void useLocal(String path, String eyes, String name) {
            if (Core.models.running || Core.busy) return;
            Library.Meta m = Library.read(new File(path));
            if (m == null || !m.kind.equals("llm")) { js("Q.toast('זה לא קובץ מודל תקין')"); return; }
            Core.useLocal(path, eyes, name);
        }
        @JavascriptInterface public void hfSearch(String q) { new Thread(() -> { try { js("Q.hf(" + Hugging.search(q) + ")"); } catch (Exception e) { js("Q.hf(null," + JSONObject.quote(String.valueOf(e.getMessage())) + ")"); } }).start(); }
        @JavascriptInterface public void hfPick(String repo) { new Thread(() -> { try { ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo(); getSystemService(ActivityManager.class).getMemoryInfo(mi); js("Q.hfPick(" + Hugging.pick(repo, mi.totalMem) + ")"); } catch (Exception e) { js("Q.hfPick(null," + JSONObject.quote(String.valueOf(e.getMessage())) + ")"); } }).start(); }
        @JavascriptInterface public void hfGet(String p) { try { Hugging.want(new JSONObject(p)); Hugging.fetch(); } catch (JSONException ignored) {} }
        @JavascriptInterface public void hfGo() { Hugging.fetch(); }
        /** Brings a found model, with its vision file, into the app. */
        @JavascriptInterface public void importLocal(String path, String eyes) {
            File m = new File(path), e = new File(eyes.isEmpty() ? "/none" : eyes);
            boolean has = e.isFile();
            importing(m.getName(), m.length() + (has ? e.length() : 0), () -> {
                if (has) bring(() -> new FileInputStream(e), "mmproj-" + m.getName().replaceAll("(?i)\\.gguf$", "") + ".gguf", e.length());
                adopt(bring(() -> new FileInputStream(m), m.getName(), m.length()));
                return null;
            });
        }
        @JavascriptInterface public void importStop() { impStop = true; }
        @JavascriptInterface public void dropMine(String path) {
            File f = new File(path);
            if (Core.busy || !f.getParentFile().equals(new File(getFilesDir(), "local"))) return;
            new Thread(() -> {
                if (Core.pref("localPath", "").equals(path)) { Core.engine.kill(); Core.prefs.edit().remove("localPath").remove("tier").apply(); }
                JSONArray a = Core.list("mine"), k = new JSONArray();
                String eyes = "";
                for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optString("path").equals(path)) eyes = a.optJSONObject(i).optString("eyes"); else k.put(a.opt(i));
                if (!eyes.isEmpty() && !k.toString().contains(new File(eyes).getName()) && new File(eyes).getParentFile().equals(f.getParentFile())) new File(eyes).delete();
                f.delete();
                Core.saveList("mine", k);
            }).start();
        }
        @JavascriptInterface public String acts() { return Core.list("acts").toString(); }
        @JavascriptInterface public void mailAdd(String user, String pass, boolean send) {
            new Thread(() -> {
                try { Post.connect(user, pass, send); Core.mailFlag(); js("Q.mcp(true,'')"); }
                catch (Exception e) { js("Q.mcp(false," + JSONObject.quote(String.valueOf(e.getMessage())) + ")"); }
            }).start();
        }
        @JavascriptInterface public void mailSend(boolean on) { try { Core.setPref("mail", Post.conf().put("send", on).toString()); } catch (JSONException ignored) {} Core.changed(); }
        @JavascriptInterface public void mailDrop() { Core.prefs.edit().remove("mail").apply(); Core.mailFlag(); Core.changed(); }
        @JavascriptInterface public void mcpRead(int i, boolean ro) { JSONArray a = Core.list("mcp"); try { a.getJSONObject(i).put("readOnly", ro); } catch (JSONException ignored) {} Core.saveList("mcp", a); }
        @JavascriptInterface public void pickModel() { runOnUiThread(() -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), 8)); }
        @JavascriptInterface public void wipe() { if (!Core.models.running && !Core.busy) new Thread(() -> { Core.engine.kill(); Core.models.delete(Core.tier()); Core.changed(); }).start(); }
        @JavascriptInterface public void set(String k, String v) {
            if (!k.matches("tier|mode|ctx|threads|idle|engineUrl|level|about|tone") || (k.matches("ctx|threads|idle") && !v.matches("\\d{1,6}"))) return;
            if (k.equals("tier") && (!v.matches("M|L|S2|S4|G5|G4|G2") || Core.models.running || Core.busy)) return;
            if (k.equals("level") && !v.matches("low|medium|high|max|duo")) return;
            Core.setPref(k, v);
            if (!k.matches("idle|level|about|tone") && !Core.busy) new Thread(() -> { Core.engine.kill(); Core.changed(); }).start(); // takes effect on the next load
            Core.changed();
        }
        @JavascriptInterface public void flag(String k, boolean v) {
            if (!k.matches("auto|speak|gpu|setup|fresh|ideas")) return;
            Core.setFlag(k, v);
            if (k.equals("gpu") && !Core.busy) new Thread(Core.engine::kill).start();
            Core.changed();
        }
        @JavascriptInterface public void forget(int i) { JSONArray m = Core.list("memory"); m.remove(i); Core.saveList("memory", m); }
        @JavascriptInterface public String autoSave(String j) { try { Sched.add(getApplicationContext(), new JSONObject(j)); return ""; } catch (Exception e) { return "חסרה שעה תקינה או הוראה"; } }
        @JavascriptInterface public void autoDel(int id) { Sched.remove(getApplicationContext(), id); }
        @JavascriptInterface public void autoOn(int id, boolean on) { Sched.toggle(getApplicationContext(), id, on); }
        @JavascriptInterface public void autoRun(int id) { JSONArray a = Core.list("autos"); for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optInt("id") == id) Core.unattended(a.optJSONObject(i), null); }
        /** token, or a client id and secret, are optional: without them the user signs in in the browser. */
        @JavascriptInterface public void mcpAdd(String name, String url, String token, String clientId, String clientSecret) {
            CoreService.start(MainActivity.this); // Android would freeze the app while the browser is in front
            new Thread(() -> {
                try {
                    JSONObject s = new JSONObject().put("name", name.trim()).put("url", url.trim()).put("token", token.trim()).put("clientId", clientId.trim()).put("clientSecret", clientSecret.trim()).put("on", true);
                    try { Mcp.connect(s); }
                    catch (Login.Needed n) {
                        if (!token.trim().isEmpty()) throw new IOException("המפתח לא התקבל. בדוק שהעתקת אותו במלואו.");
                        js("Q.wait()");
                        Login.run(s, n, u -> runOnUiThread(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception e) { Login.cancel(); } }));
                        Mcp.connect(s);
                    }
                    synchronized (Core.class) {
                        JSONArray a = Core.list("mcp"), k = new JSONArray();
                        for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).optString("name").equalsIgnoreCase(name.trim())) k.put(a.get(i));
                        Core.saveList("mcp", k.put(s));
                    }
                    js("Q.mcp(true,'')");
                } catch (Exception e) { js("Q.mcp(false," + JSONObject.quote(e instanceof JSONException ? "הכתובת לא ענתה כמו שירות MCP" : e instanceof java.net.UnknownHostException ? "אין חיבור לאינטרנט, או שהכתובת שגויה" : String.valueOf(e.getMessage())) + ")"); }
                finally { if (!Core.busy && !Core.models.running && Core.engine.state == Engine.S.OFF) CoreService.stop(MainActivity.this); }
            }).start();
        }
        /** One tap: signs in to the hub if needed, then opens the service's own sign-in page. */
        @JavascriptInterface public void hub(String slug, String name) {
            if (!slug.matches("[a-z0-9_]{1,60}")) return;
            CoreService.start(MainActivity.this);
            new Thread(() -> {
                try {
                    if (Hub.server() == null) {
                        js("Q.hubStep(1)");
                        JSONObject s = new JSONObject().put("name", Hub.NAME).put("url", Hub.URL).put("hub", true).put("on", true);
                        try { Mcp.connect(s); }
                        catch (Login.Needed n) {
                            Login.run(s, n, u -> runOnUiThread(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception e) { Login.cancel(); } }));
                            Mcp.connect(s);
                        }
                        synchronized (Core.class) { Core.saveList("mcp", Core.list("mcp").put(s)); }
                    }
                    String u = Hub.link(slug);
                    if (u != null) {
                        js("Q.hubStep(2)");
                        hubStop = false;
                        runOnUiThread(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception ignored) {} });
                        boolean ok = false;
                        for (int i = 0; i < 40 && !ok && !hubStop; i++) { // the user is in the browser; look now and then whether it is done
                            SystemClock.sleep(i < 2 ? 8000 : 7000);
                            try { ok = Hub.link(slug) == null; } catch (java.io.IOException ignored) {}
                        }
                        if (hubStop) return;
                        if (!ok) throw new IOException("הכניסה לא הושלמה. נסה שוב.");
                    }
                    Hub.remember(slug, name);
                    js("Q.hubDone(true," + JSONObject.quote(name) + ")");
                } catch (Exception e) { js("Q.hubDone(false," + JSONObject.quote(e instanceof java.net.UnknownHostException ? "אין חיבור לאינטרנט" : String.valueOf(e.getMessage())) + ")"); }
                finally { if (!Core.busy && !Core.models.running && Core.engine.state == Engine.S.OFF) CoreService.stop(MainActivity.this); }
            }).start();
        }
        volatile boolean hubStop;
        @JavascriptInterface public void hubCancel() { hubStop = true; Login.cancel(); }
        @JavascriptInterface public void hubDrop(String slug) { Hub.forget(slug); }
        @JavascriptInterface public void hubLeave() {
            JSONArray a = Core.list("mcp"), k = new JSONArray();
            for (int i = 0; i < a.length(); i++) if (!a.optJSONObject(i).optBoolean("hub")) k.put(a.opt(i));
            Core.saveList("mcp", k); Core.saveList("hubApps", new JSONArray()); Core.mailFlag();
        }
        @JavascriptInterface public void webShow() { if (Browser.w != null) MainActivity.this.web(true); else js("Q.toast('הדף כבר נסגר')"); }
        @JavascriptInterface public void webDone(boolean ok) { Browser.done(ok); }
        @JavascriptInterface public void webForget() { Browser.forget(); }
        @JavascriptInterface public void openFile(String uri, String mime) {
            if (!uri.startsWith("content://media/")) return;
            runOnUiThread(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); } catch (Exception e) { js("Q.toast('אין אפליקציה שפותחת את הקובץ')"); } });
        }
        @JavascriptInterface public String skills() { return Skills.all().toString(); }
        @JavascriptInterface public void skillOn(String n, boolean on) { Skills.toggle(n, on); }
        @JavascriptInterface public void skillDel(String n) { Skills.drop(n); }
        @JavascriptInterface public String skillSave(String n, String when, String text) { try { Skills.save(n.trim(), when.trim(), text.trim()); return ""; } catch (Exception e) { return "חסר שם או הוראות"; } }
        @JavascriptInterface public void skillGet(String url) { new Thread(() -> { try { js("Q.skill(" + Skills.fetch(url) + ")"); } catch (Exception e) { js("Q.toast(" + JSONObject.quote(e instanceof java.net.UnknownHostException ? "אין חיבור לאינטרנט" : String.valueOf(e.getMessage())) + ")"); } }).start(); }
        @JavascriptInterface public void mcpCancel() { Login.cancel(); }
        @JavascriptInterface public void mcpOn(int i, boolean on) { JSONArray a = Core.list("mcp"); try { a.getJSONObject(i).put("on", on); } catch (JSONException ignored) {} Core.saveList("mcp", a); }
        @JavascriptInterface public void mcpDel(int i) { JSONArray a = Core.list("mcp"); a.remove(i); Core.saveList("mcp", a); }
        @JavascriptInterface public void app(String id, String name) { runOnUiThread(() -> startActivity(new Intent(MainActivity.this, AppActivity.class).putExtra("app", id).putExtra("name", name))); }
        @JavascriptInterface public void appDel(String id) {
            if (!id.matches("a\\d+")) return;
            AppActivity.file(id).delete();
            JSONArray a = Core.list("apps"), k = new JSONArray();
            for (int i = 0; i < a.length(); i++) if (!a.optJSONObject(i).optString("id").equals(id)) k.put(a.opt(i));
            Core.saveList("apps", k);
        }
        @JavascriptInterface public void shareText(String t) { runOnUiThread(() -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null))); }
        @JavascriptInterface public void tick() { runOnUiThread(() -> w.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)); }
        @JavascriptInterface public void awake(boolean on) { runOnUiThread(() -> { if (on) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }); }
        @JavascriptInterface public void retune() { if (Core.busy) return; Core.engine.asked = true; Core.prefs.edit().remove(Engine.tuned(Core.tier())).apply(); new Thread(() -> { Core.engine.kill(); Core.warm(); }).start(); }
        // projects and code
        @JavascriptInterface public String projects() { return Project.all().toString(); }
        @JavascriptInterface public String project(String id) { try { return Project.ok(id) ? Project.one(id).toString() : "{}"; } catch (Exception e) { return "{}"; } }
        @JavascriptInterface public String projNew(String name) { try { return Project.create(name); } catch (Exception e) { return ""; } }
        @JavascriptInterface public void projSet(String id, String name, String about) { try { if (Project.ok(id)) Project.set(id, name, about); } catch (Exception ignored) {} }
        @JavascriptInterface public void projDel(String id) { Project.delete(id); }
        @JavascriptInterface public void projChat(String id) { if (!Project.ok(id)) return; Core.chat = Core.fresh(); try { Core.chat.put("project", id); } catch (JSONException ignored) {} }
        @JavascriptInterface public void projDoc(String id) { docFor = Project.ok(id) ? id : ""; if (!docFor.isEmpty()) openDoc(); }
        @JavascriptInterface public void projDocDel(String id, String name) { if (Project.ok(id) && !name.contains("/") && !name.contains("..")) new File(Project.docs(id), name).delete(); }
        @JavascriptInterface public String projFile(String id, String path) { try { return Project.ok(id) ? Core.slurp(Project.file(id, path)) : ""; } catch (Exception e) { return ""; } }
        @JavascriptInterface public String projSave(String id, String path, String text) { try { if (Project.ok(id)) Project.write(id, path, text); return ""; } catch (Exception e) { return "שם הקובץ לא תקין"; } }
        @JavascriptInterface public void projFileDel(String id, String path) { try { if (Project.ok(id)) Project.file(id, path).delete(); } catch (Exception ignored) {} }
        @JavascriptInterface public String projUndo(String id) { try { return Project.undo(id); } catch (Exception e) { return ""; } }
        @JavascriptInterface public void projZip(String id) { new Thread(() -> { try { js("Q.toast(" + JSONObject.quote("נשמר בהורדות: " + Project.zip(id)) + ")"); } catch (Exception e) { js("Q.toast('לא הצלחתי לייצא')"); } }).start(); }
        @JavascriptInterface public void projTest(String id) { if (Core.busy) return; new Thread(() -> { String r; try { r = Project.test(id); } catch (Exception e) { r = String.valueOf(e.getMessage()); } js("Q.tested(" + JSONObject.quote(r) + ")"); }).start(); }
        private volatile java.util.concurrent.CompletableFuture<Boolean> sameNumber;
        /** The computer that the phone is paired with, without its key. */
        private Object linkState() { try { String t = Core.pref("pc", ""); if (t.isEmpty()) return JSONObject.NULL; return new JSONObject().put("name", new JSONObject(t).optString("name")).put("on", Core.flag("pcOn", true)).put("up", Core.engine.far()).put("card", Core.engine.farCard()).put("way", new JSONObject(t).optString("via").equals("web") ? Link.road.way : "home").put("why", Core.pref("pcWhy", "")).put("tps", Core.pref("pcTps", "")); } catch (JSONException e) { return JSONObject.NULL; } }
        private void linkSay(JSONObject o) { js("Q.link(" + o + ")"); }
        @JavascriptInterface public void linkFind() { new Thread(() -> { try { linkSay(new JSONObject().put("found", Link.search(2500))); } catch (JSONException ignored) {} }).start(); }
        @JavascriptInterface public void linkGo(String host) { new Thread(() -> { try {
            JSONObject r = Link.meet(host.trim(), android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL, (name, number) -> { sameNumber = new java.util.concurrent.CompletableFuture<>(); try { linkSay(new JSONObject().put("ask", number).put("name", name)); return sameNumber.get(110, java.util.concurrent.TimeUnit.SECONDS); } catch (Exception e) { return false; } });
            Core.setPref("pc", r.toString()); Core.setFlag("pcOn", true); linkSay(new JSONObject().put("done", r.optString("name"))); if (!Core.busy) { Core.engine.kill(); Core.changed(); Core.warm(); }
        } catch (Exception e) { try { linkSay(new JSONObject().put("error", e instanceof java.net.ConnectException || e instanceof java.net.SocketTimeoutException ? "המחשב לא עונה. לבדוק שקיו פתוח בו, ושחומת האש של Windows מאשרת אותו." : String.valueOf(e.getMessage()))); } catch (JSONException ignored) {} } }).start(); }
        /** Reads the code on the computer's screen with the phone's own scanner; no camera permission is needed. */
        @JavascriptInterface public void linkScan() { runOnUiThread(() -> { try { Cut.scan(MainActivity.this, t -> { if (t == null) return; if (t.startsWith("no scanner")) js("Q.toast('הסורק עוד לא מוכן. אפשר לסרוק עם המצלמה הרגילה')"); else linkCode(t); }); } catch (Throwable e) { js("Q.toast('הסורק לא נפתח. אפשר לסרוק עם המצלמה הרגילה')"); } }); }
        /** The same code from a picture: when somebody else stands at the computer and sends it. */
        @JavascriptInterface public void linkPic() { runOnUiThread(() -> startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 12)); }
        /** Qiu of the computer itself, with everything it has there. */
        @JavascriptInterface public void linkOpenPc() { runOnUiThread(() -> startActivity(new Intent(MainActivity.this, PcActivity.class))); }
        @JavascriptInterface public void linkCode(String text) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("qiu://link\\?n=([0-9a-f]{64})&k=([0-9a-f]{64})").matcher(text.trim()); boolean ok = m.matches(); new Thread(() -> { try {
            if (!ok) throw new java.io.IOException("זה לא הקוד של קיו. הקוד נמצא במחשב, בתפריט, תחת \"לחבר טלפון\"."); linkSay(new JSONObject().put("joining", true)); JSONObject r = Link.scan(m.group(1), m.group(2), android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL);
            Core.setPref("pc", r.toString()); Core.setFlag("pcOn", true); linkSay(new JSONObject().put("done", r.optString("name"))); if (!Core.busy) { Core.engine.kill(); Core.changed(); Core.warm(); }
        } catch (Exception e) { try { linkSay(new JSONObject().put("error", String.valueOf(e.getMessage()))); } catch (JSONException ignored) {} } }).start(); }
        @JavascriptInterface public void linkSame(boolean yes) { java.util.concurrent.CompletableFuture<Boolean> f = sameNumber; if (f != null) f.complete(yes); }
        @JavascriptInterface public void linkUse(boolean on) { Core.setFlag("pcOn", on); if (!Core.busy) new Thread(() -> { Core.engine.kill(); Core.changed(); Core.warm(); }).start(); }
        @JavascriptInterface public void linkOff() { String t = Core.pref("pc", ""); Core.setPref("pc", ""); new Thread(() -> { try { Link.say(new JSONObject(t), "bye", 1500, 4000); } catch (Exception ignored) {} if (!Core.busy) { Core.engine.kill(); Core.changed(); Core.warm(); } }).start(); }
        @JavascriptInterface public String problems() { return new JSONArray(Problems.all()).toString(); }
        @JavascriptInterface public void problemsClear() { Problems.clear(); }
        /** Both files go to the downloads, where they can be opened, sent or used for training. */
        @JavascriptInterface public void problemsFile() { new Thread(() -> { try { for (String[] f : new String[][]{{"הבעיות של קיו.md", Problems.readable()}, {"אימון.jsonl", Problems.training()}}) { ContentValues v = new ContentValues(); v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, f[0]); v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain"); v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/Qiu"); android.net.Uri u = getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v); try (java.io.OutputStream o = getContentResolver().openOutputStream(u)) { o.write(f[1].getBytes(java.nio.charset.StandardCharsets.UTF_8)); } } js("Q.toast('נשמר בהורדות, בתיקייה Qiu')"); } catch (Exception e) { js("Q.toast('לא הצלחתי לשמור')"); } }).start(); }
        @JavascriptInterface public String lessons() { return Learn.rules().toString(); }
        @JavascriptInterface public void lessonDel(int id) { Learn.drop(id); }
        @JavascriptInterface public void pickDoc() { docFor = ""; openDoc(); }
        private void openDoc() { runOnUiThread(() -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "text/*", "application/json", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.openxmlformats-officedocument.presentationml.presentation"}).addCategory(Intent.CATEGORY_OPENABLE), 11)); }
        @JavascriptInterface public void docDrop() { Docs.name = ""; Docs.text = ""; }
        @JavascriptInterface public void pictures() { if (!Artist.ready() && !Artist.fetching && !Core.models.running) new Thread(() -> { try { Artist.fetch(); js("Q.toast('יצירת תמונות מוכנה')"); } catch (Exception e) { js("Q.toast(" + JSONObject.quote(Web.cut(Artist.trouble, 90)) + ")"); } Core.changed(); }).start(); }
        @JavascriptInterface public void picturesDrop() { Core.models.wipe(Models.SDX); Core.changed(); }
        @JavascriptInterface public void name(String id, String t) { Core.edit(id, "title", t); }
        @JavascriptInterface public void pin(String id, boolean on) { Core.edit(id, "pin", on); }
        @JavascriptInterface public void quiet() { Core.chat = Core.fresh(); try { Core.chat.put("quiet", true); } catch (JSONException ignored) {} }
        @JavascriptInterface public void wake() { Core.warm(); }
        @JavascriptInterface public void boost() { Core.models.fetchBoost(() -> { if (!Core.busy) Core.engine.kill(); Core.changed(); Core.warm(); }); Core.changed(); }
        /** Conversations that contain the words. */
        @JavascriptInterface public String seek(String q) { return Core.seek(q).toString(); }
        @JavascriptInterface public void copy(String t) { runOnUiThread(() -> getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Qiu", t))); }
        @JavascriptInterface public void link(String u) { if (u.matches("(?i)^https?://.*")) runOnUiThread(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception ignored) {} }); }
        @JavascriptInterface public String log() { return Core.engine.tail(120); }
    }
}
