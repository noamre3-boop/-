package com.noam.qwen4;

import org.json.*;
import java.util.*;
import java.util.regex.*;

/** Weather and exchange rates, straight from an open service. One second, no model. */
public final class Live {
    public interface Here { /** latitude, longitude, or null */ double[] get() throws Exception; }
    static final Pattern WEATHER = Pattern.compile("(?iu)^(?:קיו[, ]+)?(?:תגיד לי |תבדוק |בדוק |תראה לי )?(?:מה |איך |מהו )?(?:יהיה |יש )?(?:ה?מזג ה?אוו?יר|ה?טמפרטורה|ה?תחזית)(?: יהיה| צפוי| הצפוי)?(.*?)[ ?.!]*$|^(?:האם )?(?:יירד|ירד|יהיה|צפוי) גשם(.*?)[ ?.!]*$|^כמה (?:מעלות|חם|קר)(?: יש| יהיה)?(.*?)[ ?.!]*$");
    static final Pattern MONEY = Pattern.compile("(?iu)^(?:קיו[, ]+)?(?:תמיר |המר |תגיד לי )?(?:כמה (?:זה|שווים|שווה|הם) )?([\\d,]+(?:\\.\\d+)?)?\\s*(\\$|€|£|₪|[\\p{L}\"״]+(?: אמריקאי| שטרלינג| יפני)?)\\s+(?:ל|ב|זה כמה ב|כמה זה ב|שווה כמה ב|to |in )-?\\s*(\\$|€|£|₪|[\\p{L}\"״]+)[ ?.!]*$|^(?:מה |מהו )?(?:ה?שער|ה?מחיר)(?: של)? ה?(דולר|יורו|אירו|פאונד|ליש\"ט|פרנק|ין)(?: היום| עכשיו)?[ ?.!]*$");
    static String code(String s) {
        String x = s.replaceAll("^ה", "").toLowerCase();
        String[][] c = {{"\\$|דולר(ים)?( אמריקאי)?|usd|dollars?", "USD"}, {"€|יורו|אירו|euros?|eur", "EUR"}, {"£|פאונד(ים)?|ליש[\"״]ט|לירות( שטרלינג)?|gbp|pounds?", "GBP"}, {"₪|שקל(ים)?|ש[\"״]ח|ils|nis|shekels?", "ILS"}, {"ין( יפני)?|yen|jpy", "JPY"}, {"פרנק(ים)?|chf", "CHF"}, {"באט|baht|thb", "THB"}, {"לירה טורקית|try", "TRY"}, {"זלוטי|pln", "PLN"}, {"דירהם|aed", "AED"}};
        for (String[] k : c) if (x.matches(k[0])) return k[1];
        return null;
    }
    static String money(String t) throws Exception {
        Matcher m = MONEY.matcher(t.trim());
        if (!m.matches()) return null;
        String a = m.group(4) != null ? code(m.group(4)) : code(m.group(2)), b = m.group(4) != null ? "ILS" : code(m.group(3));
        if (a == null || b == null || a.equals(b)) return null;
        double n = m.group(1) == null ? 1 : Double.parseDouble(m.group(1).replace(",", ""));
        JSONObject j = new JSONObject(Web.get("https://open.er-api.com/v6/latest/" + a, null)[2]);
        double r = j.getJSONObject("rates").getDouble(b);
        Map<String, String> s = new HashMap<>();
        for (String[] k : new String[][]{{"USD", "$"}, {"EUR", "€"}, {"GBP", "£"}, {"ILS", "₪"}, {"JPY", "¥"}}) s.put(k[0], k[1]);
        return "**" + Instant.f(n) + " " + s.getOrDefault(a, a) + " = " + Instant.f(n * r) + " " + s.getOrDefault(b, b) + "**\nשער " + Instant.f(r, 4) + ", מתעדכן פעם ביום. בנק או כרטיס אשראי יוסיפו עמלה.";
    }
    static String sky(int c) { return c == 0 ? "בהיר" : c <= 2 ? "מעונן חלקית" : c == 3 ? "מעונן" : c <= 48 ? "ערפל" : c <= 57 ? "טפטוף" : c <= 67 ? "גשם" : c <= 77 ? "שלג" : c <= 82 ? "ממטרים" : c <= 86 ? "שלג" : "סופת ברקים"; }
    static String weather(String t, Here here) throws Exception {
        Matcher m = WEATHER.matcher(t.trim());
        if (!m.matches()) return null;
        String rest = "";
        for (int i = 1; i <= 3; i++) if (m.group(i) != null) rest = m.group(i);
        boolean week = rest.matches("(?u).*(השבוע|לשבוע|סוף השבוע|הקרוב).*"), tomorrow = rest.matches("(?u).*(?<!א)מחר.*") && !rest.contains("מחרתיים"), after = rest.contains("מחרתיים");
        String city = (" " + rest + " ").replaceAll("(?u) (ל|ב)?(מחרתיים|מחר|היום|עכשיו|השבוע|שבוע|הקרוב|סוף|כרגע|בבוקר|בערב|בצהריים|בלילה|בחוץ|אצלי|כאן|פה|לי|צפוי|יהיה|של|יש)(?= )", " ").replaceAll("(?u) (ל|ב)?(מחרתיים|מחר|היום|עכשיו|השבוע|שבוע|הקרוב)(?= )", " ").trim();
        if (city.length() > 25) return null; // more was asked than the weather
        city = city.replaceFirst("^ב-?(?=[א-ת]{3})", "").trim();
        double lat, lon; String name;
        if (city.isEmpty()) {
            double[] h = here.get();
            if (h == null) return null;
            lat = h[0]; lon = h[1]; name = "במיקום שלך";
        } else {
            double[] big = null;
            for (Object[] k : new Object[][]{{"תל אביב.*|ת[\"״]א", 32.08, 34.78}, {"ירושלים", 31.77, 35.21}, {"חיפה", 32.79, 34.99}, {"באר שבע", 31.25, 34.79}, {"אילת", 29.56, 34.95}, {"נתניה", 32.32, 34.85}, {"אשדוד", 31.80, 34.65}, {"אשקלון", 31.67, 34.57}, {"ראשון לציון|ראשון", 31.97, 34.79}, {"פתח תקו?וה", 32.09, 34.88}, {"טבריה", 32.79, 35.53}, {"רחובות", 31.89, 34.81}, {"קריית גת|קרית גת", 31.61, 34.77}, {"מודיעין", 31.90, 35.01}, {"הרצליה", 32.16, 34.84}}) if (city.matches((String) k[0])) big = new double[]{(double) k[1], (double) k[2]};
            if (big != null) { lat = big[0]; lon = big[1]; name = "ב" + city; } else {
            JSONArray r = new JSONObject(Web.get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=he&name=" + Web.enc(city), null)[2]).optJSONArray("results");
            if (r == null || r.length() == 0) return null;
            JSONObject o = r.getJSONObject(0); lat = o.getDouble("latitude"); lon = o.getDouble("longitude"); name = "ב" + o.optString("name", city); }
        }
        JSONObject j = new JSONObject(Web.get("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon + "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code&timezone=auto&forecast_days=7", null)[2]);
        JSONObject d = j.getJSONObject("daily"), c = j.getJSONObject("current");
        JSONArray hi = d.getJSONArray("temperature_2m_max"), lo = d.getJSONArray("temperature_2m_min"), p = d.getJSONArray("precipitation_probability_max"), w = d.getJSONArray("weather_code"), day = d.getJSONArray("time");
        if (week) {
            StringBuilder b = new StringBuilder("**השבוע " + name + "**\n\n| יום | מעלות | גשם | |\n|---|---|---|---|\n");
            for (int i = 0; i < day.length(); i++) b.append("| ").append(i == 0 ? "היום" : i == 1 ? "מחר" : Instant.day(java.time.LocalDate.parse(day.getString(i)))).append(" | ").append(Math.round(lo.getDouble(i))).append(" עד ").append(Math.round(hi.getDouble(i))).append(" | ").append(p.optInt(i)).append("% | ").append(sky(w.optInt(i))).append(" |\n");
            return b.toString();
        }
        int i = after ? 2 : tomorrow ? 1 : 0;
        String range = Math.round(lo.getDouble(i)) + " עד " + Math.round(hi.getDouble(i)) + " מעלות", rain = p.optInt(i) >= 50 ? " כדאי מטרייה." : "";
        if (i > 0) return "**" + (i == 1 ? "מחר " : "מחרתיים ") + name + ": " + range + ", " + sky(w.optInt(i)) + "**\nסיכוי לגשם " + p.optInt(i) + "%." + rain;
        return "**עכשיו " + name + ": " + Math.round(c.getDouble("temperature_2m")) + " מעלות, " + sky(c.optInt("weather_code")) + "**\nמרגיש כמו " + Math.round(c.getDouble("apparent_temperature")) + ". היום " + range + ", סיכוי לגשם " + p.optInt(0) + "%." + rain;
    }
    /** null: not one of these, or no connection; then the model answers. */
    public static String answer(String t, Here here) {
        if (t.length() > 90) return null;
        try { String w = weather(t, here); return w != null ? w : money(t); } catch (Exception e) { return null; }
    }
    static boolean fits(String t) { return t.length() <= 90 && (WEATHER.matcher(t.trim()).matches() || MONEY.matcher(t.trim()).matches()); }
    public static void main(String[] a) { for (String q : new String[]{"מה מזג האוויר מחר בתל אביב?", "מזג האוויר השבוע בחיפה", "כמה מעלות עכשיו", "100 דולר בשקלים", "שער הדולר", "50 יורו לשקל", "יירד גשם מחר בירושלים?"}) System.out.println("### " + q + "\n" + answer(q, () -> new double[]{32.08, 34.78})); }
}
