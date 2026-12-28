package com.noam.qwen4;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;

/** Keeps the app alive while the model runs or downloads. */
public class CoreService extends Service {
    static volatile CoreService me;
    private PowerManager.WakeLock lock;
    static void start(Context c) { try { c.startForegroundService(new Intent(c, CoreService.class)); } catch (Exception ignored) {} }
    static void stop(Context c) { c.stopService(new Intent(c, CoreService.class)); }

    static Notification note(Context c) {
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(c, 0, new Intent(c, CoreService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, "run").setSmallIcon(R.drawable.ic_stat).setColor(0xFF4FD1B5).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true);
        Models m = Core.models;
        if (m.running) {
            b.setContentTitle(m.phase.equals("verify") ? "בודק את הקובץ שירד" : "מוריד את " + Models.title(Core.pref("tier", "M"))).setContentText(String.format(java.util.Locale.US, "%.1f מתוך %.1f ג'יגה", m.done.get() / 1e9, m.total / 1e9))
             .setProgress(1000, (int) (m.done.get() * 1000 / Math.max(1, m.total)), false)
             .addAction(new Notification.Action.Builder(null, "השהה", stop).build());
        } else {
            b.setContentTitle(Core.busy ? "קיו עובד על משימה" : Models.title(Core.pref("tier", "M")) + " טעון ומוכן").setContentText(Core.busy ? Core.status : "ייסגר לבד אחרי זמן בלי שימוש")
             .addAction(new Notification.Action.Builder(null, Core.busy ? "עצור" : "סגור", stop).build());
        }
        return b.build();
    }
    static void refresh() { CoreService s = me; if (s != null) s.getSystemService(NotificationManager.class).notify(1, note(s)); }

    @Override public void onCreate() {
        me = this;
        lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "qiu:work");
        lock.setReferenceCounted(false);
    }
    @Override public int onStartCommand(Intent i, int f, int id) {
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, note(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, note(this));
        if (i != null && "stop".equals(i.getAction())) {
            if (Core.models.running) Core.models.stop = true;
            else if (Core.busy) Core.stopAll();
            else Core.unload();
        }
        hold();
        return START_NOT_STICKY;
    }
    void hold() { if (Core.busy || Core.models.running) lock.acquire(3 * 3600000L); else if (lock.isHeld()) lock.release(); }
    @Override public void onDestroy() { me = null; if (lock.isHeld()) lock.release(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
