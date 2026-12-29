package com.noam.qwen4;

import android.annotation.SuppressLint;
import android.app.*;
import android.content.*;
import android.os.*;
import android.webkit.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/** Ties it together: settings, chats, running tasks, approvals. One task runs at a time. */
public class Core {
    interface Ui {
        void send(JSONObject e);
        /** true opens the browser for the user, false closes it, null only refreshes its title. */
        void web(Boolean show);
        void glance();
    }
    static void card(JSONObject v) { try { view(v); emit("card", new JSONObject().put("item", v)); } catch (JSONException ignored) {} }
    /** One live card per task, not a new one for each step. */
    static void webCard(String img, String host, String title) {
        try {
            JSONObject v = new JSONObject().put("k", "web").put("img", img).put("host", String.valueOf(host).replaceFirst("^www\\.", "")).put("title", title == null ? "" : Web.cut(title, 80)), r = running;
            if (r == null) return;
            synchronized (r) {
                JSONArray a = r.optJSONArray("view");
                for (int i = a.length() - 1; i >= 0 && !a.optJSONObject(i).optString("k").equals("user"); i--) if (a.optJSONObject(i).optString("k").equals("web")) { a.remove(i); break; }
                a.put(v);
            }
            emit("web", new JSONObject().put("item", v));
        } catch (JSONException ignored) {}
    }

    @SuppressLint("StaticFieldLeak") static Context c;
    static SharedPreferences prefs;
    static Models models; static Engine engine; static Llm llm; static Agent agent; static PhoneTools tools;
    static volatile Ui ui;
    static volatile boolean uiVisible, busy, stopping;
    static volatile String status = "";
    static double tps; static int ctxUsed;
    static final ExecutorService work = Executors.newSingleThreadExecutor();
    static final Handler main = new Handler(Looper.getMainLooper());
    static JSONObject chat; // {id,title,ts,msgs:[],view:[]}
    static volatile JSONObject running;

    static void init(Context x) {
        c = x;
        Specs.lite = BuildConfig.LITE;
        prefs = x.getSharedPreferences("q", 0);
        mailFlag();
        models = new Models(x);
        llm = new Llm();
        engine = new Engine(x, llm);
        Web.onVisit = Core::visited;
        tools = new PhoneTools(x);
        Quick.apps = n -> PhoneTools.alias(n) != null;
        agent = new Agent(llm, tools, new Host());
        chat = fresh();
    }

    static void mailFlag() { Specs.mail = Post.on() || Hub.has("gmail"); Specs.hub = Hub.server() != null && Hub.apps().length() > 0; }
    /** A button in the chat that opens the sign-in of a service that the task needs. */
    static void offer(String app) {
        try { JSONObject v = new JSONObject().put("k", "link").put("name", Web.cut(app, 40)); view(v); emit("offer", new JSONObject().put("name", Web.cut(app, 40))); } catch (JSONException ignored) {}
    }

    // ---- small storage ----
    static String pref(String k, String d) { return prefs.getString(k, d); }
    static String tier() { // a new user starts with Gemma, someone who already has Qwen4 keeps it
        String t = prefs.getString("tier", "");
        return !t.isEmpty() ? t : models.have("M") > 0 ? "M" : "G4";
    }
    static void setPref(String k, String v) { prefs.edit().putString(k, v).apply(); }
    static boolean flag(String k, boolean d) { return prefs.getBoolean("f_" + k, d); }
    static void setFlag(String k, boolean v) { prefs.edit().putBoolean("f_" + k, v).apply(); }
    static JSONArray list(String k) { try { return new JSONArray(prefs.getString("l_" + k, "[]")); } catch (JSONException e) { return new JSONArray(); } }
    static void saveList(String k, JSONArray a) { prefs.edit().putString("l_" + k, a.toString()).apply(); changed(); }
    static String slurp(File f) { try (InputStream i = new FileInputStream(f)) { return Web.readAll(i, 60_000_000); } catch (IOException e) { return ""; } }
    static void spit(File f, String s) throws IOException {
        File t = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(t)) { o.write(s.getBytes(StandardCharsets.UTF_8)); }
        if (!t.renameTo(f)) throw new IOException("save failed");
    }

    // ---- connectors ----
    static JSONArray activeConnectors() {
        JSONArray a = list("mcp"), o = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!a.optJSONObject(i).optBoolean("hub") && a.optJSONObject(i).optBoolean("on", true) && a.optJSONObject(i).has("tools")) o.put(a.optJSONObject(i));
        return o;
    }
    static JSONObject connector(String n) { JSONArray a = activeConnectors(); for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optString("name").equalsIgnoreCase(n)) return a.optJSONObject(i); return null; }
    static synchronized void saveConnector(JSONObject s) { // keeps the renewed sign-in; does nothing if it was removed meanwhile
        JSONArray a = list("mcp");
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optString("name").equalsIgnoreCase(s.optString("name"))) {
            try { s.put("on", a.optJSONObject(i).optBoolean("on", true)).put("readOnly", a.optJSONObject(i).optBoolean("readOnly")); a.put(i, s); } catch (JSONException ignored) {}
            saveList("mcp", a);
            return;
        }
    }
    static JSONObject connectorTool(String s, String t) {
        JSONObject o = connector(s);
        JSONArray a = o == null ? null : o.optJSONArray("tools");
        for (int i = 0; a != null && i < a.length(); i++) if (a.optJSONObject(i).optString("name").equals(t)) return a.optJSONObject(i);
        return null;
    }

    // ---- chats ----
    static File dir() { File d = new File(c.getFilesDir(), "chats"); d.mkdirs(); return d; }
    static JSONObject fresh() {
        try { return new JSONObject().put("id", "c" + System.currentTimeMillis()).put("title", "").put("ts", System.currentTimeMillis()).put("msgs", new JSONArray()).put("view", new JSONArray()); }
        catch (JSONException e) { throw new RuntimeException(e); }
    }
    static void save(JSONObject ch) {
        try { synchronized (ch) { ch.put("ts", System.currentTimeMillis()); spit(new File(dir(), ch.getString("id") + ".json"), ch.toString()); } } catch (Exception ignored) {}
    }
    static JSONArray chats() {
        File[] l = dir().listFiles((d, n) -> n.endsWith(".json"));
        JSONArray o = new JSONArray();
        if (l == null) return o;
        Arrays.sort(l, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (int i = 0; i < Math.min(l.length, 80); i++) try {
            JSONObject j = new JSONObject(slurp(l[i]));
            o.put(new JSONObject().put("id", j.getString("id")).put("title", j.optString("title")).put("ts", j.optLong("ts")));
        } catch (JSONException ignored) {}
        return o;
    }
    static JSONArray seek(String q) {
        File[] l = dir().listFiles((d, n) -> n.endsWith(".json"));
        JSONArray o = new JSONArray();
        String w = q.trim().toLowerCase(Locale.ROOT);
        if (l == null || w.length() < 2) return chats();
        Arrays.sort(l, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (File f : l) try {
            if (o.length() >= 40) break;
            JSONObject j = new JSONObject(slurp(f));
            JSONArray v = j.optJSONArray("view");
            String hit = j.optString("title").toLowerCase(Locale.ROOT).contains(w) ? "" : null;
            for (int i = 0; hit == null && v != null && i < v.length(); i++) {
                JSONObject x = v.getJSONObject(i);
                if (!x.optString("k").matches("user|answer")) continue;
                String t = x.optString("text").replaceAll("\\s+", " ");
                int at = t.toLowerCase(Locale.ROOT).indexOf(w);
                if (at >= 0) hit = t.substring(Math.max(0, at - 25), Math.min(t.length(), at + w.length() + 40));
            }
            if (hit != null) o.put(new JSONObject().put("id", j.getString("id")).put("title", j.optString("title")).put("ts", j.optLong("ts")).put("hit", hit));
        } catch (JSONException ignored) {}
        return o;
    }
    static void open(String id) {
        if (!id.matches("[a-z0-9]+")) return;
        JSONObject r = running;
        try { chat = r != null && r.optString("id").equals(id) ? r : new JSONObject(slurp(new File(dir(), id + ".json"))); } catch (JSONException e) { chat = fresh(); }
    }

    // ---- events ----
    static void changed() { emit("state", new JSONObject()); }
    static void emit(String t, JSONObject d) {
        Ui u = ui;
        if (u == null) return;
        try { d.put("type", t); if (running != null) d.put("chat", running.optString("id")); } catch (JSONException ignored) {}
        u.send(d);
    }
    static void view(JSONObject item) {
        JSONObject r = running;
        if (r != null) synchronized (r) { r.optJSONArray("view").put(item); }
    }

    static String human(String tool, JSONObject a, String target) { // short Hebrew line for what is happening now
        switch (tool) {
            case "open_app": return "פותח את " + a.optString("name");
            case "screen": return "קורא את המסך";
            case "look": return "מסתכל על המסך";
            case "tap": case "tap_at": return target.isEmpty() ? "לוחץ" : "לוחץ על " + Web.cut(target, 50);
            case "long_press": return "לחיצה ארוכה על " + Web.cut(target, 50);
            case "type_text": return "מקליד: " + Web.cut(a.optString("text"), 60);
            case "scroll": return "גולל";
            case "press": return a.optString("key").equals("back") ? "חוזר אחורה" : a.optString("key").equals("home") ? "עובר למסך הבית" : "לוחץ " + a.optString("key");
            case "wait": return "מחכה לטעינה";
            case "web_search": return "מחפש: " + a.optString("query");
            case "web_read": return "קורא את " + a.optString("url").replaceAll("^https?://(www\\.)?([^/]+).*$", "$2");
            case "open_url": return "נכנס ל-" + a.optString("url").replaceAll("^https?://(www\\.)?([^/]+).*$", "$2");
            case "notification": return a.optString("action").equals("reply") ? "עונה ל" + target + ": " + a.optString("text") : a.optString("action").equals("dismiss") ? "מנקה התראה" : a.optString("action").equals("open") ? "פותח התראה" : "קורא התראות";
            case "contacts": return "מחפש איש קשר: " + a.optString("query");
            case "send_message": return (a.optString("via").equals("whatsapp") ? "וואטסאפ אל " : "SMS אל ") + (target.isEmpty() ? a.optString("to") : target.trim()) + ": " + a.optString("text");
            case "call": return "מתקשר אל " + (target.isEmpty() ? a.optString("to") : target.trim());
            case "calendar": return a.optString("action").equals("add") ? "מוסיף ליומן: " + a.optString("title") : a.optString("action").equals("delete") ? "מוחק אירוע מהיומן" : "בודק ביומן";
            case "clock": return a.optString("action").equals("timer") ? "טיימר ל-" + a.optInt("minutes") + " דקות" : "שעון מעורר ל-" + a.optString("time");
            case "navigate": return "מפה: " + a.optString("place");
            case "location": return "בודק מיקום";
            case "device": return a.optString("setting").equals("status") || a.optString("setting").isEmpty() ? "בודק את מצב הטלפון" : setting(a.optString("setting")) + " " + a.optString("value").replaceAll("^on$", "פועל").replaceAll("^off$", "כבוי");
            case "media": return "שולט במוזיקה";
            case "file": return (a.optString("action").equals("write") ? "שומר קובץ: " : a.optString("action").equals("read") ? "קורא קובץ: " : "מחפש בקבצים ") + a.optString("path");
            case "clipboard": return "לוח העתקה";
            case "memory": return a.optString("action").equals("forget") ? "שוכח" : "זוכר: " + a.optString("text");
            case "automation": return a.optString("action").equals("add") ? "יוצר אוטומציה: " + a.optString("title") : "אוטומציות";
            case "email": return a.optString("action").equals("send") ? "מייל אל " + a.optString("to") + ": " + a.optString("subject") + "\n" + a.optString("text") : a.optString("action").equals("read") ? "קורא מייל" : a.optString("query").isEmpty() ? "בודק את המייל" : "מחפש במייל: " + a.optString("query");
            case "service": return a.optString("app") + ": " + (a.optString("step").equals("do") ? a.optString("action").replace('_', ' ').toLowerCase() + (Hub.reads(a.optString("action")) ? "" : "\n" + Hub.shown(a.opt("args"))) : a.optString("task"));
            case "browse": { String x = a.optString("action"); return x.equals("click") ? "לוחץ באתר" + (target.isEmpty() ? "" : " על " + Web.cut(target, 50)) : x.equals("type") ? "ממלא באתר: " + Web.cut(a.optString("text"), 80) : x.equals("scroll") ? "גולל בדף" : x.equals("choose") ? "משווה את האפשרויות" : x.equals("user") ? "מחכה לך בדפדפן" : x.equals("open") || !a.optString("url").isEmpty() ? "נכנס ל-" + a.optString("url").replaceAll("^https?://", "").replaceAll("^(www\\.)?([^/]+).*$", "$2") : "קורא את הדף"; }
            case "web_research": return "חוקר: " + Web.cut(a.optString("questions").replace("|", ", "), 90);
            case "picture": return a.optString("action").equals("draw") ? "מצייר" : a.optString("action").equals("see") ? "מסתכל על התמונה" : a.optString("action").equals("list") ? "מחפש תמונות" : "עורך תמונה";
            case "document": return "מכין PDF: " + a.optString("name");
            case "share": return "משתף";
            case "skill": return a.optString("action").equals("save") ? "לשמור הרחבה חדשה: " + a.optString("name") + "\n" + a.optString("text") : "לפי ההרחבה " + a.optString("name");
            case "code": return a.optString("code").contains("picture(") || a.optString("code").contains("canvas(") ? "כותב קוד לתמונה" : "כותב קוד ומריץ";
            case "calculate": return "מחשב";
            case "create_app": return "בונה אפליקציה: " + a.optString("name");
            case "connector": return a.optString("server") + ": " + a.optString("tool") + (a.has("args") ? " " + Web.cut(String.valueOf(a.opt("args")), 200) : "");
        }
        return tool;
    }

    static String setting(String s) {
        switch (s) {
            case "volume": return "עוצמת קול"; case "brightness": return "בהירות"; case "dark_mode": return "מצב כהה"; case "flashlight": return "פנס"; case "dnd": return "נא לא להפריע"; case "ringer": return "צלצול";
            case "wifi": return "Wi-Fi"; case "bluetooth": return "בלוטות'"; case "airplane": return "מצב טיסה"; case "hotspot": return "נקודה חמה"; default: return "חיסכון בסוללה";
        }
    }

    static volatile CompletableFuture<Boolean> approval;
    static volatile CompletableFuture<String> question;
    static volatile JSONObject pending; // shown again if the screen is reopened

    static void answerApproval(boolean yes) { CompletableFuture<Boolean> f = approval; if (f != null) f.complete(yes); }
    static void answerQuestion(String s) { CompletableFuture<String> f = question; if (f != null) f.complete(s); }

    static void bar(String t, boolean ask) { Eye e = Eye.me; if (e != null) e.bar(uiVisible ? null : t, ask); }

    static void alert(String title, String text) {
        c.getSystemService(NotificationManager.class).notify(3, new Notification.Builder(c, "ask").setSmallIcon(R.drawable.ic_stat).setColor(0xFFE3B04B).setAutoCancel(true)
            .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
            .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
    }

    static volatile long began; static volatile String level = "medium";
    /** A page was opened: it joins the step that is running now. */
    static void visited(String url) {
        JSONObject r = running;
        if (r == null) return;
        try {
            String host = url.replaceAll("^(?i)https?://(www\\.)?([^/?#]+).*$", "$2");
            synchronized (r) {
                JSONArray v = r.getJSONArray("view");
                for (int i = v.length() - 1; i >= 0; i--) {
                    JSONObject x = v.getJSONObject(i);
                    if (x.optString("k").equals("user")) return;
                    if (!x.optString("k").equals("tool")) continue;
                    JSONArray s = x.optJSONArray("sites");
                    if (s == null) x.put("sites", s = new JSONArray());
                    if (s.length() < 12) s.put(new JSONObject().put("host", host).put("url", url));
                    emit("site", new JSONObject().put("id", x.optString("id")).put("host", host).put("url", url));
                    return;
                }
            }
        } catch (JSONException ignored) {}
    }

    static class Host implements Agent.Host {
        String lastLine = "";
        long lastTok; final StringBuilder tok = new StringBuilder(), th = new StringBuilder();
        void flush() {
            if (!uiVisible) { th.setLength(0); if (tok.length() < 60000) return; } // nobody is looking: nothing to draw
            try {
                if (th.length() > 0) emit("token", new JSONObject().put("t", th.toString()).put("th", true));
                if (tok.length() > 0) emit("token", new JSONObject().put("t", tok.toString()).put("th", false));
            } catch (JSONException ignored) {}
            th.setLength(0); tok.setLength(0);
            lastTok = SystemClock.uptimeMillis();
        }
        @Override public void event(String type, JSONObject d) {
            try {
                if (type.equals("token")) { (d.getBoolean("th") ? th : tok).append(d.getString("t")); if (SystemClock.uptimeMillis() - lastTok > 110) flush(); return; }
                flush();
                switch (type) {
                    case "thinking": status = "חושב"; bar(status, false); break;
                    case "again": status = "פותר שוב כדי להשוות"; d.put("line", status); bar(status, false); view(new JSONObject().put("k", "tool").put("id", "again" + d.getInt("n")).put("line", status).put("ok", true)); break;
                    case "thought": view(new JSONObject().put("k", "think").put("text", d.getString("text")).put("ms", d.getLong("ms"))); break;
                    case "speed": tps = d.optDouble("tps"); ctxUsed = d.optInt("ctx"); break;
                    case "tool":
                        if (android.util.Log.isLoggable("Qiu", android.util.Log.DEBUG)) android.util.Log.d("Qiu", d.getString("tool") + " " + d.getJSONObject("args"));
                        status = human(d.getString("tool"), d.getJSONObject("args"), d.optString("target"));
                        d.put("line", status);
                        lastLine = status;
                        bar(status, false);
                        view(new JSONObject().put("k", "tool").put("id", d.getString("id")).put("tool", d.getString("tool")).put("line", status).put("ts", System.currentTimeMillis()));
                        CoreService.refresh();
                        break;
                    case "result": {
                        if (android.util.Log.isLoggable("Qiu", android.util.Log.DEBUG)) android.util.Log.d("Qiu", d.getString("tool") + " -> " + d.getString("text").replace('\n', ' ')); // only when a developer turned it on over a cable
                        if (!lastLine.isEmpty() && !d.getString("tool").matches("screen|look|wait|calculate|code")) { // what was done, kept for the user to look back at
                            JSONArray l = list("acts"), k = new JSONArray().put(new JSONObject().put("line", lastLine).put("ok", d.getBoolean("ok")).put("ts", System.currentTimeMillis()));
                            for (int i = 0; i < Math.min(149, l.length()); i++) k.put(l.get(i));
                            prefs.edit().putString("l_acts", k.toString()).apply();
                        }
                        JSONArray v = running.getJSONArray("view");
                        for (int i = v.length() - 1; i >= 0; i--) if (d.getString("id").equals(v.getJSONObject(i).optString("id"))) { JSONObject x = v.getJSONObject(i); long ms = System.currentTimeMillis() - x.optLong("ts"); x.put("ok", d.getBoolean("ok")).put("text", d.getString("text")).put("ms", ms); d.put("ms", ms); break; }
                        save(running);
                        break;
                    }
                    case "say": if (!d.getString("text").trim().isEmpty()) view(new JSONObject().put("k", "say").put("text", d.getString("text"))); break;
                    case "answer": d.put("ms", System.currentTimeMillis() - began).put("level", level); view(new JSONObject().put("k", "answer").put("text", d.getString("text")).put("tps", tps).put("ms", d.getLong("ms")).put("level", level)); break;
                }
                emit(type, d);
            } catch (JSONException ignored) {}
        }
        @Override public boolean approve(String tool, JSONObject a, String target, boolean hard) {
            CompletableFuture<Boolean> f = new CompletableFuture<>();
            approval = f;
            try {
                String line = human(tool, a, target);
                pending = new JSONObject().put("line", line).put("hard", hard);
                emit("approve", new JSONObject(pending.toString()));
                bar("לאשר? " + line, true);
                if (!uiVisible) alert("קיו מחכה לאישור שלך", line);
                return f.get(10, TimeUnit.MINUTES);
            } catch (Exception e) { return false; }
            finally { approval = null; pending = null; c.getSystemService(NotificationManager.class).cancel(3); emit("approved", new JSONObject()); bar(status, false); }
        }
        @Override public String ask(String q) {
            CompletableFuture<String> f = new CompletableFuture<>();
            question = f;
            try {
                pending = new JSONObject().put("ask", q);
                emit("ask", new JSONObject().put("ask", q));
                bar("שאלה: " + q + " (פתח את קיו כדי לענות)", false);
                if (!uiVisible) alert("קיו שואל", q);
                return f.get(10, TimeUnit.MINUTES);
            } catch (Exception e) { return "(no answer)"; }
            finally { question = null; pending = null; c.getSystemService(NotificationManager.class).cancel(3); emit("approved", new JSONObject()); }
        }
        @Override public boolean autoMode() { return flag("auto", false); }
        @Override public String now() { return new SimpleDateFormat("EEE yyyy-MM-dd HH:mm", Locale.US).format(new Date()); }
    }

    // ---- running ----
    static void send(String text, List<String> images, String effort) {
        JSONObject ch = chat;
        if (engine.tuning) llm.cancel(); // the user comes first; it will be measured another time
        busy = true;
        final int mine = turn; // Stop also drops whatever was waiting
        work.submit(() -> { if (mine != turn) { if (running == null) { busy = false; changed(); } return; } stopping = false; run(ch, text, images, effort, null); });
    }
    static void unattended(JSONObject auto, String extra) {
        String p = auto.optString("prompt") + (extra == null ? "" : "\n\n" + extra);
        work.submit(() -> {
            JSONObject ch = fresh();
            try { ch.put("title", auto.optString("title")).put("auto", true); } catch (JSONException ignored) {}
            stopping = false;
            run(ch, p, null, "none", auto);
        });
    }

    private static void run(JSONObject ch, String text, List<String> images, String effort, JSONObject auto) {
        busy = true; running = ch;
        main.removeCallbacks(idle);
        String answer = null;
        try {
            if (ch.getString("title").isEmpty()) ch.put("title", Web.cut(text.replaceAll("\\s+", " "), 46));
            began = System.currentTimeMillis(); level = Level.of(effort).name().toLowerCase(Locale.US);
            JSONObject u = new JSONObject().put("k", "user").put("text", text).put("ts", began);
            if (images != null && !images.isEmpty()) u.put("images", new JSONArray(images));
            view(u);
            save(ch);
            emit("begin", new JSONObject().put("item", u));
            if (images != null && !images.isEmpty()) Picture.attached = new ArrayList<>(images);
            if (auto == null && (images == null || images.isEmpty()) && quick(ch, text)) { /* done */ }
            else {
            CoreService.start(c);
            status = engine.state == Engine.S.ON ? "חושב" : "מעיר את המודל";
            for (int attempt = 0; ; attempt++) {
                engine.ensure();
                engine.prime(Level.of(effort).thinks()); // from the disk, in a moment
                status = "חושב";
                int mark = ch.getJSONArray("msgs").length();
                try { answer = agent.run(ch.getJSONArray("msgs"), text, images, effort); break; }
                catch (InterruptedIOException e) { throw e; }
                catch (IOException e) { // the engine fell. Retry only if nothing was done on the phone yet
                    JSONArray m = ch.getJSONArray("msgs");
                    boolean clean = m.length() <= mark + 1;
                    while (clean && m.length() > mark) m.remove(m.length() - 1);
                    engine.kill();
                    if (attempt > 0 || !clean || stopping) throw e;
                    if (flag("gpu", true)) setFlag("gpu", false);
                }
            }
            }
        } catch (Exception e) {
            boolean cut = stopping || e instanceof InterruptedIOException;
            String m = cut ? "נעצר." : e.getMessage() == null ? e.toString() : e.getMessage();
            try {
                repair(ch.getJSONArray("msgs"));
                view(new JSONObject().put("k", cut ? "stopped" : "error").put("text", m));
                emit("error", new JSONObject().put("text", m).put("stopped", cut));
            } catch (JSONException ignored) {}
            answer = cut ? null : m;
        }
        save(ch);
        if (auto != null && answer != null) {
            try {
                JSONArray f = list("feed"), k = new JSONArray().put(new JSONObject().put("title", auto.optString("title")).put("text", Web.cut(answer, 3000)).put("ts", System.currentTimeMillis()).put("chat", ch.optString("id")));
                for (int i = 0; i < Math.min(49, f.length()); i++) k.put(f.get(i));
                setFlag("fresh", true);
                saveList("feed", k);
            } catch (JSONException ignored) {}
            Intent i = new Intent(c, MainActivity.class).putExtra("chat", ch.optString("id")).setAction("open" + ch.optString("id"));
            c.getSystemService(NotificationManager.class).notify(100 + auto.optInt("id"), new Notification.Builder(c, "done").setSmallIcon(R.drawable.ic_stat).setColor(0xFF4FD1B5).setAutoCancel(true)
                .setContentTitle(auto.optString("title")).setContentText(Web.cut(answer, 120)).setStyle(new Notification.BigTextStyle().bigText(Web.cut(answer, 700)))
                .setContentIntent(PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build());
        }
        if (auto == null && answer != null && !uiVisible) alert("קיו סיים", Web.cut(answer.replaceAll("[*#`|]", ""), 300));
        if (auto == null && answer != null && !stopping && flag("ideas", true)) guess(ch, text, answer);
        Browser.rest();
        bar(null, false);
        busy = false; running = null; status = "";
        emit("end", new JSONObject());
        changed();
        CoreService s = CoreService.me;
        if (s != null) s.hold();
        CoreService.refresh();
        main.postDelayed(idle, Math.max(1, Integer.parseInt(pref("idle", "20"))) * 60000L);
    }
    /** Clear one-line commands run at once, without waking the model. Anything that needs approval, or fails, goes the usual way. */
    static boolean quick(JSONObject ch, String text) {
        String done = Instant.answer(text, java.time.ZonedDateTime.now()), place[] = done == null ? Instant.open(text) : null;
        if (place != null) try {
            Intent i = place[0].startsWith("http") ? new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(place[0])) : new Intent(place[0]);
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            done = place[1];
        } catch (Exception e) { return false; } // this phone has no such page: the model finds another way
        if (done != null) try {
            ch.getJSONArray("msgs").put(new JSONObject().put("role", "user").put("content", text)).put(new JSONObject().put("role", "assistant").put("content", done));
            view(new JSONObject().put("k", "answer").put("text", done));
            emit("answer", new JSONObject().put("text", done));
            return true;
        } catch (JSONException e) { return false; }
        Quick.Hit h = Quick.match(text);
        if (h == null || Policy.level(h.tool, h.args, "") != Policy.OK) return false;
        try {
            String line = human(h.tool, h.args, ""), r = tools.run(h.tool, h.args).text, say = Quick.say(h, r);
            view(new JSONObject().put("k", "tool").put("id", "q").put("line", line).put("ok", true));
            emit("tool", new JSONObject().put("id", "q").put("line", line));
            emit("result", new JSONObject().put("id", "q").put("ok", true).put("text", ""));
            JSONArray m = ch.getJSONArray("msgs");
            m.put(new JSONObject().put("role", "user").put("content", text)).put(new JSONObject().put("role", "assistant").put("content", say));
            view(new JSONObject().put("k", "answer").put("text", say));
            emit("answer", new JSONObject().put("text", say));
            return true;
        } catch (Exception e) { return false; }
    }
    /** Every tool call needs a result, also when the run was cut in the middle. */
    static void repair(JSONArray m) throws JSONException {
        for (int i = m.length() - 1; i >= 0; i--) {
            JSONObject o = m.getJSONObject(i);
            if (!"assistant".equals(o.optString("role"))) continue;
            JSONArray t = o.optJSONArray("tool_calls");
            for (int k = m.length() - 1 - i; t != null && k < t.length(); k++)
                m.put(new JSONObject().put("role", "tool").put("tool_call_id", t.getJSONObject(k).optString("id")).put("content", "Stopped before a result."));
            return;
        }
    }
    static void guess(JSONObject ch, String user, String answer) {
        try {
            List<String> used = new ArrayList<>();
            boolean pic = false, file = false;
            JSONArray v = ch.getJSONArray("view");
            for (int i = v.length() - 1; i >= 0; i--) {
                JSONObject x = v.getJSONObject(i);
                String k = x.optString("k");
                if (k.equals("user")) break;
                if (k.equals("tool")) used.add(x.optString("tool"));
                pic |= k.equals("img"); file |= k.equals("file");
            }
            List<String> l = Ideas.after(user, answer, used, pic, file);
            if (l.isEmpty()) return;
            JSONObject it = new JSONObject().put("k", "ideas").put("l", new JSONArray(l));
            synchronized (ch) { v.put(it); }
            emit("ideas", new JSONObject().put("item", it).put("chat", ch.optString("id")));
        } catch (Exception ignored) {}
    }
    static final Runnable idle = Core::unload;
    static void unload() {
        if (busy) return;
        new Thread(() -> { engine.kill(); if (!models.running) CoreService.stop(c); }).start();
    }
    static volatile int turn;
    static void stopAll() {
        turn++;
        stopping = true;
        agent.stop();
        answerApproval(false);
        answerQuestion("(stopped)");
        Browser.done(false);
    }
    /** Loads the model ahead of time, so the first answer comes sooner. */
    static void warm() {
        if (!flag("fastNow", false)) { setFlag("fastNow", true); setPref("level", "low"); } // speed first, as the user chose
        boost();
        if (busy || engine.state != Engine.S.OFF) return;
        if (!models.ready(tier()) && pref("engineUrl", "").isEmpty()) return;
        stopping = false;
        CoreService.start(c);
        work.submit(() -> { try { boolean cold = engine.state != Engine.S.ON; boolean first = pref(Engine.tuned(tier()), "").isEmpty(); if (first && (engine.graphics() || engine.kernels()) && !busy) { status = "בודק מה הכי מהיר בטלפון שלך, פעם אחת"; changed(); engine.tune(tier()); if (!busy) status = ""; changed(); } if (busy) return; engine.ensure(); if (cold || first) engine.prime(); } catch (Exception ignored) {} main.removeCallbacks(idle); main.postDelayed(idle, Integer.parseInt(pref("idle", "20")) * 60000L); });
    }

    /** Speeds up an imported model by itself, when the phone is on Wi-Fi. */
    static void boost() {
        android.net.ConnectivityManager n = c.getSystemService(android.net.ConnectivityManager.class);
        if (n == null || n.isActiveNetworkMetered()) return;
        models.fetchBoost(() -> { if (!busy) engine.kill(); changed(); });
    }
    static void download() {
        CoreService.start(c);
        new Thread(() -> {
            long[] t = {0};
            for (int i = 0; i < 60; i++) { // a lost connection resumes by itself
                models.download(tier(), () -> { changed(); CoreService s = CoreService.me; if (s != null && SystemClock.uptimeMillis() - t[0] > 1800) { t[0] = SystemClock.uptimeMillis(); s.hold(); CoreService.refresh(); } });
                if (models.stop || models.error.isEmpty() || !models.error.startsWith("החיבור")) break;
                SystemClock.sleep(8000);
                if (models.stop) break;
            }
            changed();
            if (!busy && models.ready(tier())) { alert(Models.title(tier()) + " ירד ומוכן", "אפשר להתחיל לדבר עם קיו."); warm(); }
            else if (!busy) CoreService.stop(c);
        }).start();
    }

    // ---- hidden browser: calculations, and pages that need scripts to show their text ----
    @SuppressLint("SetJavaScriptEnabled")
    static WebView web() {
        WebView w = new WebView(c);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true); s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        s.setUserAgentString(Web.UA);
        return w;
    }
    static String unquote(String v) { try { return v == null || v.equals("null") ? "" : new JSONArray("[" + v + "]").get(0).toString(); } catch (JSONException e) { return v; } }

    static String js(String code) throws Exception {
        CompletableFuture<String> f = new CompletableFuture<>();
        WebView[] h = new WebView[1];
        main.post(() -> {
            WebView w = h[0] = web();
            w.getSettings().setBlockNetworkLoads(true);
            w.evaluateJavascript("(function(){var L=[];console.log=function(){L.push([].map.call(arguments,function(x){return typeof x=='object'?JSON.stringify(x):String(x)}).join(' '))};"
                + "try{var r=(0,eval)(" + JSONObject.quote(code) + ");if(r!==undefined)L.push(typeof r=='object'?JSON.stringify(r):String(r));return L.join('\\n')}catch(e){return 'Error: '+e.message}})()", v -> f.complete(unquote(v)));
        });
        try { String r = f.get(12, TimeUnit.SECONDS); return r.isEmpty() ? "(no output)" : r; }
        catch (TimeoutException e) { throw new Exception("the calculation took too long"); }
        finally { main.post(() -> { if (h[0] != null) h[0].destroy(); }); }
    }
    /** Saves a made app and opens it once out of sight, so that the model hears about its own mistakes. */
    static String saveApp(String name, String html) throws Exception {
        if (name.isEmpty()) throw new Exception("name is missing");
        if (!html.toLowerCase().contains("<") || html.length() < 80) throw new Exception("html must be a complete page");
        if (!html.toLowerCase().contains("viewport")) html = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>" + html.replaceFirst("(?i)<!doctype[^>]*>", "");
        JSONArray a = list("apps"), k = new JSONArray();
        String id = "a" + System.currentTimeMillis();
        for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("name").equalsIgnoreCase(name)) id = a.getJSONObject(i).getString("id"); else k.put(a.get(i));
        spit(AppActivity.file(id), html);
        saveList("apps", k.put(new JSONObject().put("id", id).put("name", name).put("ts", System.currentTimeMillis())));
        emit("app", new JSONObject().put("id", id).put("name", name));
        view(new JSONObject().put("k", "app").put("id", id).put("name", name));
        String page = html;
        List<String> errs = Collections.synchronizedList(new ArrayList<>());
        CompletableFuture<String> f = new CompletableFuture<>();
        WebView[] h = new WebView[1];
        main.post(() -> {
            WebView w = h[0] = web();
            w.getSettings().setDomStorageEnabled(true);
            w.layout(0, 0, 1080, 2300);
            w.setWebChromeClient(new WebChromeClient() {
                @Override public boolean onConsoleMessage(ConsoleMessage m) { if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR && errs.size() < 6) errs.add("line " + m.lineNumber() + ": " + Web.cut(m.message(), 200)); return true; }
            });
            w.loadDataWithBaseURL("https://check.qiu.invalid/", page, "text/html", "utf-8", null);
            main.postDelayed(() -> w.evaluateJavascript("document.body?document.body.innerText.length+document.querySelectorAll('canvas,button,input,svg,img').length:0", v -> f.complete(v)), 2500);
        });
        String shown = "0";
        try { shown = f.get(9, TimeUnit.SECONDS); } catch (TimeoutException e) { errs.add("the page froze"); } finally { main.post(() -> { if (h[0] != null) h[0].destroy(); }); }
        if ("0".equals(shown) && errs.isEmpty()) errs.add("the page is empty");
        return errs.isEmpty() ? "Saved and opens without errors. The user has a button to open it." : "Error: saved, but it has problems. Fix them and call create_app again:\n" + String.join("\n", errs);
    }

    static String render(String url) {
        if (!url.matches("(?i)^https?://.*")) url = "https://" + url;
        final String u = url;
        try { Web.guard(new java.net.URL(u)); } catch (Exception e) { return null; }
        CompletableFuture<String> f = new CompletableFuture<>();
        WebView[] h = new WebView[1];
        main.post(() -> {
            WebView w = h[0] = web();
            w.getSettings().setDomStorageEnabled(true); w.getSettings().setBlockNetworkImage(true);
            w.layout(0, 0, 1080, 2300);
            w.setWebViewClient(new WebViewClient() {
                boolean once;
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !String.valueOf(r.getUrl().getScheme()).startsWith("http"); }
                @Override public void onPageFinished(WebView v, String x) {
                    if (once) return;
                    once = true;
                    main.postDelayed(() -> { if (!f.isDone()) v.evaluateJavascript("document.body?document.body.innerText:''", r -> f.complete(unquote(r))); }, 1800);
                }
            });
            w.loadUrl(u);
        });
        try { return f.get(22, TimeUnit.SECONDS).replaceAll("\\n{3,}", "\n\n").trim(); } catch (Exception e) { return null; }
        finally { f.cancel(true); main.post(() -> { if (h[0] != null) h[0].destroy(); }); }
    }
}
