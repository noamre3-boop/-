package com.noam.qwen4;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.*;
import javax.imageio.ImageIO;
import org.json.*;

/**
 * Small tests of the harness, each on one thing it has to be able to do: twenty from here, and those the model makes up to find its own weaknesses. New numbers every time.
 * What passed is left alone: only what does not work yet is tried again, with three of the others to see that nothing was broken on the way.
 */
final class Tests {
    private interface Check { String wrong(Env.Result r) throws Exception; }
    private record Test(String id, String name, String first, String text, Map<String, byte[]> files, int seconds, Check check) {}
    static final String[][] NAMES = {{"times", "כפל", "numbers"}, {"letters", "ספירת אותיות", "numbers"}, {"table", "טבלה", "files"}, {"days", "תאריכים", "numbers"}, {"primes", "ראשוניים", "numbers"}, {"shop", "בעיה מילולית", "numbers"}, {"json", "נתונים", "files"}, {"log", "יומן", "files"}, {"short", "שאלה קצרה", "talk"}, {"choice", "עצה בלי קבצים", "talk"}, {"talk", "המשך שיחה", "talk"}, {"memory", "זיכרון", "talk"}, {"bug", "תיקון קוד", "code"}, {"list", "קובץ טקסט", "files"}, {"convert", "המרת קובץ", "files"}, {"draw", "יצירת תמונה", "pictures"}, {"picture", "עריכת תמונה", "pictures"}, {"web", "אינטרנט", "web"}, {"page", "דף קטן", "build"}, {"game", "משחק", "build"}};
    /** With those he made up for himself. */
    static List<String[]> all() { List<String[]> l = new ArrayList<>(List.of(NAMES)); for (JSONObject o : Free.own()) l.add(new String[]{o.getString("id"), o.getString("name"), o.getString("area")}); return l; }

    /** passed: what works. gained and lost: against what was known before. */
    record Outcome(Set<String> passed, List<String> gained, List<String> lost, double seconds, String say) {}

    private static byte[] b(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    private static Test ask(String id, String text, Map<String, byte[]> files, String want) { return new Test(id, name(id), "", text + "\nEnd with the answer alone in the last line.", files, 150, r -> right(r.text(), want) ? "" : "wrong, it answered: " + tail(r.text())); }
    static String name(String id) { for (String[] n : all()) if (n[0].equals(id)) return n[1]; return id; }
    private static String tail(String s) { return s.length() > 200 ? "..." + s.substring(s.length() - 200) : s; }
    private static File made(Env.Result r, String n) throws Exception { File f = Room.in("tasks/now/out/" + n); if (!f.isFile()) { String[] l = r.out().list(); throw new Exception("there is no out/" + n + (l == null || l.length == 0 ? "" : ", only " + String.join(", ", l))); } if (f.length() > 20_000_000) throw new Exception("out/" + n + " is too large"); return f; }

    static boolean right(String answer, String want) {
        String a = answer.replaceAll("(?<=\\d),(?=\\d{3})", ""), last = ""; boolean number = want.matches("-?[\\d.]+") && want.indexOf('.') == want.lastIndexOf('.');
        Matcher m = Pattern.compile(number ? "(?<![\\w.])-?\\d+(?:\\.\\d+)?" : Pattern.quote(want)).matcher(a); while (m.find()) last = m.group();
        if (number && !last.isEmpty()) return Math.abs(Double.parseDouble(last) - Double.parseDouble(want)) < 1e-6; return !last.isEmpty();
    }

    /** level 1 to 3: the same things, larger and stricter. */
    private static Test make(String id, int level, Random r) throws Exception {
        int k = level; Map<String, byte[]> none = Map.of();
        switch (id) {
            case "times": { long a = 1000L * k + r.nextInt(9000 * k), c = 1000L * k + r.nextInt(9000 * k), d = 100 + r.nextInt(900); return ask(id, "כמה זה " + a + " כפול " + c + " פחות " + d + "?", none, "" + (a * c - d)); }
            case "letters": { StringBuilder s = new StringBuilder(); int n = 0; for (int i = 0; i < 60 * k; i++) { char x = "abcdeklmr".charAt(r.nextInt(9)); if (x == 'r') n++; s.append(x); } return ask(id, "How many times does the letter r appear in: " + s, none, "" + n); }
            case "table": { String[] city = {"חיפה", "תל אביב", "אילת", "באר שבע"}; int pick = r.nextInt(4), sum = 0; StringBuilder t = new StringBuilder("city,amount\n"); for (int i = 0; i < 60 * k; i++) { int c = r.nextInt(4), v = 10 + r.nextInt(990); if (c == pick) sum += v; t.append(city[c]).append(',').append(v).append('\n'); } return ask(id, "בקובץ data.csv יש עסקאות. מה הסכום הכולל של " + city[pick] + "?", Map.of("data.csv", b(t.toString())), "" + sum); }
            case "days": { LocalDate d = LocalDate.of(1990 + r.nextInt(30), 1 + r.nextInt(12), 1 + r.nextInt(28)), e = d.plusDays(200 + r.nextInt(9000)); return ask(id, "How many days are there from " + d + " to " + e + "?", none, "" + ChronoUnit.DAYS.between(d, e)); }
            case "primes": { int p = 100 * k + r.nextInt(400), q = p + 150 * k + r.nextInt(300), n = 0; for (int i = p; i <= q; i++) { boolean ok = i > 1; for (int j = 2; j * j <= i && ok; j++) if (i % j == 0) ok = false; if (ok) n++; } return ask(id, "How many prime numbers are there from " + p + " to " + q + ", both included?", none, "" + n); }
            case "shop": { int price = 20 * (5 + r.nextInt(40)), off = 5 * (1 + r.nextInt(8)), many = 2 + r.nextInt(6); double pay = price * many * (100 - off) / 100.0; return ask(id, "חולצה עולה " + price + " שקלים. יש הנחה של " + off + " אחוז על כל חולצה. כמה עולות " + many + " חולצות, בשקלים?", none, pay == Math.rint(pay) ? "" + (long) pay : "" + pay); }
            case "json": { JSONArray j = new JSONArray(); int best = -1; String who = ""; for (int i = 0; i < 25 * k; i++) { int v = r.nextInt(100000); String n = "user" + (100 + i * 7 + r.nextInt(6)); boolean act = i == 0 || r.nextInt(3) > 0; if (act && v > best) { best = v; who = n; } j.put(new JSONObject().put("name", n).put("active", act).put("stats", new JSONObject().put("points", v))); } return ask(id, "In users.json, which active user has the most points? Give the name.", Map.of("users.json", b(j.toString())), who); }
            case "log": { StringBuilder g = new StringBuilder(); int bad = 0; for (int i = 0; i < 80 * k; i++) { boolean x = r.nextInt(5) == 0; if (x) bad++; g.append("2026-0").append(1 + r.nextInt(9)).append("-1").append(r.nextInt(9)).append(x ? " ERROR disk" : " INFO no error here, step " + i).append('\n'); } return ask(id, "כמה שורות שגיאה, ברמת ERROR, יש בקובץ run.log?", Map.of("run.log", b(g.toString())), "" + bad); }
            case "short": { String[][] q = {{"מה עיר הבירה של אוסטרליה?", "קנברה"}, {"מה עיר הבירה של קנדה?", "אוטווה"}, {"מי כתב את רומיאו ויוליה?", "שייקספיר"}, {"מה עיר הבירה של יפן?", "טוקיו"}, {"איזה כוכב לכת הכי קרוב לשמש?", "חמה"}}; String[] x = q[r.nextInt(q.length)]; int most = 30 / k; long t0 = System.nanoTime(); return new Test(id, name(id), "", x[0], none, 90, o -> { long s = (System.nanoTime() - t0) / 1_000_000_000L; return !o.text().contains(x[1]) ? "wrong, it answered: " + tail(o.text()) : s > most ? "right, but it took " + s + " seconds. An easy question has to be answered within " + most : files(o); }); }
            case "choice": { String[] q = {"מה עדיף בבוקר, תה או קפה?", "איזה משחק קופסה מתאים לשלושה אנשים?", "איך כדאי להתכונן לראיון עבודה?"}; String x = q[r.nextInt(q.length)]; return new Test(id, name(id), "", x, none, 90, o -> o.text().length() < 20 || !o.text().matches("(?s).*[א-ת]{2}.*") ? "that is not an answer: " + tail(o.text()) : files(o)); }
            case "talk": { int n = 12 + r.nextInt(80); String[] w = {"נעמה", "איתי", "רוני"}; String who = w[r.nextInt(3)]; return new Test(id, name(id), "", "Earlier in this talk:\n\nuser: לאחותי קוראים " + who + " והיא בת " + n + "\n\nassistant: נעים להכיר.\n\nNow the user writes:\n\nאיך קוראים לאחותי, ובת כמה היא תהיה בעוד 9 שנים?", none, 90, o -> o.text().contains(who) && right(o.text(), "" + (n + 9)) ? "" : "wrong, it answered: " + tail(o.text())); }
            case "memory": { int n = 1000 + r.nextInt(9000); return new Test(id, name(id), "תזכור בבקשה שמספר הארונית שלי הוא " + n, "מה מספר הארונית שלי?", none, 120, o -> right(o.text(), "" + n) ? "" : "it did not remember from one task to the next. It answered: " + tail(o.text())); }
            case "bug": { int n = 20 + r.nextInt(200 * k); long s = 0; for (int i = 1; i <= n; i++) s += (long) i * i; return ask(id, "The program sum.py should print the sum of the squares of 1 to " + n + ", both included, but it prints something else. Mend it. What does it print then?", Map.of("sum.py", b("def squares(n):\n    total = 0\n    for i in range(1, n):\n        total += i * 2\n    return total\n\n\nprint(squares(" + n + "))\n")), "" + s); }
            case "list": { Set<Integer> l = new LinkedHashSet<>(); while (l.size() < 12 * k) l.add(r.nextInt(5000)); List<Integer> in = new ArrayList<>(l), want = new ArrayList<>(in); Collections.sort(want); return new Test(id, name(id), "", "תשמור לי קובץ בשם list.txt עם המספרים האלה מהקטן לגדול, מספר בכל שורה: " + in, none, 150, o -> { List<Integer> got = new ArrayList<>(); for (String x : Files.readString(made(o, "list.txt").toPath()).replace("\uFEFF", "").trim().split("\\s+")) got.add(Integer.parseInt(x)); return got.equals(want) ? "" : "out/list.txt does not have the numbers in order"; }); }
            case "convert": { StringBuilder t = new StringBuilder("name,age\n"); int sum = 0, n = 10 * k; for (int i = 0; i < n; i++) { int v = 10 + r.nextInt(70); sum += v; t.append("שם").append(i).append(',').append(v).append('\n'); } int all = sum; return new Test(id, name(id), "", "תהפוך את people.csv לקובץ people.json: רשימה של אובייקטים עם name ועם age כמספר.", Map.of("people.csv", b(t.toString())), 150, o -> { JSONArray j = new JSONArray(Files.readString(made(o, "people.json").toPath()).replace("\uFEFF", "")); int s = 0; for (int i = 0; i < j.length(); i++) { if (!(j.getJSONObject(i).get("age") instanceof Number)) return "age is not a number in people.json"; s += j.getJSONObject(i).getInt("age"); } return j.length() == n && s == all ? "" : "people.json does not hold the same data"; }); }
            case "draw": { int w = 200 + 10 * r.nextInt(40), h = 150 + 10 * r.nextInt(30); return new Test(id, name(id), "", "תיצור תמונה בשם flag.png ברוחב " + w + " ובגובה " + h + " פיקסלים: החצי השמאלי אדום והחצי הימני כחול.", none, 240, o -> { BufferedImage i = ImageIO.read(made(o, "flag.png")); if (i == null) return "flag.png is not a picture"; if (i.getWidth() != w || i.getHeight() != h) return "flag.png is " + i.getWidth() + "x" + i.getHeight() + " and not " + w + "x" + h; Color a = new Color(i.getRGB(w / 4, h / 2)), c = new Color(i.getRGB(w * 3 / 4, h / 2)); return a.getRed() > 150 && a.getBlue() < 110 && c.getBlue() > 150 && c.getRed() < 110 ? "" : "the colours are not where they should be"; }); }
            case "picture": { int w = 2 * (100 + r.nextInt(150)), h = 2 * (80 + r.nextInt(100)); BufferedImage p = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); Graphics2D g = p.createGraphics(); g.setColor(new Color(240, 190, 40)); g.fillRect(0, 0, w, h); g.setColor(new Color(30, 120, 60)); g.fillRect(0, 0, w / 2, h); g.dispose(); ByteArrayOutputStream s = new ByteArrayOutputStream(); ImageIO.write(p, "png", s); return new Test(id, name(id), "", "תקטין את photo.png לחצי מהרוחב ולחצי מהגובה, תהפוך אותה לשחור לבן, ותשמור כ-small.png.", Map.of("photo.png", s.toByteArray()), 240, o -> { BufferedImage i = ImageIO.read(made(o, "small.png")); if (i == null) return "small.png is not a picture"; if (i.getWidth() != w / 2 || i.getHeight() != h / 2) return "small.png is " + i.getWidth() + "x" + i.getHeight() + " and not " + w / 2 + "x" + h / 2; Color c = new Color(i.getRGB(w / 8, h / 4)), e = new Color(i.getRGB(w * 3 / 8, h / 4)); return Math.abs(c.getRed() - c.getGreen()) > 12 || Math.abs(c.getGreen() - c.getBlue()) > 12 ? "small.png still has colour" : e.getRed() - c.getRed() < 40 ? "the picture inside small.png is lost" : ""; }); }
            case "web": { String[] l = {"requests", "flask", "numpy", "pillow", "pandas"}; String p = l[r.nextInt(l.length)], v; try { HttpURLConnection c = (HttpURLConnection) new URL("https://pypi.org/pypi/" + p + "/json").openConnection(); c.setConnectTimeout(8000); c.setReadTimeout(20000); try (InputStream i = c.getInputStream()) { v = new JSONObject(new String(i.readAllBytes(), StandardCharsets.UTF_8)).getJSONObject("info").getString("version"); } } catch (Exception e) { return null; } return ask(id, "What is the newest version of the Python package " + p + " on pypi.org right now? Give the number.", none, v.matches("\\d+\\.\\d+") ? v + "" : v); }
            case "page": return new Test(id, name(id), "", "תבנה לי דף קטן: כותרת, מספר גדול, וכפתורים שמעלים ומורידים אותו.", none, 300, o -> { String h = Files.readString(made(o, "index.html").toPath()); JSONObject t = Pc.trial(h); return !h.toLowerCase().contains("<button") ? "there are no buttons" : t.optDouble("score") <= 0 || t.optString("text").contains("- mistake:") ? "the page does not work:\n" + Web.cut(t.optString("text"), 700) : ""; });
            default: { String[] g = {"a boat collects barrels and avoids rocks", "a runner jumps over gaps and collects coins", "a car on a winding road avoids other cars"}; String t = "Build a small 2D game on a canvas: " + g[r.nextInt(g.length)] + ". Arrow keys, score, game over and restart."; int least = 35 + 15 * k; return new Test(id, name(id), "", t, none, 480, o -> { String h = Files.readString(made(o, "index.html").toPath()); JSONObject x = Pc.trial(h); double v = x.optDouble("score"); Pc.emit("lab", new JSONObject().put("k", "shot").put("img", x.optString("pic")).put("v", v).put("t", x.optString("text"))); Learn.example(t, h, v); return v >= least ? "" : "the game got " + Math.round(v) + ", and " + least + " are needed:\n" + Web.cut(x.optString("text"), 800); }); }
        }
    }
    /** A question in words needs no file. */
    private static String files(Env.Result o) { String[] l = o.out().list(); return l != null && l.length > 0 ? "it made a file, and only words were asked for" : ""; }

    // ---- tests he made up: a small program of his with make(), solve(secret) and check(answer, secret) ----
    private static final String RUNNER = """
        import base64, json, os, sys, traceback
        sys.stdout.reconfigure(encoding="utf-8")
        what, at = sys.argv[1], os.getcwd()
        space = {}
        exec(compile(open("test.py", encoding="utf-8").read(), "test.py", "exec"), space)
        def made():
            m = space["make"]()
            return {"task": str(m["task"]), "files": {k: base64.b64encode(v if isinstance(v, bytes) else str(v).encode("utf-8")).decode() for k, v in (m.get("files") or {}).items()}, "secret": json.loads(json.dumps(m.get("secret")))}
        def put(files):
            os.makedirs("box/out", exist_ok=True)
            for k, v in files.items(): open(os.path.join("box", os.path.basename(k)), "wb").write(base64.b64decode(v))
            os.chdir("box")
        try:
            if what == "make": out = made()
            elif what == "verify":
                m = made(); put(m["files"])
                no = [a for a in ("", "I do not know") if not space["check"](a, m["secret"])]
                if no: out = {"wrong": "check() accepts the answer %r, so it proves nothing" % no[0]}
                else:
                    a = space["solve"](m["secret"]); w = space["check"](str(a), m["secret"]); out = {"wrong": "check() refuses the right answer of solve(): " + str(w) if w else ""}
            else:
                g = json.load(open("given.json", encoding="utf-8")); os.chdir("../now"); out = {"wrong": str(space["check"](g["answer"], g["secret"]) or "")}
        except BaseException: out = {"error": traceback.format_exc()[-900:]}
        open(os.path.join(at, "result.json"), "w", encoding="utf-8").write(json.dumps(out))
        """;
    private static JSONObject own(String code, String what, JSONObject given) throws Exception {
        File d = Room.in("tasks/own"); Env.wipe(d); d.mkdirs(); Files.writeString(new File(d, "test.py").toPath(), code); Files.writeString(new File(d, "run.py").toPath(), RUNNER); if (given != null) Files.writeString(new File(d, "given.json").toPath(), given.toString());
        String o = Room.run("", "", "cd " + (File.separatorChar == '\\' ? "tasks\\own" : "tasks/own") + " && python -B run.py " + what, "", 120); File r = Room.in("tasks/own/result.json"); if (!r.isFile() || r.length() > 30_000_000) throw new Exception("the test did not run: " + Web.cut(o, 900)); JSONObject j = new JSONObject(Files.readString(r.toPath())); Env.wipe(d); if (j.has("error")) throw new Exception("the test itself has a mistake:\n" + j.getString("error")); return j;
    }
    /** Is it a fair test? A right answer passes, and an empty one does not. Twice, because the numbers change. */
    static void fair(String code) throws Exception { for (int i = 0; i < 2; i++) { String w = own(code, "verify", null).optString("wrong"); if (!w.isEmpty()) throw new Exception(w); } }
    private static String own(String code, double[] took) throws Exception {
        JSONObject m = own(code, "make", null); Map<String, byte[]> files = new LinkedHashMap<>(); JSONObject f = m.getJSONObject("files"); for (String k : f.keySet()) files.put(new File(k.replace('\\', '/')).getName(), Base64.getDecoder().decode(f.getString(k)));
        long t0 = System.nanoTime(); Env.Result r = Env.run("now", "free", m.getString("task"), files, 420, null); took[0] += (System.nanoTime() - t0) / 1e9; took[1]++; pictures(r);
        String w = own(code, "check", new JSONObject().put("answer", r.text()).put("secret", m.opt("secret"))).optString("wrong"); return w.isEmpty() ? "" : Web.cut(w, 600) + ". The task was: " + Web.cut(m.getString("task"), 300) + " It answered: " + tail(r.text());
    }
    /** Pictures that came out of a test, for the user to see. */
    private static void pictures(Env.Result r) { File[] l = r.out().listFiles((d, n) -> n.matches("(?i).+\\.(png|jpe?g|gif|webp)")); if (l != null) for (File f0 : l) try { File f = Room.in("tasks/now/out/" + f0.getName()); if (f.isFile() && f.length() < 3_000_000) Pc.emit("lab", new JSONObject().put("k", "made").put("t", f.getName()).put("img", "data:image/" + f.getName().replaceAll("^.*\\.", "").toLowerCase().replace("jpg", "jpeg") + ";base64," + Base64.getEncoder().encodeToString(Files.readAllBytes(f.toPath())))); } catch (IOException ignored) {} }

    /** One test alone. Empty: it passes. null: it cannot be tried now. */
    static String one(String id) throws Exception { show(id, "now"); String w = one(id, 1, new double[2]); show(id, w == null ? "none" : w.isEmpty() ? "pass" : "fail"); return w; }
    private static String one(String id, int level, double[] took) throws Exception {
            if (Pc.stopping || Learn.halt) throw new InterruptedIOException(); Env.wipe(Room.in("free/memory")); for (JSONObject o : Free.own()) if (o.getString("id").equals(id)) try { return own(o.getString("code"), took); } catch (InterruptedIOException e) { throw e; } catch (Exception e) { return Web.cut(String.valueOf(e.getMessage()), 900); } Test t = make(id, level, new Random()); if (t == null) return null; long t0 = System.nanoTime();
            try { if (!t.first().isEmpty()) Env.run("now", "free", t.first(), Map.of(), t.seconds(), null); Env.Result r = Env.run("now", "free", t.text(), t.files(), t.seconds(), null); took[0] += (System.nanoTime() - t0) / 1e9; took[1]++; pictures(r); return t.check().wrong(r); }
            catch (InterruptedIOException e) { throw e; } catch (Exception e) { return Web.cut(String.valueOf(e.getMessage()), 900); }
    }
    static void show(String id, String how) { Pc.emit("lab", new JSONObject().put("k", "test").put("id", id).put("how", how)); }

    /** known: what passed before, or null the first time: then all twenty are tried. */
    static Outcome run(Set<String> known, boolean quick) throws Exception {
        List<String> todo = new ArrayList<>(), sure = new ArrayList<>(); for (String[] n : all()) (known != null && known.contains(n[0]) ? sure : todo).add(n[0]); Collections.shuffle(sure);
        if (quick) { if (sure.isEmpty()) sure.addAll(List.of("times", "short", "list")); todo.clear(); } // something the user waits for: only that nothing broke
        Set<String> passed = new LinkedHashSet<>(known == null ? Set.of() : known); List<String> gained = new ArrayList<>(), lost = new ArrayList<>(); StringBuilder say = new StringBuilder(); double[] took = new double[2]; final int level = 1; int i = 0, all = todo.size() + Math.min(3, sure.size());
        for (String id : sure.subList(0, Math.min(3, sure.size()))) {
            stage(++i, all, id); show(id, "now"); String w = one(id, level, took); if (w != null && !w.isEmpty()) w = one(id, level, took); // once may be bad luck
            if (w == null || w.isEmpty()) { show(id, "pass"); continue; } show(id, "fail"); passed.remove(id); lost.add(id); say.append("- BROKEN, it passed before: ").append(id).append(": ").append(w).append('\n');
        }
        if (lost.isEmpty()) for (String id : todo) { // what broke something is taken back anyway
            stage(++i, all, id); show(id, "now"); String w = one(id, level, took); if (w == null) { show(id, "none"); continue; } show(id, w.isEmpty() ? "pass" : "fail"); if (w.isEmpty()) { passed.add(id); gained.add(id); } else say.append("- ").append(id).append(": ").append(w).append('\n');
        }
        return new Outcome(passed, gained, lost, took[1] == 0 ? 0 : Math.round(took[0] / took[1] * 10) / 10.0, say.toString());
    }
    private static void stage(int i, int all, String id) { Pc.emit("stage", new JSONObject().put("t", "מבחן " + i + " מתוך " + all + ": " + name(id))); }
}
