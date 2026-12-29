package com.noam.qwen4;

import android.annotation.SuppressLint;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import org.json.*;
import java.io.*;
import java.util.regex.Pattern;
import java.util.concurrent.*;

/**
 * Qiu's own browser. The model reads pages as numbered text and clicks and types in them; it needs no screen control.
 * The user can open the same page at any moment, for example to sign in, and the sign-in stays for next time.
 */
final class Browser {
    @SuppressLint("StaticFieldLeak") static WebView w; // lives with the app, not with one screen
    static MutableContextWrapper ctx;
    static volatile boolean loading, shown;
    static volatile String failed = "", said = "", saved = "";
    static volatile long acted;
    static volatile CompletableFuture<Boolean> hand;
    static String script;
    static ViewGroup stage;

    @SuppressLint({"SetJavaScriptEnabled", "SourceLockedOrientationActivity"})
    static void make() { // main thread
        if (w != null) return;
        ctx = new MutableContextWrapper(Core.c);
        w = new WebView(ctx);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        s.setUseWideViewPort(true); s.setLoadWithOverviewMode(true); s.setBuiltInZoomControls(true); s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(true); s.setSupportMultipleWindows(false); s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(true);
        w.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v, String u, Bitmap i) { loading = true; failed = ""; }
            @Override public void onPageFinished(WebView v, String u) { loading = false; CookieManager.getInstance().flush(); if (Core.ui != null) Core.ui.web(null); }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) { if (r.isForMainFrame()) { failed = String.valueOf(e.getDescription()); loading = false; } }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !String.valueOf(r.getUrl().getScheme()).matches("https?"); } // a site may not open apps
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return local(r.getUrl()) || ads(r.getUrl()) ? new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0])) : null; }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { drop(); return true; }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsAlert(WebView v, String u, String m, JsResult r) { said = m; r.confirm(); return true; }
            @Override public boolean onJsConfirm(WebView v, String u, String m, JsResult r) { said = "The page asked: " + m + " (answered no; the user can do this step in the browser)"; r.cancel(); return true; }
            @Override public boolean onJsPrompt(WebView v, String u, String m, String d, JsPromptResult r) { r.cancel(); return true; }
            @Override public boolean onJsBeforeUnload(WebView v, String u, String m, JsResult r) { r.confirm(); return true; }
            @Override public void onPermissionRequest(PermissionRequest r) { r.deny(); }
        });
        w.setDownloadListener((u, ua, cd, mime, len) -> { // only a file that was asked for just now
            if (!u.startsWith("https://") || (!shown && SystemClock.uptimeMillis() - acted > 15000)) return;
            String n = URLUtil.guessFileName(u, cd, mime);
            if (n.toLowerCase().matches(".*\\.(apk|apks|xapk|exe|jar|dex|sh)$")) { said = "Blocked a download of a program file: " + n; return; }
            try {
                android.app.DownloadManager.Request q = new android.app.DownloadManager.Request(Uri.parse(u)).setMimeType(mime).setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, n).addRequestHeader("User-Agent", ua);
                String ck = CookieManager.getInstance().getCookie(u);
                if (ck != null) q.addRequestHeader("Cookie", ck);
                Core.c.getSystemService(android.app.DownloadManager.class).enqueue(q);
                said = "Downloading " + n + " to Download/" + n;
            } catch (Exception e) { said = "The download failed: " + e.getMessage(); }
        });
        place();
    }
    static void drop() { WebView o = w; w = null; loading = false; if (o != null) { if (o.getParent() != null) ((ViewGroup) o.getParent()).removeView(o); o.destroy(); } }
    /** Under our own page while that is open, so that sites keep running as if they were looked at; loose otherwise. */
    static void place() {
        if (w == null) return;
        ViewGroup now = (ViewGroup) w.getParent();
        if (now != stage) {
            if (now != null) now.removeView(w);
            ctx.setBaseContext(stage == null ? Core.c : stage.getContext());
            if (stage != null) stage.addView(w, new ViewGroup.LayoutParams(-1, -1));
        }
        if (stage == null) {
            android.util.DisplayMetrics d = Core.c.getResources().getDisplayMetrics();
            int x = w.getWidth() > 0 ? w.getWidth() : d.widthPixels, y = w.getHeight() > 0 ? w.getHeight() : d.heightPixels * 85 / 100;
            w.measure(View.MeasureSpec.makeMeasureSpec(x, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(y, View.MeasureSpec.EXACTLY));
            w.layout(0, 0, x, y);
        }
        Core.main.removeCallbacks(sleep); Core.main.removeCallbacks(close);
        w.onResume();
    }
    private static final Runnable sleep = () -> { if (w != null && !shown && !Core.busy) w.onPause(); }, close = () -> { if (w != null && !shown && !Core.busy) { said = ""; drop(); } };
    /** After a task: sites full of moving ads must not keep the phone busy. The page stays open for a few minutes, and then its memory is returned too. */
    static void rest() {
        Core.main.removeCallbacks(sleep); Core.main.removeCallbacks(close);
        Core.main.postDelayed(sleep, 1500); Core.main.postDelayed(close, 240000);
    }
    private static final Pattern ADS = Pattern.compile("(^|\\.)(doubleclick\\.net|googlesyndication\\.com|googleadservices\\.com|google-analytics\\.com|adservice\\.google\\.[a-z.]+|facebook\\.net|taboola\\.com|outbrain\\.com|criteo\\.(com|net)|hotjar\\.com|clarity\\.ms|adnxs\\.com|amazon-adsystem\\.com|scorecardresearch\\.com|quantserve\\.com|moatads\\.com|pubmatic\\.com|rubiconproject\\.com|openx\\.net|smartadserver\\.com|tiktokcdn-analytics\\.com|analytics\\.tiktok\\.com|fullstory\\.com|mixpanel\\.com|segment\\.(io|com)|newrelic\\.com|nr-data\\.net|yandex\\.ru)$");
    /** Ads and trackers: without them a page is ready much sooner. */
    static boolean ads(Uri u) { return ADS.matcher(String.valueOf(u.getHost()).toLowerCase()).find(); }
    static boolean local(Uri u) {
        String h = String.valueOf(u.getHost()).toLowerCase();
        return h.equals("localhost") || h.endsWith(".localhost") || h.endsWith(".local") || h.startsWith("[")
            || h.matches("(127|10|0)(\\.\\d+){3}|192\\.168\\.\\d+\\.\\d+|169\\.254\\.\\d+\\.\\d+|172\\.(1[6-9]|2\\d|3[01])\\.\\d+\\.\\d+|\\d+|0x[0-9a-f]+");
    }

    static <T> T ui(Callable<T> f, int sec) throws Exception {
        CompletableFuture<T> r = new CompletableFuture<>();
        Core.main.post(() -> { try { r.complete(f.call()); } catch (Throwable e) { r.completeExceptionally(e); } });
        try { return r.get(sec, TimeUnit.SECONDS); } catch (ExecutionException e) { throw new Exception(String.valueOf(e.getCause().getMessage())); }
    }
    static JSONObject page(String op, JSONObject a) throws Exception {
        if (script == null) try (InputStream i = Core.c.getAssets().open("browse.js")) { script = Web.readAll(i, 200000).trim(); }
        CompletableFuture<String> f = new CompletableFuture<>();
        Core.main.post(() -> { if (w == null) f.complete("null"); else w.evaluateJavascript(script + "(" + JSONObject.quote(op) + "," + a + ")", f::complete); });
        String v;
        try { v = Core.unquote(f.get(9, TimeUnit.SECONDS)); } catch (TimeoutException e) { throw new Exception("the page does not respond. Open it again or try another site."); }
        if (v.isEmpty()) return new JSONObject();
        JSONObject j = new JSONObject(v);
        if (j.has("error")) throw new Exception(j.getString("error"));
        return j;
    }
    /** Waits until the page stops changing, not longer than needed. */
    static void settle(int max) throws Exception {
        long end = SystemClock.uptimeMillis() + max;
        String was = "";
        int still = 0;
        while (SystemClock.uptimeMillis() < end) {
            Thread.sleep(160);
            if (!failed.isEmpty()) return;
            JSONObject r;
            try { r = page("ready", new JSONObject()); } catch (Exception e) { continue; }
            String now = r.optString("n");
            if (r.optBoolean("wait")) { still = 0; was = now; continue; } // the page says that it is still loading
            boolean ready = !loading && r.optString("r").equals("complete") || r.optString("r").equals("interactive") && still >= 4;
            still = now.equals(was) && now.length() > 2 && !now.startsWith("0/") ? still + 1 : 0;
            was = now;
            if (still >= 2 && ready || still >= 9) return;
        }
    }

    static Agent.Result run(JSONObject a) throws Exception {
        String act = PhoneTools.str(a, "action"), text = a.isNull("text") ? "" : a.optString("text"), url = PhoneTools.str(a, "url");
        if (act.isEmpty()) act = url.isEmpty() ? "see" : "open";
        ui(() -> { make(); place(); return null; }, 8);
        acted = SystemClock.uptimeMillis(); said = "";
        if (act.matches("read|find|choose|look|see") && !url.isEmpty() && elsewhere(url, ui(() -> w.getUrl(), 5))) { JSONObject go = new JSONObject().put("action", "open").put("url", url); Agent.Result o = run(go); if (act.equals("see")) return o; }
        if (!act.equals("open") && !(act.equals("shot") && !url.isEmpty()) && ui(() -> w.getUrl() == null, 5)) throw new Exception("no page is open yet. Start with action open.");
        JSONObject id = new JSONObject().put("id", a.optInt("id")).put("text", text);
        String note = "";
        switch (act) {
            case "open": {
                if (url.isEmpty()) url = text.trim();
                if (url.isEmpty()) throw new Exception("url is missing");
                if (!url.matches("(?i)^https?://.*")) url = url.contains(".") && !url.contains(" ") ? "https://" + url : "https://duckduckgo.com/?q=" + Web.enc(url);
                Web.guard(new java.net.URL(url));
                final String u = url;
                loading = true; failed = "";
                Web.visit(u);
                ui(() -> { w.loadUrl(u); return null; }, 8);
                Thread.sleep(250);
                settle(14000);
                if (!failed.isEmpty()) { String x = failed; failed = ""; throw new Exception("the page did not open: " + x); }
                break;
            }
            case "click": {
                JSONObject p = page("aim", id);
                if (p.optInt("id") > 0) id.put("id", p.optInt("id"));
                String before = page("ready", id).optString("n");
                if (p.optBoolean("ok")) { touch((float) p.getDouble("x"), (float) p.getDouble("y")); Thread.sleep(220); }
                if (!loading) { JSONObject h = page("hit", id); if (h.has("hit") && !h.optBoolean("hit")) page("press", id); }
                Thread.sleep(150);
                settle(9000);
                for (int i = 0; i < 9 && !loading && page("ready", id).optString("n").equals(before); i++) Thread.sleep(200); // slow buttons
                settle(3000);
                break;
            }
            case "type": {
                JSONObject r = page("type", id);
                if (r.optBoolean("page")) { Thread.sleep(150); settle(5000); break; } // a choice often changes the rest of the form
                if (r.optInt("id") > 0) id.put("id", r.optInt("id"));
                if (!a.optBoolean("submit") && !r.optBoolean("go")) return new Agent.Result("Field " + a.optInt("id") + " now has: " + r.optString("now")); // short on purpose: several fields can be filled in one turn
                Thread.sleep(250);
                page("enter", id);
                Thread.sleep(300);
                settle(11000);
                break;
            }
            case "scroll": if (!page("scroll", id.put("text", text.isEmpty() ? "down" : text)).optBoolean("moved")) note = "(Already at the " + (text.equals("up") ? "top" : "end") + " of the page.)\n"; Thread.sleep(250); settle(2500); break;
            case "back": { boolean ok = ui(() -> { if (!w.canGoBack()) return false; w.goBack(); return true; }, 5); if (!ok) throw new Exception("there is no page to go back to"); Thread.sleep(300); settle(8000); break; }
            case "find": { String x = page("find", id).optString("x"); return new Agent.Result(x.isEmpty() ? "Not found on this page. Scroll, or look on another page." : x); }
            case "choose": return new Agent.Result(choose(id));
            case "read": { JSONObject r = page("read", id.put("all", true)); shot(); return new Agent.Result("Text of " + r.optString("t") + " (" + r.optString("u") + "):\n" + Research.focus(r.optString("x"), text, 5400)); }
            case "look": { Bitmap b = picture(); shot(); return new Agent.Result("Picture of the page.", Eye.jpeg(b, 900)); }
            case "shot": {
                if (!url.isEmpty() && elsewhere(url, ui(() -> w.getUrl(), 5))) run(new JSONObject().put("action", "open").put("url", url));
                Thread.sleep(700); // pictures on the page appear a moment after the words
                return Picture.save(picture(1440));
            }
            case "user": {
                if (!hand(text.isEmpty() ? "צריך אותך בדף הזה" : text)) throw new Exception("the user did not finish this step. Do not retry; tell them what is needed.");
                note = "(The user did their part.)\n"; settle(4000); break;
            }
        }
        return new Agent.Result(note + see());
    }
    static boolean elsewhere(String url, String now) {
        if (now == null) return true;
        String a = url.replaceFirst("(?i)^https?://", "").replaceFirst("^www\\.", "").replaceFirst("[#?].*$", "").replaceFirst("/$", ""), b = now.replaceFirst("(?i)^https?://", "").replaceFirst("^www\\.", "").replaceFirst("[#?].*$", "").replaceFirst("/$", "");
        return !a.equalsIgnoreCase(b);
    }
    /** Compares over all pages of a list, not only the one in front. */
    static String choose(JSONObject id) throws Exception {
        id.put("ask", Research.question);
        StringBuilder b = new StringBuilder();
        double top = 0; String best = null; int at = 0, n = 1;
        for (; n <= 5; n++) {
            JSONObject r = page("choose", id);
            JSONObject k = r.optJSONObject("best");
            if (k != null && (best == null || k.optDouble("k") < top)) { best = k.optString("t"); top = k.optDouble("k"); at = n; }
            int next = r.optInt("next");
            if (n > 1 || next > 0) b.append("Page ").append(n).append(" of the list:\n");
            b.append(r.optString("x")).append('\n');
            if (next == 0 || n == 5) break;
            JSONObject click = new JSONObject().put("action", "click").put("id", next);
            run(click);
        }
        if (n > 1 && best != null) b.append("BEST of all pages: ").append(best).append(" (page ").append(at).append(at == n ? ", open now)" : ", now page " + n + " is open; go back to it to press it)");
        shot();
        return b.toString().trim();
    }
    static String see() throws Exception {
        JSONObject r = page("snap", new JSONObject());
        shot();
        StringBuilder b = new StringBuilder();
        if (!said.isEmpty()) b.append(said).append('\n');
        b.append("Page: ").append(r.optString("t")).append("\n").append(Web.cut(r.optString("u"), 160)).append('\n').append(r.optString("x"));
        if (r.optString("x").trim().length() < 20) b.append("(almost empty. It may still be loading: action see. Or use action look.)");
        if (r.optBoolean("up")) b.append("\n(more above: scroll up)");
        if (r.optBoolean("more")) { b.append("\n(more below: scroll down, or find)"); try { b.append(Research.below(r.optString("x"), page("read", new JSONObject().put("all", true)).optString("x"))); } catch (Exception ignored) {} }
        if (r.optBoolean("secret")) b.append("\n(To sign in or pay: action user. The user fills it, then you go on.)");
        return b.toString();
    }
    static void touch(float x, float y) throws Exception {
        long t = SystemClock.uptimeMillis();
        ui(() -> { MotionEvent e = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0); e.setSource(InputDevice.SOURCE_TOUCHSCREEN); w.dispatchTouchEvent(e); e.recycle(); return null; }, 4);
        Thread.sleep(45);
        ui(() -> { MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0); e.setSource(InputDevice.SOURCE_TOUCHSCREEN); w.dispatchTouchEvent(e); e.recycle(); return null; }, 4);
    }
    static Bitmap picture() throws Exception { return picture(900); }
    static Bitmap picture(int wide) throws Exception {
        return ui(() -> {
            float s = Math.min(1f, (float) wide / Math.max(1, w.getWidth()));
            Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(w.getWidth() * s)), Math.max(1, Math.round(w.getHeight() * s)), Bitmap.Config.ARGB_8888);
            Canvas k = new Canvas(b);
            k.drawColor(Color.WHITE); k.scale(s, s); k.translate(-w.getScrollX(), -w.getScrollY());
            w.draw(k);
            return b;
        }, 8);
    }
    /** The card in the chat that shows what the browser sees. */
    static void shot() {
        try {
            Bitmap b = picture();
            String u = ui(() -> w.getUrl(), 4), t = ui(() -> w.getTitle(), 4);
            Core.webCard(Eye.jpeg(b, 420), Uri.parse(u).getHost(), t);
        } catch (Exception ignored) {}
    }

    static boolean hand(String why) throws Exception {
        CompletableFuture<Boolean> f = hand = new CompletableFuture<>();
        try {
            Core.pending = new JSONObject().put("hand", why);
            Core.emit("hand", new JSONObject().put("hand", why));
            if (Core.uiVisible && Core.ui != null) Core.ui.web(true); else Core.alert("קיו צריך אותך בדפדפן", why);
            return f.get(10, TimeUnit.MINUTES);
        } catch (TimeoutException e) { return false; }
        finally { hand = null; Core.pending = null; Core.emit("approved", new JSONObject()); if (Core.ui != null) Core.ui.web(false); Core.c.getSystemService(android.app.NotificationManager.class).cancel(3); }
    }
    static void done(boolean ok) { CompletableFuture<Boolean> f = hand; if (f != null) f.complete(ok); }

    /** For the approval rule: the words on what is about to be pressed. */
    static String target(JSONObject a) {
        String act = PhoneTools.str(a, "action");
        if (!act.matches("click|type")) return "";
        try {
            JSONObject l = page("label", new JSONObject().put("id", a.optInt("id")));
            if (act.equals("click")) return l.optString("label");
            return a.optBoolean("submit") && !l.optBoolean("search") ? "message " + l.optString("label") : "";
        } catch (Exception e) { return ""; }
    }
    static void forget() { Core.main.post(() -> { CookieManager.getInstance().removeAllCookies(null); WebStorage.getInstance().deleteAllData(); drop(); }); }
}
