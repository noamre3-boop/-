package com.noam.qwen4;

import java.io.*;
import java.util.*;
import org.json.*;

/** The browser of the model on a real Windows: it opens, writes, presses, and keeps away from what it must not touch. */
public class EyesTry {
    static int bad; static List<JSONObject> seen = new ArrayList<>(); static void say(String t, boolean ok, String more) { if (!ok) bad++; System.out.println((ok ? "ok   " : "BAD  ") + t + (ok ? "" : "\n" + more)); }
    static String act(String... a) { JSONObject o = new JSONObject(); for (int i = 0; i < a.length; i += 2) o.put(a[i], a[i + 1]); try { return Eyes.act(o, seen::add); } catch (Exception e) { return "ERR " + e; } }
    public static void main(String[] a) throws Exception {
        File at = new File(a[0]).getCanonicalFile(); Pc.data = new File(at, "data"); Own.dir = new File(at, "qiu/engine"); Pc.data.mkdirs(); Own.dir.mkdirs();
        String t = act("do", "open", "to", "https://en.wikipedia.org/wiki/Telephone"); say("a page opens", t.contains("Telephone"), Web.cut(t, 800)); say("its picture comes", seen.size() == 1 && seen.get(0).getString("img").length() > 20000, "" + seen.size());
        t = act("do", "type", "to", "", "text", "Alexander Graham Bell"); say("a search goes through", t.contains("Bell") && t.contains("Graham") && !t.startsWith("ERR"), Web.cut(t, 800)); int n = seen.size();
        act("do", "open", "to", "https://example.com"); t = act("do", "click", "to", "more"); say("a link is pressed, and the mouse goes there", t.contains("iana.org") && seen.stream().anyMatch(x -> x.optBoolean("press") && x.getDouble("x") != .5), Web.cut(t, 600)); t = act("do", "scroll", "to", "down"); say("it scrolls", !t.startsWith("ERR"), t);
        for (String u : new String[]{"http://127.0.0.1:80", "http://localhost/", "http://192.168.1.1", "http://[::1]/"}) { t = act("do", "open", "to", u); say("closed: " + u, t.startsWith("ERR"), t); }
        t = act("do", "open", "to", "https://github.com/login"); t = act("do", "type", "to", "Password", "text", "x"); say("no password is typed", t.startsWith("ERR"), Web.cut(t, 400)); t = act("do", "click", "to", "Sign in"); say("a form is not sent", t.startsWith("ERR"), Web.cut(t, 400));
        Eyes.stop(); System.out.println(bad == 0 ? "ALL GOOD" : bad + " BAD"); System.exit(bad == 0 ? 0 : 1);
    }
}
