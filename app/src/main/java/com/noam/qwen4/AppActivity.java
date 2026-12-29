package com.noam.qwen4;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.*;
import java.io.File;

/** Runs a small app that the model made. It gets no access to the phone or to Qiu itself. */
public class AppActivity extends Activity {
    WebView w;
    static File file(String id) { File d = new File(Core.c.getFilesDir(), "apps"); d.mkdirs(); return new File(d, id + ".html"); }

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String id = String.valueOf(getIntent().getStringExtra("app"));
        final boolean proj = Project.ok(id);
        if (!proj && (!id.matches("a\\d+") || !file(id).isFile())) { finish(); return; }
        w = new WebView(this);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setMediaPlaybackRequiresUserGesture(false);
        w.setWebChromeClient(new WebChromeClient());
        w.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return proj ? Project.serve(id, r.getUrl()) : null; }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (proj && String.valueOf(r.getUrl().getHost()).equals(id + ".qiu.invalid")) return false; // another page of the same project
                if (r.hasGesture() && String.valueOf(r.getUrl().getScheme()).startsWith("http")) try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (Exception ignored) {}
                return true;
            }
        });
        setTitle(getIntent().getStringExtra("name"));
        setContentView(w);
        if (proj) w.loadUrl("https://" + id + ".qiu.invalid/index.html");
        else w.loadDataWithBaseURL("https://" + id + ".qiu.invalid/", Core.slurp(file(id)), "text/html", "utf-8", null); // its own address, so each app keeps its own data
    }
    @Override protected void onPause() { super.onPause(); if (w != null) w.onPause(); }
    @Override protected void onResume() { super.onResume(); if (w != null) w.onResume(); }
    @Override protected void onDestroy() { if (w != null) w.destroy(); super.onDestroy(); }
}
