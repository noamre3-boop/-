package com.noam.qwen4;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.util.Base64;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.concurrent.*;

/** Reads the screen and acts on it. Works only while a task is running. */
public class Eye extends AccessibilityService {
    public static volatile Eye me;
    private volatile long lastChange;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile List<Item> items = new ArrayList<>();
    volatile String pkg = "";

    static class Item { AccessibilityNodeInfo node; String label, kind; Rect box; }

    @Override protected void onServiceConnected() { me = this; Core.changed(); }
    @Override public boolean onUnbind(Intent i) { me = null; Core.changed(); return false; }
    @Override public void onDestroy() { me = null; super.onDestroy(); }
    @Override public void onInterrupt() {}
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        CharSequence p = e.getPackageName();
        if (p != null && getPackageName().contentEquals(p) && !Core.uiVisible) return; // our own floating bar
        lastChange = SystemClock.uptimeMillis();
    }

    boolean locked() {
        android.app.KeyguardManager k = getSystemService(android.app.KeyguardManager.class);
        return k.isKeyguardLocked();
    }
    void wake() {
        PowerManager p = getSystemService(PowerManager.class);
        if (!p.isInteractive()) {
            PowerManager.WakeLock w = p.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "qiu:wake");
            w.acquire(4000);
            SystemClock.sleep(600);
        }
    }

    /** Waits until the screen stops changing. */
    void settle(int max) {
        long t0 = SystemClock.uptimeMillis();
        SystemClock.sleep(350);
        while (SystemClock.uptimeMillis() - t0 < max && SystemClock.uptimeMillis() - lastChange < 400) SystemClock.sleep(80);
    }

    List<AccessibilityNodeInfo> roots() {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        List<AccessibilityWindowInfo> ws = getWindows();
        for (AccessibilityWindowInfo w : ws) { // top-most first
            if (w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
            if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
            if (w.getType() == AccessibilityWindowInfo.TYPE_SYSTEM && !w.isActive() && !w.isFocused()) continue; // status bar
            AccessibilityNodeInfo r = w.getRoot();
            if (r != null) out.add(r);
        }
        if (out.isEmpty()) { AccessibilityNodeInfo r = getRootInActiveWindow(); if (r != null) out.add(r); }
        return out;
    }

    static String clean(CharSequence c) { return c == null ? "" : c.toString().replaceAll("[\\s\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069]+", " ").trim(); }

    static boolean acts(AccessibilityNodeInfo n) { return n.isClickable() || n.isEditable() || n.isCheckable() || (n.isLongClickable() && n.isEnabled()); }

    static String own(AccessibilityNodeInfo n) {
        String t = clean(n.getText()), d = clean(n.getContentDescription());
        if (t.isEmpty()) return d;
        return d.isEmpty() || t.contains(d) || d.contains(t) ? (d.length() > t.length() ? d : t) : t + " (" + d + ")";
    }

    void gather(AccessibilityNodeInfo n, StringBuilder b, int depth) { // text of a row that is one button
        for (int i = 0; i < n.getChildCount() && b.length() < 160 && depth < 9; i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null || !c.isVisibleToUser() || acts(c)) continue;
            String s = own(c);
            if (!s.isEmpty() && b.indexOf(s) < 0) { if (b.length() > 0) b.append(" | "); b.append(s); }
            if (clean(c.getContentDescription()).isEmpty()) gather(c, b, depth + 1);
        }
    }

    private int lines;
    void walk(AccessibilityNodeInfo n, StringBuilder out, List<Item> list, boolean inside, Rect screen, int depth) {
        if (n == null || depth > 60 || lines > 110 || out.length() > 5200 || !n.isVisibleToUser()) return;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        boolean a = acts(n), sc = n.isScrollable();
        if (r.width() > 0 && r.height() > 0 && Rect.intersects(r, screen)) {
            if (a) {
                String cls = String.valueOf(n.getClassName());
                String kind = n.isEditable() ? "field" : n.isCheckable() ? "switch" : cls.contains("Image") ? "icon" : "button";
                String s;
                if (n.isPassword()) { kind = "password"; s = ""; }
                else s = own(n);
                if (!n.isPassword()) {
                    StringBuilder b = new StringBuilder(s);
                    if (!n.isEditable() && clean(n.getContentDescription()).isEmpty()) gather(n, b, 0);
                    s = b.toString();
                }
                if (s.isEmpty() && n.getViewIdResourceName() != null) s = "#" + n.getViewIdResourceName().replaceAll("^.*/", "");
                Item it = new Item();
                it.node = n; it.kind = kind; it.box = r; it.label = s;
                if (!(s.isEmpty() && n.getChildCount() > 0)) {
                    list.add(it);
                    lines++;
                    out.append('[').append(list.size()).append("] ").append(kind);
                    if (kind.equals("field")) {
                        String hint = clean(n.getHintText());
                        if (!hint.isEmpty()) out.append(" (").append(Web.cut(hint, 60)).append(')');
                        if (n.isShowingHintText()) s = "";
                        out.append(s.isEmpty() ? " empty" : ": " + Web.cut(s, 200));
                        it.label = hint + " " + s;
                    } else if (!s.isEmpty()) out.append(": ").append(Web.cut(s, 170));
                    if (n.isCheckable()) out.append(n.isChecked() ? " [on]" : " [off]");
                    if (n.isSelected()) out.append(" [selected]");
                    if (!n.isEnabled()) out.append(" [disabled]");
                    out.append('\n');
                }
            } else if (!inside) {
                String s = own(n);
                if (!s.isEmpty()) { out.append(Web.cut(s, 320)).append('\n'); lines++; }
            }
            if (sc && r.height() > 200) {
                Item it = new Item();
                it.node = n; it.kind = "scroll"; it.box = r; it.label = "";
                list.add(it);
                lines++;
                out.append('[').append(list.size()).append("] scrollable area\n");
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), out, list, (inside || a) && !sc, screen, depth + 1);
    }

    synchronized String screen() {
        if (locked()) return "The phone is locked. Screen actions need the user to unlock it.";
        for (int attempt = 0; ; attempt++) {
            StringBuilder b = new StringBuilder();
            List<Item> list = new ArrayList<>();
            lines = 0;
            Rect scr = getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
            List<AccessibilityNodeInfo> rs = roots();
            String top = "";
            for (AccessibilityNodeInfo r : rs) {
                r.refresh();
                String p = String.valueOf(r.getPackageName());
                if (top.isEmpty()) top = p;
                else if (b.length() > 2500) break;
                walk(r, b, list, false, scr, 0);
            }
            if (b.length() < 12 && attempt < 3) { SystemClock.sleep(500); continue; } // still drawing
            items = list;
            pkg = top;
            String body = b.length() == 0 ? "(nothing readable here, use look)" : b.toString();
            return "Screen of " + PhoneTools.appName(this, top) + ":\n" + body;
        }
    }

    String label(int id) {
        List<Item> l = items;
        return id >= 1 && id <= l.size() ? l.get(id - 1).label : "";
    }
    /** What stands closest to a point, so tapping by picture gets the same approval rule. */
    String labelAt(int px, int py) {
        String best = ""; long area = Long.MAX_VALUE;
        for (Item i : items) if (i.box.contains(px, py) && !i.kind.equals("scroll")) {
            long a = (long) i.box.width() * i.box.height();
            if (a < area) { area = a; best = i.label; }
        }
        return best;
    }
    Item item(int id) throws Exception {
        List<Item> l = items;
        if (id < 1 || id > l.size()) throw new Exception("no element " + id + " on the latest screen. Call screen.");
        Item i = l.get(id - 1);
        if (!i.node.refresh()) throw new Exception("the screen changed. Call screen and use the new numbers.");
        i.node.getBoundsInScreen(i.box);
        return i;
    }

    boolean messaging() { return pkg.matches(".*(whatsapp|telegram|messaging|messenger|instagram|signal|discord|slack|snapchat|teams|gm|email|twitter|facebook).*"); }

    void tap(int id, boolean hold) throws Exception {
        Item i = item(id);
        if (i.kind.equals("password")) throw new Exception("this is a password field. Ask the user to type it.");
        AccessibilityNodeInfo n = i.node;
        int act = hold ? AccessibilityNodeInfo.ACTION_LONG_CLICK : AccessibilityNodeInfo.ACTION_CLICK;
        if ((hold ? n.isLongClickable() : n.isClickable()) && n.performAction(act)) return;
        point(i.box.centerX(), i.box.centerY(), hold ? 750 : 60);
    }

    void point(float x, float y, int ms) throws Exception {
        Path p = new Path();
        p.moveTo(Math.max(1, x), Math.max(1, y));
        gesture(p, ms);
    }
    void gesture(Path p, int ms) throws Exception {
        GestureDescription g = new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, ms)).build();
        CountDownLatch l = new CountDownLatch(1);
        boolean[] ok = {false};
        boolean sent = dispatchGesture(g, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription d) { ok[0] = true; l.countDown(); }
            @Override public void onCancelled(GestureDescription d) { l.countDown(); }
        }, ui);
        if (!sent) throw new Exception("the phone did not accept the touch");
        l.await(ms + 2000L, TimeUnit.MILLISECONDS);
        if (!ok[0]) throw new Exception("the touch was interrupted");
    }

    void type(int id, String text, boolean submit) throws Exception {
        Item i = item(id);
        AccessibilityNodeInfo n = i.node;
        if (n.isPassword()) throw new Exception("this is a password field. Ask the user to type it.");
        if (!n.isEditable()) { // a search bar that only opens the real field
            tap(id, false);
            settle(2500);
            AccessibilityNodeInfo f = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (f == null || !f.isEditable()) throw new Exception("this element opened something but is not a text field. Call screen.");
            if (f.isPassword()) throw new Exception("this is a password field. Ask the user to type it.");
            n = f;
        }
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) {
            n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            SystemClock.sleep(300);
            ui.post(() -> getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("", text)));
            SystemClock.sleep(200);
            n.refresh();
            if (!n.performAction(AccessibilityNodeInfo.ACTION_PASTE)) throw new Exception("the field did not accept text");
        }
        if (submit) {
            SystemClock.sleep(250);
            n.refresh();
            enter(n);
        }
    }
    void enter(AccessibilityNodeInfo n) throws Exception {
        if (n == null) n = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (n == null) throw new Exception("no text field is active");
        if (!n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId())) {
            n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            SystemClock.sleep(300);
            if (!n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId()))
                throw new Exception("could not press enter here. Tap the search or send button instead.");
        }
    }

    void scroll(String dir, int id) throws Exception {
        Rect r;
        if (id > 0) {
            Item i = item(id);
            r = i.box;
        } else {
            r = getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
            for (Item i : items) if (i.kind.equals("scroll") && i.node.refresh() && i.box.height() > r.height() / 3) { r = i.box; break; }
        }
        float cx = r.centerX(), cy = r.centerY(), dx = r.width() * .36f, dy = r.height() * .33f;
        Path p = new Path();
        switch (dir) {
            case "up": p.moveTo(cx, cy - dy); p.lineTo(cx, cy + dy); break;
            case "left": p.moveTo(cx - dx, cy); p.lineTo(cx + dx, cy); break;
            case "right": p.moveTo(cx + dx, cy); p.lineTo(cx - dx, cy); break;
            default: p.moveTo(cx, cy + dy); p.lineTo(cx, cy - dy);
        }
        gesture(p, 320);
    }

    void key(String k) throws Exception {
        int a;
        switch (k) {
            case "back": a = GLOBAL_ACTION_BACK; break;
            case "home": a = GLOBAL_ACTION_HOME; break;
            case "recents": a = GLOBAL_ACTION_RECENTS; break;
            case "notifications": a = GLOBAL_ACTION_NOTIFICATIONS; break;
            case "quick_settings": a = GLOBAL_ACTION_QUICK_SETTINGS; break;
            case "lock": a = GLOBAL_ACTION_LOCK_SCREEN; break;
            case "enter": enter(null); return;
            default: throw new Exception("unknown key " + k);
        }
        if (!performGlobalAction(a)) throw new Exception("the phone refused this key");
    }

    /** Small picture of the screen: fewer pixels means the phone reads it faster. */
    String picture() throws Exception {
        if (locked()) throw new Exception("the phone is locked");
        CompletableFuture<Bitmap> f = new CompletableFuture<>();
        hideBar(true);
        SystemClock.sleep(120);
        takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
            @Override public void onSuccess(ScreenshotResult s) {
                Bitmap h = Bitmap.wrapHardwareBuffer(s.getHardwareBuffer(), s.getColorSpace());
                f.complete(h == null ? null : h.copy(Bitmap.Config.ARGB_8888, false));
                s.getHardwareBuffer().close();
            }
            @Override public void onFailure(int code) { f.completeExceptionally(new Exception(code == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW ? "this app blocks screenshots" : "screenshot failed " + code)); }
        });
        Bitmap b;
        try { b = f.get(6, TimeUnit.SECONDS); }
        catch (ExecutionException e) { throw new Exception(e.getCause().getMessage()); }
        finally { hideBar(false); }
        if (b == null) throw new Exception("screenshot failed");
        return jpeg(b, 1000);
    }

    static String jpeg(Bitmap b, int longSide) {
        float s = Math.min(1f, longSide / (float) Math.max(b.getWidth(), b.getHeight()));
        Bitmap m = Bitmap.createScaledBitmap(b, Math.max(32, Math.round(b.getWidth() * s)), Math.max(32, Math.round(b.getHeight() * s)), true);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        m.compress(Bitmap.CompressFormat.JPEG, 82, o);
        return "data:image/jpeg;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
    }

    // ---- floating bar shown while a task runs over other apps ----
    private LinearLayout bar;
    private TextView line, yes, no;
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private TextView pill(String t, int bg, int fg) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextColor(fg); v.setTextSize(14); v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(dp(16), dp(9), dp(16), dp(9)); v.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg); g.setCornerRadius(dp(18));
        v.setBackground(g);
        return v;
    }
    private void build() {
        if (bar != null) return;
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xF50F2A2E); g.setCornerRadius(dp(22)); g.setStroke(dp(1.5f), 0xFF4FD1B5);
        bar.setBackground(g);
        bar.setPadding(dp(14), dp(8), dp(8), dp(8));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        line = new TextView(this);
        line.setTextColor(0xFFE9F1EC); line.setTextSize(14); line.setMaxLines(4); line.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        row.addView(line, new LinearLayout.LayoutParams(0, -2, 1));
        TextView stop = pill("עצור", 0xFFE5533D, 0xFFFFFFFF);
        stop.setOnClickListener(v -> Core.stopAll());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(dp(10));
        row.addView(stop, lp);
        bar.addView(row);
        LinearLayout ask = new LinearLayout(this);
        yes = pill("אשר", 0xFFE3B04B, 0xFF08191C);
        no = pill("אל תעשה", 0xFF234B50, 0xFFE9F1EC);
        yes.setOnClickListener(v -> Core.answerApproval(true));
        no.setOnClickListener(v -> Core.answerApproval(false));
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, -2, 1), c = new LinearLayout.LayoutParams(0, -2, 1);
        a.topMargin = c.topMargin = dp(8); c.setMarginStart(dp(8));
        ask.addView(yes, a); ask.addView(no, c);
        bar.addView(ask);
    }
    /** text null hides the bar. ask shows the approve buttons. */
    void bar(String text, boolean ask) {
        ui.post(() -> {
            try {
                WindowManager w = getSystemService(WindowManager.class);
                if (text == null) { if (bar != null && bar.isAttachedToWindow()) w.removeView(bar); return; }
                build();
                line.setText(text);
                ((View) yes.getParent()).setVisibility(ask ? View.VISIBLE : View.GONE);
                ((GradientDrawable) bar.getBackground()).setStroke(dp(1.5f), ask ? 0xFFE3B04B : 0xFF4FD1B5);
                if (!bar.isAttachedToWindow()) {
                    WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
                    p.gravity = Gravity.TOP;
                    p.y = dp(38);
                    p.horizontalMargin = 0.02f;
                    p.width = getResources().getDisplayMetrics().widthPixels - dp(20);
                    p.setTitle("Qiu");
                    w.addView(bar, p);
                }
            } catch (Exception ignored) {}
        });
    }
    private void hideBar(boolean h) { ui.post(() -> { if (bar != null) bar.setVisibility(h ? View.INVISIBLE : View.VISIBLE); }); }
}
