package com.noam.qwen4;

import android.app.*;

public class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        NotificationManager n = getSystemService(NotificationManager.class);
        NotificationChannel run = new NotificationChannel("run", "קיו פועל", NotificationManager.IMPORTANCE_LOW);
        run.setShowBadge(false);
        n.createNotificationChannel(run);
        n.createNotificationChannel(new NotificationChannel("done", "תוצאות של אוטומציות", NotificationManager.IMPORTANCE_DEFAULT));
        n.createNotificationChannel(new NotificationChannel("ask", "בקשות אישור", NotificationManager.IMPORTANCE_HIGH));
        Core.init(this);
        Sched.armAll(this);
    }
}
