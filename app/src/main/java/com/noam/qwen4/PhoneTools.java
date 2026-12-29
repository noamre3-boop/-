package com.noam.qwen4;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.hardware.camera2.*;
import android.location.*;
import android.media.*;
import android.net.*;
import android.os.*;
import android.provider.*;
import android.telephony.SmsManager;
import android.view.KeyEvent;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/** What the model can do on the phone. */
public class PhoneTools implements Agent.Tools {
    final Context c;
    boolean torch;
    PhoneTools(Context c) { this.c = c; }

    static final Map<String, String> ALIAS = new HashMap<>();
    static {
        String[] a = {"וואטסאפ|ווטסאפ|ווצאפ|whatsapp", "com.whatsapp", "טלגרם|telegram", "org.telegram.messenger", "אינסטגרם|אינסטה|instagram", "com.instagram.android",
            "פייסבוק|facebook", "com.facebook.katana", "יוטיוב|youtube", "com.google.android.youtube", "כרום|chrome|דפדפן|browser", "com.android.chrome", "ג'ימייל|גימייל|מייל|gmail|mail", "com.google.android.gm",
            "מפות|גוגל מפות|maps|google maps", "com.google.android.apps.maps", "ווייז|וייז|waze", "com.waze", "ספוטיפיי|spotify", "com.spotify.music", "טיקטוק|tiktok", "com.zhiliaoapp.musically",
            "הגדרות|settings", "com.android.settings", "חנות|פליי|play store|google play", "com.android.vending", "גלריה|gallery", "com.sec.android.gallery3d", "מצלמה|camera", "com.sec.android.app.camera",
            "הודעות|messages", "com.google.android.apps.messaging", "טלפון|חייגן|phone", "com.samsung.android.dialer", "שעון|clock", "com.sec.android.app.clockpackage", "יומן|לוח שנה|calendar", "com.samsung.android.calendar",
            "מחשבון|calculator", "com.sec.android.app.popupcalculator", "קבצים|הקבצים שלי|my files|files", "com.sec.android.app.myfiles", "אנשי קשר|contacts", "com.samsung.android.app.contacts",
            "וולט|wolt", "com.wolt.android", "ביט|bit", "com.bnhp.payments.paymentsapp", "מוביט|moovit", "com.tranzmate", "גט|gett", "com.gettaxi.android", "נטפליקס|netflix", "com.netflix.mediaclient"};
        for (int i = 0; i < a.length; i += 2) for (String n : a[i].split("\\|")) ALIAS.put(n, a[i + 1]);
    }
    static String alias(String n) { return ALIAS.get(n.trim().toLowerCase()); }

    static String appName(Context c, String pkg) {
        try { return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0)).toString(); }
        catch (Exception e) { return pkg; }
    }

    static String str(JSONObject a, String k) { return a.isNull(k) ? "" : a.optString(k, "").trim(); }

    Eye eye() throws Exception {
        Eye e = Eye.me;
        if (e == null) throw new Exception("screen control is off. Tell the user to turn it on in the app: הגדרות > הרשאות > שליטה במסך.");
        e.wake();
        if (e.locked()) throw new Exception("the phone is locked. The user has to unlock it.");
        return e;
    }
    void need(String perm, String he) throws Exception {
        if (c.checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED && !Core.grant(perm.endsWith("CONTACTS") ? "contacts" : perm.endsWith("CALENDAR") ? "calendar" : perm.endsWith("LOCATION") ? "location" : perm.endsWith("SMS") ? "sms" : "call")) throw new Exception("missing permission. Tell the user to turn on \"" + he + "\" in the app: הגדרות > הרשאות.");
    }
    void start(Intent i) throws Exception {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Context from = Eye.me != null ? Eye.me : c; // the accessibility service may open apps from the background
        try { from.startActivity(i); } catch (ActivityNotFoundException e) { throw new Exception("no app can open this"); }
    }
    Agent.Result seen(Eye e, String note, int max) {
        e.settle(max);
        return new Agent.Result(note + e.screen());
    }
    /** After an intent: with screen control we show what opened, without it we just report. */
    Agent.Result opened(String what) {
        Eye e = Eye.me;
        if (e == null) return new Agent.Result(what);
        SystemClock.sleep(900);
        return seen(e, what + "\n", 4000);
    }

    @Override public List<String> options(String name, JSONObject a) {
        if (!name.equals("send_message") && !name.equals("call") || resolve(str(a, "to")) != null) return null;
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null;
        List<String> o = new ArrayList<>();
        for (String[] p : find(str(a, "to"), 6)) o.add(p[0] + " " + p[1]);
        return o;
    }
    @Override public String target(String name, JSONObject a) {
        Eye e = Eye.me;
        switch (name) {
            case "browse": return Browser.target(a);
            case "tap": case "long_press": return e == null ? "" : e.label(a.optInt("id")).trim();
            case "tap_at": return e == null ? "" : e.labelAt(px(a.optInt("x"), true), px(a.optInt("y"), false)).trim();
            case "type_text": case "press": return e == null ? "" : (e.messaging() ? "message " : "") + (name.equals("type_text") ? e.label(a.optInt("id")) : "");
            case "send_message": case "call": { String[] p = resolve(str(a, "to")); return p == null ? str(a, "to") : p[0] + " " + p[1]; }
            case "service": return !str(a, "step").equals("do") || Hub.reads(str(a, "action")) ? "readonly" : str(a, "action");
            case "file": return "write".equals(str(a, "action")) && path(str(a, "path")).exists() ? "exists" : "";
            case "connector": {
                JSONObject t = Core.connectorTool(str(a, "server"), str(a, "tool"));
                return t != null && t.optBoolean("ro") ? "readonly" : str(a, "tool");
            }
            case "notification": try { return Notifs.me == null || a.optInt("id") == 0 ? "" : appName(c, Notifs.me.at(a.optInt("id")).getPackageName()); } catch (Exception x) { return ""; }
        }
        return "";
    }
    int px(int v, boolean x) {
        android.graphics.Rect r = c.getSystemService(android.view.WindowManager.class).getMaximumWindowMetrics().getBounds();
        return Math.max(0, Math.min(1000, v)) * (x ? r.width() : r.height()) / 1000;
    }

    @Override public String fact(String user) { return Fact.look(user); }
    @Override public boolean picture() { return !Picture.attached.isEmpty(); }
    @Override public String guide(String user) { try { return Skills.match(user) + Learn.hint(user) + Project.context(Core.running, user); } catch (Exception e) { return ""; } }
    @Override public String earlier(String user, boolean folded) { JSONObject r = Core.running; if (r == null) return ""; boolean past = Recall.PAST.matcher(user).find(); return Recall.find(past ? Core.said() : Collections.singletonList(r), r.optString("id"), user, past ? 3200 : 1800, 3); }
    @Override public boolean hasConnectors() { return Core.activeConnectors().length() > 0; }
    @Override public String dynamicContext() {
        StringBuilder b = new StringBuilder("Phone: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            .append(", language ").append(Locale.getDefault().getLanguage()).append(", time zone ").append(TimeZone.getDefault().getID()).append('\n');
        if (BuildConfig.LITE) b.append("You cannot touch other apps or read notifications here. Do things on websites with browse instead: it works for almost every service. look shows the screen after the user agrees. Messages and calls open ready and the user presses send.\n");
        else if (Eye.me == null) b.append("Screen control is off, so screen tools will not work until the user turns it on.\n");
        JSONArray m = Core.list("memory");
        if (m.length() > 0) {
            b.append("Facts to remember about the user:\n");
            for (int i = Math.max(0, m.length() - 40); i < m.length(); i++) b.append("- ").append(m.optString(i)).append('\n');
        }
        b.append(Skills.list());
        String me = Core.pref("about", "").trim(), tone = Core.pref("tone", "");
        if (!me.isEmpty()) b.append("The user asked you to always follow this when you answer: ").append(Web.cut(me, 1200)).append('\n');
        if (!tone.isEmpty()) b.append("Tone: ").append(tone.equals("short") ? "as short as possible" : tone.equals("deep") ? "explain in depth, with examples" : tone.equals("pro") ? "professional and formal" : "friendly and light").append(".\n");
        JSONArray h = Hub.apps();
        if (Hub.server() != null && h.length() > 0) {
            b.append("Services: ");
            for (int i = 0; i < h.length(); i++) b.append(i > 0 ? ", " : "").append(h.optJSONObject(i).optString("name"));
            b.append(Specs.mail ? ". For mail use the email tool.\n" : "\n");
        }
        JSONArray s = Core.activeConnectors();
        if (s.length() > 0) {
            b.append("Connectors (server / tool(args, * = required)):\n");
            for (int i = 0; i < s.length(); i++) {
                JSONObject o = s.optJSONObject(i);
                JSONArray t = o.optJSONArray("tools");
                for (int k = 0; t != null && k < t.length(); k++) {
                    JSONObject x = t.optJSONObject(k);
                    b.append("- ").append(o.optString("name")).append(" / ").append(x.optString("name")).append('(').append(x.optString("args")).append("): ").append(x.optString("desc")).append('\n');
                    if (b.length() > 9000) return b.append("(more tools not shown)\n").toString();
                }
            }
        }
        return b.toString();
    }

    @Override public Agent.Result run(String name, JSONObject a) throws Exception {
        switch (name) {
            case "open_app": return openApp(str(a, "name"));
            case "screen": { Eye e = eye(); return seen(e, "", 1500); }
            case "look": { if (Eye.me == null) return new Agent.Result("Picture of the screen.", Eye.jpeg(Glance.picture(), 1024)); Eye e = eye(); return new Agent.Result("Picture of the screen. To tap something in it use tap_at.", e.picture()); }
            case "tap": { Eye e = eye(); e.tap(a.getInt("id"), false); return seen(e, "", 3500); }
            case "long_press": { Eye e = eye(); e.tap(a.getInt("id"), true); return seen(e, "", 3000); }
            case "tap_at": { Eye e = eye(); e.point(px(a.getInt("x"), true), px(a.getInt("y"), false), 60); return seen(e, "", 3500); }
            case "type_text": { Eye e = eye(); e.type(a.getInt("id"), a.getString("text"), a.optBoolean("submit")); return seen(e, "", a.optBoolean("submit") ? 5000 : 1500); }
            case "scroll": { Eye e = eye(); e.scroll(str(a, "direction"), a.optInt("id")); return seen(e, "", 2000); }
            case "press": { Eye e = eye(); e.key(str(a, "key")); if (str(a, "key").equals("lock")) return new Agent.Result("Locked."); return seen(e, "", 3000); }
            case "wait": { Thread.sleep(Math.max(1, Math.min(30, a.optInt("seconds", 2))) * 1000L); return seen(eye(), "", 1500); }
            case "browse": return Browser.run(a);
            case "web_research": return new Agent.Result(Research.run(str(a, "questions")));
            case "picture": return Picture.run(a);
            case "measure": return Measure.run(a);
            case "game": return Project.game(a);
            case "project": return Project.run(a);
            case "team": return new Agent.Result(Team.run(str(a, "tasks"), Core.llm, this, Core.host()));
            case "shop": return new Agent.Result(Shop.run(str(a, "product"), a.optDouble("max", 0)));
            case "create_image": return Artist.run(str(a, "prompt"), str(a, "shape"), a.optBoolean("again"));
            case "document": return new Agent.Result(Paper.run(str(a, "name"), a.getString("html")));
            case "skill": return Skills.run(a);
            case "share": {
                Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain");
                if (!str(a, "text").isEmpty()) i.putExtra(Intent.EXTRA_TEXT, str(a, "text"));
                if (!str(a, "name").isEmpty()) {
                    String u = Picture.uri(str(a, "name"));
                    i.setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, Uri.parse(u)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }
                start(Intent.createChooser(i, null));
                return new Agent.Result("The share window is open. The user chooses where it goes.");
            }
            case "web_search": return search(str(a, "query"));
            case "web_read": return read(str(a, "url"), str(a, "find"));
            case "open_url": {
                String u = str(a, "url");
                if (!u.matches("(?i)^https?://.*")) u = "https://" + u;
                start(new Intent(Intent.ACTION_VIEW, Uri.parse(u)).addCategory(Intent.CATEGORY_BROWSABLE));
                SystemClock.sleep(1200);
                return opened("Opened " + u);
            }
            case "notification": return notification(a);
            case "contacts": return contacts(str(a, "query"));
            case "send_message": return message(str(a, "to"), a.getString("text"), str(a, "via"));
            case "call": {
                String[] p = person(str(a, "to"));
                if (BuildConfig.LITE) { start(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", p[1], null))); return new Agent.Result("The dialer is open with " + p[0] + " " + p[1] + ". The user has to press call."); }
                need(Manifest.permission.CALL_PHONE, "שיחות");
                start(new Intent(Intent.ACTION_CALL, Uri.fromParts("tel", p[1], null)));
                return new Agent.Result("Calling " + p[0] + " " + p[1] + ".");
            }
            case "calendar": return calendar(a);
            case "clock": return clock(a);
            case "navigate": return navigate(str(a, "place"), str(a, "mode"));
            case "location": return location();
            case "device": return device(str(a, "setting"), str(a, "value").toLowerCase());
            case "media": return media(str(a, "action"));
            case "file": return file(a);
            case "clipboard": return clipboard(a);
            case "email": return new Agent.Result(Post.run(a));
            case "service": {
                Object raw = a.opt("args");
                try {
                    if (!str(a, "step").equals("do")) return new Agent.Result(Hub.find(str(a, "app"), str(a, "task")));
                    Hub.slug(str(a, "app"));
                    return new Agent.Result(Hub.brief(Hub.execute(str(a, "action"), raw instanceof JSONObject ? (JSONObject) raw : new JSONObject(raw == null || raw == JSONObject.NULL ? "{}" : raw.toString())), 5000));
                } catch (Exception e) {
                    if (String.valueOf(e.getMessage()).matches("(?s).*(is not connected|No active connect).*")) Core.offer(str(a, "app"));
                    throw e;
                }
            }
            case "memory": return memory(a);
            case "recall": { String t = Recall.find(Core.said(), Core.running == null ? "" : Core.running.optString("id"), str(a, "query"), 5000, 1); return new Agent.Result(t.isEmpty() ? "Nothing like this was said before." : t); }
            case "automation": return Sched.tool(c, a);
            case "create_app": if (str(a, "html").length() < 80 && !str(a, "find").isEmpty()) return new Agent.Result(Core.patchApp(str(a, "name"), str(a, "find"), a.optString("put")));
                { String x = Specs.phoneIssues(a.getString("html"), Research.question); if (x != null) throw new Exception(x); }
                return new Agent.Result(Core.saveApp(str(a, "name"), a.getString("html")));
            case "code": case "calculate": return Code.look(a.getString("code"));
            case "connector": {
                JSONObject s = Core.connector(str(a, "server"));
                if (s == null) throw new Exception("no connected service named " + str(a, "server"));
                JSONObject t = Core.connectorTool(str(a, "server"), str(a, "tool"));
                if (t == null) throw new Exception("this service has no action named " + str(a, "tool"));
                if (s.optBoolean("readOnly") && !t.optBoolean("ro")) throw new Exception("the user allowed reading only for " + s.optString("name") + ". They can change it in the app: חיבורים.");
                Object raw = a.opt("args");
                return new Agent.Result(Mcp.call(s, str(a, "tool"), raw instanceof JSONObject ? (JSONObject) raw : new JSONObject(raw == null || raw == JSONObject.NULL ? "{}" : raw.toString())));
            }
        }
        throw new Exception("unknown tool " + name);
    }

    Agent.Result openApp(String q) throws Exception {
        PackageManager pm = c.getPackageManager();
        String want = q.toLowerCase().trim(), al = alias(want);
        Intent li = al == null ? null : pm.getLaunchIntentForPackage(al);
        String label = q;
        if (li == null) {
            int best = 0;
            StringBuilder names = new StringBuilder();
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                String n = r.loadLabel(pm).toString(), l = n.toLowerCase(), p = r.activityInfo.packageName;
                int s = l.equals(want) || p.equals(want) ? 100 : l.startsWith(want) ? 80 : l.contains(want) ? 60 : want.contains(l) && l.length() > 2 ? 50 : p.contains(want.replace(" ", "")) && want.length() > 2 ? 40 : 0;
                if (s > best) { best = s; label = n; li = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(p, r.activityInfo.name); }
                names.append(names.length() > 0 ? ", " : "").append(n);
            }
            if (li == null) throw new Exception("no app named " + q + ". Installed: " + Web.cut(names.toString(), 1500));
        }
        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        if (Eye.me != null) eye();
        start(li);
        return opened("Opened " + label + ".");
    }

    Agent.Result search(String q) throws Exception {
        JSONArray r = Web.search(q);
        if (r.length() == 0) return new Agent.Result("No results. Try other words, or open_url https://www.google.com/search?q=" + Web.enc(q));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < r.length(); i++) {
            JSONObject o = r.getJSONObject(i);
            b.append(i + 1).append(". ").append(o.getString("title")).append('\n').append(o.getString("url")).append('\n').append(o.getString("snippet")).append('\n');
        }
        return new Agent.Result(b.toString());
    }
    Agent.Result read(String url, String find) throws Exception {
        JSONObject p = null;
        try { p = Web.read(url); } catch (IOException e) { if (!String.valueOf(e.getMessage()).startsWith("HTTP")) throw e; }
        if (p == null || p.getString("text").length() < 250) { // the page builds itself with scripts
            String t = Core.render(url);
            if (t != null && t.length() > (p == null ? 40 : p.getString("text").length())) p = new JSONObject().put("url", url).put("title", "").put("text", t);
        }
        if (p == null) throw new Exception("the site did not answer. Try another result, or open_url.");
        String t = p.getString("text");
        return new Agent.Result((p.optString("title").isEmpty() ? "" : p.getString("title") + "\n") + p.getString("url") + "\n\n" + Research.focus(t, find, 5000));
    }

    Agent.Result notification(JSONObject a) throws Exception {
        Notifs n = Notifs.me;
        if (n == null) throw new Exception("notification access is off. Tell the user to turn it on in the app: הגדרות > הרשאות > התראות.");
        switch (str(a, "action")) {
            case "open": eye(); n.open(a.getInt("id")); return opened("Opened.");
            case "reply": n.sendReply(a.getInt("id"), a.getString("text")); return new Agent.Result("Reply sent.");
            case "dismiss": n.cancelNotification(n.at(a.getInt("id")).getKey()); return new Agent.Result("Dismissed.");
            default: return new Agent.Result(n.list(str(a, "app")));
        }
    }

    List<String[]> find(String q, int max) {
        List<String[]> out = new ArrayList<>();
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return out;
        Uri u = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(q));
        try (Cursor k = c.getContentResolver().query(u, new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, "times_contacted DESC")) {
            Set<String> seen = new HashSet<>();
            while (k != null && k.moveToNext() && out.size() < max) {
                String num = k.getString(1).replaceAll("[^+\\d]", "");
                if (seen.add(k.getString(0) + num.replaceAll("^(\\+972|0)", ""))) out.add(new String[]{k.getString(0), num});
            }
        } catch (Exception ignored) {}
        return out;
    }
    String[] resolve(String to) {
        if (to.matches("[+\\d][\\d\\s()-]{2,}")) return new String[]{"", to.replaceAll("[^+\\d]", "")};
        java.util.regex.Matcher both = java.util.regex.Pattern.compile("^(.*\\D)\\s+([+\\d][\\d\\s()-]{6,})$").matcher(to.trim()); // chosen from a list: name and number
        if (both.matches()) return new String[]{both.group(1).trim(), both.group(2).replaceAll("[^+\\d]", "")};
        List<String[]> l = find(to, 8);
        for (String[] p : l) if (p[0].equalsIgnoreCase(to)) return p;
        return l.size() == 1 ? l.get(0) : null;
    }
    String[] person(String to) throws Exception {
        String[] p = resolve(to);
        if (p != null) return p;
        need(Manifest.permission.READ_CONTACTS, "אנשי קשר");
        List<String[]> l = find(to, 8);
        if (l.isEmpty()) throw new Exception("no contact named " + to + ". Try contacts with part of the name.");
        StringBuilder b = new StringBuilder();
        for (String[] x : l) b.append(x[0]).append(' ').append(x[1]).append("; ");
        throw new Exception("several people match, ask the user which one: " + b);
    }
    Agent.Result contacts(String q) throws Exception {
        need(Manifest.permission.READ_CONTACTS, "אנשי קשר");
        List<String[]> l = find(q, 12);
        if (l.isEmpty()) return new Agent.Result("No contact matches " + q + ".");
        StringBuilder b = new StringBuilder();
        for (String[] p : l) b.append(p[0]).append(": ").append(p[1]).append('\n');
        return new Agent.Result(b.toString());
    }

    Agent.Result message(String to, String text, String via) throws Exception {
        String[] p = person(to);
        if (via.equals("whatsapp")) {
            String num = p[1].startsWith("+") ? p[1].substring(1) : p[1].startsWith("0") ? "972" + p[1].substring(1) : p[1];
            Eye e = BuildConfig.LITE ? null : eye();
            start(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + num + "?text=" + Web.enc(text).replace("+", "%20"))).setPackage("com.whatsapp"));
            if (e == null) return new Agent.Result("WhatsApp is open with the text ready for " + p[0] + " " + p[1] + ". Not sent yet: the user has to press send.");
            for (int i = 0; i < 12; i++) { // the chat opens with the text ready; approval was already given for exactly this text
                SystemClock.sleep(600);
                for (android.view.accessibility.AccessibilityNodeInfo r : e.roots())
                    for (android.view.accessibility.AccessibilityNodeInfo n : r.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send"))
                        if (n.isClickable() && n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
                            return seen(e, "Sent on WhatsApp to " + p[0] + " " + p[1] + ". ", 2500);
            }
            return seen(e, "The chat is open with the text ready but it was not sent yet.\n", 1500);
        }
        if (BuildConfig.LITE) { start(new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", p[1], null)).putExtra("sms_body", text)); return new Agent.Result("The SMS is open and ready for " + p[0] + " " + p[1] + ". Not sent yet: the user has to press send."); }
        need(Manifest.permission.SEND_SMS, "SMS");
        SmsManager m = c.getSystemService(SmsManager.class);
        CompletableFuture<Integer> done = new CompletableFuture<>();
        String act = "com.noam.qwen4.SENT" + System.nanoTime();
        BroadcastReceiver r = new BroadcastReceiver() { @Override public void onReceive(Context x, Intent i) { done.complete(getResultCode()); } };
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(r, new IntentFilter(act), Context.RECEIVER_NOT_EXPORTED);
        else c.registerReceiver(r, new IntentFilter(act));
        try {
            ArrayList<String> parts = m.divideMessage(text);
            ArrayList<PendingIntent> pi = new ArrayList<>();
            for (int i = 0; i < parts.size(); i++) pi.add(PendingIntent.getBroadcast(c, i, new Intent(act).setPackage(c.getPackageName()), PendingIntent.FLAG_IMMUTABLE));
            m.sendMultipartTextMessage(p[1], null, parts, pi, null);
            int code = done.get(40, TimeUnit.SECONDS);
            if (code != Activity.RESULT_OK) throw new Exception("the SMS was not sent (code " + code + ")");
            return new Agent.Result("SMS sent to " + p[0] + " " + p[1] + ".");
        } catch (TimeoutException e) { throw new Exception("the phone did not confirm that the SMS was sent"); }
        finally { c.unregisterReceiver(r); }
    }

    static long time(String s) throws Exception {
        s = s.trim().replace('T', ' ');
        if (s.length() == 10) s += " 00:00";
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        f.setLenient(false);
        try { return f.parse(s).getTime(); } catch (Exception e) { throw new Exception("time must look like 2027-01-05 18:30"); }
    }
    static String fmt(long t) { return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(t)); }

    Agent.Result calendar(JSONObject a) throws Exception {
        need(Manifest.permission.READ_CALENDAR, "יומן");
        ContentResolver r = c.getContentResolver();
        switch (str(a, "action")) {
            case "add": {
                long from = time(str(a, "from")), to = str(a, "to").isEmpty() ? from + 3600000 : time(str(a, "to")), cal = -1;
                boolean day = str(a, "from").length() == 10;
                try (Cursor k = r.query(CalendarContract.Calendars.CONTENT_URI, new String[]{"_id", "isPrimary"}, "calendar_access_level>=500", null, "isPrimary DESC, _id")) { if (k != null && k.moveToFirst()) cal = k.getLong(0); }
                if (cal < 0) throw new Exception("no calendar account on this phone");
                ContentValues v = new ContentValues();
                v.put("calendar_id", cal); v.put("title", str(a, "title")); v.put("eventLocation", str(a, "place"));
                if (day) {
                    long off = TimeZone.getDefault().getOffset(from), utc = from + off;
                    v.put("dtstart", utc); v.put("dtend", utc + 86400000); v.put("allDay", 1); v.put("eventTimezone", "UTC");
                } else { v.put("dtstart", from); v.put("dtend", to); v.put("eventTimezone", TimeZone.getDefault().getID()); }
                Uri u = r.insert(CalendarContract.Events.CONTENT_URI, v);
                if (u == null) throw new Exception("the calendar refused the event");
                ContentValues m = new ContentValues();
                m.put("event_id", ContentUris.parseId(u)); m.put("minutes", 30); m.put("method", 1);
                r.insert(CalendarContract.Reminders.CONTENT_URI, m);
                return new Agent.Result("Added: " + str(a, "title") + ", " + (day ? str(a, "from") : fmt(from) + " to " + fmt(to)) + " (id " + ContentUris.parseId(u) + ").");
            }
            case "delete":
                return new Agent.Result(r.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, a.getLong("id")), null, null) > 0 ? "Deleted." : "Error: no event with this id.");
            default: {
                long now = System.currentTimeMillis(), from = str(a, "from").isEmpty() ? now : time(str(a, "from"));
                long to = str(a, "to").isEmpty() ? from + 7 * 86400000L : time(str(a, "to")) + (str(a, "to").length() == 10 ? 86400000L : 0);
                Uri.Builder u = CalendarContract.Instances.CONTENT_URI.buildUpon();
                ContentUris.appendId(u, from); ContentUris.appendId(u, to);
                StringBuilder b = new StringBuilder();
                try (Cursor k = r.query(u.build(), new String[]{"event_id", "title", "begin", "end", "eventLocation", "allDay"}, null, null, "begin")) {
                    for (int n = 0; k != null && k.moveToNext() && n < 40; n++)
                        b.append(k.getInt(5) == 1 ? fmt(k.getLong(2)).substring(0, 10) + " all day" : fmt(k.getLong(2)) + "-" + fmt(k.getLong(3)).substring(11)).append(' ').append(k.getString(1))
                         .append(k.isNull(4) || k.getString(4).isEmpty() ? "" : " @ " + k.getString(4)).append(" (id ").append(k.getLong(0)).append(")\n");
                }
                return new Agent.Result(b.length() == 0 ? "No events from " + fmt(from) + " to " + fmt(to) + "." : b.toString());
            }
        }
    }

    Agent.Result clock(JSONObject a) throws Exception {
        Intent i;
        String l = str(a, "label");
        if (str(a, "action").equals("timer")) {
            int m = a.getInt("minutes");
            i = new Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, m * 60).putExtra(AlarmClock.EXTRA_SKIP_UI, true);
        } else {
            String[] t = str(a, "time").split(":");
            if (t.length < 2) throw new Exception("time must look like 07:30");
            i = new Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, Integer.parseInt(t[0].trim())).putExtra(AlarmClock.EXTRA_MINUTES, Integer.parseInt(t[1].trim())).putExtra(AlarmClock.EXTRA_SKIP_UI, true);
        }
        if (!l.isEmpty()) i.putExtra(AlarmClock.EXTRA_MESSAGE, l);
        start(i);
        return new Agent.Result("Passed to the clock app.");
    }

    Agent.Result navigate(String place, String mode) throws Exception {
        String q = Web.enc(place);
        Uri u = mode.equals("search") ? Uri.parse("geo:0,0?q=" + q)
            : Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + q + "&travelmode=" + (mode.equals("walk") ? "walking" : mode.equals("transit") ? "transit" : "driving"));
        start(new Intent(Intent.ACTION_VIEW, u));
        SystemClock.sleep(1500);
        return opened("Map opened for " + place + ".");
    }
    Agent.Result location() throws Exception {
        need(Manifest.permission.ACCESS_COARSE_LOCATION, "מיקום");
        LocationManager m = c.getSystemService(LocationManager.class);
        Location best = null;
        for (String p : m.getProviders(true)) try {
            Location l = m.getLastKnownLocation(p);
            if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
        } catch (SecurityException ignored) {}
        if (best == null || System.currentTimeMillis() - best.getTime() > 600000) {
            CompletableFuture<Location> f = new CompletableFuture<>();
            String p = m.isProviderEnabled(LocationManager.FUSED_PROVIDER) ? LocationManager.FUSED_PROVIDER : LocationManager.NETWORK_PROVIDER;
            try { m.getCurrentLocation(p, null, c.getMainExecutor(), f::complete); Location l = f.get(15, TimeUnit.SECONDS); if (l != null) best = l; } catch (Exception ignored) {}
        }
        if (best == null) throw new Exception("no location yet. Location may be off on the phone.");
        String addr = "";
        try {
            List<Address> l = new Geocoder(c, Locale.getDefault()).getFromLocation(best.getLatitude(), best.getLongitude(), 1);
            if (l != null && !l.isEmpty()) addr = l.get(0).getAddressLine(0);
        } catch (Exception ignored) {}
        return new Agent.Result(String.format(Locale.US, "%.5f, %.5f %s", best.getLatitude(), best.getLongitude(), addr));
    }

    static boolean on(String v) { return v.matches("on|true|1|yes|100"); }
    static int pct(String v) throws Exception {
        if (v.equals("on")) return 100; if (v.equals("off")) return 0;
        try { return Math.max(0, Math.min(100, Integer.parseInt(v.replaceAll("[^\\d]", "")))); } catch (Exception e) { throw new Exception("value must be 0-100"); }
    }
    Agent.Result device(String s, String v) throws Exception {
        AudioManager au = c.getSystemService(AudioManager.class);
        switch (s) {
            case "volume": {
                int max = au.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                au.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(max * pct(v) / 100f), AudioManager.FLAG_SHOW_UI);
                return new Agent.Result("Media volume is now " + au.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max + "%.");
            }
            case "brightness":
                if (!Settings.System.canWrite(c) && !Core.grant("bright")) throw new Exception("missing permission. Tell the user to turn on \"בהירות\" in the app: הגדרות > הרשאות.");
                Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
                Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Math.max(2, 255 * pct(v) / 100));
                return new Agent.Result("Brightness set to " + pct(v) + "%.");
            case "flashlight": {
                CameraManager m = c.getSystemService(CameraManager.class);
                for (String id : m.getCameraIdList()) if (Boolean.TRUE.equals(m.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                    torch = on(v);
                    m.setTorchMode(id, torch);
                    return new Agent.Result("Flashlight is " + (torch ? "on." : "off."));
                }
                throw new Exception("no flashlight");
            }
            case "dnd": {
                NotificationManager n = c.getSystemService(NotificationManager.class);
                if (!n.isNotificationPolicyAccessGranted() && !Core.grant("dnd")) throw new Exception("missing permission. Tell the user to turn on \"נא לא להפריע\" in the app: הגדרות > הרשאות.");
                n.setInterruptionFilter(on(v) ? NotificationManager.INTERRUPTION_FILTER_PRIORITY : NotificationManager.INTERRUPTION_FILTER_ALL);
                return new Agent.Result("Do not disturb is " + (on(v) ? "on." : "off."));
            }
            case "ringer": {
                int mode = v.contains("vib") ? AudioManager.RINGER_MODE_VIBRATE : v.contains("silent") || v.equals("off") || v.equals("0") ? AudioManager.RINGER_MODE_SILENT : AudioManager.RINGER_MODE_NORMAL;
                try { au.setRingerMode(mode); } catch (SecurityException e) { throw new Exception("missing permission. Tell the user to turn on \"נא לא להפריע\" in the app: הגדרות > הרשאות."); }
                return new Agent.Result("Ringer set to " + (mode == 0 ? "silent." : mode == 1 ? "vibrate." : "normal."));
            }
            case "dark_mode": start(new Intent(Settings.ACTION_DISPLAY_SETTINGS)); return opened("NOT DONE YET. The display settings are open: tap the dark mode option if it is not already " + v + ".");
            case "wifi": case "bluetooth": case "airplane": case "hotspot": case "battery_saver": { // Android lets only the user or the screen flip these
                String act = s.equals("wifi") ? Settings.Panel.ACTION_WIFI : s.equals("bluetooth") ? Settings.ACTION_BLUETOOTH_SETTINGS : s.equals("airplane") ? Settings.ACTION_AIRPLANE_MODE_SETTINGS
                    : s.equals("hotspot") ? "android.settings.TETHER_SETTINGS" : Settings.ACTION_BATTERY_SAVER_SETTINGS;
                try { start(new Intent(act)); } catch (Exception e) { start(new Intent(Settings.ACTION_SETTINGS)); }
                return opened("Opened the " + s + " settings. NOT DONE YET: tap the switch if it is not already " + v + ".");
            }
            default: {
                Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                StatFs f = new StatFs(Environment.getDataDirectory().getPath());
                NetworkCapabilities n = c.getSystemService(ConnectivityManager.class).getNetworkCapabilities(c.getSystemService(ConnectivityManager.class).getActiveNetwork());
                int st = b.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
                return new Agent.Result("Battery " + b.getIntExtra("level", 0) + "%" + (st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL ? " charging" : "") + ", " + b.getIntExtra("temperature", 0) / 10 + "°C. "
                    + "Free storage " + f.getAvailableBytes() / 1000000000L + " GB of " + f.getTotalBytes() / 1000000000L + ". "
                    + "Network: " + (n == null ? "offline" : n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi" : "mobile") + ". Media volume "
                    + au.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / au.getStreamMaxVolume(AudioManager.STREAM_MUSIC) + "%.");
            }
        }
    }
    Agent.Result media(String a) {
        int k = a.equals("next") ? KeyEvent.KEYCODE_MEDIA_NEXT : a.equals("previous") ? KeyEvent.KEYCODE_MEDIA_PREVIOUS : a.equals("play") ? KeyEvent.KEYCODE_MEDIA_PLAY : KeyEvent.KEYCODE_MEDIA_PAUSE;
        AudioManager m = c.getSystemService(AudioManager.class);
        m.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, k));
        m.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, k));
        SystemClock.sleep(500);
        return new Agent.Result("Sent " + a + ". Something is " + (m.isMusicActive() ? "" : "not ") + "playing now.");
    }

    static File path(String p) {
        File root = Environment.getExternalStorageDirectory();
        return p.startsWith("/") ? new File(p) : new File(root, p);
    }
    Agent.Result file(JSONObject a) throws Exception {
        if (!Environment.isExternalStorageManager() && !Core.grant("files")) throw new Exception("missing permission. Tell the user to turn on \"קבצים\" in the app: הגדרות > הרשאות.");
        File root = Environment.getExternalStorageDirectory().getCanonicalFile(), f = path(str(a, "path")).getCanonicalFile();
        if (!f.getPath().equals(root.getPath()) && !f.getPath().startsWith(root.getPath() + "/")) throw new Exception("only the shared storage is available");
        StringBuilder b = new StringBuilder();
        switch (str(a, "action")) {
            case "read":
                if (!f.isFile()) throw new Exception("no such file");
                try (InputStream i = new FileInputStream(f)) {
                    String t = Web.readAll(i, 24000);
                    if (t.indexOf('\0') >= 0) throw new Exception("not a text file");
                    return new Agent.Result(t);
                }
            case "write":
                if (f.getParentFile() != null) f.getParentFile().mkdirs();
                try (OutputStream o = new FileOutputStream(f)) { o.write(a.getString("text").getBytes(StandardCharsets.UTF_8)); }
                return new Agent.Result("Saved " + f.getPath().substring(root.getPath().length() + 1) + ", " + f.length() + " bytes.");
            case "search": {
                String q = str(a, "query").toLowerCase();
                ArrayDeque<File> d = new ArrayDeque<>();
                d.add(f.isDirectory() ? f : root);
                int n = 0, seen = 0;
                while (!d.isEmpty() && n < 40 && seen < 60000) {
                    File[] l = d.poll().listFiles();
                    if (l != null) for (File x : l) {
                        seen++;
                        if (x.isDirectory()) { if (!x.getName().startsWith(".") && !x.getName().equals("Android")) d.add(x); }
                        if (x.getName().toLowerCase().contains(q) && n++ < 40) b.append(x.getPath().substring(root.getPath().length() + 1)).append(x.isDirectory() ? "/" : "").append('\n');
                    }
                }
                return new Agent.Result(n == 0 ? "Nothing found." : b.toString());
            }
            default: {
                File[] l = f.listFiles();
                if (l == null) throw new Exception("no such folder");
                Arrays.sort(l, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
                for (int i = 0; i < Math.min(l.length, 60); i++) b.append(l[i].getName()).append(l[i].isDirectory() ? "/" : " (" + Math.max(1, l[i].length() / 1024) + " KB, " + fmt(l[i].lastModified()) + ")").append('\n');
                return new Agent.Result(l.length == 0 ? "Empty folder." : b + (l.length > 60 ? "and " + (l.length - 60) + " more\n" : ""));
            }
        }
    }
    /** A new text file in Download; needs no permission. */
    static String download(String name, String text) throws Exception {
        String n = name.replaceAll("[\\\\/:*?\"<>|]", " ").trim();
        if (n.isEmpty() || n.toLowerCase().matches(".*\\.(apk|dex|jar|sh)$")) throw new Exception("this file name is not allowed");
        String mime = n.endsWith(".html") ? "text/html" : n.endsWith(".csv") ? "text/csv" : n.endsWith(".json") ? "application/json" : n.endsWith(".svg") ? "image/svg+xml" : "text/plain";
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, n); v.put(MediaStore.Downloads.MIME_TYPE, mime);
        Uri u = Core.c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        try (OutputStream o = Core.c.getContentResolver().openOutputStream(u)) { o.write(text.getBytes(StandardCharsets.UTF_8)); }
        Core.card(new JSONObject().put("k", "file").put("uri", u.toString()).put("mime", mime).put("name", n));
        return "Saved Download/" + n + ". The user has a button to open it.";
    }
    Agent.Result clipboard(JSONObject a) throws Exception {
        ClipboardManager m = c.getSystemService(ClipboardManager.class);
        if (str(a, "action").equals("set")) { m.setPrimaryClip(ClipData.newPlainText("Qiu", a.getString("text"))); return new Agent.Result("Copied."); }
        ClipData d = m.getPrimaryClip();
        return new Agent.Result(d == null || d.getItemCount() == 0 ? "Android hides the clipboard unless the Qiu app is open, or it is empty." : String.valueOf(d.getItemAt(0).coerceToText(c)));
    }
    Agent.Result memory(JSONObject a) throws Exception {
        String t = str(a, "text");
        JSONArray m = Core.list("memory");
        if (str(a, "action").equals("forget")) {
            JSONArray k = new JSONArray();
            for (int i = 0; i < m.length(); i++) if (!m.getString(i).toLowerCase().contains(t.toLowerCase())) k.put(m.getString(i));
            Core.saveList("memory", k);
            return new Agent.Result(k.length() == m.length() ? "Nothing matched. Saved facts: " + m : "Forgotten.");
        }
        for (int i = 0; i < m.length(); i++) if (m.getString(i).equals(t)) return new Agent.Result("Already saved.");
        Core.saveList("memory", m.put(t));
        return new Agent.Result("Saved.");
    }
}
