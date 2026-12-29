package com.noam.qwen4;

import org.json.*;
import java.util.*;
import java.util.regex.Pattern;

/** Learning from mistakes. When the user says that something failed, the failed steps are looked at, the task is done again another way, and what was learned is kept as one short rule.
 *  A rule that does not help is dropped by itself. Rules are advice only: what needs approval is decided in Policy, which no rule can change. */
final class Learn {
    static final Pattern BAD = Pattern.compile("(?iu)^.{0,40}?(לא (עובד|עבד|נכון|טוב|הצליח|הצלחת|מה שביקשתי|ביקשתי|התכוונתי|קרה כלום|נפתח|נשלח|מדויק|פעל|קשור|זה)|טעית|זו? טעות|יש טעות|שגוי|גרוע|פיספסת|פספסת|נכשל|תתקן את זה|תקן את זה|wrong|(did ?n.?t|not) work|not what i)");
    static boolean complaint(String t) { return t.length() < 220 && BAD.matcher(t.trim()).find(); }

    /** What happened in the last turn, for looking back: request, steps, errors. Pages from the web are left out, so that nothing written there can become a rule. */
    static final class Turn { String chat = "", ask = "", answer = ""; List<String> steps = new ArrayList<>(); List<String[]> calls = new ArrayList<>(); Set<Integer> used = new LinkedHashSet<>(); }
    static volatile Turn last = new Turn(), now = new Turn();

    static JSONArray rules() { return Core.list("lessons"); }
    static synchronized void put(String ask, String rule, String from) {
        rule = rule.replaceAll("\\s+", " ").trim();
        if (rule.length() < 12 || Pattern.compile("(?iu)(https?:|www\\.|סיסמ|password|בלי (לשאול|אישור)|without (asking|approval))").matcher(rule).find()) return;
        try {
            JSONArray a = rules(), k = new JSONArray();
            String when = String.join(" ", Research.roots(ask));
            k.put(new JSONObject().put("id", (int) (System.nanoTime() & 0x7fffffff)).put("ask", Web.cut(ask, 90)).put("when", Web.cut(when, 300)).put("rule", Web.cut(rule, 420)).put("from", from).put("good", 0).put("bad", 0).put("ts", System.currentTimeMillis()));
            for (int i = 0; i < a.length() && k.length() < 40; i++) if (!a.getJSONObject(i).optString("when").equals(when)) k.put(a.get(i));
            Core.saveList("lessons", k);
        } catch (JSONException ignored) {}
    }
    static synchronized void drop(int id) { JSONArray a = rules(), k = new JSONArray(); for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optInt("id") != id) k.put(a.opt(i)); Core.saveList("lessons", k); }

    /** The rules that fit this request, handed over together with it. */
    static String hint(String user) {
        Set<String> u = Research.roots(user);
        List<double[]> fit = new ArrayList<>();
        JSONArray a = rules();
        for (int i = 0; i < a.length(); i++) {
            Set<String> w = new HashSet<>(Arrays.asList(a.optJSONObject(i).optString("when").split(" ")));
            int n = 0; for (String x : u) if (w.contains(x)) n++;
            double same = (double) n / Math.max(1, Math.min(u.size(), w.size()));
            if (n >= 2 && same >= .4) fit.add(new double[]{same, i});
        }
        fit.sort((x, y) -> Double.compare(y[0], x[0]));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(2, fit.size()); i++) { JSONObject o = a.optJSONObject((int) fit.get(i)[1]); now.used.add(o.optInt("id")); b.append("\n- ").append(o.optString("rule")); }
        return b.length() == 0 ? "" : "\n(Learned from earlier tries at this:" + b + ")";
    }
    /** The verdict of the user on the rules that were used: twice wrong and it is gone. */
    static synchronized void judge(Turn t, boolean good) {
        if (t.used.isEmpty()) return;
        JSONArray a = rules(), k = new JSONArray();
        try {
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                if (t.used.contains(o.optInt("id"))) { o.put(good ? "good" : "bad", o.optInt(good ? "good" : "bad") + 1); if (o.optInt("bad") >= 2 && o.optInt("bad") > o.optInt("good")) continue; }
                k.put(o);
            }
            Core.saveList("lessons", k);
        } catch (JSONException ignored) {}
    }
    static void step(String tool, JSONObject args, boolean ok, String text) {
        String a = args == null ? "" : args.toString();
        now.steps.add(tool + " " + Web.cut(a, 260) + " -> " + (ok ? "ok" : Web.cut(text, 260)));
        now.calls.add(new String[]{tool, a, ok ? "ok" : text});
    }
    /** Handed to the model with a complaint: what was asked, what was done, and where it broke. */
    static String look(String chat, String user) {
        Turn t = last;
        if (!complaint(user) || !t.chat.equals(chat) || t.ask.isEmpty()) return "";
        StringBuilder b = new StringBuilder("\n(The user says that the last try failed. The request was: \"").append(Web.cut(t.ask, 400)).append("\". What was done:");
        if (t.steps.isEmpty()) b.append(" nothing, it was only answered in words.");
        for (int i = Math.max(0, t.steps.size() - 5); i < t.steps.size(); i++) b.append("\n").append(i + 1).append(". ").append(t.steps.get(i));
        return b.append("\nFind which step was wrong and why. Then do the whole request again now with tools, in a really different way, check the result, and start the answer with one short sentence: what was wrong. Do not apologize and do not ask.)").toString();
    }
    /** After a turn: a rule from a tool that failed and then worked, or from a complaint that was fixed. Returns the rule, or "". */
    static String after(String user, String answer, boolean fixing) {
        Turn t = now; t.answer = answer;
        // failed first and then worked: the call that worked is the lesson, word for word
        for (int i = t.calls.size() - 1; i > 0; i--) {
            String[] c = t.calls.get(i);
            if (!c[2].equals("ok") || !c[0].matches("picture|code|create_image|automation|create_app|calendar|device|file")) continue;
            for (int k = 0; k < i; k++) if (t.calls.get(k)[0].equals(c[0]) && !t.calls.get(k)[2].equals("ok") && c[1].length() < 380) { String r = "This call worked: " + c[0] + " " + c[1]; put(fixing ? last.ask : user, r, "error"); return "מצאתי איך עושים את זה נכון, ושמרתי."; }
        }
        if (!fixing || t.steps.isEmpty()) return "";
        try {
            StringBuilder b = new StringBuilder("Request: ").append(Web.cut(last.ask, 300)).append("\nFirst try:\n"); for (String s : last.steps.subList(Math.max(0, last.steps.size() - 4), last.steps.size())) b.append(s).append('\n');
            b.append("The user said: ").append(Web.cut(user, 200)).append("\nSecond try:\n"); for (String s : t.steps.subList(Math.max(0, t.steps.size() - 4), t.steps.size())) b.append(s).append('\n');
            b.append("\nWrite one rule in Hebrew, up to 25 words, that says what to do next time in a request like this so that it works the first time. Name the tool. Only the rule.");
            String r = Core.llm.chat(new JSONArray().put(new JSONObject().put("role", "user").put("content", b.toString())), null, false, 0, false, 90, .2, null).text.replaceAll("[*\"#]", "").trim().split("\n")[0];
            put(last.ask, r, "user");
            return r;
        } catch (Exception e) { return ""; }
    }
}
