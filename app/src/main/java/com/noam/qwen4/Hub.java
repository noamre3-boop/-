package com.noam.qwen4;

import org.json.*;
import java.io.IOException;
import java.util.*;

/**
 * One sign-in that opens many services (Composio Connect). The user signs in to each service in the browser,
 * with the service's own page; Qiu never sees a password. Calls pass through Composio's servers.
 */
final class Hub {
    static final String URL = "https://connect.composio.dev/mcp", NAME = "Composio";

    static JSONObject server() { JSONArray a = Core.list("mcp"); for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optBoolean("hub")) return a.optJSONObject(i); return null; }
    static JSONArray apps() { return Core.list("hubApps"); }
    static boolean has(String slug) { JSONArray a = apps(); for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optString("slug").equals(slug)) return true; return false; }
    static String name(String slug) { JSONArray a = apps(); for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optString("slug").equals(slug)) return a.optJSONObject(i).optString("name"); return slug; }

    static JSONObject call(String tool, JSONObject args) throws Exception {
        JSONObject s = server();
        if (s == null) throw new Exception("no service is connected. Tell the user to connect one in the app: הגדרות > חיבורים.");
        String r = Mcp.call(s, tool, args);
        if (r.startsWith("Error: ")) throw new Exception(Web.cut(r.substring(7), 400));
        JSONObject j;
        try { j = new JSONObject(r.substring(Math.max(0, r.indexOf('{')))); } catch (JSONException e) { throw new Exception("unexpected answer: " + Web.cut(r, 200)); }
        if (!j.optBoolean("successful", true)) throw new Exception(Web.cut(j.optString("error", "the service refused"), 400));
        JSONObject d = j.optJSONObject("data");
        return d == null ? j : d;
    }

    /** Returns the address of the sign-in page, or null when the service is already connected. */
    static String link(String slug) throws Exception {
        JSONObject r = call("COMPOSIO_MANAGE_CONNECTIONS", new JSONObject().put("toolkits", new JSONArray().put(slug))), all = r.optJSONObject("results"), me = null;
        if (all != null) for (Iterator<String> k = all.keys(); k.hasNext(); ) { String n = k.next(); if (n.equalsIgnoreCase(slug)) me = all.optJSONObject(n); }
        if (me == null) throw new IOException("השירות לא נמצא");
        if (me.optBoolean("has_active_connection") || me.optString("status").equals("active")) return null;
        String u = me.isNull("redirect_url") ? "" : me.optString("redirect_url");
        if (!u.startsWith("https://")) throw new IOException(me.isNull("error_message") ? "השירות לא החזיר דף כניסה" : Web.cut(me.optString("error_message"), 200));
        return u;
    }
    static void remember(String slug, String name) {
        if (has(slug)) return;
        try { Core.saveList("hubApps", apps().put(new JSONObject().put("slug", slug).put("name", name))); } catch (JSONException ignored) {}
        Core.mailFlag();
    }
    static void forget(String slug) {
        JSONArray a = apps(), k = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!a.optJSONObject(i).optString("slug").equals(slug)) k.put(a.opt(i));
        Core.saveList("hubApps", k);
        Core.mailFlag();
    }

    // ---- what the model uses ----
    static String find(String app, String task) throws Exception {
        String slug = slug(app);
        JSONObject r = call("COMPOSIO_SEARCH_TOOLS", new JSONObject().put("queries", new JSONArray().put(new JSONObject().put("use_case", task + " in " + slug)))
            .put("session", new JSONObject().put("generate_id", true)).put("search_strategy", "tool_search"));
        JSONObject sc = r.optJSONObject("tool_schemas");
        StringBuilder b = new StringBuilder("Actions (run one with do; * = required):\n");
        int n = 0;
        if (sc != null) for (Iterator<String> k = sc.keys(); k.hasNext() && n < 5; ) {
            JSONObject t = sc.optJSONObject(k.next());
            if (t == null || !t.optString("toolkit").equalsIgnoreCase(slug)) continue;
            n++;
            b.append(t.optString("tool_slug")).append('(');
            JSONObject in = t.optJSONObject("input_schema"), p = in == null ? null : in.optJSONObject("properties");
            String req = in == null ? "" : String.valueOf(in.optJSONArray("required"));
            int c = 0;
            if (p != null) for (int pass = 0; pass < 2; pass++) for (Iterator<String> q = p.keys(); q.hasNext(); ) { // required ones first
                String f = q.next();
                boolean must = req.contains("\"" + f + "\"");
                if (must != (pass == 0) || (!must && c >= 8)) continue;
                b.append(c++ > 0 ? ", " : "").append(f).append(must ? "*" : "").append(':').append(Mcp.kind(p.optJSONObject(f)));
            }
            b.append("): ").append(Web.cut(t.optString("description").replaceAll("\\s+", " "), 130)).append('\n');
        }
        return n == 0 ? "No action fits. Try other words in English." : b.toString();
    }
    static JSONObject execute(String action, JSONObject args) throws Exception {
        JSONObject r = call("COMPOSIO_MULTI_EXECUTE_TOOL", new JSONObject().put("tools", new JSONArray().put(new JSONObject().put("tool_slug", action).put("arguments", args))).put("sync_response_to_workbench", false));
        JSONArray a = r.optJSONArray("results");
        JSONObject one = a == null ? null : a.optJSONObject(0);
        if (one == null) throw new Exception("no answer from the service");
        if (!one.isNull("error") && !one.optString("error").isEmpty()) throw new Exception(Web.cut(one.optString("error"), 400));
        JSONObject res = one.optJSONObject("response");
        if (res != null && !res.optBoolean("successful", true)) throw new Exception(Web.cut(res.optString("error", "the service refused"), 400));
        return res == null ? one : res;
    }
    static String slug(String app) throws Exception {
        String w = app.trim().toLowerCase().replaceAll("[\\s_-]+", "");
        JSONArray a = apps();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o.optString("slug").equals(w) || o.optString("name").toLowerCase().replaceAll("[\\s_-]+", "").equals(w)) return o.optString("slug");
        }
        throw new Exception(app + " is not connected. The user can connect it in the app: הגדרות > חיבורים. A button for it was shown.");
    }
    /** Reads are free; anything that changes something waits for approval. An unknown verb counts as a change. */
    static boolean reads(String action) {
        String s = "_" + action.toUpperCase() + "_";
        return s.matches(".*_(GET|LIST|FETCH|SEARCH|FIND|READ|QUERY|RETRIEVE|CHECK|LOOKUP|COUNT)_.*") && !s.matches(".*_(SEND|CREATE|DELETE|REMOVE|UPDATE|ADD|POST|SET|MOVE|TRASH|PATCH|INSERT|REPLY|FORWARD|UPLOAD|SHARE|EDIT|MODIFY|WRITE|REPLACE|PAY|CANCEL|INVITE|ARCHIVE|MERGE|CLOSE|EXECUTE|RUN)_.*");
    }

    /** What the user approves: every field that will be sent, nothing left out silently. */
    static String shown(Object args) {
        try {
            JSONObject o = args instanceof JSONObject ? (JSONObject) args : new JSONObject(String.valueOf(args));
            StringBuilder b = new StringBuilder();
            for (Iterator<String> k = o.keys(); k.hasNext(); ) {
                String n = k.next(), v = String.valueOf(o.opt(n));
                b.append(n).append(": ").append(v.length() > 500 ? v.substring(0, 500) + " (ועוד " + (v.length() - 500) + " תווים)" : v).append('\n');
            }
            return b.toString().trim();
        } catch (JSONException e) { return String.valueOf(args); }
    }

    /** A service's answer without the noise: empty fields, encoded files, tracking ids. */
    static String brief(Object o, int max) { StringBuilder b = new StringBuilder(); walk(o, "", b, max, 0); return b.length() == 0 ? "Done." : Web.cut(b.toString(), max); }
    private static void walk(Object o, String key, StringBuilder b, int max, int depth) {
        if (b.length() > max || depth > 8 || o == null || o == JSONObject.NULL) return;
        if (o instanceof JSONObject) {
            for (Iterator<String> k = ((JSONObject) o).keys(); k.hasNext(); ) {
                String n = k.next();
                if (n.matches("(?i)successful|error|log_?id|etag|payload|headers|raw|kind|history_?id|size_?estimate|attachment_?list|version|session")) continue;
                walk(((JSONObject) o).opt(n), n, b, max, depth + 1);
            }
        } else if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < Math.min(a.length(), 20); i++) { if (a.opt(i) instanceof JSONObject) b.append("- "); walk(a.opt(i), key, b, max, depth + 1); }
        } else {
            String s = String.valueOf(o).trim();
            if (s.isEmpty() || s.equals("[]") || (s.length() > 300 && !s.substring(0, 200).contains(" "))) return;
            if (s.contains("</") && s.contains("<")) s = Web.text(s);
            b.append(key).append(": ").append(Web.cut(s.replaceAll("\\s+", " "), 700)).append('\n');
        }
    }

    // ---- Gmail through the same mail tool the model already knows ----
    static JSONArray gmail(String query, int max) throws Exception {
        Object r = execute("GMAIL_FETCH_EMAILS", new JSONObject().put("query", query).put("max_results", max));
        JSONArray out = new JSONArray();
        messages(r, out, 0);
        return out;
    }
    private static void messages(Object o, JSONArray out, int depth) {
        if (depth > 6) return;
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            if (j.optJSONArray("messages") != null) { JSONArray a = j.optJSONArray("messages"); for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) out.put(a.optJSONObject(i)); return; }
            for (Iterator<String> k = j.keys(); k.hasNext(); ) messages(j.opt(k.next()), out, depth + 1);
        }
    }
    static String any(JSONObject m, String... keys) { for (String k : keys) if (!m.isNull(k) && !m.optString(k).trim().isEmpty()) return m.optString(k).trim(); return ""; }
    static String id(JSONObject m) { return any(m, "messageId", "message_id", "id"); }
    static String line(JSONObject m) {
        return "[" + id(m) + "] " + any(m, "messageTimestamp", "date", "internalDate") + " " + Web.cut(any(m, "sender", "from"), 60) + ": " + Web.cut(any(m, "subject"), 110);
    }
    static String mail(JSONObject a) throws Exception {
        String act = a.optString("action"), q = a.optString("query").trim();
        if (act.equals("send")) {
            execute("GMAIL_SEND_EMAIL", new JSONObject().put("recipient_email", a.getString("to")).put("subject", a.optString("subject")).put("body", a.getString("text")));
            return "Email sent to " + a.getString("to") + ".";
        }
        if (act.equals("read")) {
            String id = a.optString("id");
            JSONArray l = gmail("in:anywhere newer_than:60d", 25);
            for (int i = 0; i < l.length(); i++) if (id(l.getJSONObject(i)).equals(id)) {
                JSONObject m = l.getJSONObject(i);
                String t = any(m, "messageText", "text", "body", "snippet");
                return "From: " + any(m, "sender", "from") + "\nSubject: " + any(m, "subject") + "\n\n" + Web.cut(t.contains("</") ? Web.text(t) : t, 4500);
            }
            return brief(execute("GMAIL_FETCH_MESSAGE_BY_MESSAGE_ID", new JSONObject().put("message_id", id)), 4500);
        }
        JSONArray l = gmail(!q.isEmpty() ? q : act.equals("unread") ? "is:unread in:inbox" : "in:inbox", 12);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.length(); i++) b.append(line(l.getJSONObject(i))).append('\n');
        return b.length() == 0 ? "No mail found." : b.toString();
    }
}
