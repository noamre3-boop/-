package com.noam.qwen4;

import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;

/**
 * A conversation without an end in a window that has one. What leaves the window is kept short at its start, every word stays on the disk,
 * and what belongs to the new question is brought back by itself. Nothing here needs the model, so it costs no waiting.
 */
public final class Recall {
    static final String OPEN = "(Earlier in this conversation, shortened. The user's own words. Newer lines win over older ones:\n", END = "\nEnd of the earlier part.)\n";
    /** Lines that must not be lost: numbers, decisions, limits. */
    static final Pattern KEEP = Pattern.compile("(?iu)(\\d|(^|\\s)(אל|בלי|תמיד|אסור|חייב|חייבים|רק|קבענו|החלטתי|החלטנו|שם|קוראים|תזכור)(\\s|$)|never|always|must|don't|without|decid|remember|name is)");
    /** The strongest of them, kept longest. */
    static final Pattern HOLD = Pattern.compile("(?iu)((^|\\s)(אל|בלי|תמיד|אסור|חייב|חייבים|קבענו|החלטתי|החלטנו|תזכור|עדכון|תקציב|מחיר|סיסמ|תאריך)|never|always|must|don't|without|decid|remember|budget|deadline)");
    static final Pattern PAST = Pattern.compile("(?iu)(זוכר|דיברנו|אמרתי לך|סיפרתי לך|סיכמנו|קבענו|החלטנו|שיחה (קודמת|אחרת)|בפעם (ה)?(קודמת|שעברה|אחרונה)|מה (שאלתי|אמרתי|ביקשתי)|ממה שאמרנו|last time|remember when|we (said|talked|decided)|i told you)");
    private static final Set<String> STOP = new HashSet<>(Arrays.asList("של את על עם זה זאת אני אתה הוא היא לי לך מה איך כמה למה יש אין לא כן גם רק אם או כי אבל אז כאילו בבקשה the and for you are was with that this have what how can".split(" ")));

    static List<String> words(String t) {
        List<String> l = new ArrayList<>();
        for (String w : t.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (w.length() < 2 || STOP.contains(w)) continue; l.add(w);
            if (w.length() >= 4 && "והבלמשכ".indexOf(w.charAt(0)) >= 0) { String s = w.substring(1); l.add(s); if (s.length() >= 4 && "הבלמשכ".indexOf(s.charAt(0)) >= 0) l.add(s.substring(1)); }
        }
        return l;
    }
    private static final class Bit { String text; long ts; boolean here; Map<String, Integer> w = new HashMap<>(); int len; double score; }

    /** One bit is a question with its answer. The last ones are still in the window, so they are left out. */
    private static void bits(JSONObject chat, boolean here, int leave, List<Bit> out) {
        JSONArray v = chat.optJSONArray("view"); if (v == null) return; List<Bit> l = new ArrayList<>(); Bit b = null;
        for (int i = 0; i < v.length(); i++) {
            JSONObject x = v.optJSONObject(i); if (x == null) continue; String k = x.optString("k"), t = x.optString("text").replaceAll("\\s+", " ").trim();
            if (k.equals("user")) { b = new Bit(); b.here = here; b.ts = x.optLong("ts", chat.optLong("ts")); b.text = "User: " + Web.cut(t, 700); l.add(b); } else if (k.equals("answer") && b != null) b.text += "\nQiu: " + Web.cut(t, 700);
        }
        for (int i = 0; i < l.size() - leave; i++) { Bit x = l.get(i); for (String w : words(x.text)) { x.w.merge(w, 1, Integer::sum); x.len++; } if (x.len > 0) out.add(x); }
    }
    /** The parts of these conversations that fit the question best, at most room characters, oldest first. "" when nothing fits. */
    public static String find(List<JSONObject> chats, String here, String q, int room, int leave) {
        List<Bit> l = new ArrayList<>(); for (JSONObject c : chats) if (c != null) { boolean me = c.optString("id").equals(here); bits(c, me, me ? leave : 0, l); }
        Set<String> want = new LinkedHashSet<>(words(q)); if (l.isEmpty() || want.isEmpty()) return "";
        double avg = 0; for (Bit b : l) avg += b.len; avg /= l.size(); Map<String, Integer> df = new HashMap<>(); for (Bit b : l) for (String w : want) if (b.w.containsKey(w)) df.merge(w, 1, Integer::sum);
        long now = System.currentTimeMillis();
        for (Bit b : l) { for (String w : want) { Integer f = b.w.get(w); if (f == null) continue; double idf = Math.log(1 + (l.size() - df.get(w) + .5) / (df.get(w) + .5)); b.score += idf * f * 2.2 / (f + 1.2 * (.25 + .75 * b.len / avg)); } if (b.score > 0) b.score *= (b.here ? 1.25 : 1) * (1 + .25 / (1 + (now - b.ts) / 86400000.0 / 14)); }
        l.removeIf(b -> b.score <= 0); if (l.isEmpty()) return ""; l.sort((x, y) -> Double.compare(y.score, x.score));
        List<Bit> take = new ArrayList<>(); int n = 0; double top = l.get(0).score; for (Bit b : l) { if (take.size() >= 7 || b.score < top * .35 || n + b.text.length() > room && !take.isEmpty()) break; take.add(b); n += b.text.length(); }
        take.sort((x, y) -> Long.compare(x.ts, y.ts)); SimpleDateFormat d = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US); StringBuilder o = new StringBuilder();
        for (Bit b : take) o.append('[').append(d.format(new Date(b.ts))).append(b.here ? "" : ", another conversation").append("] ").append(Web.cut(b.text, room)).append('\n');
        return o.toString().trim();
    }

    /** Adds a message that leaves the window to the short account of it. */
    static void fold(StringBuilder d, JSONObject m) {
        String role = m.optString("role"), t = Agent.plain(m.opt("content")); int a = t.indexOf(OPEN), z = t.indexOf(END);
        if (a >= 0 && z > a) { d.append(t, a + OPEN.length(), z).append('\n'); t = t.substring(0, a) + t.substring(z + END.length()); }
        if (role.equals("user")) { t = t.replaceFirst("^\\s*\\[[^\\]\\n]{4,60}\\]\\s*\\n", ""); int h = t.indexOf("\n("); if (h > 0) t = t.substring(0, h); t = t.replaceAll("\\s+", " ").trim(); if (!t.isEmpty() && !t.startsWith("(")) d.append("- ").append(Web.cut(t, 320)).append('\n'); }
        else if (role.equals("assistant")) { t = t.replaceAll("\\s+", " ").trim(); if (!t.isEmpty()) d.append("  Qiu: ").append(Web.cut(t, 180)).append('\n'); }
    }
    /** Shrinks it to the room there is. First old answers go, then small talk; numbers and decisions stay to the last. */
    static String wrap(String d, int max) {
        List<String> l = new ArrayList<>(Arrays.asList(d.trim().split("\n"))); l.removeIf(String::isEmpty);
        for (int way = 0; way < 5 && Agent.tokens(String.join("\n", l)) > max; way++) for (int i = 0; i < l.size() - 4 && Agent.tokens(String.join("\n", l)) > max; ) {
            String s = l.get(i); boolean user = s.startsWith("- "), keep = KEEP.matcher(s).find();
            if (way == 0 ? !user : way == 1 ? user && !keep : way == 3 ? !HOLD.matcher(s).find() : way == 4) { l.remove(i); continue; }
            if (way == 2 && s.length() > 120) l.set(i, Web.cut(s, 115)); i++;
        }
        return l.isEmpty() ? "" : OPEN + String.join("\n", l) + END;
    }
}
