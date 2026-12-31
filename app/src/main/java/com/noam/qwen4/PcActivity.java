package com.noam.qwen4;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.webkit.*;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** The Qiu that runs on the user's computer, on the phone: the same window with its models, live game and diary, through the encrypted connection of the pairing. */
public class PcActivity extends Activity {
    private WebView w; private TextView say; private Button again; private Link.Door ui, pages; private ValueCallback<Uri[]> pick; private volatile boolean gone, joining; private volatile int at, two; private volatile boolean front; private final Set<String> asked = ConcurrentHashMap.newKeySet();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); FrameLayout f = new FrameLayout(this); f.setBackgroundColor(Color.parseColor("#0f1214")); f.setFitsSystemWindows(true); w = new WebView(this); w.setBackgroundColor(Color.parseColor("#0f1214")); w.setVisibility(View.INVISIBLE); f.addView(w, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setGravity(Gravity.CENTER); l.setPadding(60, 0, 60, 0); say = new TextView(this); say.setTextColor(Color.WHITE); say.setTextSize(18); say.setGravity(Gravity.CENTER); l.addView(say); again = new Button(this); again.setText("לנסות שוב"); again.setVisibility(View.GONE); again.setOnClickListener(v -> join()); l.addView(again, new LinearLayout.LayoutParams(-2, -2)); f.addView(l, new FrameLayout.LayoutParams(-1, -1)); setContentView(f);
        WebSettings s = w.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setMediaPlaybackRequiresUserGesture(false); s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { Uri u = r.getUrl(); if ("127.0.0.1".equals(u.getHost())) return false; if (r.hasGesture() && String.valueOf(u.getScheme()).matches("https?")) try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) {} return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return kept(r.getUrl()); }
            @Override public void onPageFinished(WebView v, String u) { if (!u.startsWith("http://127.0.0.1:" + at)) return; l.setVisibility(View.GONE); w.setVisibility(View.VISIBLE); }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) { if (r.isForMainFrame()) fail("החיבור למחשב נותק."); }
        });
        w.setWebChromeClient(new WebChromeClient() { @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> c, FileChooserParams p) { if (pick != null) pick.onReceiveValue(null); pick = c; try { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), 1); } catch (Exception e) { pick = null; return false; } return true; } });
        join();
    }
    /** The program files of the window stay on the phone, so they do not come over the network each time. A copy is used at once and compared with the computer behind it. */
    private WebResourceResponse kept(Uri u) {
        String p = String.valueOf(u.getPath()); int port = u.getPort(); if (!"127.0.0.1".equals(u.getHost())) return null; try {
            if (port == at && p.equals("/shim.js")) return answer("far.js", getAssets().open("far.js"));
            boolean mine = port == at && p.matches("/(fonts/)?[\\w-][\\w.-]*\\.(js|css|woff2?)") || port == two && p.matches("/(a\\d+/)?(three|kit|tools|stage|mend)\\.js"); if (!mine) return null;
            String name = p.replaceFirst("^/(a\\d+/)?", ""); File f = new File(store(), (port == at ? "u_" : "p_") + name.replace('/', '_')); if (!f.isFile() || f.length() == 0) { fetch(u, f); asked.add(f.getName()); } else if (asked.add(f.getName())) new Thread(() -> { try { fetch(u, f); } catch (IOException ignored) {} }).start(); return answer(name, new FileInputStream(f));
        } catch (IOException e) { return null; }
    }
    private File store() { File d = new File(getCacheDir(), "pcwindow"); d.mkdirs(); return d; }
    private void version(String v) { File m = new File(store(), "version"); String was = ""; try { if (m.isFile()) was = new String(Files.readAllBytes(m.toPath()), "UTF-8"); if (v.isEmpty() || v.equals(was)) return; File[] l = store().listFiles(); if (l != null) for (File f : l) f.delete(); Files.write(m.toPath(), v.getBytes("UTF-8")); } catch (IOException ignored) {} }
    private static WebResourceResponse answer(String n, InputStream i) { return new WebResourceResponse(n.endsWith(".css") ? "text/css" : n.endsWith(".js") ? "text/javascript" : "font/woff2", "utf-8", i); }
    private static void fetch(Uri u, File to) throws IOException { HttpURLConnection c = (HttpURLConnection) new URL(u.toString()).openConnection(); c.setConnectTimeout(4000); c.setReadTimeout(20000); File t = File.createTempFile("get", null, to.getParentFile()); try { if (c.getResponseCode() != 200) throw new IOException("" + c.getResponseCode()); long all = c.getContentLength(), n = 0; try (InputStream i = c.getInputStream(); OutputStream o = new FileOutputStream(t)) { byte[] b = new byte[65536]; int k; while ((k = i.read(b)) > 0) { o.write(b, 0, k); n += k; } } if (all >= 0 && n != all || !t.renameTo(to)) throw new IOException("cut"); } finally { t.delete(); c.disconnect(); } }
    /** While the window is in front a connection stands ready for the next press. */
    private final Runnable warm = new Runnable() { @Override public void run() { if (!front || gone) return; Link.Door d = ui; if (d != null) d.ready("ui"); w.postDelayed(this, 16000); } };
    @Override protected void onResume() { super.onResume(); front = true; w.onResume(); w.removeCallbacks(warm); w.postDelayed(warm, 16000); }
    @Override protected void onPause() { front = false; w.onPause(); super.onPause(); }
    private void fail(String t) { if (gone) return; w.setVisibility(View.INVISIBLE); ((View) say.getParent()).setVisibility(View.VISIBLE); say.setText(t); again.setVisibility(View.VISIBLE); }
    private void shut() { if (ui != null) ui.close(); if (pages != null) pages.close(); ui = pages = null; }
    private void join() {
        if (joining) return; joining = true; again.setVisibility(View.GONE); say.setText("מתחבר לקיו שבמחשב");
        new Thread(() -> { String bad = ""; try {
            JSONObject pc = Engine.pair(); if (pc == null) throw new Exception("הטלפון עוד לא מחובר למחשב."); JSONObject to = Link.reach(pc, 14000); if (to == null) throw new Exception("המחשב לא עונה. לבדוק שהוא דלוק, שקיו פתוח בו ושיש לו אינטרנט."); Core.setPref("pc", to.toString());
            JSONObject v; try { v = Link.say(to, "window", 3000, 15000); } catch (Exception e) { throw new Exception("במחשב פתוחה גרסה ישנה של קיו. צריך לסגור אותה שם ולפתוח שוב את Qiu.bat."); } if (v.has("error") || !v.has("ui")) throw new Exception("קיו שבמחשב לא פתח את החלון.");
            shut(); version(v.optString("v")); two = v.getInt("pages"); at = v.getInt("ui"); ui = new Link.Door(to, at, "ui"); ui.ready("ui"); pages = new Link.Door(to, v.getInt("pages"), "pages"); final String u = "http://127.0.0.1:" + at + "/?k=" + v.getString("key"); runOnUiThread(() -> { if (gone) shut(); else w.loadUrl(u); });
        } catch (java.net.BindException e) { bad = "החיבור עוד לא נסגר מהפעם הקודמת. לנסות שוב בעוד רגע."; } catch (Exception e) { bad = String.valueOf(e.getMessage()); } finally { joining = false; } if (!bad.isEmpty()) { final String t = bad; runOnUiThread(() -> fail(t)); } }).start();
    }
    @Override protected void onActivityResult(int r, int code, Intent d) { if (r != 1 || pick == null) return; Uri[] l = null; if (code == RESULT_OK && d != null) { if (d.getClipData() != null) { l = new Uri[d.getClipData().getItemCount()]; for (int i = 0; i < l.length; i++) l[i] = d.getClipData().getItemAt(i).getUri(); } else if (d.getData() != null) l = new Uri[]{d.getData()}; } pick.onReceiveValue(l); pick = null; }
    @Override public void onBackPressed() { if (w.getVisibility() != View.VISIBLE) { super.onBackPressed(); return; } w.evaluateJavascript("(function(){try{return window.farBack?farBack():false}catch(e){return false}})()", v -> { if (!"true".equals(v)) finish(); }); }
    @Override protected void onDestroy() { gone = true; shut(); w.destroy(); super.onDestroy(); }
}
