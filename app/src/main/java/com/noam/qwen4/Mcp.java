package com.noam.qwen4;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/** Connected services over MCP (streamable HTTP). */
public class Mcp {
    /** server: {name,url,token,on,session,tools:[{name,desc,args,ro}]} */
    static synchronized JSONObject rpc(JSONObject srv, String method, JSONObject params, boolean notify) throws Exception {
        URL u = new URL(srv.getString("url"));
        if (!u.getProtocol().equals("https") && !u.getHost().matches("localhost|127\\..*|10\\..*|192\\.168\\..*")) throw new IOException("צריך כתובת https");
        HttpURLConnection c = (HttpURLConnection) u.openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setInstanceFollowRedirects(false); // never hand the key to another address
        c.setConnectTimeout(12000);
        c.setReadTimeout(90000);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "application/json, text/event-stream");
        c.setRequestProperty("MCP-Protocol-Version", "2025-06-18");
        if (!srv.optString("token").isEmpty()) c.setRequestProperty("Authorization", "Bearer " + srv.getString("token"));
        if (!srv.optString("session").isEmpty()) c.setRequestProperty("Mcp-Session-Id", srv.getString("session"));
        JSONObject req = new JSONObject().put("jsonrpc", "2.0").put("method", method).put("params", params);
        if (!notify) req.put("id", 1);
        c.getOutputStream().write(req.toString().getBytes(StandardCharsets.UTF_8));
        int code = c.getResponseCode();
        if (code == 401) throw new Login.Needed(c.getHeaderField("WWW-Authenticate"));
        if (code == 403) throw new IOException("לחשבון הזה אין הרשאה לפעולה");
        if (code >= 300) throw new IOException("HTTP " + code);
        String s = c.getHeaderField("Mcp-Session-Id");
        if (s != null) srv.put("session", s);
        if (notify) { c.disconnect(); return null; }
        JSONObject res = null;
        if (String.valueOf(c.getContentType()).contains("event-stream")) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String l;
                while ((l = r.readLine()) != null) if (l.startsWith("data:")) {
                    JSONObject j = new JSONObject(l.substring(5).trim());
                    if (j.has("result") || j.has("error")) { res = j; break; }
                }
            }
        } else res = new JSONObject(Web.readAll(c.getInputStream(), 4_000_000));
        c.disconnect();
        if (res == null) throw new IOException("אין תשובה מהשירות");
        if (res.has("error")) throw new IOException(res.getJSONObject("error").optString("message", "error"));
        return res.getJSONObject("result");
    }

    static void connect(JSONObject srv) throws Exception {
        srv.remove("session");
        rpc(srv, "initialize", new JSONObject().put("protocolVersion", "2025-06-18").put("capabilities", new JSONObject())
            .put("clientInfo", new JSONObject().put("name", "Qiu").put("version", BuildConfig.VERSION_NAME)), false);
        rpc(srv, "notifications/initialized", new JSONObject(), true);
        JSONArray t = rpc(srv, "tools/list", new JSONObject(), false).getJSONArray("tools"), out = new JSONArray();
        for (int i = 0; i < t.length() && i < 40; i++) {
            JSONObject o = t.getJSONObject(i), sc = o.optJSONObject("inputSchema");
            StringBuilder a = new StringBuilder();
            if (sc != null && sc.optJSONObject("properties") != null) {
                String req = String.valueOf(sc.optJSONArray("required"));
                JSONObject p = sc.getJSONObject("properties");
                for (java.util.Iterator<String> k = p.keys(); k.hasNext(); ) {
                    String n = k.next();
                    a.append(a.length() > 0 ? ", " : "").append(n).append(req.contains("\"" + n + "\"") ? "*" : "")
                     .append(':').append(kind(p.optJSONObject(n)));
                }
            }
            JSONObject an = o.optJSONObject("annotations");
            out.put(new JSONObject().put("name", o.getString("name")).put("desc", Web.cut(o.optString("description").replaceAll("\\s+", " "), 110))
                .put("args", a.toString()).put("ro", an != null && an.optBoolean("readOnlyHint")));
        }
        srv.put("tools", out);
    }

    static String kind(JSONObject p) { // allowed values help the model more than the word "string"
        if (p == null) return "any";
        JSONArray e = p.optJSONArray("enum");
        if (e != null && e.length() > 0 && e.length() <= 8) try { return e.join("/").replace("\"", ""); } catch (JSONException ignored) {}
        return p.optString("type", "any");
    }

    static String call(JSONObject srv, String tool, JSONObject args) throws Exception {
        if (srv.optLong("expires") > 0 && srv.optLong("expires") < System.currentTimeMillis() + 60000) Login.renew(srv);
        try { return call0(srv, tool, args); }
        catch (Login.Needed e) { // a refused request did nothing, so it is safe to repeat after renewing
            if (Login.renew(srv)) return call0(srv, tool, args);
            throw new IOException("the sign-in to " + srv.optString("name") + " expired. Tell the user to connect it again in the app: חיבורים.");
        } finally { Core.saveConnector(srv); }
    }
    private static String call0(JSONObject srv, String tool, JSONObject args) throws Exception {
        JSONObject p = new JSONObject().put("name", tool).put("arguments", args == null ? new JSONObject() : args), r;
        try {
            if (srv.optString("session").isEmpty()) connect(srv);
            r = rpc(srv, "tools/call", p, false);
        } catch (IOException e) {
            if (!String.valueOf(e.getMessage()).matches("HTTP 40[04]")) throw e; // only a dropped session is safe to repeat
            connect(srv);
            r = rpc(srv, "tools/call", p, false);
        }
        StringBuilder b = new StringBuilder(r.optBoolean("isError") ? "Error: " : "");
        JSONArray c = r.optJSONArray("content");
        if (c != null) for (int i = 0; i < c.length(); i++) b.append(c.getJSONObject(i).optString("text", "")).append('\n');
        if (b.toString().trim().isEmpty() && r.has("structuredContent")) b.append(r.get("structuredContent"));
        return b.toString().trim();
    }
}
