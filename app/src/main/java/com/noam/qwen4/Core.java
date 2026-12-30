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
    interface Ui { void grant(String id);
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
        agent = new Agent(llm, tools, host = new Host());
        Problems.file = new File(x.getFilesDir(), "problems.jsonl"); if (pref("looked", "").isEmpty()) { setPref("looked", "1"); new Thread(() -> Problems.look(said())).start(); }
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
        if (ch.optBoolean("quiet")) return; // a conversation that is not kept
        try { synchronized (ch) { ch.put("ts", System.currentTimeMillis()); spit(new File(dir(), ch.getString("id") + ".json"), ch.toString()); } } catch (Exception ignored) {}
    }
    static JSONArray chats() {
        File[] l = dir().listFiles((d, n) -> n.endsWith(".json"));
        JSONArray o = new JSONArray();
        if (l == null) return o;
        Arrays.sort(l, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (int i = 0; i < Math.min(l.length, 80); i++) try {
            JSONObject j = new JSONObject(slurp(l[i]));
            o.put(new JSONObject().put("id", j.getString("id")).put("title", j.optString("title")).put("ts", j.optLong("ts")).put("pin", j.optBoolean("pin")).put("project", j.optString("project")));
        } catch (JSONException ignored) {}
        JSONArray s = new JSONArray(); // what was pinned comes first
        for (int k = 0; k < 2; k++) for (int i = 0; i < o.length(); i++) if (o.optJSONObject(i).optBoolean("pin") == (k == 0)) s.put(o.opt(i));
        return s;
    }
    /** Every conversation that is kept, the running one as it is now. */
    static List<JSONObject> said() {
        List<JSONObject> o = new ArrayList<>(); JSONObject r = running; if (r != null) o.add(r); File[] l = dir().listFiles((d, n) -> n.endsWith(".json")); if (l == null) return o;
        Arrays.sort(l, (a, b) -> Long.compare(b.lastModified(), a.lastModified())); long room = 24_000_000;
        for (File f : l) { if ((room -= f.length()) < 0) break; if (r != null && f.getName().equals(r.optString("id") + ".json")) continue; try { o.add(new JSONObject(slurp(f))); } catch (JSONException ignored) {} }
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
    /** The name of a conversation, or whether it stays on top. */
    static void edit(String id, String key, Object v) {
        if (!id.matches("[a-z0-9]+")) return;
        try {
            if (chat.optString("id").equals(id)) { chat.put(key, v); save(chat); return; }
            File f = new File(dir(), id + ".json"); long t = f.lastModified();
            JSONObject j = new JSONObject(slurp(f)).put(key, v); spit(f, j.toString()); f.setLastModified(t);
        } catch (Exception ignored) {}
    }
    static void open(String id) {
        if (!id.matches("[a-z0-9]+")) return;
        JSONObject r = running;
        try {
            chat = r != null && r.optString("id").equals(id) ? r : new JSONObject(slurp(new File(dir(), id + ".json")));
            if (chat != r) interruptRecovered(chat);
        } catch (JSONException e) { chat = fresh(); }
    }

    /** A process can die after an action but before its result is written. Keep that uncertainty explicit. */
    static void interruptRecovered(JSONObject ch) {
        try {
            if (!TaskJournal.interrupt(ch, System.currentTimeMillis())) return;
            JSONObject task = ch.optJSONObject("task");
            JSONArray v = ch.getJSONArray("view");
            if (!task.optBoolean("notice")) {
                v.put(new JSONObject().put("k", "stopped").put("text", "המשימה הופסקה כשהאפליקציה נסגרה. כתוב „תמשיך” כדי לחדש אותה; פעולות שכבר התחילו ייבדקו לפני ניסיון חוזר."));
                task.put("notice", true);
            }
            save(ch);
        } catch (JSONException ignored) {}
    }

    /** Hot, nearly empty or saving power: less thinking, unless the user chose the level. */
    static String calm(String want, String[] why) {
        try {
            Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); int at = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)); boolean plug = b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            PowerManager p = c.getSystemService(PowerManager.class); return Device.effort(want, at, plug, p.isPowerSaveMode(), p.getCurrentThermalStatus(), why);
        } catch (Exception e) { return want; }
    }
    static void taskState(JSONObject ch, String status, String phase, int step) {
        try { TaskJournal.update(ch, status, phase, step, System.currentTimeMillis()); } catch (JSONException ignored) {}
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
            case "": return target;
            case "shop": return "משווה מחירים: " + a.optString("product");
            case "create_image": return "יוצר תמונה";
            case "game": return "בונה משחק מאפס";
            case "team": return "מחלק לסוכנים";
            case "project": { String x = a.optString("action"), p = a.optString("path"); return x.equals("write") ? "כותב " + p : x.equals("edit") ? "משנה את " + p : x.equals("run") ? "מריץ ובודק" : x.equals("sprite") ? "גוזר דמות מהתמונה" : x.equals("texture") ? "יוצק טקסטורה מהתמונה" : x.equals("undo") ? "מבטל שינוי" : x.equals("read") ? "קורא " + p : x.equals("delete") ? "מוחק " + p : "עובר על הקבצים"; }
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
            case "recall": return "נזכר: " + a.optString("query");
            case "memory": return a.optString("action").equals("forget") ? "שוכח" : "זוכר: " + a.optString("text");
            case "automation": return a.optString("action").equals("add") ? "יוצר אוטומציה: " + a.optString("title") : "אוטומציות";
            case "email": return a.optString("action").equals("send") ? "מייל אל " + a.optString("to") + ": " + a.optString("subject") + "\n" + a.optString("text") : a.optString("action").equals("read") ? "קורא מייל" : a.optString("query").isEmpty() ? "בודק את המייל" : "מחפש במייל: " + a.optString("query");
            case "service": return a.optString("app") + ": " + (a.optString("step").equals("do") ? a.optString("action").replace('_', ' ').toLowerCase() + (Hub.reads(a.optString("action")) ? "" : "\n" + Hub.shown(a.opt("args"))) : a.optString("task"));
            case "browse": { String x = a.optString("action"); return x.equals("shot") ? "מצלם את הדף" + (a.optString("url").isEmpty() ? "" : " של " + a.optString("url").replaceAll("^https?://(www\\.)?([^/]+).*$", "$2")) : x.equals("click") ? "לוחץ באתר" + (target.isEmpty() ? "" : " על " + Web.cut(target, 50)) : x.equals("type") ? "ממלא באתר: " + Web.cut(a.optString("text"), 80) : x.equals("scroll") ? "גולל בדף" : x.equals("choose") ? "משווה את האפשרויות" : x.equals("user") ? "מחכה לך בדפדפן" : x.equals("open") || !a.optString("url").isEmpty() ? "נכנס ל-" + a.optString("url").replaceAll("^https?://", "").replaceAll("^(www\\.)?([^/]+).*$", "$2") : "קורא את הדף"; }
            case "web_research": return "חוקר: " + Web.cut(a.optString("questions").replace("|", ", "), 90);
            case "picture": return a.optString("action").equals("draw") ? "מצייר" : a.optString("action").equals("see") ? "מסתכל על התמונה" : a.optString("action").equals("list") ? "מחפש תמונות" : "עורך תמונה";
            case "measure": return "מודד את התמונה";
            case "document": return "מכין PDF: " + a.optString("name");
            case "share": return "משתף";
            case "skill": return a.optString("action").equals("save") ? "לשמור הרחבה חדשה: " + a.optString("name") + "\n" + a.optString("text") : "לפי ההרחבה " + a.optString("name");
            case "code": return a.optString("code").contains("picture(") || a.optString("code").contains("canvas(") ? "כותב קוד לתמונה" : "כותב קוד ומריץ";
            case "calculate": return "מחשב";
            case "create_app": return (a.optString("html").length() < 80 ? "מתקן את " : "כתב את ") + a.optString("name") + (a.optString("html").length() < 80 ? "" : ", " + a.optString("html").split("\n").length + " שורות");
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

    static boolean held(String p) { return c.checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED; }
    static boolean granted(String id) {
        switch (id) {
            case "eye": return Eye.me != null;
            case "notifs": return Notifs.me != null;
            case "post": return Build.VERSION.SDK_INT < 33 || held(android.Manifest.permission.POST_NOTIFICATIONS);
            case "battery": return c.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(c.getPackageName());
            case "mic": return held(android.Manifest.permission.RECORD_AUDIO);
            case "contacts": return held(android.Manifest.permission.READ_CONTACTS);
            case "sms": return held(android.Manifest.permission.SEND_SMS);
            case "call": return held(android.Manifest.permission.CALL_PHONE);
            case "calendar": return held(android.Manifest.permission.READ_CALENDAR) && held(android.Manifest.permission.WRITE_CALENDAR);
            case "location": return held(android.Manifest.permission.ACCESS_COARSE_LOCATION);
            case "files": return Environment.isExternalStorageManager();
            case "bright": return android.provider.Settings.System.canWrite(c);
            case "dnd": return c.getSystemService(NotificationManager.class).isNotificationPolicyAccessGranted();
        }
        return false;
    }
    static volatile boolean permAnswer;
    /** Asks for a missing permission on the spot, when the app is in front, and waits for the answer. */
    static boolean grant(String id) {
        if (granted(id)) return true;
        Ui a = ui;
        if (a == null || !uiVisible) return false;
        permAnswer = false;
        String was = status; status = "מחכה לאישור שלך"; changed();
        main.post(() -> a.grant(id));
        boolean left = false; long end = SystemClock.uptimeMillis() + 90000, back = 0;
        while (SystemClock.uptimeMillis() < end && !stopping) {
            SystemClock.sleep(250);
            if (granted(id)) break;
            if (permAnswer) break; // refused
            if (!uiVisible) { left = true; back = 0; } else if (left) { if (back == 0) back = SystemClock.uptimeMillis(); else if (SystemClock.uptimeMillis() - back > 900) break; } // came back from the settings page without it
        }
        status = was; changed();
        return granted(id);
    }
    static boolean metered() { android.net.ConnectivityManager n = c.getSystemService(android.net.ConnectivityManager.class); return n == null || n.isActiveNetworkMetered(); }
    static boolean confirm(String line) { return new Host().approve("", new JSONObject(), line, false); }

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

    static Host host;
    static Host host() { return host; }
    static class Host implements Agent.Host {
        String lastLine = ""; JSONObject lastArgs;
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
                if (type.equals("build") && d.has("done")) { JSONObject v = new JSONObject().put("k", "rules").put("title", d.optString("title")).put("rules", d.getJSONArray("rules")); view(v); emit("build", d); emit("card", new JSONObject().put("item", v)); return; }
            if (type.matches("writing|pace|reading|build")) { if (type.equals("reading")) status = "קורא, " + d.getInt("p") + "%"; if (uiVisible) emit(type, d); return; }
                flush();
                switch (type) {
                    case "checkpoint":
                        taskState(running, "running", d.optString("phase", "thinking"), d.optInt("step"));
                        save(running);
                        return;
                    case "thinking": status = "חושב"; bar(status, false); break;
                    case "changed": { String id = "df" + System.nanoTime(); JSONObject v = new JSONObject().put("k", "tool").put("id", id).put("line", d.getString("line")).put("ok", true).put("diff", d.getJSONArray("diff")).put("pid", d.optString("pid")); view(v); emit("changed", new JSONObject().put("item", v)); return; }
                    case "agent": { // what a helper is doing: the same line moves on
                        String t = d.optString("tool"); JSONObject x = d.optJSONObject("args");
                        String h = (d.getInt("of") == 0 ? "" : "סוכן " + d.getInt("n") + " מתוך " + d.getInt("of") + ": ") + (t.isEmpty() ? Web.cut(d.optString("task"), 70) : human(t, x == null ? new JSONObject() : x, ""));
                        String id = "ag" + d.getInt("n") + (t.isEmpty() ? "" : "-" + System.nanoTime());
                        status = h; bar(status, false);
                        view(new JSONObject().put("k", "tool").put("id", id).put("line", h).put("ok", true));
                        emit("tool", new JSONObject().put("id", id).put("line", h)); emit("result", new JSONObject().put("id", id).put("ok", true).put("text", ""));
                        return;
                    }
                    case "again": status = "פותר שוב כדי להשוות"; d.put("line", status); bar(status, false); view(new JSONObject().put("k", "tool").put("id", "again" + d.getInt("n")).put("line", status).put("ok", true)); break;
                    case "thought": view(new JSONObject().put("k", "think").put("text", d.getString("text")).put("n", d.optInt("n")).put("ms", d.getLong("ms"))); break;
                    case "speed": tps = d.optDouble("tps"); ctxUsed = d.optInt("ctx"); break;
                    case "tool":
                        lastArgs = d.getJSONObject("args");
                        if (android.util.Log.isLoggable("Qiu", android.util.Log.DEBUG)) android.util.Log.d("Qiu", d.getString("tool") + " " + d.getJSONObject("args"));
                        status = human(d.getString("tool"), d.getJSONObject("args"), d.optString("target"));
                        d.put("line", status);
                        lastLine = status;
                        bar(status, false);
                        view(new JSONObject().put("k", "tool").put("id", d.getString("id")).put("tool", d.getString("tool")).put("line", status).put("ts", System.currentTimeMillis()));
                        taskState(running, "running", "tool:" + d.getString("tool"), -1);
                        save(running);
                        CoreService.refresh();
                        break;
                    case "result": {
                        if (lastArgs != null || !d.getBoolean("ok")) Learn.step(d.getString("tool"), lastArgs, d.getBoolean("ok"), d.getBoolean("ok") ? "" : d.getString("text"));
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
                    case "answer": d.put("far", engine.far()).put("ms", System.currentTimeMillis() - began).put("level", level).put("tps", tps); view(new JSONObject().put("k", "answer").put("far", engine.far()).put("text", d.getString("text")).put("tps", tps).put("ms", d.getLong("ms")).put("level", level)); taskState(running, "completed", "completed", -1); save(running); break;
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
        engine.hurry(true);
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
        engine.hurry(false);
        busy = true; running = ch;
        main.removeCallbacks(idle);
        String answer = null;
        String request = text;
        boolean resumed = false;
        boolean taskError = false, taskInterrupted = false;
        try {
            JSONObject priorTask = ch.optJSONObject("task");
            resumed = auto == null && priorTask != null && "interrupted".equals(priorTask.optString("status")) && Agent.resumeCommand(text);
            if (auto == null) {
                if (resumed) {
                    String original = priorTask.optString("input", "");
                    request = "המשך את המשימה שנקטעה. הבקשה המקורית: \"" + Web.cut(original, 3000) + "\".\n" +
                        "ייתכן שהפעולה האחרונה התחילה או הושלמה לפני שהאפליקציה נסגרה. בדוק קודם את המצב הנוכחי, ואל תחזור על פעולה משנת מצב עד שווידאת שהיא לא הושלמה. המשך את העבודה עד לתשובה סופית. כל פעולה שמשנה מצב תדרוש אישור מפורש מהמשתמש.";
                    priorTask.put("status", "running").put("phase", "resuming").put("updatedAt", System.currentTimeMillis());
                } else {
                    ch.put("task", new JSONObject().put("status", "running").put("phase", "starting").put("step", 0)
                        .put("input", text).put("startedAt", System.currentTimeMillis()).put("updatedAt", System.currentTimeMillis()));
                }
            }
            if (ch.getString("title").isEmpty()) ch.put("title", Web.cut(text.replaceAll("\\s+", " "), 46));
            if (effort == null || effort.equals("auto")) { String[] why = {""}; effort = calm(Level.fit(request, images != null && !images.isEmpty()), why); if (!why[0].isEmpty()) emit("toast", new JSONObject().put("text", why[0])); }
            tps = 0; began = System.currentTimeMillis(); level = Level.of(effort).name().toLowerCase(Locale.US);
            JSONObject u = new JSONObject().put("k", "user").put("text", text).put("ts", began);
            if (images != null && !images.isEmpty()) u.put("images", new JSONArray(images));
            if (auto == null && !Docs.name.isEmpty()) u.put("doc", Docs.name);
            view(u);
            save(ch);
            emit("begin", new JSONObject().put("item", u));
            Picture.of(ch, images); Project.born.clear();
            boolean fixing = auto == null && !resumed && Learn.complaint(text) && Learn.last.chat.equals(ch.optString("id")) && !Learn.last.ask.isEmpty();
            if (auto == null && !Learn.last.used.isEmpty() && Learn.last.chat.equals(ch.optString("id"))) Learn.judge(Learn.last, !fixing);
            Learn.now = new Learn.Turn(); Learn.now.chat = ch.optString("id"); Learn.now.ask = fixing ? Learn.last.ask : text;
            if (auto == null && (images == null || images.isEmpty()) && !fixing && !resumed && Docs.name.isEmpty() && quick(ch, text)) {
                taskState(ch, "completed", "completed", -1); save(ch);
            }
            else {
            CoreService.start(c);
            String second = "duo".equals(effort) && auto == null && (images == null || images.isEmpty()) && (Agent.deep(request) || Agent.hard(request)) ? Duo.ask(request) : "";
            if (stopping) throw new InterruptedIOException("cancelled");
            agent.hint = second;
            status = engine.state == Engine.S.ON ? "חושב" : "מעיר את המודל";
            for (int attempt = 0; ; attempt++) {
                engine.ensure();
                llm.calm = engine.far() || models.title2(tier()).contains("qwen");
                engine.hurry(false);
                boolean plain = auto == null && !fixing && !resumed && (images == null || images.isEmpty()) && Docs.name.isEmpty();
                if (plain && "low".equals(effort) && Agent.deep(request) && engine.deepReady()) { effort = "smart"; level = "smart"; }
                if (!engine.prime(Level.of(effort).thinks(), false)) {
                    if (plain && Level.of(effort) == Level.LOW) { // the first time with this model: answer now, go on reading later
                        status = "עונה, ההכנה תמשיך אחר כך"; changed();
                        answer = light(ch.getJSONArray("msgs"), text);
                        break;
                    }
                    status = "קורא הוראות, פעם אחת"; changed();
                    if (!engine.prime(Level.of(effort).thinks(), true)) throw new InterruptedIOException("cancelled");
                }
                status = "חושב";
                int mark = ch.getJSONArray("msgs").length();
                try { agent.resuming = resumed; answer = agent.run(ch.getJSONArray("msgs"), request + Docs.take(request) + (fixing ? Learn.look(ch.optString("id"), text) : ""), images, fixing && Level.of(effort) == Level.LOW ? "medium" : effort); break; }
                catch (InterruptedIOException e) { throw e; }
                catch (IOException e) { // the engine fell. Retry only if nothing was done on the phone yet
                    JSONArray m = ch.getJSONArray("msgs");
                    boolean clean = m.length() <= mark + 1;
                    while (clean && m.length() > mark) m.remove(m.length() - 1);
                    boolean was = engine.far(); engine.kill();
                    if (attempt > 0 || !clean || stopping) throw e;
                    if (!was && flag("gpu", true)) setFlag("gpu", false);
                }
            }
            }
            if (auto == null && answer != null && !stopping) { // what went wrong and then right is kept for next time
                List<String> had = Learn.now.steps;
                if (!had.isEmpty()) { if (fixing) { status = "לומד מהטעות"; changed(); } String r = Learn.after(text, answer, fixing); if (!r.isEmpty()) { JSONObject it = new JSONObject().put("k", "learned").put("text", r); view(it); emit("card", new JSONObject().put("item", it)); } }
            }
            Learn.last = Learn.now;
        } catch (Exception e) {
            Learn.last = Learn.now;
            boolean cut = stopping || e instanceof InterruptedIOException;
            taskInterrupted = cut; taskError = !cut;
            String m = cut ? "נעצר." : e.getMessage() == null ? e.toString() : e.getMessage();
            taskState(ch, cut ? "interrupted" : "failed", cut ? "interrupted" : "failed", -1);
            try {
                repair(ch.getJSONArray("msgs"));
                view(new JSONObject().put("k", cut ? "stopped" : "error").put("text", m));
                emit("error", new JSONObject().put("text", m).put("stopped", cut));
            } catch (JSONException ignored) {}
            answer = cut ? null : m;
        }
        if (auto == null && !taskError && !taskInterrupted && !stopping) taskState(ch, "completed", "completed", -1);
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
        main.removeCallbacks(onward); main.postDelayed(onward, 700);
        main.removeCallbacks(second); main.postDelayed(second, 40000);
    }
    /** A quick answer with short instructions, on a place of its own in the engine, so that what was already read stays. */
    static volatile Agent lighter;
    private static String light(JSONArray msgs, String text) throws Exception {
        Llm m = new Llm(); m.base = llm.base; m.key = llm.key; m.sides = llm.sides; m.calm = llm.calm; m.slot = 1;
        Agent a = lighter = new Agent(m, tools, host);
        a.light(text);
        try { return a.run(msgs, text, null, "low"); } finally { lighter = null; }
    }
    /** Goes on with the reading that a question stopped. */
    private static final Runnable onward = () -> { if (!busy && engine.state == Engine.S.ON) work.submit(() -> { if (!busy) try { engine.hurry(false); engine.prime(); } catch (Exception ignored) {} }); };
    /** The beginning for hard questions is read ahead of time, once, while nobody is waiting. */
    private static final Runnable second = () -> { if (!busy && engine.state == Engine.S.ON && pref("level", "auto").matches("low|auto")) work.submit(() -> { if (!busy) try { engine.second(); } catch (Exception ignored) {} }); };
    /** Clear one-line commands run at once, without waking the model. Anything that needs approval, or fails, goes the usual way. */
    static boolean quick(JSONObject ch, String text) {
        String done = Instant.answer(text, java.time.ZonedDateTime.now()), place[] = done == null ? Instant.open(text) : null;
        if (place != null) try {
            Intent i = place[0].startsWith("http") ? new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(place[0])) : new Intent(place[0]);
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            done = place[1];
        } catch (Exception e) { return false; } // this phone has no such page: the model finds another way
        if (done == null && (Checkup.ASK.matcher(text).matches() || Live.fits(text))) try {
            boolean all = Checkup.ASK.matcher(text).matches();
            String line = all ? "בודק את כל הכלים" : "מביא נתונים עדכניים";
            view(new JSONObject().put("k", "tool").put("id", "q").put("line", line).put("ts", System.currentTimeMillis()));
            emit("tool", new JSONObject().put("id", "q").put("line", line));
            String r = null;
            try { r = all ? Checkup.run() : Live.answer(text, () -> { if (!grant("location")) return null; android.location.LocationManager m = c.getSystemService(android.location.LocationManager.class); android.location.Location b = null; for (String p : m.getProviders(true)) { android.location.Location l = m.getLastKnownLocation(p); if (l != null && (b == null || l.getTime() > b.getTime())) b = l; } return b == null ? null : new double[]{b.getLatitude(), b.getLongitude()}; }); } catch (Exception e) { if (all) r = "הבדיקה נעצרה באמצע: " + e.getMessage(); }
            emit("result", new JSONObject().put("id", "q").put("ok", r != null).put("text", ""));
            JSONArray v = ch.getJSONArray("view"); for (int i = v.length() - 1; i >= 0; i--) if (v.getJSONObject(i).optString("id").equals("q")) { v.getJSONObject(i).put("ok", r != null).put("ms", System.currentTimeMillis() - began); break; }
            if (r == null) return false;
            done = r;
        } catch (JSONException e) { return false; }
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
        TaskJournal.repair(m);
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
        agent.stop(); Studio.stop(); engine.hurry(true);
        Agent a = lighter; if (a != null) a.stop();
        answerApproval(false);
        answerQuestion("(stopped)");
        Browser.done(false);
    }
    static void useLocal(String path, String eyes, String name) {
        prefs.edit().putString("localPath", path).putString("localEyes", eyes.isEmpty() ? "/none" : eyes).putString("localName", name).putString("tier", "local").apply();
        new Thread(() -> { engine.kill(); changed(); warm(); }).start();
    }
    /** A model that came without a vision file gets the one of its family, if it is already on the phone. */
    static void findEyes() {
        try {
            JSONArray m = list("mine"); boolean blind = false;
            for (int i = 0; i < m.length(); i++) blind |= m.getJSONObject(i).optString("eyes").isEmpty();
            if (!blind) return;
            JSONObject me = Library.register(new File(c.getFilesDir(), "local"), new File(pref("localPath", "/none")));
            if (me != null && !me.optString("eyes").isEmpty() && !new File(pref("localEyes", "/none")).isFile()) setPref("localEyes", me.getString("eyes"));
        } catch (Exception ignored) {}
    }
    /** Loads the model ahead of time, so the first answer comes sooner. */
    static void warm() {
        if (!flag("fastNow", false)) { setFlag("fastNow", true); setPref("level", "auto"); }
        boost();
        if (busy || engine.state != Engine.S.OFF) return;
        if (!models.ready(tier()) && pref("engineUrl", "").isEmpty() && Engine.pair() == null) return;
        stopping = false; findEyes();
        CoreService.start(c);
        work.submit(() -> { try { boolean cold = engine.state != Engine.S.ON; boolean first = pref(Engine.tuned(tier()), "").isEmpty(); if (first && Engine.pair() == null && (engine.graphics() || engine.kernels()) && !busy) { status = "בודק מה הכי מהיר בטלפון שלך, פעם אחת"; changed(); engine.tune(tier()); if (!busy) status = ""; changed(); } if (busy) return; engine.ensure(); if (engine.unproven(tier())) { status = "בודק כמה הניחוש קדימה מאיץ, פעם אחת"; changed(); engine.prove(tier()); if (!busy) status = ""; changed(); if (busy) return; engine.ensure(); } if (cold || first) engine.prime(); } catch (Exception ignored) {} main.removeCallbacks(idle); main.postDelayed(idle, Integer.parseInt(pref("idle", "20")) * 60000L); });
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
    /** A page that draws in 3D gets the library inside it, so that it also works without the internet. */
    static String solid(String html) {
        if (!html.contains("THREE.")) return html;
        String t = html.replaceAll("(?is)<script[^>]*src=[^>]*three[^>]*>\\s*</script>", "").replaceAll("(?is)<script[^>]*type=[\"']?importmap[^>]*>.*?</script>", "").replaceAll("(?m)^\\s*import .*three.*$", "").replaceAll("(?i)<script type=[\"']module[\"']>", "<script>");
        try (InputStream i = c.getAssets().open("three.js")) {
            String lib = "<script>(0,eval)(new TextDecoder().decode(Uint8Array.from(atob(\"" + android.util.Base64.encodeToString(Web.readAll(i, 1 << 20).getBytes("UTF-8"), android.util.Base64.NO_WRAP) + "\"),function(c){return c.charCodeAt(0)})))</script>";
            int at = t.toLowerCase(Locale.ROOT).indexOf("<script");
            return at < 0 ? t : t.substring(0, at) + lib + t.substring(at);
        } catch (IOException e) { return html; }
    }
    /** Only some lines of a saved page change: seconds of writing and not minutes. */
    static String patchApp(String name, String find, String put) throws Exception {
        JSONArray a = list("apps"); File src = null;
        for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("name").equalsIgnoreCase(name) || a.length() == 1) src = new File(AppActivity.file(a.getJSONObject(i).getString("id")).getPath() + ".src");
        if (src == null || !src.isFile()) throw new Exception("there is no saved page named " + name + ". Send the whole page as html.");
        return saveApp(name, Project.edit(slurp(src), find, put));
    }
    /** Saves a made app and opens it once out of sight, so that the model hears about its own mistakes. */
    static String saveApp(String name, String html) throws Exception {
        if (name.isEmpty()) throw new Exception("name is missing");
        if (!html.toLowerCase().contains("<") || html.length() < 80) throw new Exception("html must be a complete page");
        if (!html.toLowerCase().contains("viewport")) html = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>" + html.replaceFirst("(?i)<!doctype[^>]*>", "");
        html = Specs.straight(html);
        final String[] own = html.split("\n", -1); final String raw = html;
        html = solid(html);
        JSONArray a = list("apps"), k = new JSONArray();
        String id = "a" + System.currentTimeMillis();
        for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("name").equalsIgnoreCase(name)) id = a.getJSONObject(i).getString("id"); else k.put(a.get(i));
        File src = new File(AppActivity.file(id).getPath() + ".src");
        if (src.isFile() && slurp(src).equals(raw)) throw new Exception("this is exactly the page that already failed. Change the lines that are wrong: call create_app with name, find and put.");
        spit(AppActivity.file(id), html); spit(src, raw);
        saveList("apps", k.put(new JSONObject().put("id", id).put("name", name).put("ts", System.currentTimeMillis())));
        emit("app", new JSONObject().put("id", id).put("name", name));
        view(new JSONObject().put("k", "app").put("id", id).put("name", name));
        // an error inside the 3D library is reported at the line of the page that called it
        int head = html.toLowerCase(Locale.ROOT).indexOf("<script");
        String spy = "<script>addEventListener('error',function(e){var m=/check\\.qiu\\.invalid\\/:(\\d+)/.exec((e.error&&e.error.stack)||'');if(m)console.error('@@'+m[1]+' '+e.message)})</script>";
        String page = head < 0 ? html : html.substring(0, head) + spy + html.substring(head);
        status = "מריץ ומחפש שגיאות"; emit("stage", new JSONObject().put("t", "מריץ ומחפש שגיאות"));
        List<String> errs = Collections.synchronizedList(new ArrayList<>());
        CompletableFuture<String> f = new CompletableFuture<>();
        WebView[] h = new WebView[1];
        main.post(() -> {
            WebView w = h[0] = web();
            w.getSettings().setDomStorageEnabled(true);
            w.layout(0, 0, 1080, 2300);
            w.setWebChromeClient(new WebChromeClient() {
                @Override public boolean onConsoleMessage(ConsoleMessage m) { if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR && errs.size() < 6) { String t = m.message(); int n = m.lineNumber(); if (t.startsWith("@@")) { n = Integer.parseInt(t.substring(2, t.indexOf(' '))); t = t.substring(t.indexOf(' ') + 1); } String e = "line " + n + ": " + Web.cut(t, 200) + (n > 0 && n <= own.length ? "   the code there: " + Web.cut(own[n - 1].trim(), 160) : ""); String k = t.replace("Uncaught ", ""); boolean had = false; for (int q = 0; q < errs.size(); q++) if (errs.get(q).contains(Web.cut(k, 60))) { had = true; if (m.message().startsWith("@@")) errs.set(q, e); } if (!had) errs.add(e); } return true; }
            });
            w.loadDataWithBaseURL("https://check.qiu.invalid/", page, "text/html", "utf-8", null);
            main.postDelayed(() -> w.evaluateJavascript("document.body?document.body.innerText.length+document.querySelectorAll('canvas,button,input,svg,img').length:0", v -> f.complete(v)), 2500);
        });
        String shown = "0";
        try { shown = f.get(9, TimeUnit.SECONDS); } catch (TimeoutException e) { errs.add("the page froze"); } finally { main.post(() -> { if (h[0] != null) h[0].destroy(); }); }
        if ("0".equals(shown) && errs.isEmpty()) errs.add("the page is empty");
        return errs.isEmpty() ? "Saved and opens without errors. The user has a button to open it." : "Error: saved, but it has problems:\n" + String.join("\n", errs) + "\nFix only what is wrong. Do not write the whole page again: call create_app with the same name, find = the exact lines to change, put = the new lines.";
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
