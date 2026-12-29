package com.noam.qwen4;

import java.util.*;

/** What the user may want next. Chosen from what was just done, without running the model again: that kept the phone hot and slow after every answer. */
public final class Ideas {
    public static List<String> after(String user, String answer, List<String> tools, boolean picture, boolean file) {
        LinkedHashSet<String> o = new LinkedHashSet<>();
        if (!has(user, "[א-ת]")) return new ArrayList<>();
        if (tools.contains("browse") || tools.contains("web_research") || tools.contains("web_search")) {
            if (has(user, "מחיר|זול|עולה|לקנות|מבצע|טלפון|אוזני")) { o.add("תודיע לי כשהמחיר יורד"); if (!answer.contains("|")) o.add("תשים את זה בטבלה"); o.add("יש דגם דומה יותר זול?"); }
            else if (has(user, "תור|להזמין|תזמין|מסעדה|מלון|טיסה|כרטיס")) { o.add("תוסיף את זה ליומן שלי"); o.add("יש אפשרות מוקדמת יותר?"); }
            else if (has(user, "חדש|חדשות|היום|אתמול")) { o.add("תשלח לי סיכום כזה כל בוקר"); o.add("תרחיב על הנושא הראשון"); }
            else { o.add("תבדוק את זה בעוד מקור"); o.add("תסכם לי את זה בשלוש שורות"); }
        }
        if (tools.contains("game")) { o.add("תעשה אותו מהיר יותר"); o.add("תוסיף אויב שני"); o.add("תשנה את הצבעים לשקיעה"); picture = false; }
        else if (tools.contains("project")) { o.add("תשפר את העיצוב"); o.add("תריץ ותבדוק שהכול עובד"); picture = false; }
        if (tools.contains("create_image")) { o.add("עוד אחת"); o.add("תעשה מזה משחק פאזל"); picture = false; }
        if (tools.contains("shop")) { o.add("תשלח צילום מסך של הדף"); o.add("תודיע לי כשהמחיר יורד"); }
        if (picture) { o.add("תשמור לי עוד גרסה בצבעים אחרים"); o.add("תוסיף מסגרת לבנה"); o.add("תהפוך לשחור לבן"); }
        if (file) { o.add("תשתף את הקובץ בוואטסאפ"); o.add("תוסיף עוד עמוד"); }
        if (tools.contains("create_app")) { o.add("תשפר את העיצוב"); o.add("תוסיף שמירה של השיא"); }
        if (tools.contains("calendar")) { o.add("תזכיר לי שעה לפני"); o.add("מה עוד יש לי השבוע?"); }
        if (tools.contains("clock")) o.add("אילו שעונים מוגדרים לי?");
        if (tools.contains("email")) { o.add("תנסח תשובה למייל האחרון"); o.add("תודיע לי כשמגיע מייל חשוב"); }
        if (tools.isEmpty() && answer.length() > 500) { o.add("תקצר לשלוש שורות"); o.add("תן לי דוגמה"); }
        else if (tools.isEmpty() && has(user, "תפתור|תרגיל|חשב|משוואה|הוכח")) { o.add("תסביר לי כל שלב"); o.add("תן לי תרגיל דומה"); }
        List<String> l = new ArrayList<>(o);
        return l.subList(0, Math.min(3, l.size()));
    }
    private static boolean has(String s, String re) { return java.util.regex.Pattern.compile(re).matcher(s).find(); }
}
