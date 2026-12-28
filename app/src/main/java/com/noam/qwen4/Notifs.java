package com.noam.qwen4;

import android.app.*;
import android.content.*;
import android.os.*;
import android.service.notification.*;
import java.util.*;

public class Notifs extends NotificationListenerService {
    static volatile Notifs me;
    private List<StatusBarNotification> shown = new ArrayList<>();

    @Override public void onListenerConnected() { me = this; Core.changed(); }
    @Override public void onListenerDisconnected() { me = null; Core.changed(); }

    static String text(StatusBarNotification s) {
        Bundle x = s.getNotification().extras;
        String t = Eye.clean(x.getCharSequence(Notification.EXTRA_TITLE));
        CharSequence big = x.getCharSequence(Notification.EXTRA_BIG_TEXT);
        String b = Eye.clean(big != null ? big : x.getCharSequence(Notification.EXTRA_TEXT));
        Parcelable[] ms = x.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (ms != null && ms.length > 1) {
            StringBuilder q = new StringBuilder();
            for (int i = Math.max(0, ms.length - 5); i < ms.length; i++) {
                Bundle m = (Bundle) ms[i];
                CharSequence who = m.getCharSequence("sender");
                q.append(q.length() > 0 ? " / " : "").append(who == null ? "" : who + ": ").append(Eye.clean(m.getCharSequence("text")));
            }
            b = q.toString();
        }
        return t + (b.isEmpty() ? "" : ": " + b);
    }

    @Override public void onNotificationPosted(StatusBarNotification s) {
        if (s.getPackageName().equals(getPackageName()) || s.isOngoing()) return;
        if ((s.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        Sched.onNotification(this, s.getPackageName(), PhoneTools.appName(this, s.getPackageName()), text(s));
    }

    synchronized String list(String app) {
        List<StatusBarNotification> l = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        StatusBarNotification[] all = getActiveNotifications();
        if (all != null) for (StatusBarNotification s : all) {
            if (s.getPackageName().equals(getPackageName()) || s.isOngoing() || (s.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
            String name = PhoneTools.appName(this, s.getPackageName()), t = text(s);
            if (t.trim().isEmpty()) continue;
            if (!app.isEmpty() && !name.toLowerCase().contains(app.toLowerCase()) && !s.getPackageName().contains(app.toLowerCase()) && !s.getPackageName().equals(PhoneTools.alias(app))) continue;
            l.add(s);
            b.append('[').append(l.size()).append("] ").append(name).append(", ")
             .append(new java.text.SimpleDateFormat("HH:mm", Locale.US).format(new Date(s.getPostTime()))).append(": ").append(Web.cut(t, 350))
             .append(reply(s) != null ? " (can reply)" : "").append('\n');
            if (l.size() >= 25) break;
        }
        shown = l;
        return l.isEmpty() ? "No notifications" + (app.isEmpty() ? "." : " from " + app + ".") : b.toString();
    }
    synchronized StatusBarNotification at(int id) throws Exception {
        if (id < 1 || id > shown.size()) throw new Exception("no notification " + id + ". Use action list first.");
        return shown.get(id - 1);
    }
    static Notification.Action reply(StatusBarNotification s) {
        if (s.getNotification().actions != null) for (Notification.Action a : s.getNotification().actions)
            if (a.getRemoteInputs() != null) for (RemoteInput r : a.getRemoteInputs()) if (r.getAllowFreeFormInput()) return a;
        return null;
    }
    void sendReply(int id, String text) throws Exception {
        Notification.Action a = reply(at(id));
        if (a == null) throw new Exception("this notification cannot be answered directly. Open it instead.");
        Intent i = new Intent();
        Bundle b = new Bundle();
        for (RemoteInput r : a.getRemoteInputs()) b.putCharSequence(r.getResultKey(), text);
        RemoteInput.addResultsToIntent(a.getRemoteInputs(), i, b);
        a.actionIntent.send(this, 0, i);
    }
    void open(int id) throws Exception {
        PendingIntent p = at(id).getNotification().contentIntent;
        if (p == null) throw new Exception("this notification does not open anything");
        if (Build.VERSION.SDK_INT >= 34) p.send(this, 0, null, null, null, null,
            ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle());
        else p.send();
    }
}
