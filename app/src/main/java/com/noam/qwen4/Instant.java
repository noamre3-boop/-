package com.noam.qwen4;

import java.math.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.*;
import java.time.temporal.*;
import java.util.*;
import java.util.regex.*;

/** Small questions with one exact answer. Answered at once, without the model, and never wrong by a digit. null: not one of these. */
public final class Instant {
    static Matcher m(String re, String t) { Matcher m = Pattern.compile("(?isu)^(?:קיו[, ]+)?(?:תגיד לי |תגיד |אמור לי )?(?:" + re + ")[ ?.!]*$").matcher(t); return m.matches() ? m : null; }
    static final String N = "(-?[\\d,]+(?:\\.\\d+)?)";
    static double d(String s) { return Double.parseDouble(s.replace(",", "")); }
    static String f(double v) { return f(v, 2); }
    static String f(double v, int places) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "אין תוצאה";
        BigDecimal b = new BigDecimal(v).setScale(places, RoundingMode.HALF_UP).stripTrailingZeros();
        String s = b.toPlainString(), sign = s.startsWith("-") ? "-" : ""; s = s.replace("-", "");
        String[] p = s.split("\\.");
        return sign + p[0].replaceAll("(\\d)(?=(\\d{3})+$)", "$1,") + (p.length > 1 ? "." + p[1] : "");
    }

    // ---- units: name patterns, group, size in the group's base unit, label
    static final Object[][] U = {
        {"ק[\"״]?מ|קילומטר(?:ים)?|km", "l", 1000.0, "ק״מ"}, {"מטר(?:ים)?|מ'|m", "l", 1.0, "מטר"}, {"ס[\"״]?מ|סנטימטר(?:ים)?|cm", "l", .01, "ס״מ"}, {"מ[\"״]?מ|מילימטר(?:ים)?|mm", "l", .001, "מ״מ"},
        {"מיילים|מייל|miles?|mi", "l", 1609.344, "מייל"}, {"רגל|רגליים|feet|foot|ft", "l", .3048, "רגל"}, {"אינץ'?|אינצ'ים|אינצים|inch(?:es)?", "l", .0254, "אינץ׳"}, {"יארד(?:ים)?|yards?", "l", .9144, "יארד"},
        {"ק[\"״]?ג|קילו(?:גרם)?|קילוגרמים|kg", "w", 1.0, "ק״ג"}, {"גרם|גרמים|גר'|g", "w", .001, "גרם"}, {"פאונד(?:ים)?|ליברות|ליברה|lbs?|pounds?", "w", .45359237, "פאונד"}, {"אונקיות|אונקיה|אונקייה|oz|ounces?", "w", .028349523, "אונקיה"}, {"טון|טונות", "w", 1000.0, "טון"},
        {"ליטר(?:ים)?|liters?", "v", 1.0, "ליטר"}, {"מ[\"״]?ל|מיליליטר|ml", "v", .001, "מ״ל"}, {"גלון|גלונים|gallons?", "v", 3.785411784, "גלון"}, {"כוסות|כוס|cups?", "v", .24, "כוסות"}, {"כפות|כף", "v", .015, "כפות"}, {"כפיות|כפית", "v", .005, "כפיות"},
        {"דונם|דונמים", "a", 1000.0, "דונם"}, {"מ[\"״]?ר|מטר(?:ים)? (?:מרובע|רבוע)(?:ים)?", "a", 1.0, "מ״ר"}, {"אקר|אקרים|acres?", "a", 4046.8564224, "אקר"}, {"הקטר(?:ים)?", "a", 10000.0, "הקטר"},
        {"קמ[\"״]?ש|km/?h", "s", 1.0, "קמ״ש"}, {"מייל(?:ים)? לשעה|mph", "s", 1.609344, "מייל לשעה"}, {"מטר(?:ים)? לשנייה|m/s", "s", 3.6, "מטר לשנייה"}, {"קשר(?:ים)?|knots?", "s", 1.852, "קשר"},
        {"שניות|שנייה|שניה", "t", 1.0, "שניות"}, {"דקות|דקה", "t", 60.0, "דקות"}, {"שעות|שעה", "t", 3600.0, "שעות"}, {"ימים|יום", "t", 86400.0, "ימים"}, {"שבועות|שבוע", "t", 604800.0, "שבועות"},
        {"ג'?יגה(?:ה?בייט)?|gb", "b", 1024.0, "ג׳יגה"}, {"מגה(?:בייט)?|mb", "b", 1.0, "מגה"}, {"טרה(?:בייט)?|tb", "b", 1048576.0, "טרה"}, {"קילובייט|kb", "b", 1 / 1024.0, "קילובייט"},
        {"קלוריות|קלוריה|kcal|cal", "e", 1.0, "קלוריות"}, {"קילו?ג'?אול|קג'?אול|kj", "e", .239005736, "קילוג׳אול"}, {"כוחות? סוס|כ[\"״]ס|hp", "p", .745699872, "כוח סוס"}, {"קילוואט|kw", "p", 1.0, "קילוואט"}};
    static Object[] unit(String s) { for (Object[] u : U) if (s.trim().matches("(?iu)" + u[0])) return u; return null; }

    static final String[][] CITY = {{"תל אביב|ירושלים|ישראל|חיפה", "Asia/Jerusalem"}, {"לונדון|אנגליה|בריטניה|london", "Europe/London"}, {"פריז|צרפת|paris", "Europe/Paris"}, {"ברלין|גרמניה|מינכן", "Europe/Berlin"}, {"רומא|איטליה|מילאנו", "Europe/Rome"}, {"מדריד|ספרד|ברצלונה", "Europe/Madrid"}, {"אמסטרדם|הולנד", "Europe/Amsterdam"}, {"אתונה|יוון", "Europe/Athens"}, {"פראג|צ'כיה", "Europe/Prague"}, {"בודפשט|הונגריה", "Europe/Budapest"}, {"וינה|אוסטריה", "Europe/Vienna"}, {"ציריך|שווייץ|שוויץ", "Europe/Zurich"}, {"ורשה|פולין", "Europe/Warsaw"}, {"בוקרשט|רומניה", "Europe/Bucharest"}, {"מוסקבה|רוסיה", "Europe/Moscow"}, {"קייב|אוקראינה", "Europe/Kyiv"}, {"איסטנבול|טורקיה", "Europe/Istanbul"}, {"דובאי|אבו דאבי|אמירויות", "Asia/Dubai"}, {"ניו יורק|new york|מיאמי|בוסטון|וושינגטון", "America/New_York"}, {"שיקגו|טקסס|יוסטון", "America/Chicago"}, {"לוס אנג'?לס|סן פרנסיסקו|לאס וגאס|קליפורניה|סיאטל", "America/Los_Angeles"}, {"טורונטו", "America/Toronto"}, {"סאו פאולו|ברזיל|ריו", "America/Sao_Paulo"}, {"בואנוס איירס|ארגנטינה", "America/Argentina/Buenos_Aires"}, {"מקסיקו", "America/Mexico_City"}, {"טוקיו|יפן|tokyo", "Asia/Tokyo"}, {"סיאול|קוריאה", "Asia/Seoul"}, {"בייג'?ין|סין|שנחאי", "Asia/Shanghai"}, {"הונג קונג", "Asia/Hong_Kong"}, {"בנגקוק|תאילנד|פוקט", "Asia/Bangkok"}, {"סינגפור", "Asia/Singapore"}, {"הודו|מומבאי|דלהי|גואה", "Asia/Kolkata"}, {"וייטנאם|האנוי", "Asia/Ho_Chi_Minh"}, {"סידני|אוסטרליה|מלבורן", "Australia/Sydney"}, {"ניו זילנד|אוקלנד", "Pacific/Auckland"}, {"יוהנסבורג|דרום אפריקה|קייפטאון", "Africa/Johannesburg"}, {"קהיר|מצרים", "Africa/Cairo"}, {"אתיופיה|אדיס אבבה", "Africa/Addis_Ababa"}, {"גאורגיה|טביליסי", "Asia/Tbilisi"}, {"קפריסין|לרנקה", "Asia/Nicosia"}};
    static final String[] DAY = {"שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת", "ראשון"}, MON = {"ינואר", "פברואר", "מרץ", "אפריל", "מאי", "יוני", "יולי", "אוגוסט", "ספטמבר", "אוקטובר", "נובמבר", "דצמבר"};
    static String day(LocalDate d) { return DAY[d.getDayOfWeek().getValue() - 1]; }
    static String full(LocalDate d) { return "יום " + day(d) + ", " + d.getDayOfMonth() + " ב" + MON[d.getMonthValue() - 1] + " " + d.getYear(); }
    static final String DATE = "(\\d{1,2}(?:[./]\\d{1,2}(?:[./]\\d{2,4})?| ב?(?:ינואר|פברואר|מרץ|מרס|אפריל|מאי|יוני|יולי|אוגוסט|ספטמבר|אוקטובר|נובמבר|דצמבר)(?: \\d{4})?))";
    static LocalDate date(String s, LocalDate now, boolean ahead) {
        try {
            int d, mo = 0, y = 0;
            Matcher n = Pattern.compile("(\\d{1,2})[./](\\d{1,2})(?:[./](\\d{2,4}))?").matcher(s), w = Pattern.compile("(\\d{1,2}) ב?(\\p{L}+)(?: (\\d{4}))?").matcher(s);
            if (n.matches()) { d = Integer.parseInt(n.group(1)); mo = Integer.parseInt(n.group(2)); if (n.group(3) != null) y = Integer.parseInt(n.group(3)); if (y > 0 && y < 100) y += y > 40 ? 1900 : 2000; }
            else if (w.matches()) { d = Integer.parseInt(w.group(1)); for (int i = 0; i < 12; i++) if (MON[i].equals(w.group(2).replace("מרס", "מרץ"))) mo = i + 1; if (w.group(3) != null) y = Integer.parseInt(w.group(3)); }
            else return null;
            LocalDate r = LocalDate.of(y == 0 ? now.getYear() : y, mo, d);
            return y == 0 && ahead && r.isBefore(now) ? r.plusYears(1) : r;
        } catch (Exception e) { return null; }
    }

    /** A plain calculator: + - * / ^ % ( ). */
    static double calc(String s) { int[] p = {0}; double v = sum(s, p); if (p[0] != s.length()) throw new IllegalArgumentException(); return v; }
    private static double sum(String s, int[] p) { double v = mul(s, p); while (p[0] < s.length()) { char c = s.charAt(p[0]); if (c != '+' && c != '-') break; p[0]++; double r = mul(s, p); v = c == '+' ? v + r : v - r; } return v; }
    private static double mul(String s, int[] p) { double v = pow(s, p); while (p[0] < s.length()) { char c = s.charAt(p[0]); if (c != '*' && c != '/') break; p[0]++; double r = pow(s, p); v = c == '*' ? v * r : v / r; } return v; }
    private static double pow(String s, int[] p) { double v = one(s, p); if (p[0] < s.length() && s.charAt(p[0]) == '^') { p[0]++; return Math.pow(v, pow(s, p)); } return v; }
    private static double one(String s, int[] p) {
        if (p[0] >= s.length()) throw new IllegalArgumentException();
        char c = s.charAt(p[0]);
        if (c == '-') { p[0]++; return -one(s, p); }
        double v;
        if (c == '(') { p[0]++; v = sum(s, p); if (p[0] >= s.length() || s.charAt(p[0]++) != ')') throw new IllegalArgumentException(); }
        else { int i = p[0]; while (p[0] < s.length() && (Character.isDigit(s.charAt(p[0])) || s.charAt(p[0]) == '.')) p[0]++; if (i == p[0]) throw new IllegalArgumentException(); v = Double.parseDouble(s.substring(i, p[0])); }
        while (p[0] < s.length() && s.charAt(p[0]) == '%') { p[0]++; v /= 100; }
        return v;
    }
    static final String EN = "qwertyuiopasdfghjkl;'zxcvbnm,./", HE = "/'קראטוןםפשדגכעיחלךף,זסבהנמצתץ.";
    static String keys(String s, boolean toHe) { StringBuilder b = new StringBuilder(); for (char c : s.toLowerCase().toCharArray()) { int i = (toHe ? EN : HE).indexOf(c); b.append(i < 0 ? c : (toHe ? HE : EN).charAt(i)); } return b.toString(); }
    static int gematria(String s) { int n = 0; String a = "אבגדהוזחטיכלמנסעפצקרשת"; int[] v = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 200, 300, 400}; s = s.replace('ך', 'כ').replace('ם', 'מ').replace('ן', 'נ').replace('ף', 'פ').replace('ץ', 'צ'); for (char c : s.toCharArray()) { int i = a.indexOf(c); if (i >= 0) n += v[i]; } return n; }
    static String roman(int n) { int[] v = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1}; String[] r = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"}; StringBuilder b = new StringBuilder(); for (int i = 0; i < v.length; i++) while (n >= v[i]) { b.append(r[i]); n -= v[i]; } return b.toString(); }
    static String code(String s) { return "```\n" + s + "\n```"; }
    static String span(long days) { return days == 0 ? "זה היום" : days == 1 ? "מחר" : days == -1 ? "אתמול" : days > 0 ? "בעוד " + f(days) + " ימים" : "לפני " + f(-days) + " ימים"; }

    public static String answer(String text, ZonedDateTime now) { try { return find(text.trim().replaceAll("[\\u200e\\u200f]", "").replace('׳', '\''), now); } catch (Exception e) { return null; } }
    private static String find(String t, ZonedDateTime now) throws Exception {
        if (t.length() > 4000) return null;
        LocalDate today = now.toLocalDate();
        SecureRandom r = new SecureRandom();
        Matcher x;
        // text
        if ((x = m("(?:כמה מילים|ספור מילים|תספור (?:כמה )?מילים)(?: יש)?(?: ב(?:טקסט|משפט|זה|הודעה))?\\s*[:\\n]\\s*(.+)", t)) != null) { String s = x.group(1).trim(); return "**" + f(s.split("\\s+").length) + "** מילים, " + f(s.length()) + " תווים, " + f(s.replaceAll("\\s", "").length()) + " בלי רווחים."; }
        if ((x = m("(?:תהפוך|הפוך) (?:את )?(?:ה)?(?:טקסט|סדר)(?: הזה)?\\s*[:\\n]\\s*(.+)", t)) != null) return code(new StringBuilder(x.group(1).trim()).reverse().toString());
        if ((x = m("(?:תמיין|מיין|סדר)(?: לפי)?(?: את)?(?: ה)?(?: ?א[\"״]?ב| ?רשימה| ?שורות)?(?: הזאת| הזו)?\\s*[:\\n]\\s*(.+)", t)) != null && x.group(1).matches("(?s).*[\\n,].*")) { String[] l = x.group(1).trim().split("\\s*[\\n,]\\s*"); Arrays.sort(l); return "- " + String.join("\n- ", l); }
        if ((x = m("(?:תסיר|הסר|תוריד) כפילויות\\s*[:\\n]\\s*(.+)", t)) != null) { Set<String> s = new LinkedHashSet<>(Arrays.asList(x.group(1).trim().split("\\s*[\\n,]\\s*"))); return "- " + String.join("\n- ", s); }
        if ((x = m("(?:תערבב|ערבב)(?: את)?(?: הרשימה)?\\s*[:\\n]\\s*(.+)", t)) != null) { List<String> l = new ArrayList<>(Arrays.asList(x.group(1).trim().split("\\s*[\\n,]\\s*"))); Collections.shuffle(l, r); StringBuilder b = new StringBuilder(); for (int i = 0; i < l.size(); i++) b.append(i + 1).append(". ").append(l.get(i)).append('\n'); return b.toString().trim(); }
        if ((x = m("(?:תסיר|הסר|תוריד|בלי) ניקוד\\s*[:\\n]\\s*(.+)", t)) != null) return x.group(1).trim().replaceAll("[\\u0591-\\u05c7&&[^\\u05be]]", "");
        if ((x = m("(?:לאותיות גדולות|אותיות גדולות|uppercase)\\s*[:\\n]\\s*(.+)", t)) != null) return code(x.group(1).trim().toUpperCase(Locale.ROOT));
        if ((x = m("(?:לאותיות קטנות|אותיות קטנות|lowercase)\\s*[:\\n]\\s*(.+)", t)) != null) return code(x.group(1).trim().toLowerCase(Locale.ROOT));
        if ((x = m("(?:תתקן|תקן|תהפוך) (?:לי )?(?:את ה)?(?:מקלדת|שפת מקלדת|ג'?יבריש)\\s*[:\\n]\\s*(.+)", t)) != null) { String s = x.group(1).trim(); return code(keys(s, !s.matches("(?s).*[א-ת].*"))); }
        if ((x = m("(?:מה ה)?גימטרי?יה (?:של )?([א-ת\\s\"״']+)", t)) != null) return x.group(1).trim() + " = **" + gematria(x.group(1)) + "**";
        if ((x = m("(?:base64|קודד(?: ל-?)? ?base64)\\s*[:\\n]\\s*(.+)", t)) != null) return code(Base64.getEncoder().encodeToString(x.group(1).trim().getBytes(StandardCharsets.UTF_8)));
        if ((x = m("(?:פענח|תפענח|decode)(?: מ-?)? ?base64\\s*[:\\n]\\s*(\\S+)", t)) != null) return code(new String(Base64.getDecoder().decode(x.group(1)), StandardCharsets.UTF_8));
        if ((x = m("(?:sha-?256|האש)(?: של)?\\s*[:\\n]\\s*(.+)", t)) != null) { StringBuilder b = new StringBuilder(); for (byte q : java.security.MessageDigest.getInstance("SHA-256").digest(x.group(1).trim().getBytes(StandardCharsets.UTF_8))) b.append(String.format("%02x", q)); return code(b.toString()); }
        if ((x = m("(?:קודד קישור|url ?encode)\\s*[:\\n]\\s*(.+)", t)) != null) return code(java.net.URLEncoder.encode(x.group(1).trim(), "UTF-8"));
        if ((x = m("(?:פענח קישור|url ?decode)\\s*[:\\n]\\s*(.+)", t)) != null) return code(java.net.URLDecoder.decode(x.group(1).trim(), "UTF-8"));
        if (t.length() > 110) return null;
        // chance
        if (m("(?:תטיל |הטל |תזרוק |זרוק )?מטבע|עץ או פלי|coin flip", t) != null) return r.nextBoolean() ? "**עץ**" : "**פלי**";
        if ((x = m("(?:תטיל|הטל|תזרוק|זרוק|תגלגל|גלגל)(?: לי)? (קובי(?:י)?ה|(?:2|שתי|שתיים|שני) קוביות)", t)) != null) { int a = r.nextInt(6) + 1, b = r.nextInt(6) + 1; return x.group(1).startsWith("קובי") ? "**" + a + "**" : "**" + a + "** ו-**" + b + "**, ביחד " + (a + b); }
        if ((x = m("(?:תבחר |תגריל |תן |תן לי |מספר אקראי |הגרל )?(?:לי )?(?:מספר )?(?:אקראי )?(?:בין|מ-?) ?(\\d{1,9}) (?:ל|עד|ו)-? ?(\\d{1,9})", t)) != null && t.matches("(?s).*(תבחר|תגריל|אקראי|הגרל|תן).*")) { long a = Long.parseLong(x.group(1)), b = Long.parseLong(x.group(2)); return "**" + (Math.min(a, b) + (long) (r.nextDouble() * (Math.abs(b - a) + 1))) + "**"; }
        if ((x = m("(?:תבחר|תחליט|תגריל)(?: לי)?(?: בין)?:? (.{2,30}?) או (.{2,30}?)", t)) != null && !t.matches(".*(הכי|זול|טוב|מחיר).*")) return "**" + (r.nextBoolean() ? x.group(1) : x.group(2)).trim() + "**";
        if ((x = m("(?:תיצור|צור|תן|תמציא|תכין)(?: לי)? סיסמ[הא](?: חזקה)?(?: (?:של|באורך) (\\d{1,2})(?: תווים)?)?", t)) != null) { int n = x.group(1) == null ? 16 : Math.max(8, Math.min(64, Integer.parseInt(x.group(1)))); String a = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789!@#$%&*?"; StringBuilder b = new StringBuilder(); for (int i = 0; i < n; i++) b.append(a.charAt(r.nextInt(a.length()))); return code(b.toString()) + "\nנוצרה בטלפון ולא נשלחה לשום מקום. היא נשארת בשיחה, אז כדאי למחוק אחרי ששמרת."; }
        if ((x = m("(?:תיצור|צור|תן)(?: לי)? (?:קוד|פין|pin)(?: של)? (\\d) ספרות", t)) != null) { StringBuilder b = new StringBuilder(); for (int i = 0; i < Integer.parseInt(x.group(1)); i++) b.append(r.nextInt(10)); return "**" + b + "**"; }
        // time and dates
        if (m("מה השעה(?: עכשיו)?|what time is it", t) != null) return "**" + String.format("%02d:%02d", now.getHour(), now.getMinute()) + "**";
        if ((x = m("(?:מה השעה|איזו שעה)(?: עכשיו)? (?:ב|אצלם ב)-?([\\p{L}' ]+)", t)) != null) for (String[] c : CITY) if (x.group(1).trim().matches("(?iu)" + c[0])) { ZonedDateTime z = now.withZoneSameInstant(ZoneId.of(c[1])); int g = (z.getOffset().getTotalSeconds() - now.getOffset().getTotalSeconds()) / 60; return "**" + String.format("%02d:%02d", z.getHour(), z.getMinute()) + "** ב" + x.group(1).trim() + (z.toLocalDate().equals(today) ? "" : ", יום " + day(z.toLocalDate())) + (g == 0 ? ", כמו כאן." : ". הפרש של " + f(Math.abs(g) / 60.0) + " שעות " + (g > 0 ? "קדימה." : "אחורה.")); }
        if (m("(?:מה התאריך|איזה תאריך|איזה יום)(?: היום)?|what(?:'s| is) the date(?: today)?", t) != null) return full(today) + ".";
        if (m("(?:איזה|מה מספר ה) ?שבוע (?:בשנה|זה|היום|עכשיו)(?: בשנה)?", t) != null) return "שבוע **" + now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) + "** בשנה.";
        if ((x = m("(?:איזה יום|באיזה יום)(?: יוצא| נופל| היה| יהיה| חל)? (?:ה|ב)?-?" + DATE, t)) != null) { LocalDate d = date(x.group(1), today, true); return d == null ? null : full(d) + ", " + span(ChronoUnit.DAYS.between(today, d)) + "."; }
        if ((x = m("(?:כמה (?:ימים|זמן)(?: יש| נשאר| נשארו)?|עוד כמה (?:ימים|זמן))(?: יש)?(?: מהיום| מעכשיו)? (?:עד|ל)(?: ?ה)?-? ?" + DATE, t)) != null) { LocalDate d = date(x.group(1), today, true); if (d == null) return null; long n = ChronoUnit.DAYS.between(today, d); return "**" + f(n) + "** ימים, " + full(d) + ". זה " + f(n / 7) + " שבועות ו-" + (n % 7) + " ימים."; }
        if ((x = m("(?:כמה ימים(?: עברו)?) מ(?:אז )?(?:ה)?-? ?" + DATE, t)) != null) { LocalDate d = date(x.group(1), today, false); if (d == null) return null; if (d.isAfter(today) && x.group(1).split("[./ ]").length < 3) d = d.minusYears(1); return "**" + f(ChronoUnit.DAYS.between(d, today)) + "** ימים עברו מאז " + full(d) + "."; }
        if ((x = m("(?:איזה|מה)(?: ה)? ?(?:תאריך|יום)(?: יהיה| זה)? (?:ב)?עוד (\\d{1,5}) (ימים|שבועות|חודשים|שנים)", t)) != null) { long n = Long.parseLong(x.group(1)); String u = x.group(2); return full(u.equals("ימים") ? today.plusDays(n) : u.equals("שבועות") ? today.plusWeeks(n) : u.equals("חודשים") ? today.plusMonths(n) : today.plusYears(n)) + "."; }
        if ((x = m("(?:איזה|מה)(?: ה)? ?(?:תאריך|יום) היה לפני (\\d{1,5}) (ימים|שבועות|חודשים|שנים)", t)) != null) { long n = Long.parseLong(x.group(1)); String u = x.group(2); return full(u.equals("ימים") ? today.minusDays(n) : u.equals("שבועות") ? today.minusWeeks(n) : u.equals("חודשים") ? today.minusMonths(n) : today.minusYears(n)) + "."; }
        if ((x = m("(?:בן|בת) כמה (?:מי ש)?נולדה? ב-? ?" + DATE, t)) != null) { LocalDate d = date(x.group(1), today, false); if (d == null || x.group(1).split("[./ ]").length < 3) return null; Period p = Period.between(d, today); LocalDate b = d.withYear(today.getYear()); if (b.isBefore(today)) b = b.plusYears(1); return "**" + p.getYears() + "** שנים, " + p.getMonths() + " חודשים ו-" + p.getDays() + " ימים. יום ההולדת הבא " + span(ChronoUnit.DAYS.between(today, b)) + "."; }
        if ((x = m("(?:האם )?(\\d{4}) (?:היא )?(?:שנה )?מעוברת", t)) != null) return Year.isLeap(Integer.parseInt(x.group(1))) ? "כן, ב-" + x.group(1) + " יש 29 בפברואר." : "לא, ב-" + x.group(1) + " יש 28 ימים בפברואר.";
        if (m("(?:עוד )?כמה (?:זמן|שעות|דקות) (?:נשאר |יש )?עד (?:חצות|סוף היום)", t) != null) { long n = 1440 - now.getHour() * 60L - now.getMinute(); return "**" + n / 60 + "** שעות ו-" + n % 60 + " דקות."; }
        if ((x = m("כמה זמן (?:יש )?(?:בין|מ-?) ?(\\d{1,2}):(\\d{2}) (?:ל|עד|ו)-? ?(\\d{1,2}):(\\d{2})", t)) != null) { int n = Integer.parseInt(x.group(3)) * 60 + Integer.parseInt(x.group(4)) - Integer.parseInt(x.group(1)) * 60 - Integer.parseInt(x.group(2)); if (n < 0) n += 1440; return "**" + n / 60 + ":" + String.format("%02d", n % 60) + "** שעות (" + f(n / 60.0) + ")."; }
        // money
        if ((x = m("(?:כמה (?:זה|יוצא|הם|אחוז זה)? ?)?" + N + " ?(?:%|אחוז(?:ים)?) (?:מ|מתוך |של )-? ?" + N, t)) != null) return "**" + f(d(x.group(1)) * d(x.group(2)) / 100) + "**";
        if ((x = m("(?:כמה אחוז(?:ים)?|איזה אחוז)(?: זה| הם| מהווים)? " + N + " (?:מ|מתוך |של )-? ?" + N, t)) != null) return "**" + f(d(x.group(1)) / d(x.group(2)) * 100) + "%**";
        if ((x = m("(?:כמה (?:זה|יוצא|עולה) ?)?" + N + "(?: ?(?:שקל(?:ים)?|₪|ש[\"״]ח))? (?:אחרי|עם|פחות|בהנחה של|אחרי הנחה של)(?: הנחה של)? ?" + N + " ?(?:%|אחוז(?:ים)?)(?: הנחה)?", t)) != null && t.matches("(?s).*(הנחה|פחות).*")) { double a = d(x.group(1)), p = d(x.group(2)); return "**" + f(a * (1 - p / 100)) + "**, חסכת " + f(a * p / 100) + "."; }
        if ((x = m("(?:כמה (?:זה|יוצא) ?)?" + N + "(?: ?(?:שקל(?:ים)?|₪|ש[\"״]ח))? (?:ועוד|פלוס) ?" + N + " ?(?:%|אחוז(?:ים)?)", t)) != null) return "**" + f(d(x.group(1)) * (1 + d(x.group(2)) / 100)) + "**";
        if ((x = m("(?:כמה (?:זה|יוצא) ?)?" + N + "(?: ?(?:שקל(?:ים)?|₪|ש[\"״]ח))? (?:כולל|עם|פלוס|ועוד) מע[\"״]?מ", t)) != null) return "**" + f(d(x.group(1)) * 1.18) + "** לפי מע״מ של 18%. המע״מ עצמו: " + f(d(x.group(1)) * .18) + ".";
        if ((x = m("(?:כמה (?:זה|יוצא) ?)?" + N + "(?: ?(?:שקל(?:ים)?|₪|ש[\"״]ח))? (?:בלי|ללא|לפני) מע[\"״]?מ", t)) != null) return "**" + f(d(x.group(1)) / 1.18) + "** לפי מע״מ של 18%. המע״מ בפנים: " + f(d(x.group(1)) - d(x.group(1)) / 1.18) + ".";
        if ((x = m("(?:כמה )?טיפ(?: של)? " + N + " ?(?:%|אחוז(?:ים)?) (?:על|מ)-? ?" + N, t)) != null) { double p = d(x.group(1)), a = d(x.group(2)); return "טיפ **" + f(a * p / 100) + "**, ביחד " + f(a * (1 + p / 100)) + "."; }
        if ((x = m("(?:תחלק|לחלק|חלק)(?: חשבון(?: של)?)? " + N + "(?: ?(?:שקל(?:ים)?|₪|ש[\"״]ח))? (?:ל|בין )-? ?(\\d{1,3})(?: אנשים| חברים)?(?: (?:עם|כולל|פלוס) (?:טיפ (?:של )?)?" + N + " ?(?:%|אחוז(?:ים)?)(?: טיפ)?)?", t)) != null) { double a = d(x.group(1)) * (1 + (x.group(3) == null ? 0 : d(x.group(3)) / 100)); return "**" + f(a / Integer.parseInt(x.group(2))) + "** לכל אחד" + (x.group(3) == null ? "." : ", מתוך " + f(a) + " כולל הטיפ."); }
        if ((x = m("(?:מה |כמה )?(?:(?:ה)?(?:החזר|תשלום) (?:ה)?חודשי|(?:אני )?(?:אחזיר|אשלם|מחזיר|משלם|מחזירים|משלמים)(?: כל חודש| בחודש| לחודש)?) (?:על|של|ל)(?: ?ה?לוואה(?: של)?| ?משכנתא(?: של)?)? ?" + N + "(?: שקל(?:ים)?| ש[\"״]ח| ₪)? (?:ב|לפי )-? ?(?:ריבית(?: שנתית)?(?: של)? ?)?" + N + " ?(?:%|אחוז(?:ים)?)(?: ריבית)?(?: שנתית| בשנה)?,? (?:ל|על |למשך )-? ?(\\d{1,3}) (שנים|חודשים|שנה)", t)) != null) { double a = d(x.group(1)), i = d(x.group(2)) / 1200; int n = Integer.parseInt(x.group(3)) * (x.group(4).startsWith("שנ") ? 12 : 1); double q = i == 0 ? a / n : a * i / (1 - Math.pow(1 + i, -n)); return "**" + f(q) + "** לחודש. בסך הכול " + f(q * n) + ", מזה ריבית " + f(q * n - a) + "."; }
        if ((x = m("כמה (?:יהיה|יהיו|יצמח|זה יהיה)?(?: לי)? ?" + N + " (?:ב|לפי )-? ?" + N + " ?(?:%|אחוז(?:ים)?)(?: בשנה| שנתי)? (?:אחרי|תוך|למשך|ל-?) ?(\\d{1,3}) שנים", t)) != null) { double a = d(x.group(1)), v = a * Math.pow(1 + d(x.group(2)) / 100, Integer.parseInt(x.group(3))); return "**" + f(v) + "**, רווח של " + f(v - a) + " בריבית דריבית."; }
        if ((x = m("(?:כמה (?:זה )?)?" + N + "(?: ?(?:שקל(?:ים)?|₪))? (?:ל|ב)?שעה (?:זה )?(?:ל|ב)חודש", t)) != null) return "**" + f(d(x.group(1)) * 182) + "** לחודש במשרה מלאה של 182 שעות, ברוטו.";
        if ((x = m("(?:ממוצע|מה הממוצע)(?: של)?:? ([\\d.,\\s]+(?: ו-?\\d[\\d.]*)?)", t)) != null) { double s = 0, lo = 1e300, hi = -1e300; int n = 0; Matcher q = Pattern.compile("\\d+(?:\\.\\d+)?").matcher(x.group(1)); while (q.find()) { double v = Double.parseDouble(q.group()); s += v; n++; lo = Math.min(lo, v); hi = Math.max(hi, v); } return n < 2 ? null : "ממוצע **" + f(s / n) + "**, סכום " + f(s) + ", הנמוך " + f(lo) + ", הגבוה " + f(hi) + "."; }
        // numbers
        if ((x = m("(?:מה ה)?שורש(?: ריבועי)?(?: של)? " + N, t)) != null) return "**" + f(Math.sqrt(d(x.group(1))), 6) + "**";
        if ((x = m("(?:האם )?(\\d{1,12}) (?:הוא )?(?:מספר )?ראשוני", t)) != null) { long n = Long.parseLong(x.group(1)); if (n < 2) return "לא."; for (long i = 2; i * i <= n; i++) if (n % i == 0) return "לא. " + f(n) + " = " + f(i) + " × " + f(n / i) + "."; return "כן, " + f(n) + " ראשוני."; }
        if ((x = m("(\\d{1,18}) (?:ב|ל)(?:בינארי|בסיס 2)", t)) != null) return "**" + Long.toBinaryString(Long.parseLong(x.group(1))) + "**";
        if ((x = m("([01]{2,62}) (?:מבינארי|בינארי ל(?:עשרוני|מספר))", t)) != null) return "**" + f(Long.parseLong(x.group(1), 2)) + "**";
        if ((x = m("(\\d{1,18}) (?:ב|ל)(?:הקסדצימלי|הקס|hex)", t)) != null) return "**" + Long.toHexString(Long.parseLong(x.group(1))).toUpperCase(Locale.ROOT) + "**";
        if ((x = m("(\\d{1,4}) (?:ב|ל)?ספרות רומיות", t)) != null && Integer.parseInt(x.group(1)) > 0 && Integer.parseInt(x.group(1)) < 4000) return "**" + roman(Integer.parseInt(x.group(1))) + "**";
        // units
        if ((x = m("(?:כמה (?:זה|הם)? ?|תמיר |המר )?(?:" + N + " )(מעלות (?:צלזיוס|פרנהייט)|צלזיוס|פרנהייט|°?[cf]) (?:ל|ב|זה כמה )-? ?(צלזיוס|פרנהייט|°?[cf])", t)) != null) { boolean c = x.group(2).matches("(?iu).*(צלזיוס|c)"), to = x.group(3).matches("(?iu).*(צלזיוס|c)"); double v = d(x.group(1)); if (c != to) return "**" + f(c ? v * 9 / 5 + 32 : (v - 32) * 5 / 9, 1) + "°** " + (c ? "פרנהייט" : "צלזיוס"); }
        if ((x = m("(?:כמה (?:זה|הם)? ?|תמיר |המר )?" + N + " ?([\\p{L}\"״'/ ]{1,18}?) (?:ל|ב|זה כמה |הם כמה )-? ?([\\p{L}\"״'/ ]{1,18})", t)) != null) { Object[] a = unit(x.group(2)), b = unit(x.group(3)); if (a != null && b != null && a != b && a[1].equals(b[1])) { double v = d(x.group(1)) * (Double) a[2] / (Double) b[2]; return "**" + f(v, Math.abs(v) < 1 ? 4 : 2) + "** " + b[3]; } }
        if ((x = m("כמה ([\\p{L}\"״'/]{1,14}) (?:יש )?ב-? ?" + N + " ?([\\p{L}\"״'/ ]{1,18})", t)) != null) { Object[] b = unit(x.group(1)), a = unit(x.group(3)); if (a != null && b != null && a != b && a[1].equals(b[1])) { double v = d(x.group(2)) * (Double) a[2] / (Double) b[2]; return "**" + f(v, Math.abs(v) < 1 ? 4 : 2) + "** " + b[3]; } }
        if ((x = m("(?:כמה (?:זה|הם|יוצא)? ?|תחשב |חשב )?([\\d\\s().,+*/xX×÷^%−–-]{3,80}) ?=?", t)) != null) {
            String e = x.group(1).replaceAll("(?<=\\d),(?=\\d{3})", "").replaceAll("[xX×]", "*").replace("÷", "/").replaceAll("[−–]", "-").replaceAll("\\s+", "").replaceAll("(?<=[\\d)])\\(", "*(");
            if (e.matches(".*\\d[+*/^%-].*") && !e.matches("\\d{1,2}[-/]\\d{1,2}[-/]\\d{2,4}|0\\d{1,2}-?\\d{7}") && !e.contains(",")) return "**" + f(calc(e), 6) + "**";
        }
        return null;
    }

    // ---- pages of the phone's settings, and other places that open with one tap
    static final String[][] OPEN = {
        {"wi-?fi|וויי?פיי|ויי?פיי|אינטרנט אלחוטי|רשתות?", "android.settings.WIFI_SETTINGS", "Wi-Fi"}, {"בלוטות'?|bluetooth", "android.settings.BLUETOOTH_SETTINGS", "בלוטות׳"}, {"סוללה|battery", "android.intent.action.POWER_USAGE_SUMMARY", "סוללה"}, {"אחסון|storage", "android.settings.INTERNAL_STORAGE_SETTINGS", "אחסון"},
        {"תצוגה|מסך|display", "android.settings.DISPLAY_SETTINGS", "תצוגה"}, {"צליל(?:ים)?|sound", "android.settings.SOUND_SETTINGS", "צלילים"}, {"אפליקציות|apps", "android.settings.APPLICATION_SETTINGS", "אפליקציות"}, {"מיקום|location", "android.settings.LOCATION_SOURCE_SETTINGS", "מיקום"}, {"התראות|notifications", "android.settings.ALL_APPS_NOTIFICATION_SETTINGS", "התראות"},
        {"נגישות|accessibility", "android.settings.ACCESSIBILITY_SETTINGS", "נגישות"}, {"שפה|שפות|language", "android.settings.LOCALE_SETTINGS", "שפה"}, {"מקלדת|keyboard", "android.settings.INPUT_METHOD_SETTINGS", "מקלדת"}, {"תאריך ושעה|תאריך|שעה", "android.settings.DATE_SETTINGS", "תאריך ושעה"}, {"אבטחה|security", "android.settings.SECURITY_SETTINGS", "אבטחה"}, {"פרטיות|privacy", "android.settings.PRIVACY_SETTINGS", "פרטיות"},
        {"נתונים|גלישה|שימוש בנתונים|data", "android.settings.DATA_USAGE_SETTINGS", "שימוש בנתונים"}, {"נדידה|roaming", "android.settings.DATA_ROAMING_SETTINGS", "נדידה"}, {"nfc|תשלום ללא מגע", "android.settings.NFC_SETTINGS", "NFC"}, {"vpn", "android.settings.VPN_SETTINGS", "VPN"}, {"מצב טיסה|airplane", "android.settings.AIRPLANE_MODE_SETTINGS", "מצב טיסה"}, {"נא לא להפריע|dnd", "android.settings.ZEN_MODE_SETTINGS", "נא לא להפריע"}, {"חיסכון(?: ב)?(?:סוללה)?|battery saver", "android.settings.BATTERY_SAVER_SETTINGS", "חיסכון בסוללה"},
        {"חשבונות|accounts", "android.settings.SYNC_SETTINGS", "חשבונות"}, {"הדפסה|מדפסת|print", "android.settings.ACTION_PRINT_SETTINGS", "הדפסה"}, {"שיקוף|שידור מסך|cast", "android.settings.CAST_SETTINGS", "שיקוף מסך"}, {"אפליקציות ברירת מחדל|ברירת מחדל", "android.settings.MANAGE_DEFAULT_APPS_SETTINGS", "ברירות מחדל"}, {"על הטלפון|אודות|about", "android.settings.DEVICE_INFO_SETTINGS", "על הטלפון"}, {"מפתחים|developer", "android.settings.APPLICATION_DEVELOPMENT_SETTINGS", "אפשרויות מפתח"}, {"טביעת אצבע|ביומטרי|זיהוי פנים", "android.settings.BIOMETRIC_ENROLL", "ביומטרי"}};
    static final String[][] PLACE = {{"(?:את )?ה?מצלמה|תצלם(?: לי)?(?: תמונה)?", "android.media.action.STILL_IMAGE_CAMERA", "המצלמה פתוחה."}, {"תצלם(?: לי)? (?:סרטון|וידאו)|מצלמת וידאו", "android.media.action.VIDEO_CAMERA", "המצלמה פתוחה על וידאו."}, {"(?:את )?ה?שעונים(?: המעוררים)?|אילו שעונים (?:יש לי|מוגדרים)", "android.intent.action.SHOW_ALARMS", "אלה השעונים שלך."}, {"(?:את )?ה?טיימרים", "android.intent.action.SHOW_TIMERS", "אלה הטיימרים שלך."}, {"(?:את )?ה?חייגן", "android.intent.action.DIAL", "החייגן פתוח."}, {"(?:את )?ה?הורדות", "android.intent.action.VIEW_DOWNLOADS", "ההורדות פתוחות."}, {"חיפוש קולי", "android.speech.action.WEB_SEARCH", "אפשר לדבר."}};
    /** {intent action or address, what to say}, or null. */
    public static String[] open(String text) {
        String t = text.trim().replaceAll("[\\u200e\\u200f]", "");
        if (t.length() > 90) return null;
        Matcher x;
        String go = "(?:תפתח|פתח|לפתוח|תיכנס ל|כנס ל|open)(?: לי)? ?(?:את )?";
        if ((x = m(go + "(?:ה)?הגדרות (?:של )?(.{2,24})", t)) != null) for (String[] o : OPEN) if (x.group(1).trim().matches("(?iu)ה?(?:" + o[0] + ")")) return new String[]{o[1], "פתחתי הגדרות: " + o[2] + "."};
        for (String[] p : PLACE) if (m("(?:" + go + ")?(?:" + p[0] + ")", t) != null && (t.matches("(?s).*(פתח|open|תצלם|אילו|לפתוח|חיפוש).*"))) return new String[]{p[1], p[2]};
        try {
            if ((x = m("(?:תחפש|חפש)(?: לי)? (?:ב)?(?:יוטיוב|youtube) (.{2,60})|(?:תחפש|חפש)(?: לי)? (.{2,60}) ב(?:יוטיוב|youtube)", t)) != null) { String q = (x.group(1) != null ? x.group(1) : x.group(2)).trim(); return new String[]{"https://www.youtube.com/results?search_query=" + java.net.URLEncoder.encode(q, "UTF-8"), "פתחתי ביוטיוב: " + q + "."}; }
            if ((x = m("(?:תפתח|פתח) (?:ב)?(?:גוגל|google) (?:חיפוש )?(?:של |על )?(.{2,60})", t)) != null) return new String[]{"https://www.google.com/search?q=" + java.net.URLEncoder.encode(x.group(1).trim(), "UTF-8"), "פתחתי בגוגל: " + x.group(1).trim() + "."};
            if ((x = m("(?:תנווט|נווט|סע|קח אותי)(?: אותי)?(?: (?:ב|עם )(?:וויז|waze))? ל-?(.{2,50}?)(?: (?:ב|עם )(?:וויז|waze))?", t)) != null && t.matches("(?isu).*(וויז|waze).*")) return new String[]{"https://waze.com/ul?navigate=yes&q=" + java.net.URLEncoder.encode(x.group(1).trim(), "UTF-8"), "פתחתי ב-Waze: " + x.group(1).trim() + "."};
        } catch (java.io.UnsupportedEncodingException e) { return null; }
        return null;
    }
}
