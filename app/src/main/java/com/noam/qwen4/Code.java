package com.noam.qwen4;

import android.annotation.SuppressLint;
import android.graphics.*;
import android.webkit.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Runs code that the model writes for whatever has no ready tool. The page it runs in has no network, no files and no phone;
 * everything goes through one gate that calls the same tools under the same approvals.
 */
final class Code {
    private static String lib;
    static final class Gate {
        final CompletableFuture<String> end = new CompletableFuture<>();
        final ExecutorService ex = Executors.newSingleThreadExecutor(); // one thing at a time, also when the code asks for several
        volatile WebView w;
        volatile boolean closed;
        volatile long touched = System.currentTimeMillis();
        @JavascriptInterface public void post(int id, String kind, String json) {
            touched = System.currentTimeMillis();
            if (closed) return;
            if (id == 0) { try { String t = new JSONObject(json).optString("text"); end.complete(kind.equals("done") ? (t.isEmpty() ? "(it ran and printed nothing. Use print to see values, show to show a picture)" : t) : (t.contains("Error: ") ? t.replaceFirst("(?s)^(.*?)(Error: [^\\n]*)$", "$2\\n$1") : "Error: " + t)); } catch (JSONException e) { end.complete("Error: " + e.getMessage()); } return; }
            ex.submit(() -> {
                boolean ok = true; String r;
                try { r = serve(kind, new JSONObject(json)); } catch (Throwable e) { ok = false; r = e.getMessage() == null ? e.toString() : e.getMessage(); }
                touched = System.currentTimeMillis();
                String js = "__answer(" + id + "," + ok + "," + JSONObject.quote(r) + ")";
                Core.main.post(() -> { if (w != null && !closed) w.evaluateJavascript(js, null); });
            });
        }
    }
    static String serve(String kind, JSONObject a) throws Exception {
        switch (kind) {
            case "picture": return Eye.jpeg(Picture.get(a.optString("name"), 2000), 2000);
            case "cut": { Bitmap b = image(a.getString("image")); JSONArray x = a.optJSONArray("box"); float[] v = null; if (x != null) { v = new float[4]; for (int i = 0; i < 4; i++) v[i] = (float) x.getDouble(i); } Bitmap o = Cut.out(b, v); if (o == null) throw new Exception("no outline"); ByteArrayOutputStream s = new ByteArrayOutputStream(); o.compress(Bitmap.CompressFormat.PNG, 100, s); return "data:image/png;base64," + android.util.Base64.encodeToString(s.toByteArray(), android.util.Base64.NO_WRAP); }
            case "find": { JSONArray o = new JSONArray(); Bitmap b = image(a.getString("image")); List<float[]> exact = Cut.face(b, a.getString("what")); if (exact != null) { for (float[] v : exact) o.put(new JSONArray(Arrays.asList(v[0], v[1], v[2], v[3]))); return o.toString(); } for (float[] v : Finder.find(Core.llm, z -> Picture.part(b, z), a.getString("what"))) o.put(new JSONArray(Arrays.asList(v[0], v[1], v[2], v[3]))); return o.toString(); }
            case "show": { Bitmap b = image(a.getString("image")); Picture.save(b); if (canSee()) seen = Eye.jpeg(b, 768); } return "Shown to the user and saved in the gallery.";
            case "look": if (!canSee()) throw new Exception("this model cannot see pictures; use find instead"); peek = a.getString("image"); return "Only you see this. The numbers on the edges are pixels of the picture: use them as x and y.";
            case "save": return a.has("image") ? Picture.save(image(a.getString("image"))).text : PhoneTools.download(a.getString("name"), a.getString("text"));
            case "tool": return Core.agent.inner(a.getString("name"), a.optJSONObject("args") == null ? new JSONObject() : a.getJSONObject("args"));
        }
        throw new Exception("unknown " + kind);
    }
    static boolean canSee() { return Core.engine.far() || Core.pref("engineUrl", "").isEmpty() && Core.models.eyes(Core.tier()).canRead(); }
    static Bitmap image(String url) { byte[] b = android.util.Base64.decode(url.substring(url.indexOf(',') + 1), 0); return BitmapFactory.decodeByteArray(b, 0, b.length).copy(Bitmap.Config.ARGB_8888, true); }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    static volatile String seen, peek;
    static Agent.Result look(String code) throws Exception {
        seen = peek = null;
        String t = run(code);
        if (seen == null && peek != null && !t.startsWith("Error")) return new Agent.Result(t, peek);
        return seen == null || t.startsWith("Error") ? new Agent.Result(t) : new Agent.Result(t + CHECK, seen);
    }
    static final String CHECK = "\n(This is the picture the user got. Compare it with the request. If something is missing, in the wrong place or not what was asked, fix the code and run it again. If it is right, answer.)";
    static String run(String code) throws Exception {
        if (code.trim().isEmpty()) throw new Exception("code is empty");
        if (lib == null) try (InputStream i = Core.c.getAssets().open("code.js")) { lib = Web.readAll(i, 100000); }
        Gate g = new Gate();
        Core.main.post(() -> {
            WebView w = g.w = new WebView(Core.c);
            WebSettings s = w.getSettings();
            s.setJavaScriptEnabled(true); s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setBlockNetworkLoads(true);
            w.addJavascriptInterface(g, "Gate");
            w.layout(0, 0, 1080, 1920);
            w.setWebViewClient(new WebViewClient() {
                boolean once;
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
                @Override public void onPageFinished(WebView v, String u) { if (once) return; once = true; v.evaluateJavascript("window.__post=function(i,k,j){Gate.post(i,k,j)};" + lib + ";__run(" + JSONObject.quote(code) + ")", null); }
                @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { g.end.complete("Error: the code used too much memory"); return true; }
            });
            w.loadDataWithBaseURL("https://code.qiu.invalid/", "<!doctype html><meta charset=utf-8><body></body>", "text/html", "utf-8", null);
        });
        try {
            long start = System.currentTimeMillis();
            while (true) {
                try { return g.end.get(1, TimeUnit.SECONDS); } catch (TimeoutException e) {
                    if (Core.stopping) throw new InterruptedException();
                    if (System.currentTimeMillis() - g.touched > 45000 && Core.approval == null && Core.question == null && Core.pending == null || System.currentTimeMillis() - start > 900000) return "Error: the code did not finish. Look for an endless loop or a missing await.";
                }
            }
        } finally { g.closed = true; g.ex.shutdownNow(); Core.main.post(() -> { if (g.w != null) { g.w.destroy(); g.w = null; } }); }
    }
}
