package com.noam.qwen4;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import org.json.*;

/** The whole way once, for real, between two machines in different networks: "pc" is the program on Windows, "phone" is what the phone does with the code. */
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
        o = new PrintStream(new FileOutputStream(v[0] + ".txt"), true, "UTF-8"); System.setOut(o); System.setErr(o);
        try { if (v[0].equals("pc")) pc(); else phone(v[1], v[2]); } catch (Throwable e) { bad++; e.printStackTrace(o); } o.println("bad " + bad + "\nFINISHED"); System.exit(0);
    }
    static void pc() throws Exception {
        Link.run(() -> { try { Pc.main(new String[0]); } catch (Exception e) { e.printStackTrace(o); } }); Thread.sleep(4000); long t = System.nanoTime(); JSONObject c = null; for (int i = 0; i < 60; i++) { c = new JSONObject(Pc.call("linkCode", new JSONArray())); if (c.has("url")) break; Thread.sleep(1000); } ok(c.has("url"), "a code after " + ms(t) + " ms " + c.optString("error"));
        o.println("start with Windows: " + Pc.startWith(true)); Process p = new ProcessBuilder("reg", "query", Pc.RUN, "/v", "Qiu").redirectErrorStream(true).start(); o.println(new String(p.getInputStream().readAllBytes()).trim()); Pc.startWith(false); p = new ProcessBuilder("reg", "query", Pc.RUN, "/v", "Qiu").redirectErrorStream(true).start(); p.getInputStream().readAllBytes(); ok(p.waitFor() != 0, "and off again");
        for (int i = 0; i < 900 && !Own.ready(); i++) Thread.sleep(1000); ok(Own.ready(), "engine and model are here"); Pc.setPref("x", 1); JSONObject e = new JSONObject(); String u = Own.ensure(); o.println("on the computer itself: " + ask("http://127.0.0.1:" + Own.port, Own.key, "Write one sentence about the sea.")); o.println("on the computer itself: " + ask("http://127.0.0.1:" + Own.port, Own.key, "Write one sentence about the sea."));
        c = new JSONObject(Pc.call("linkCode", new JSONArray())); Files.writeString(Path.of("code.tmp"), c.getString("url")); Files.move(Path.of("code.tmp"), Path.of("code.txt"));
        long end = System.currentTimeMillis() + 420000; while (Pc.list("phones").length() == 0 && System.currentTimeMillis() < end) Thread.sleep(500); ok(Pc.list("phones").length() == 1, "a phone joined: " + Pc.list("phones").optJSONObject(0).optString("name"));
        Thread.sleep(45000); o.println("the program is started again"); String was = Pc.road.id; Pc.road.kill(); Thread.sleep(3000); Pc.way(); Thread.sleep(8000); ok(Pc.road.id.equals(was) && Pc.road.online, "the same name after a restart");
        end = System.currentTimeMillis() + 240000; while (Pc.list("phones").length() > 0 && System.currentTimeMillis() < end) Thread.sleep(500); ok(Pc.list("phones").length() == 0, "the phone left"); Pc.road.kill(); Own.kill();
    }
    static void phone(String program, String code) throws Exception {
        Road.bin = new File(program).getAbsoluteFile(); Road.log = s -> o.println("  " + s); java.util.regex.Matcher m = java.util.regex.Pattern.compile("qiu://link\\?n=([0-9a-f]{64})&k=([0-9a-f]{64})").matcher(code.trim()); ok(m.matches(), "the code is readable"); String id = m.group(1), secret = m.group(2);
        try { Link.scan(id, Link.hex(Link.random(32)), "thief"); ok(false, "a wrong secret joined"); } catch (Exception e) { ok(true, "wrong secret: " + e.getMessage()); }
        long t = System.nanoTime(); JSONObject me = Link.scan(id, secret, "samsung SM-S942B"); ok(true, "joined " + me.getString("name") + " in " + ms(t) + " ms"); try { Link.scan(id, secret, "second"); ok(false, "the secret worked twice"); } catch (Exception e) { ok(true, "the same secret again: " + e.getMessage()); }
        t = System.nanoTime(); JSONObject far = Link.reach(me, 12000); ok(far != null && far.getString("via").equals("web"), "reached in " + ms(t) + " ms"); for (int i = 0; i < 4; i++) { t = System.nanoTime(); Link.say(far, "ping", 3000, 8000); o.println("ping " + ms(t) + " ms, " + Link.road.way); Thread.sleep(700); }
        try { Link.say(new JSONObject(far.toString()).put("key", Link.hex(Link.random(32))), "engine", 3000, 8000); ok(false, "a wrong key got in"); } catch (Exception e) { ok(true, "wrong key: " + e.getMessage()); }
        t = System.nanoTime(); JSONObject e = Link.say(far, "engine", 3000, 110000); ok(e.optString("error").isEmpty(), "engine in " + ms(t) + " ms " + e.optString("error")); Link.Door d = new Link.Door(far); for (int i = 0; i < 3; i++) { String a = ask("http://127.0.0.1:" + d.port(), e.getString("key"), "Write one sentence about the sea."); ok(a.length() > 60, "from the phone: " + a); }
        o.println("waiting for the restart"); Thread.sleep(50000); JSONObject r = null; for (int i = 0; i < 4 && r == null; i++) { t = System.nanoTime(); r = Link.reach(far, 14000); o.println((r == null ? "not yet, " : "found again, ") + ms(t) + " ms"); if (r == null) Thread.sleep(3000); } ok(r != null, "after a restart"); Link.road.tell("net"); Thread.sleep(500); t = System.nanoTime(); Link.say(far, "ping", 3000, 8000); ok(true, "after a new network " + ms(t) + " ms"); Link.say(far, "bye", 3000, 8000); Link.road.kill();
    }
}
