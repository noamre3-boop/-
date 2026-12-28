package com.noam.qwen4;

import android.content.*;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.View;
import android.webkit.*;
import org.json.*;
import java.io.*;
import java.util.concurrent.*;

/** Makes a PDF from a page the model wrote. Lines are not cut between sheets. */
final class Paper {
    static final int W = 794, H = 1123, M = 52, IN = H - 2 * M; // A4 at 96 dpi, margin
    static String run(String name, String html) throws Exception {
        if (name.isEmpty() || html.length() < 20) throw new Exception("name and html are needed");
        String n = name.replaceAll("[\\\\/:*?\"<>|]", " ").trim().replaceAll("(?i)\\.pdf$", "") + ".pdf";
        String dir = html.matches("(?s).*[\\u0590-\\u05ff].*") ? "rtl" : "ltr";
        String page = "<!doctype html><html dir=" + dir + "><meta charset=utf-8><meta name=viewport content='width=" + W + "'><style>html,body{margin:0;background:#fff;color:#111}body{padding:0 " + M + "px;font:16px/1.5 sans-serif;width:" + (W - 2 * M) + "px;overflow-wrap:anywhere}"
            + "table{border-collapse:collapse;width:100%}td,th{border:1px solid #bbb;padding:6px 8px;text-align:start}h1{font-size:28px;line-height:1.2}h2{font-size:21px}img{max-width:100%}</style><body>" + html.replaceAll("(?is)</?(html|head|body|!doctype)[^>]*>", "") + "</body></html>";
        // moves whatever would be cut to the next sheet, then says how many sheets there are
        String fix = "(function(){var P=" + IN + ",l=document.querySelectorAll('p,li,h1,h2,h3,h4,tr,img,pre,blockquote,svg');for(var i=0;i<l.length;i++){var e=l[i],r=e.getBoundingClientRect(),t=r.top+scrollY,b=r.bottom+scrollY,k=Math.ceil((t+1)/P)*P;if(r.height>0&&r.height<P*.8&&b>k&&t<k){var g=k-t;if(e.tagName=='TR'){var x=document.createElement('tr');x.innerHTML='<td colspan=30 style=\"border:0;padding:0;height:'+g+'px\"></td>';e.parentNode.insertBefore(x,e)}else e.style.marginTop=(parseFloat(getComputedStyle(e).marginTop)||0)+g+'px'}}"
            + "var h=document.body.getBoundingClientRect().height,n=Math.max(1,Math.ceil(h/P));document.body.style.minHeight=n*P+'px';return n})()";
        CompletableFuture<PdfDocument> f = new CompletableFuture<>();
        WebView[] hold = new WebView[1];
        Core.main.post(() -> {
            WebView w = hold[0] = Core.web();
            w.getSettings().setBlockNetworkLoads(!html.contains("https://")); w.getSettings().setUseWideViewPort(true); w.getSettings().setLoadWithOverviewMode(true);
            w.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            int pw = W * 2, ph = IN * 2;
            w.measure(View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY)); w.layout(0, 0, pw, ph);
            w.setWebViewClient(new WebViewClient() {
                boolean once;
                @Override public void onPageFinished(WebView v, String u) {
                    if (once) return;
                    once = true;
                    Core.main.postDelayed(() -> v.evaluateJavascript(fix, c -> {
                        int pages = 1;
                        try { pages = Math.max(1, Math.min(60, Integer.parseInt(c))); } catch (Exception ignored) {}
                        sheet(v, new PdfDocument(), 0, pages, f);
                    }), 500);
                }
            });
            w.loadDataWithBaseURL("https://paper.qiu.invalid/", page, "text/html", "utf-8", null);
        });
        PdfDocument d;
        try { d = f.get(45, TimeUnit.SECONDS); } catch (Exception e) { throw new Exception("the document could not be made"); }
        finally { Core.main.post(() -> { if (hold[0] != null) hold[0].destroy(); }); }
        int count = d.getPages().size();
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, n); v.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
        Uri u = Core.c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        try (OutputStream o = Core.c.getContentResolver().openOutputStream(u)) { d.writeTo(o); }
        d.close();
        Core.card(new JSONObject().put("k", "file").put("uri", u.toString()).put("mime", "application/pdf").put("name", n));
        return "Saved Download/" + n + ", " + count + " pages. The user has a button to open it.";
    }
    static void sheet(WebView w, PdfDocument d, int i, int n, CompletableFuture<PdfDocument> f) {
        w.scrollTo(0, i * IN * 2);
        w.postVisualStateCallback(i, new WebView.VisualStateCallback() { @Override public void onComplete(long id) {} });
        Core.main.postDelayed(() -> {
            try {
                PdfDocument.Page p = d.startPage(new PdfDocument.PageInfo.Builder(595, 842, i + 1).create());
                Canvas k = p.getCanvas();
                float s = 595f / (W * 2);
                k.scale(s, s); k.translate(0, M * 2); k.clipRect(0, 0, W * 2, IN * 2); k.translate(-w.getScrollX(), -w.getScrollY());
                w.draw(k);
                d.finishPage(p);
                if (i + 1 < n) sheet(w, d, i + 1, n, f); else f.complete(d);
            } catch (Throwable e) { f.completeExceptionally(e); }
        }, 160);
    }
}
