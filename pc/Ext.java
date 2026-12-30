package com.noam.qwen4;

import org.json.*;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/** Tools from outside (MCP): programs on this computer or services with an address. Only what the user wrote into the connections file is ever started. */
final class Ext {
    static final class Server { String name, state = "עוד לא חובר"; JSONObject set; JSONArray tools = new JSONArray(); Process p; BufferedWriter out; String session = ""; int n; final Map<Integer, CompletableFuture<JSONObject>> wait = new ConcurrentHashMap<>(); }
    private static final Map<String, Server> all = new LinkedHashMap<>(); private static final Set<String> allowed = ConcurrentHashMap.newKeySet();
    private static final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    static File file() { return new File(Pc.data, "connections.json"); }
    static String text() { String s = Pc.slurp(file()); return s.isBlank() ? "{\n  \"mcpServers\": {\n  }\n}" : s; }
    /** The text the user saved, in the form every program with MCP uses. */
    static synchronized String save(String t) {
        try { JSONObject j = new JSONObject(t), s = j.getJSONObject("mcpServers"); for (String k : s.keySet()) { JSONObject x = s.getJSONObject(k); if (!x.has("command") && !x.optString("url").matches("(?i)https?://.+")) return "ב-" + k + " חסר command או url"; } Pc.spit(file(), j.toString(2)); } catch (JSONException e) { return "זה לא JSON תקין: " + e.getMessage(); }
        stop(); start(); return "";
    }
    static synchronized void stop() { for (Server s : all.values()) if (s.p != null) { s.p.descendants().forEach(ProcessHandle::destroy); s.p.destroy(); } all.clear(); }
    static synchronized void start() {
        if (!file().isFile() || !all.isEmpty()) return; JSONObject l; try { l = new JSONObject(text()).getJSONObject("mcpServers"); } catch (JSONException e) { return; }
        for (String k : l.keySet()) { JSONObject x = l.getJSONObject(k); if (x.optBoolean("disabled")) continue; Server s = new Server(); s.name = k; s.set = x; all.put(k, s); Thread t = new Thread(() -> open(s)); t.setDaemon(true); t.start(); }
    }
    private static void open(Server s) {
        s.state = "מתחבר"; try {
            if (s.set.has("command")) {
                List<String> c = new ArrayList<>(); if (File.separatorChar == '\\' && !s.set.getString("command").toLowerCase().endsWith(".exe")) { c.add("cmd.exe"); c.add("/c"); } c.add(s.set.getString("command")); JSONArray a = s.set.optJSONArray("args"); for (int i = 0; a != null && i < a.length(); i++) c.add(String.valueOf(a.get(i)));
                ProcessBuilder b = new ProcessBuilder(c).redirectError(ProcessBuilder.Redirect.DISCARD); JSONObject e = s.set.optJSONObject("env"); if (e != null) for (String k : e.keySet()) b.environment().put(k, e.optString(k)); s.p = b.start(); s.out = new BufferedWriter(new OutputStreamWriter(s.p.getOutputStream(), StandardCharsets.UTF_8));
                Thread r = new Thread(() -> { try (BufferedReader in = new BufferedReader(new InputStreamReader(s.p.getInputStream(), StandardCharsets.UTF_8))) { String l; while ((l = in.readLine()) != null) take(s, l); } catch (IOException ignored) {} s.state = "נותק"; for (CompletableFuture<JSONObject> f : s.wait.values()) f.completeExceptionally(new IOException("the program closed")); }); r.setDaemon(true); r.start();
            }
            ask(s, "initialize", new JSONObject().put("protocolVersion", "2025-06-18").put("capabilities", new JSONObject()).put("clientInfo", new JSONObject().put("name", "Qiu").put("version", "49")), 90); send(s, new JSONObject().put("jsonrpc", "2.0").put("method", "notifications/initialized"), 10);
            JSONArray t = new JSONArray(); String next = ""; for (int i = 0; i < 6; i++) { JSONObject r = ask(s, "tools/list", next.isEmpty() ? new JSONObject() : new JSONObject().put("cursor", next), 40); JSONArray q = r.optJSONArray("tools"); for (int k = 0; q != null && k < q.length(); k++) t.put(q.get(k)); next = r.optString("nextCursor"); if (next.isEmpty()) break; }
            s.tools = t; s.state = "מחובר, " + t.length() + " כלים"; Pc.log("connected " + s.name + " " + t.length());
        } catch (Exception e) { s.state = "לא התחבר: " + Web.cut(String.valueOf(e.getMessage()), 160); Pc.log("connection " + s.name + " " + e); if (s.p != null) s.p.destroy(); }
    }
    private static void take(Server s, String l) { try { JSONObject j = new JSONObject(l); if (j.has("id") && (j.has("result") || j.has("error"))) { CompletableFuture<JSONObject> f = s.wait.remove(j.optInt("id")); if (f != null) f.complete(j); } } catch (JSONException ignored) {} }
    /** Returns the answer for a service with an address, null for a program: its answer comes on its own line. */
    private static JSONObject send(Server s, JSONObject m, int sec) throws Exception {
        if (s.out != null) { synchronized (s.out) { s.out.write(m.toString()); s.out.write('\n'); s.out.flush(); } return null; }
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(s.set.getString("url"))).timeout(Duration.ofSeconds(sec)).header("Content-Type", "application/json").header("Accept", "application/json, text/event-stream").POST(HttpRequest.BodyPublishers.ofString(m.toString())); if (!s.session.isEmpty()) b.header("Mcp-Session-Id", s.session); JSONObject h = s.set.optJSONObject("headers"); if (h != null) for (String k : h.keySet()) b.header(k, h.optString(k));
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString()); r.headers().firstValue("Mcp-Session-Id").ifPresent(v -> s.session = v); if (r.statusCode() >= 400) throw new IOException("the service answered " + r.statusCode()); if (!m.has("id")) return null;
        String t = r.body().trim(); if (t.startsWith("{")) return new JSONObject(t); for (String l : t.split("\n")) if (l.startsWith("data:")) try { JSONObject j = new JSONObject(l.substring(5).trim()); if (j.optInt("id", -1) == m.getInt("id")) return j; } catch (JSONException ignored) {} throw new IOException("no answer");
    }
    private static JSONObject ask(Server s, String method, JSONObject p, int sec) throws Exception {
        int id; synchronized (s) { id = ++s.n; } CompletableFuture<JSONObject> f = new CompletableFuture<>(); s.wait.put(id, f); try { JSONObject r = send(s, new JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", method).put("params", p), sec); if (r == null) r = f.get(sec, TimeUnit.SECONDS); if (r.has("error")) throw new IOException(r.getJSONObject("error").optString("message", "error")); return r.getJSONObject("result"); } catch (TimeoutException e) { throw new IOException("no answer in " + sec + " seconds"); } finally { s.wait.remove(id); }
    }
    static synchronized JSONArray state() { JSONArray o = new JSONArray(); for (Server s : all.values()) o.put(new JSONObject().put("name", s.name).put("state", s.state)); return o; }
    static boolean any() { for (Server s : all.values()) if (s.tools.length() > 0) return true; return false; }
    /** What the model is told: names, what each does and what it takes. */
    static synchronized String about() {
        if (!any()) return ""; StringBuilder b = new StringBuilder("Connected tools from outside. Call them with the tool connector: server, tool, args.\n"); for (Server s : all.values()) for (int i = 0; i < Math.min(40, s.tools.length()); i++) { JSONObject t = s.tools.getJSONObject(i), q = t.optJSONObject("inputSchema"), p = q == null ? null : q.optJSONObject("properties"); b.append(s.name).append('.').append(t.optString("name")).append('(').append(p == null ? "" : String.join(", ", p.keySet())).append("): ").append(Web.cut(t.optString("description").replaceAll("\\s+", " "), 130)).append('\n'); } return Web.cut(b.toString(), 9000);
    }
    /** Looking is free. What changes something outside is asked once in a conversation; running code, sending, buying and deleting are asked every time. */
    static boolean allowed(Server s, JSONObject t, JSONObject args, Agent.Host host) {
        String n = t.optString("name"), all = n + " " + t.optString("description"), key = s.name + "." + n; JSONObject h = t.optJSONObject("annotations");
        boolean hard = all.matches("(?is).*(\\b(delete|remove|erase|drop|send|post|publish|buy|pay|order|purchase|transfer|execute|exec|run|shell|command|eval|install)\\w*\\b|code).*") || h != null && h.optBoolean("destructiveHint");
        if (!hard && (h != null && h.optBoolean("readOnlyHint") || n.matches("(?i)(get|list|search|read|find|fetch|query|view|show|describe|status)[_\\-A-Z].*"))) return true; if (!hard && allowed.contains(key)) return true;
        if (hard && Policy.level("connector", new JSONObject().put("server", s.name).put("tool", n).put("args", args), "") == Policy.ALWAYS_ASK) return true; // it was asked a moment ago
        boolean yes = host.approve("connector", new JSONObject().put("server", s.name).put("tool", n).put("args", args), Web.cut(args.toString(), 300), hard); if (yes && !hard) allowed.add(key); return yes;
    }
    static Agent.Result call(String server, String tool, JSONObject args, Agent.Host host) throws Exception {
        Server s; synchronized (Ext.class) { s = all.get(server); if (s == null) for (Server q : all.values()) for (int i = 0; i < q.tools.length(); i++) if (q.tools.getJSONObject(i).optString("name").equals(tool)) s = q; } if (s == null) throw new Exception("no connected tool of this name. Connected: " + state()); JSONObject t = null; for (int i = 0; i < s.tools.length(); i++) if (s.tools.getJSONObject(i).optString("name").equals(tool)) t = s.tools.getJSONObject(i); if (t == null) throw new Exception(s.name + " has no tool " + tool);
        if (!allowed(s, t, args, host)) throw new Exception("the user refused this step"); JSONObject r = ask(s, "tools/call", new JSONObject().put("name", tool).put("arguments", args), 180); StringBuilder b = new StringBuilder(); String pic = null; JSONArray c = r.optJSONArray("content"); for (int i = 0; c != null && i < c.length(); i++) { JSONObject x = c.getJSONObject(i); if (x.optString("type").equals("text")) b.append(x.optString("text")).append('\n'); else if (x.optString("type").equals("image") && pic == null) pic = "data:" + x.optString("mimeType", "image/png") + ";base64," + x.optString("data"); }
        if (r.optBoolean("isError")) throw new Exception(Web.cut(b.toString().trim(), 1200)); return new Agent.Result(b.length() == 0 ? pic == null ? "Done." : "A picture." : Web.cut(b.toString().trim(), 12000), Own.see ? pic : null);
    }
}
