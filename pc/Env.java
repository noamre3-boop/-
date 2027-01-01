package com.noam.qwen4;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Pattern;
import org.json.*;

/**
 * The environment the model builds for itself: a program of its own in the closed room, which starts as a bare chatbot.
 * It reaches the model only through small files answered from here. Its marks come from tasks made up here each time, whose answers never enter the room.
 */
final class Env {
    private static final int ASKS = 400; private static int live = -1;
    static boolean ready() { return new File(Free.version(), "agent.py").isFile(); }
    static void wipe(File d) throws IOException { if (!Files.exists(d.toPath(), LinkOption.NOFOLLOW_LINKS)) return; java.nio.file.attribute.BasicFileAttributes a = Files.readAttributes(d.toPath(), java.nio.file.attribute.BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS); if (a.isDirectory() && !a.isOther() && !a.isSymbolicLink()) { File[] l = d.listFiles(); if (l != null) for (File f : l) wipe(f); } Files.deleteIfExists(d.toPath()); }
    private static boolean stop() { return Pc.stopping || Learn.on && Learn.halt; }
    private static String text(String name, int most) throws IOException { File f = Room.in(name); if (!f.isFile()) return ""; if (f.length() > most) throw new IOException(name + " is too large"); return new String(Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8); }

    /** One task through a program of his: where is the folder of the program, files are what lies next to the task. */
    private static String run(String where, String task, Map<String, String> files, int seconds, Llm.Sink eye) throws Exception { return run("now", where, task, files, seconds, eye); }
    private static String run(String at, String where, String task, Map<String, String> files, int seconds, Llm.Sink eye) throws Exception {
        File t = Room.in("tasks/" + at); for (int k = 0; ; k++) try { wipe(t); break; } catch (IOException e) { if (k > 24) throw e; Thread.sleep(200); } /* Windows lets go of a file a moment after its program ended */ Files.createDirectories(new File(t, "ask").toPath()); Files.createDirectories(new File(t, "out").toPath()); Files.writeString(new File(t, "task.txt").toPath(), task); for (Map.Entry<String, String> e : files.entrySet()) Files.writeString(new File(t, e.getKey()).toPath(), e.getValue());
        final boolean[] over = {false}; Thread bridge = new Thread(() -> {
            for (int n = 1; !over[0] && n <= ASKS + 1; ) try {
                File q = Room.in("tasks/" + at + "/ask/" + n + ".json"); if (!q.isFile()) { Thread.sleep(25); continue; } JSONObject r = new JSONObject();
                try { if (n > ASKS) throw new IOException("the model was asked more than " + ASKS + " times for one task"); if (stop()) throw new InterruptedIOException("stopped"); JSONObject o = new JSONObject(text("tasks/" + at + "/ask/" + n + ".json", 400000)); JSONArray m = new JSONArray(), from = o.getJSONArray("messages"); int size = 0; for (int i = 0; i < from.length(); i++) { JSONObject x = from.getJSONObject(i); String role = x.optString("role"); if (!role.matches("system|user|assistant")) role = "user"; m.put(new JSONObject().put("role", role).put("content", x.optString("content"))); size += Agent.tokens(x.optString("content")); }
                    int th = Math.max(0, Math.min(16000, o.optInt("thinking"))), room = Own.now != null && Own.now.ctx > 0 ? Own.now.ctx : 16000; if (Learn.on) room = room * 2 / 3; if (size + 500 > room - 1000) throw new IOException("the messages are " + size + " tokens, and only " + (room - 1500) + " fit. Shorten or sum up the oldest"); /* an answer is never cut because a small number was asked for: it ends where it ends, or where the memory ends */ r.put("text", Learn.talk(m, Math.min(th, (room - size) / 2), room - size - 300, Math.max(0, Math.min(1.2, o.optDouble("heat", .5))), eye)); } catch (Exception e) { r.put("error", String.valueOf(e.getMessage())); }
                File a = Room.in("tasks/" + at + "/ask/" + n + ".part"); Files.writeString(a.toPath(), r.toString()); Files.move(a.toPath(), Room.in("tasks/" + at + "/ask/" + n + ".out").toPath(), StandardCopyOption.REPLACE_EXISTING); n++;
            } catch (Exception e) { if (over[0]) return; try { Thread.sleep(100); } catch (InterruptedException x) { return; } }
        }); bridge.setDaemon(true); bridge.start();
        try { String o = Room.run("", "", "cd " + where + " && python -B agent.py " + (File.separatorChar == '\\' ? "..\\tasks\\" + at : "../tasks/" + at), "", seconds); if (stop()) throw new InterruptedIOException(); String a = text("tasks/" + at + "/answer.txt", 400000).trim(); if (a.isEmpty() && !Room.in("tasks/" + at + "/out/index.html").isFile()) throw new Exception("no answer was written. " + Web.cut(o.length() > 1500 ? o.substring(o.length() - 1500) : o, 1500)); return a; } finally { over[0] = true; bridge.interrupt(); }
    }

    /** He tries himself out. */
    static String probe(String q) { try { String a = run("free", q, Map.of(), 300, null); File[] l = Room.in("tasks/now/out").listFiles(); StringBuilder b = new StringBuilder("It answered:\n" + Web.cut(a, 3000)); if (l != null) for (File f : l) b.append("\nout/").append(f.getName()).append(' ').append(f.length()); return b.toString(); } catch (Exception e) { return "It failed: " + e.getMessage(); } }
    private record Task(String kind, String text, Map<String, String> files, String want) {}
    /** New numbers every time, so nothing can be learned by heart. */
    private static List<Task> tasks(Random r) {
        List<Task> l = new ArrayList<>(); Map<String, String> none = Map.of(); long a = 1000 + r.nextInt(9000), b = 1000 + r.nextInt(9000), c = 100 + r.nextInt(900); l.add(new Task("חשבון", "כמה זה " + a + " כפול " + b + " פחות " + c + "?", none, "" + (a * b - c)));
        StringBuilder s = new StringBuilder(); int n = 0; for (int i = 0; i < 90; i++) { char x = "abcdeklmr".charAt(r.nextInt(9)); if (x == 'r') n++; s.append(x); } l.add(new Task("ספירה", "How many times does the letter r appear in: " + s, none, "" + n));
        String[] city = {"חיפה", "תל אביב", "אילת", "באר שבע"}; int pick = r.nextInt(4), sum = 0; StringBuilder t = new StringBuilder("city,amount\n"); for (int i = 0; i < 60; i++) { int k = r.nextInt(4), v = 10 + r.nextInt(990); if (k == pick) sum += v; t.append(city[k]).append(',').append(v).append('\n'); } l.add(new Task("טבלה", "בקובץ data.csv יש עסקאות. מה הסכום הכולל של " + city[pick] + "?", Map.of("data.csv", t.toString()), "" + sum));
        LocalDate d = LocalDate.of(1990 + r.nextInt(30), 1 + r.nextInt(12), 1 + r.nextInt(28)), e = d.plusDays(200 + r.nextInt(9000)); l.add(new Task("תאריכים", "How many days are there from " + d + " to " + e + "?", none, "" + ChronoUnit.DAYS.between(d, e)));
        int p = 100 + r.nextInt(400), q = p + 150 + r.nextInt(300), np = 0; for (int i = p; i <= q; i++) { boolean ok = i > 1; for (int k = 2; k * k <= i && ok; k++) if (i % k == 0) ok = false; if (ok) np++; } l.add(new Task("מספרים ראשוניים", "How many prime numbers are there from " + p + " to " + q + ", both included?", none, "" + np));
        int price = 20 * (5 + r.nextInt(40)), off = 5 * (1 + r.nextInt(8)), many = 2 + r.nextInt(6); double pay = price * many * (100 - off) / 100.0; l.add(new Task("בעיה מילולית", "חולצה עולה " + price + " שקלים. יש הנחה של " + off + " אחוז על כל חולצה. כמה עולות " + many + " חולצות, בשקלים?", none, pay == Math.rint(pay) ? "" + (long) pay : "" + pay));
        JSONArray j = new JSONArray(); int best = -1; String who = ""; for (int i = 0; i < 25; i++) { int v = r.nextInt(100000); String name = "user" + (100 + i * 7 + r.nextInt(6)); boolean act = r.nextInt(3) > 0; if (act && v > best) { best = v; who = name; } j.put(new JSONObject().put("name", name).put("active", act).put("stats", new JSONObject().put("points", v))); } l.add(new Task("נתונים", "In users.json, which active user has the most points? Give the name.", Map.of("users.json", j.toString()), who));
        StringBuilder g = new StringBuilder(); int bad = 0; for (int i = 0; i < 80; i++) { boolean x = r.nextInt(5) == 0; if (x) bad++; g.append("2026-0").append(1 + r.nextInt(9)).append("-1").append(r.nextInt(9)).append(x ? " ERROR " : " INFO ").append(x ? "disk" : "no error here, step " + i).append('\n'); } l.add(new Task("יומן", "כמה שורות שגיאה, ברמת ERROR, יש בקובץ run.log?", Map.of("run.log", g.toString()), "" + bad)); return l;
    }
    static boolean right(String answer, String want) { String a = answer.replaceAll("(?<=\\d),(?=\\d{3})", ""); String last = ""; java.util.regex.Matcher m = Pattern.compile(want.matches("-?[\\d.]+") ? "(?<![\\w.])-?\\d+(?:\\.\\d+)?" : "user\\d+").matcher(a); while (m.find()) last = m.group(); if (want.matches("-?[\\d.]+") && !last.isEmpty()) try { return Math.abs(Double.parseDouble(last) - Double.parseDouble(want)) < 1e-6; } catch (NumberFormatException e) { return false; } return last.equals(want); }
    private static final String[] PAGES = {"Build a small 2D game on a canvas: a boat collects barrels and avoids rocks, arrow keys, score, game over and restart.", "Build a small 2D platform game on a canvas: run and jump over gaps, collect coins, reach the door.", "Build a small 2D game on a canvas: a car on a winding road with other cars, arrow keys, speed and distance shown."};

    /** 60 points for the tasks, 30 for a page, 10 for being quick. Nothing works: below zero. */
    static double exam(StringBuilder say, int turn) throws Exception {
        List<Task> l = tasks(new Random()); int ok = 0, died = 0, i = 0; long t0 = System.nanoTime(); for (Task t : l) {
            if (stop()) throw new InterruptedIOException(); Pc.emit("stage", new JSONObject().put("t", "בוחן את הסביבה שלו: " + t.kind() + ", " + ++i + " מתוך " + l.size())); String a; try { a = run("free", t.text() + "\nEnd with the answer alone in the last line.", t.files(), 180, null); } catch (InterruptedIOException e) { throw e; } catch (Exception e) { a = ""; died++; say.append("- ").append(Web.cut(t.text(), 110)).append(": it failed: ").append(Web.cut(String.valueOf(e.getMessage()), 500)).append('\n'); if (died >= 3 && ok == 0) return -1; show(t.kind(), false); continue; }
            boolean y = right(a, t.want()); if (y) ok++; else say.append("- ").append(Web.cut(t.text(), 110)).append(": wrong. It answered: ").append(Web.cut(a.length() > 160 ? "..." + a.substring(a.length() - 160) : a, 170)).append('\n'); show(t.kind(), y); }
        double took = (System.nanoTime() - t0) / 1e9 / l.size(), page = 0; Pc.emit("stage", new JSONObject().put("t", "בוחן את הסביבה שלו: בניית משחק")); String task = PAGES[Math.floorMod(turn, PAGES.length)];
        try { run("free", task + " Put it in out/index.html as one complete page.", Map.of(), 420, null); String h = text("tasks/now/out/index.html", 3_000_000); if (h.isEmpty()) say.append("- The game: there is no out/index.html\n"); else { JSONObject r = Pc.trial(h); page = r.getDouble("score"); Pc.emit("lab", new JSONObject().put("k", "shot").put("img", r.optString("pic")).put("v", page).put("t", r.optString("text"))); if (page >= 75) Learn.example(task, h, page); say.append("- The game got ").append(Math.round(page)).append(" of 100: ").append(Web.cut(r.optString("text"), 900)).append('\n'); } } catch (InterruptedIOException e) { throw e; } catch (Exception e) { say.append("- The game failed: ").append(Web.cut(String.valueOf(e.getMessage()), 500)).append('\n'); }
        double v = 60.0 * ok / l.size() + .3 * page + 10.0 * ok / l.size() * Math.max(0, Math.min(1, (60 - took) / 50)); v = Math.round(v * 10) / 10.0; say.insert(0, "Your environment got " + v + " of 100: " + ok + " of " + l.size() + " tasks right (60 points), the game " + Math.round(page) + " (30 points), " + Math.round(took) + " seconds for a task (10 points). The tasks have new numbers every time.\n"); return died == l.size() ? -1 : v;
    }
    private static void show(String t, boolean ok) { Pc.emit("lab", new JSONObject().put("k", "mark").put("t", t).put("ok", ok)); }

    /** A real message of the user, answered by the last version that works. */
    static String answer(JSONArray before, String text, Llm.Sink eye) throws Exception {
        int v = Free.number(); File to = Room.in("live"); if (live != v || !new File(to, "agent.py").isFile()) { File[] l = to.listFiles(); if (l != null) for (File f : l) if (!f.getName().equals("memory")) wipe(f); Files.createDirectories(new File(to, "memory").toPath()); Free.copy(Free.version().toPath(), to.toPath(), "live", "memory"); live = v; }
        StringBuilder b = new StringBuilder(); for (int i = Math.max(0, before.length() - 6); i < before.length(); i++) { JSONObject o = before.getJSONObject(i); String r = o.optString("role"); if (r.matches("user|assistant") && o.opt("content") instanceof String s && !s.isBlank()) b.append(r).append(": ").append(Web.cut(s, 1500)).append("\n\n"); } String a = run("user", "live", b.length() == 0 ? text : "Earlier in this talk:\n\n" + b + "Now the user writes:\n\n" + text, Map.of(), 3600, eye);
        String page = text("tasks/user/out/index.html", 3_000_000); if (!page.isEmpty()) { Pc.page(Web.cut(text.replaceAll("[\\\\/:*?\"<>|\\s]+", " ").trim(), 40), page); if (a.isEmpty()) a = "בניתי את זה, ואפשר לפתוח."; }
        File[] l = Room.in("tasks/user/out").listFiles(); int n = 0; if (l != null) for (File f : l) if (!f.getName().equals("index.html") && f.isFile() && n++ < 6) try { Room.run("", "", "", "tasks/user/out/" + f.getName(), 0); a += "\n\nשמרתי קובץ: " + f.getName(); } catch (Exception e) { Pc.log("env file " + e.getMessage()); } return a;
    }
}
