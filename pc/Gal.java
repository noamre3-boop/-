package com.noam.qwen4;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.json.*;

/** What he made and is worth seeing: pictures of the talks, and the games he built while learning. One small file for each, until the user throws it away. */
final class Gal {
    private static final int MOST = 80;
    private static File dir() { File d = new File(Pc.data, "gallery"); d.mkdirs(); return d; }
    private static File file(String id) throws IOException { if (!id.matches("\\d{6,16}")) throw new IOException("no such picture"); return new File(dir(), id + ".json"); }
    private static List<File> files() { File[] l = dir().listFiles((d, n) -> n.matches("\\d{6,16}\\.json")); List<File> a = new ArrayList<>(l == null ? List.of() : List.of(l)); a.sort(Comparator.comparing(File::getName).reversed()); return a; }

    static synchronized String add(JSONObject o) throws IOException {
        String img = o.optString("img"); if (!img.startsWith("data:image/") || img.length() > 3_000_000) return ""; long id = System.currentTimeMillis(); while (file("" + id).exists()) id++;
        Files.writeString(file("" + id).toPath(), new JSONObject().put("id", "" + id).put("t", Web.cut(o.optString("t"), 80)).put("kind", o.optString("kind").equals("game") ? "game" : "picture").put("app", o.optString("app")).put("v", o.opt("v")).put("img", img).toString(), StandardCharsets.UTF_8);
        List<File> l = files(); while (l.size() > MOST) drop(l.remove(l.size() - 1).getName().replace(".json", "")); return "" + id;
    }
    /** The list, newest first, without the pictures themselves. */
    static synchronized String all() { JSONArray a = new JSONArray(); for (File f : files()) try { JSONObject o = new JSONObject(Files.readString(f.toPath())); o.remove("img"); if (!o.optString("app").isEmpty() && Pc.app(o.getString("app")) == null) o.put("app", ""); a.put(o); } catch (Exception e) { f.delete(); } return a.toString(); }
    static synchronized String one(String id) throws Exception { JSONObject o = new JSONObject(Files.readString(file(id).toPath())); String app = o.optString("app"); if (!app.isEmpty() && Pc.app(app) != null) o.put("url", Pc.url(app)); return o.toString(); }
    /** Gone for good, and with a game of his lessons its page too. What a talk made for the user stays in the user's folder. */
    static synchronized String drop(String id) throws IOException {
        File f = file(id); try { String app = new JSONObject(Files.readString(f.toPath())).optString("app"); JSONObject a = app.isEmpty() ? null : Pc.app(app); if (a != null && a.optString("name").startsWith(LESSON)) Pc.forget(app); } catch (Exception e) { Pc.log("gallery " + e); } f.delete(); return "";
    }
    static final String LESSON = "משחק מהלמידה ";
    /** A game from a lesson that runs: kept, so that it can be played. */
    static void game(String html, double score, String pic) { try { if (score < 35 || pic.isEmpty()) return; int n = Integer.parseInt(Pc.pref("lessons", "0")) + 1; Pc.setPref("lessons", "" + n); String name = LESSON + n; Pc.page(name, html, false); Pc.emit("lab", new JSONObject().put("k", "game").put("id", add(new JSONObject().put("t", name).put("kind", "game").put("app", Pc.appId(name)).put("v", Math.round(score)).put("img", pic)))); } catch (Exception e) { Pc.log("game " + e); } }
}
