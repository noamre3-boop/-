package com.noam.qwen4;

import org.json.*;
import java.io.InputStream;

/** Extensions: ways of working that the model opens only when a task needs them. Built-in ones, and the user's own. */
final class Skills {
    private static JSONArray built;
    static synchronized JSONArray builtin() {
        if (built == null) try (InputStream i = Core.c.getAssets().open("skills.json")) { built = new JSONArray(Web.readAll(i, 200000)); } catch (Exception e) { built = new JSONArray(); }
        return built;
    }
    static JSONArray all() {
        JSONArray o = new JSONArray(), mine = Core.list("skills"), off = Core.list("skillsOff"), b = builtin();
        try {
            for (int i = 0; i < mine.length(); i++) o.put(new JSONObject(mine.getJSONObject(i).toString()).put("mine", true));
            for (int i = 0; i < b.length(); i++) o.put(new JSONObject(b.getJSONObject(i).toString()));
            for (int i = 0; i < o.length(); i++) o.getJSONObject(i).put("on", !off.toString().contains(JSONObject.quote(o.getJSONObject(i).getString("name"))));
        } catch (JSONException ignored) {}
        return o;
    }
    /** Only the names go into the fixed instructions. The one that fits is handed over together with the request itself, which saves a whole step. */
    static String list() {
        StringBuilder b = new StringBuilder();
        JSONArray a = all();
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optBoolean("on")) b.append(b.length() == 0 ? "" : ", ").append(a.optJSONObject(i).optString("name"));
        return b.length() == 0 ? "" : "Skills (ways of working, opened with the skill tool, action use): " + b + "\n";
    }
    static String match(String user) {
        JSONArray a = all();
        for (int i = 0; i < a.length(); i++) {
            JSONObject s = a.optJSONObject(i);
            if (!s.optBoolean("on")) continue;
            boolean hit = false;
            if (s.optBoolean("mine")) { // the user's own: enough of its words are in the message
                java.util.Set<String> w = Research.roots(s.optString("name") + " " + s.optString("when")), u = Research.roots(user);
                int n = 0;
                for (String x : w) if (u.contains(x)) n++;
                hit = n >= Math.min(2, Math.max(1, w.size()));
            } else if (!s.optString("keys").isEmpty()) hit = java.util.regex.Pattern.compile(s.optString("keys"), java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE).matcher(user).find();
            if (hit) return "\n(A good way to do this:\n" + Web.cut(s.optString("text"), 900) + ")";
        }
        return "";
    }
    static Agent.Result run(JSONObject a) throws Exception {
        String n = PhoneTools.str(a, "name"), act = PhoneTools.str(a, "action");
        if (act.equals("save")) { save(n, PhoneTools.str(a, "when"), PhoneTools.str(a, "text")); return new Agent.Result("Saved. It works from the next message."); }
        JSONArray l = all();
        for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).getString("name").equalsIgnoreCase(n) && l.getJSONObject(i).optBoolean("on")) return new Agent.Result("How to do this:\n" + Web.cut(l.getJSONObject(i).optString("text"), 5000) + "\nStart now.");
        throw new Exception("no skill named " + n);
    }
    static void save(String name, String when, String text) throws Exception {
        if (name.isEmpty() || text.length() < 10) throw new Exception("a skill needs a name and steps");
        JSONArray a = Core.list("skills"), k = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).optString("name").equalsIgnoreCase(name)) k.put(a.get(i));
        Core.saveList("skills", k.put(new JSONObject().put("name", Web.cut(name, 40)).put("when", when.isEmpty() ? name : when).put("text", Web.cut(text, 8000))));
    }
    static void drop(String name) { JSONArray a = Core.list("skills"), k = new JSONArray(); for (int i = 0; i < a.length(); i++) if (!a.optJSONObject(i).optString("name").equals(name)) k.put(a.opt(i)); Core.saveList("skills", k); }
    static void toggle(String name, boolean on) { JSONArray a = Core.list("skillsOff"), k = new JSONArray(); for (int i = 0; i < a.length(); i++) if (!a.optString(i).equals(name)) k.put(a.opt(i)); if (!on) k.put(name); Core.saveList("skillsOff", k); }
    /** The common SKILL.md format: a header with name and description, then the steps. */
    static JSONObject parse(String md) throws Exception {
        String name = "", when = "", body = md.trim();
        if (body.startsWith("---") && body.indexOf("\n---", 3) > 0) {
            int e = body.indexOf("\n---", 3);
            for (String l : body.substring(3, e).split("\n")) { if (l.startsWith("name:")) name = l.substring(5).trim().replaceAll("^[\"']|[\"']$", ""); if (l.startsWith("description:")) when = l.substring(12).trim().replaceAll("^[\"']|[\"']$", ""); }
            body = body.substring(Math.min(body.length(), e + 4)).trim();
        }
        return new JSONObject().put("name", name).put("when", when).put("text", body);
    }
    static JSONObject fetch(String url) throws Exception {
        String u = url.trim().replaceFirst("^https://github\\.com/([^/]+/[^/]+)/blob/", "https://raw.githubusercontent.com/$1/");
        String[] r = Web.get(u, null);
        if (r[2].trim().startsWith("<")) throw new Exception("הקישור צריך להוביל ישירות לקובץ SKILL.md");
        return parse(r[2]);
    }
}
