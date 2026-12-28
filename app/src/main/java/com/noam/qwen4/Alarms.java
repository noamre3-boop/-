package com.noam.qwen4;

import android.content.*;

public class Alarms extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if ("com.noam.qwen4.RUN".equals(i.getAction())) Sched.fire(c.getApplicationContext(), i.getIntExtra("id", 0));
        else Sched.armAll(c.getApplicationContext());
    }
}
