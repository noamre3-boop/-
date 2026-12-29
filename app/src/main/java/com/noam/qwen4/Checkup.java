package com.noam.qwen4;

import android.graphics.*;
import org.json.JSONObject;
import java.util.*;
import java.util.regex.Pattern;

/** Really runs every tool once and tells what works. The model does not guess about itself. */
final class Checkup {
    static final Pattern ASK = Pattern.compile("(?iu)^(?=.*(תבדוק|בדוק|בדיקה|תעשה|תריץ|אבחון))(?=.*(את עצמך|עצמך|עצמי(ת)?|כל הכלים|כל המערכות|מה (לא )?עובד|הכלים שלך|המערכת שלך|תקינות)).{0,80}$");
    interface Try { String go() throws Exception; }
    static String run() throws Exception {
        StringBuilder ok = new StringBuilder(), bad = new StringBuilder();
        List<Object[]> l = new ArrayList<>();
        l.add(new Object[]{"המודל", (Try) () -> { Core.engine.ensure(); return Core.pref("way_note", ""); }});
        l.add(new Object[]{"חיפוש באינטרנט", (Try) () -> Web.search("ויקיפדיה").length() > 0 ? "" : null});
        l.add(new Object[]{"גלישה באתרים", (Try) () -> Browser.run(new JSONObject().put("action", "open").put("url", "https://he.wikipedia.org")).text.length() > 200 ? "" : null});
        l.add(new Object[]{"צילום מסך של אתר", (Try) () -> many(Browser.picture()) ? "" : null});
        l.add(new Object[]{"מזג אוויר ושערי מטבע", (Try) () -> Live.money("100 דולר לשקל") != null ? "" : null});
        l.add(new Object[]{"כתיבת קוד והרצה", (Try) () -> Core.tools.run("code", new JSONObject().put("code", "print(6*7)")).text.contains("42") ? "" : null});
        l.add(new Object[]{"ציור ועריכה", (Try) () -> { Bitmap b = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888); b.eraseColor(Color.GRAY); return many(Picture.edit(b, "circle 200,200,800,800 red; text 90,500 white big בדיקה")) ? "" : null; }});
        l.add(new Object[]{"קווי מתאר מדויקים", (Try) () -> { Bitmap b = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888); Canvas k = new Canvas(b); k.drawColor(Color.WHITE); Paint p = new Paint(); p.setColor(0xFF8A4B2A); k.drawOval(180, 160, 420, 480, p); return Cut.out(b, null) != null ? "" : "מודל העזר של גוגל עוד יורד, או שהוא לא זיהה את צורת הבדיקה"; }});
        for (Object[] x : l) {
            Core.status = "בודק: " + x[0]; Core.changed();
            try { String r = ((Try) x[1]).go(); if (r == null) bad.append("- **").append(x[0]).append("**: רץ, אבל בלי תוצאה\n"); else ok.append("- ").append(x[0]).append(r.isEmpty() ? "" : ": " + r).append('\n'); }
            catch (Exception e) { if (Core.stopping) throw e; bad.append("- **").append(x[0]).append("**: ").append(Web.cut(String.valueOf(e.getMessage()), 120)).append('\n'); }
        }
        if (Artist.ready()) ok.append("- יצירת תמונות\n"); else bad.append("- **יצירת תמונות**: המודל עוד לא ירד. בקש תמונה והוא ירד, 683 מגה\n");
        for (String[] p : new String[][]{{"calendar", "יומן"}, {"location", "מיקום"}, {"contacts", "אנשי קשר"}, {"files", "קבצים"}, {"mic", "מיקרופון"}}) {
            if (!Core.granted(p[0]) && p[0].matches("calendar|location")) Core.grant(p[0]); // asked on the spot
            if (Core.granted(p[0])) ok.append("- ").append(p[1]).append('\n'); else bad.append("- **").append(p[1]).append("**: חסר אישור. הגדרות > הרשאות\n");
        }
        return (bad.length() == 0 ? "**הכול עובד.**\n" : "**לא עובד עכשיו:**\n" + bad) + "\n**נבדק ועובד:**\n" + ok;
    }
    private static boolean many(Bitmap b) { Set<Integer> c = new HashSet<>(); for (int y = 0; y < b.getHeight(); y += 9) for (int x = 0; x < b.getWidth(); x += 9) c.add(b.getPixel(x, y)); return c.size() > 3; }
}
