package com.noam.qwen4;
import java.awt.*;
import java.awt.image.BufferedImage;
import org.json.*;

/** Only the AI runs on this computer: no window, a small face near the clock. What is seen and pressed is on the phone. */
final class Tray {
    private static TrayIcon icon; private static MenuItem now; private static CheckboxMenuItem up;
    private static Image face(boolean on) {
        BufferedImage b = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB); Graphics2D g = b.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(on ? 0x4fd1b5 : 0x7d8b86)); g.fillOval(3, 3, 58, 58); g.setColor(new Color(0xeef5f2)); g.fillRoundRect(13, 19, 38, 26, 26, 26); g.setColor(new Color(0x14201d)); g.fillOval(22, 27, 6, 9); g.fillOval(36, 27, 6, 9); g.dispose(); return b;
    }
    static boolean start(Runnable pair) {
        try {
            if (!SystemTray.isSupported()) return false; PopupMenu m = new PopupMenu(); now = new MenuItem(); now.setEnabled(false); m.add(now); m.addSeparator();
            MenuItem p = new MenuItem("לחבר טלפון"); p.addActionListener(e -> pair.run()); m.add(p); up = new CheckboxMenuItem("לעלות עם Windows", Pc.startsWith()); up.addItemListener(e -> { String r = Pc.startWith(up.getState()); up.setState(Pc.startsWith()); if (!r.isEmpty()) say(r); }); m.add(up);
            m.addSeparator(); MenuItem x = new MenuItem("לכבות את ה-AI"); x.addActionListener(e -> System.exit(0)); m.add(x);
            icon = new TrayIcon(face(false), "קיו", m); icon.setImageAutoSize(true); icon.addActionListener(e -> pair.run()); SystemTray.getSystemTray().add(icon); draw(); return true;
        } catch (Throwable e) { Pc.log("tray " + e); return false; }
    }
    static void say(String t) { if (icon != null) icon.displayMessage("קיו", t, TrayIcon.MessageType.NONE); }
    private static String was = "";
    static void draw() {
        if (icon == null) return; JSONArray l = Pc.list("phones"); String s = l.length() == 0 ? "עוד לא חובר טלפון" : (Own.alive() ? "ה-AI רץ. " : "ה-AI מחכה לטלפון. ") + l.optJSONObject(0).optString("name"); if (Own.on) s = "מוריד את ה-AI: " + (Own.total > 0 ? Own.done * 100 / Own.total : 0) + "%";
        if (s.equals(was)) return; was = s; now.setLabel(s); icon.setToolTip("קיו: " + s); icon.setImage(face(Own.alive())); up.setState(Pc.startsWith());
    }
}
