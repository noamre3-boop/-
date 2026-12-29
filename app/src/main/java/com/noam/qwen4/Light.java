package com.noam.qwen4;

import org.json.*;
import java.util.*;
import java.util.regex.Pattern;

/** While the full instructions are still being read for the first time, a question is answered with a few lines of instructions and only the tools it needs. */
public final class Light {
    static final String SYS = "You are Qiu (קיו), the assistant on the user's Android phone. Answer in the user's language, short, exact and friendly, with no introduction. When something has to be done or looked up, call the right tool at once. Never say that something was done if no tool did it. Never invent facts, prices or links.";
    private static final Object[][] MAP = {
        {"(תזכיר|תזכורת|כל (יום|בוקר|ערב|שעה|שבוע)|remind|every (day|morning))", "automation"}, {"(יומן(?! אישי| רגש)|פגישה|תור |אירוע|calendar|meeting)", "calendar"}, {"(שעון|טיימר|alarm|timer|תעיר)", "clock"},
        {"(סוללה|פנס|ווליום|עוצמ|בהירות|מצב כהה|וויי?פיי?|wi-?fi|בלוטוס|battery|flashlight|volume|brightness|dark mode)", "device"}, {"(מחיר|כמה עולה|לקנות|תקנה|קנה|זול|עד \\d+ ?(ש|₪)|price|buy|cheap)", "shop"},
        {"(משחק|game)", "game"}, {"(אפליקציה|אתר משלי|דף נחיתה|תבנה|build|website|app )", "create_app"}, {"(קוד|פרויקט|code|project)", "project"},
        {"(מדוד|תמדוד|למדוד|מידות|אורכ|פרופורצי|(תשווה|השווה|להשוות|השוואה).*(תמונ|פנים|אנשים|פרצופ)|measure|proportion)", "measure"}, {"(צייר|ציור|תמונה|איור|לוגו|draw|picture|image)", "create_image,picture"}, {"(תשלח|שלח ל|הודעה|וואטסאפ|whatsapp|sms|message)", "send_message"}, {"(תתקשר|התקשר|call )", "call"}, {"(נווט|מסלול|איך מגיעים|navigate|directions)", "navigate"},
        {"(מייל|gmail|email)", "email"}, {"(תזכור ש|remember that)", "memory"}, {"(pdf|מסמך|קורות חיים|דוח|document)", "document"}, {"(חשב|אחוז|\\d+ ?[*x×+/:-] ?\\d+|calculate)", "code"}, {"(מוזיקה|שיר הבא|music|pause)", "media"},
        {"(חפש|מצא|מי |מה |מתי|איפה|כמה|חדשות|תוצא|search|find|who|when|where|news)", "web_search"},
    };
    /** At most five tools, picked by the words of the request. A plain conversation gets none. */
    public static JSONArray tools(String text, JSONArray full) throws JSONException {
        LinkedHashSet<String> want = new LinkedHashSet<>();
        if (text.trim().matches("(?iu)(היי|הי|הלו|שלום|אהלן|בוקר טוב|ערב טוב|לילה טוב|hi|hey|hello|yo)?[ ,!.]*(קיו)?[ ,!.]*(מה (קורה|נשמע|שלומך|המצב|איתך)|איך (אתה|הולך)|what'?s up|how are you)?[ ?!.]*")) return new JSONArray();
        if (Agent.LIFE.matcher(text).find() && !Agent.MAKING.matcher(text).find()) return new JSONArray();
        if (Agent.SITE.matcher(text).find()) want.add("browse");
        for (Object[] m : MAP) if (Pattern.compile("(?iu)" + m[0]).matcher(text + " ").find()) want.addAll(Arrays.asList(((String) m[1]).split(",")));
        if (Agent.OWN.matcher(text).find()) { want.remove("game"); want.add("create_app"); }
        if (want.contains("web_search")) want.add("web_read");
        if (want.isEmpty() && (Agent.TASK.matcher(text).find() || text.contains("?"))) want.addAll(Arrays.asList("web_search", "web_read"));
        JSONArray o = new JSONArray();
        for (String w : want) for (int i = 0; i < full.length() && o.length() < 5; i++) if (full.getJSONObject(i).getJSONObject("function").getString("name").equals(w)) o.put(full.get(i));
        return o;
    }
}
