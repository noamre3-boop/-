package com.noam.qwen4;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Signs in to a connected service in the user's browser (OAuth 2.1 with PKCE), the way MCP services expect. */
public class Login {
    static class Needed extends IOException {
        final String header;
        Needed(String h) { super("השירות דורש כניסה או מפתח תקין"); header = h == null ? "" : h; }
    }
    interface Browser { void open(String url); }
    private static volatile ServerSocket waiting;

    static void cancel() { ServerSocket s = waiting; if (s != null) try { s.close(); } catch (IOException ignored) {} }

    static String part(String header, String key) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(key + "=\"?([^\",]+)").matcher(header);
        return m.find() ? m.group(1).trim() : "";
    }
    static JSONObject json(String url) {
        try {
            if (!url.startsWith("https://")) return null;
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(12000); c.setReadTimeout(15000);
            c.setRequestProperty("Accept", "application/json");
            if (c.getResponseCode() != 200) { c.disconnect(); return null; }
            return new JSONObject(Web.readAll(c.getInputStream(), 400000));
        } catch (Exception e) { return null; }
    }
    static JSONObject post(String url, String body, String type) throws Exception {
        if (!url.startsWith("https://")) throw new IOException("כתובת כניסה לא מאובטחת");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(12000); c.setReadTimeout(20000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", type);
        c.setRequestProperty("Accept", "application/json");
        c.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        int code = c.getResponseCode();
        String r = Web.readAll(code < 400 ? c.getInputStream() : c.getErrorStream() == null ? new ByteArrayInputStream(new byte[0]) : c.getErrorStream(), 200000);
        c.disconnect();
        if (code >= 300) {
            String m = "";
            try { JSONObject j = new JSONObject(r); m = j.optString("error_description", j.optString("error")); } catch (JSONException ignored) {}
            throw new IOException("הכניסה נדחתה" + (m.isEmpty() ? " (" + code + ")" : ": " + Web.cut(m, 160)));
        }
        return new JSONObject(r);
    }
    static String form(String... kv) throws Exception {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < kv.length; i += 2) if (kv[i + 1] != null && !kv[i + 1].isEmpty()) b.append(b.length() > 0 ? "&" : "").append(kv[i]).append('=').append(Web.enc(kv[i + 1]));
        return b.toString();
    }
    static String origin(URL u) { return u.getProtocol() + "://" + u.getAuthority(); }
    static String random(int n) { byte[] b = new byte[n]; new SecureRandom().nextBytes(b); return b64(b); }
    static String b64(byte[] b) { return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }

    static JSONObject server(String issuer) throws Exception {
        URL u = new URL(issuer);
        String path = u.getPath().replaceAll("/$", ""), o = origin(u);
        for (String s : new String[]{o + "/.well-known/oauth-authorization-server" + path, o + "/.well-known/openid-configuration" + path, o + path + "/.well-known/openid-configuration", o + "/.well-known/oauth-authorization-server"}) {
            JSONObject j = json(s);
            if (j != null && j.has("authorization_endpoint") && j.has("token_endpoint")) return j;
        }
        return null;
    }

    /** srv gets token, refresh, expires and what is needed to renew. */
    static void run(JSONObject srv, Needed why, Browser browser) throws Exception {
        URL u = new URL(srv.getString("url"));
        String path = u.getPath().replaceAll("/$", "");
        JSONObject res = null;
        String meta = part(why.header, "resource_metadata");
        if (!meta.isEmpty()) res = json(meta);
        if (res == null) res = json(origin(u) + "/.well-known/oauth-protected-resource" + path);
        if (res == null) res = json(origin(u) + "/.well-known/oauth-protected-resource");
        JSONArray as = res == null ? null : res.optJSONArray("authorization_servers");
        JSONObject m = server(as != null && as.length() > 0 ? as.getString(0) : origin(u));
        if (m == null) throw new IOException("השירות הזה לא תומך בכניסה מהדפדפן. צריך מפתח גישה.");
        String auth = m.getString("authorization_endpoint"), tokenUrl = m.getString("token_endpoint");
        if (!auth.startsWith("https://")) throw new IOException("כתובת כניסה לא מאובטחת");
        String resource = res == null ? "" : res.optString("resource");
        String scope = part(why.header, "scope");
        if (scope.isEmpty() && res != null && res.optJSONArray("scopes_supported") != null) scope = res.getJSONArray("scopes_supported").join(" ").replace("\"", "");

        cancel();
        try (ServerSocket s = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))) {
            waiting = s;
            s.setSoTimeout(300000);
            String back = "http://127.0.0.1:" + s.getLocalPort() + "/callback";
            String id = srv.optString("clientId"), secret = srv.optString("clientSecret");
            if (id.isEmpty()) {
                if (m.optString("registration_endpoint").isEmpty()) throw new IOException("השירות הזה לא מאפשר לאפליקציה חדשה להתחבר לבד. צריך מפתח גישה.");
                JSONObject reg = post(m.getString("registration_endpoint"), new JSONObject().put("client_name", "Qiu").put("redirect_uris", new JSONArray().put(back))
                    .put("grant_types", new JSONArray().put("authorization_code").put("refresh_token")).put("response_types", new JSONArray().put("code"))
                    .put("application_type", "native").put("token_endpoint_auth_method", "none").toString(), "application/json");
                id = reg.getString("client_id");
                secret = reg.isNull("client_secret") ? "" : reg.optString("client_secret");
            }
            String verifier = random(48), state = random(24);
            String challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            browser.open(auth + (auth.contains("?") ? "&" : "?") + form("response_type", "code", "client_id", id, "redirect_uri", back, "code_challenge", challenge, "code_challenge_method", "S256",
                "state", state, "scope", scope, "resource", resource, "access_type", auth.contains("google.com") ? "offline" : "", "prompt", auth.contains("google.com") ? "consent" : ""));
            String code = null;
            while (code == null) {
                try (Socket k = s.accept()) {
                    k.setSoTimeout(5000);
                    String line = new BufferedReader(new InputStreamReader(k.getInputStream(), StandardCharsets.US_ASCII)).readLine();
                    Map<String, String> q = new HashMap<>();
                    if (line != null && line.startsWith("GET /callback?")) for (String p : line.split(" ")[1].substring(10).split("&")) {
                        int e = p.indexOf('=');
                        if (e > 0) q.put(p.substring(0, e), URLDecoder.decode(p.substring(e + 1), "UTF-8"));
                    }
                    boolean mine = state.equals(q.get("state")); // anything else did not come from the sign-in we opened
                    String msg = !mine ? "" : q.containsKey("code") ? "מחובר. אפשר לחזור לקיו." : "הכניסה בוטלה. אפשר לחזור לקיו.";
                    byte[] page = ("<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'><body dir=rtl style='background:#08191c;color:#e9f1ec;font:700 26px sans-serif;padding:80px 24px'>" + msg).getBytes(StandardCharsets.UTF_8);
                    OutputStream o = k.getOutputStream();
                    o.write(("HTTP/1.1 " + (mine ? "200 OK" : "404 Not Found") + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + page.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    o.write(page);
                    o.flush();
                    if (!mine) continue;
                    code = q.get("code");
                    if (code == null) throw new IOException("הכניסה בוטלה");
                } catch (SocketTimeoutException e) {
                    if (!s.isClosed() && e.getMessage() != null && e.getMessage().contains("Accept")) throw new IOException("עברו 5 דקות בלי כניסה. נסה שוב.");
                    throw new IOException("הכניסה לא הושלמה. נסה שוב.");
                } catch (SocketException e) { throw new IOException("הכניסה בוטלה"); }
            }
            JSONObject t = post(tokenUrl, form("grant_type", "authorization_code", "code", code, "redirect_uri", back, "client_id", id, "client_secret", secret, "code_verifier", verifier, "resource", resource), "application/x-www-form-urlencoded");
            srv.put("clientId", id).put("clientSecret", secret).put("tokenUrl", tokenUrl).put("resource", resource);
            keep(srv, t);
        } finally { waiting = null; }
    }
    static void keep(JSONObject srv, JSONObject t) throws JSONException {
        srv.put("token", t.getString("access_token"));
        if (!t.isNull("refresh_token") && !t.optString("refresh_token").isEmpty()) srv.put("refresh", t.getString("refresh_token"));
        srv.put("expires", t.optLong("expires_in") > 0 ? System.currentTimeMillis() + t.optLong("expires_in") * 1000 : 0);
    }
    static boolean renew(JSONObject srv) {
        if (srv.optString("refresh").isEmpty()) return false;
        try {
            keep(srv, post(srv.getString("tokenUrl"), form("grant_type", "refresh_token", "refresh_token", srv.getString("refresh"), "client_id", srv.optString("clientId"),
                "client_secret", srv.optString("clientSecret"), "resource", srv.optString("resource")), "application/x-www-form-urlencoded"));
            return true;
        } catch (Exception e) { return false; }
    }
}
