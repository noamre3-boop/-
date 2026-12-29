package com.noam.qwen4;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** The whole way once, for real: the program on Windows, Cloudflare in the middle, and a phone that only knows what the picture code says. */
public class RoadTry {
    static PrintStream o; static int bad; static void ok(boolean b, String s) { if (!b) bad++; o.println((b ? "ok   " : "BAD  ") + s); }
    static long ms(long t) { return (System.nanoTime() - t) / 1000000; }
    static String ask(String base, String key, String what) throws Exception {
        long t = System.nanoTime(); HttpURLConnection c = (HttpURLConnection) new URL(base + "/v1/chat/completions").openConnection(Proxy.NO_PROXY); c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer " + key); c.setReadTimeout(240000);
        c.getOutputStream().write(new JSONObject().put("stream", true).put("max_tokens", 60).put("temperature", 0).put("cache_prompt", false).put("chat_template_kwargs", new JSONObject().put("enable_thinking", false)).put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", what))).toString().getBytes(StandardCharsets.UTF_8));
        long first = 0; int n = 0; StringBuilder b = new StringBuilder(); try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) { String l; while ((l = r.readLine()) != null) if (l.startsWith("data: {")) { if (first == 0) first = ms(t); n++; JSONArray a = new JSONObject(l.substring(6)).optJSONArray("choices"); if (a != null && a.length() > 0) b.append(a.getJSONObject(0).getJSONObject("delta").optString("content", "")); } }
        return "first " + first + " ms, all " + ms(t) + " ms, " + n + " pieces: " + b.toString().replace('\n', ' ');
    }
    public static void main(String[] v) throws Exception {
        o = new PrintStream(new FileOutputStream("road.txt"), true, "UTF-8"); System.setOut(o); System.setErr(o);
        try { run(); } catch (Throwable e) { bad++; e.printStackTrace(o); } o.println("bad " + bad + "\nFINISHED"); System.exit(0);
    }
    static JSONObject code() throws Exception { JSONObject c = null; for (int i = 0; i < 120; i++) { c = new JSONObject(Pc.call("linkCode", new JSONArray())); if (c.has("url")) return c; Thread.sleep(1000); } throw new IOException("no address: " + c); }
    static void run() throws Exception {
        Link.run(() -> { try { Pc.main(new String[0]); } catch (Exception e) { e.printStackTrace(o); } }); for (int i = 0; i < 100 && Pc.www == null; i++) Thread.sleep(100); Thread.sleep(3000);
        long t = System.nanoTime(); String u = code().getString("url"); o.println("address after " + ms(t) + " ms"); String host = u.substring(8, u.indexOf("/j#")), secret = u.substring(u.indexOf('#') + 1); Thread.sleep(4000);
        HttpURLConnection h = (HttpURLConnection) new URL("https://" + host + "/j").openConnection(); String page = new String(h.getInputStream().readAllBytes(), StandardCharsets.UTF_8); ok(page.contains("qiu://link") && !page.contains(secret), "the page opens, " + page.length() + " letters"); h = (HttpURLConnection) new URL("https://" + host + "/").openConnection(); ok(h.getResponseCode() == 404, "nothing else is there: " + h.getResponseCode());
        try { Link.scan(host, Link.hex(Link.random(32)), "thief"); ok(false, "a wrong secret joined"); } catch (Exception e) { ok(Pc.list("phones").length() == 0, "wrong secret: " + e.getMessage()); }
        t = System.nanoTime(); JSONObject me = Link.scan(host, secret, "samsung SM-S942B"); ok(Pc.list("phones").length() == 1, "joined " + me.getString("name") + " in " + ms(t) + " ms"); try { Link.scan(host, secret, "second"); ok(false, "the secret worked twice"); } catch (Exception e) { ok(Pc.list("phones").length() == 1, "the same secret again: " + e.getMessage()); }
        try { Link.meet("127.0.0.1", "x", (a, b) -> true); } catch (Exception e) { o.println("near " + e.getMessage()); }
        t = System.nanoTime(); JSONObject r = Link.reach(me, 9000); ok(r != null, "reach in " + ms(t) + " ms"); o.println("way " + (r == null ? "" : r.optString("via"))); JSONObject far = new JSONObject(me.toString()).put("via", "web"); for (int i = 0; i < 4; i++) { t = System.nanoTime(); Link.say(far, "ping", 5000, 8000); o.println("ping over the web " + ms(t) + " ms"); }
        JSONObject fake = new JSONObject(far.toString()).put("key", Link.hex(Link.random(32))); try { Link.say(fake, "engine", 5000, 8000); ok(false, "a wrong key got in"); } catch (Exception e) { ok(true, "wrong key: " + e.getMessage()); }
        o.println("start with Windows: " + Pc.startWith(true)); Process p = new ProcessBuilder("reg", "query", Pc.RUN, "/v", "Qiu").redirectErrorStream(true).start(); o.println(new String(p.getInputStream().readAllBytes()).trim()); Pc.startWith(false); p = new ProcessBuilder("reg", "query", Pc.RUN, "/v", "Qiu").redirectErrorStream(true).start(); p.getInputStream().readAllBytes(); ok(p.waitFor() != 0, "and off again");
        for (int i = 0; i < 1200 && !Own.ready(); i++) Thread.sleep(1000); ok(Own.ready(), "engine and model are here"); t = System.nanoTime(); JSONObject e = Link.say(far, "engine", 5000, 300000); o.println("engine in " + ms(t) + " ms, error " + e.optString("error"));
        Link.Door d = new Link.Door(far); String q = "Write one sentence about the sea."; ask("http://127.0.0.1:" + e.getInt("port"), e.getString("key"), q); for (int i = 0; i < 2; i++) { o.println("on the computer: " + ask("http://127.0.0.1:" + e.getInt("port"), e.getString("key"), q)); String a = ask("http://127.0.0.1:" + d.port(), e.getString("key"), q); ok(a.length() > 60, "over the web:    " + a); }
        // the computer was restarted: a new address, and the phone finds it by itself
        Pc.setPref("phones", Pc.list("phones")); String old = Road.host; Road.kill(); Thread.sleep(3000); Road.open(); for (int i = 0; i < 90 && Road.host.isEmpty(); i++) Thread.sleep(1000); ok(!Road.host.isEmpty() && !Road.host.equals(old), "a new address"); Thread.sleep(8000); JSONObject lost = new JSONObject(me.toString()).put("host", "").put("name", "nobody").put("web", old).put("via", "web"); t = System.nanoTime(); r = Link.reach(lost, 20000); ok(r != null && r.getString("web").equals(Road.host), "found it in " + ms(t) + " ms");
        Link.say(new JSONObject(me.toString()).put("via", "web").put("web", Road.host), "bye", 5000, 8000); ok(Pc.list("phones").length() == 0, "left"); Road.kill(); Own.kill();
    }
}
