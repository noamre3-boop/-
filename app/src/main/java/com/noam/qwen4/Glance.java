package com.noam.qwen4;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import java.nio.ByteBuffer;
import java.util.concurrent.*;

/** Sees the screen through Android's own screen sharing: the user agrees each time, and Android shows a sign while it is on. */
public class Glance extends Service {
    static volatile Glance me;
    static volatile CompletableFuture<Boolean> wait;
    MediaProjection p; VirtualDisplay d; ImageReader r; Image last;
    private final Object lock = new Object();

    static boolean on() { Glance g = me; return g != null && g.d != null; }
    /** Asks once and waits for the user's answer. */
    static void need() throws Exception {
        if (on()) return;
        if (!Core.uiVisible || Core.ui == null) throw new Exception("seeing the screen needs the user's agreement in the Qiu app first");
        CompletableFuture<Boolean> f = wait = new CompletableFuture<>();
        Core.ui.glance();
        boolean ok;
        try { ok = f.get(60, TimeUnit.SECONDS); } catch (TimeoutException e) { ok = false; }
        if (!ok) throw new Exception("the user did not agree to share the screen. Do not ask again.");
        for (int i = 0; i < 25 && !on(); i++) Thread.sleep(120);
        Thread.sleep(500);
    }
    static Bitmap picture() throws Exception {
        need();
        Glance g = me;
        for (int i = 0; g != null && i < 15; i++) { Bitmap b = g.grab(); if (b != null) return b; Thread.sleep(120); }
        throw new Exception("the screen could not be seen");
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        PendingIntent off = PendingIntent.getService(this, 2, new Intent(this, Glance.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "run").setSmallIcon(R.drawable.ic_stat).setColor(0xFF4FD1B5).setContentTitle("קיו רואה את המסך").addAction(new Notification.Action.Builder(null, "הפסק", off).build()).build();
        if (i == null || "stop".equals(i.getAction())) { stopSelf(); return START_NOT_STICKY; }
        startForeground(4, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        try {
            @SuppressWarnings("deprecation") Intent data = i.getParcelableExtra("data");
            p = getSystemService(MediaProjectionManager.class).getMediaProjection(i.getIntExtra("code", 0), data);
            p.registerCallback(new MediaProjection.Callback() { @Override public void onStop() { stopSelf(); } }, Core.main);
            android.util.DisplayMetrics m = new android.util.DisplayMetrics();
            getSystemService(DisplayManager.class).getDisplay(0).getRealMetrics(m);
            int w = m.widthPixels / 2 / 2 * 2, h = m.heightPixels / 2 / 2 * 2;
            r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3);
            r.setOnImageAvailableListener(x -> { synchronized (lock) { try { Image q = x.acquireLatestImage(); if (q != null) { if (last != null) last.close(); last = q; } } catch (Exception ignored) {} } }, Core.main);
            d = p.createVirtualDisplay("qiu", w, h, m.densityDpi / 2, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.getSurface(), null, Core.main);
            me = this;
        } catch (Exception e) { stopSelf(); }
        return START_NOT_STICKY;
    }
    Bitmap grab() {
        synchronized (lock) {
            if (last == null) return null;
            Image.Plane q = last.getPlanes()[0];
            ByteBuffer b = q.getBuffer(); b.rewind();
            int full = q.getRowStride() / q.getPixelStride();
            Bitmap m = Bitmap.createBitmap(full, last.getHeight(), Bitmap.Config.ARGB_8888);
            m.copyPixelsFromBuffer(b);
            return Bitmap.createBitmap(m, 0, 0, last.getWidth(), last.getHeight());
        }
    }
    @Override public void onDestroy() {
        me = null;
        synchronized (lock) { if (last != null) last.close(); last = null; }
        if (d != null) d.release();
        if (r != null) r.close();
        if (p != null) p.stop();
        d = null;
        Core.changed();
    }
    @Override public IBinder onBind(Intent i) { return null; }
}
