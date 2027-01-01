package com.noam.qwen4;

import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.json.*;

/**
 * A browser of the model's own, without a window, that the user watches live: every step gives a picture of the page and the place of the mouse.
 * It has an empty profile: nobody is signed in to anything. It reads and looks around; it does not buy, send, sign in or reach the home network.
 */
final class Eyes {
    private static final int W = 1280, H = 800; private static Process p; private static WebSocket ws; private static final java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger(); private static final Object pen = new Object(); private static volatile long used; private static double mx = W / 2.0, my = H / 2.0;
    private static final Map<Integer, CompletableFuture<JSONObject>> wait = new ConcurrentHashMap<>(); private static volatile CompletableFuture<Void> loaded = new CompletableFuture<>(); private static String session = "";
    private static final String HOME = "(?i)(localhost|.*\\.(local|lan|home|internal|localhost)|0\\..*|127\\..*|10\\..*|192\\.168\\..*|169\\.254\\..*|172\\.(1[6-9]|2\\d|3[01])\\..*|\\[.*)";

    /** What can be pressed on the page, each with its words and its place. */
    private static final String LOOK = """
        (() => { const seen = new Set(), l = []; for (const e of document.querySelectorAll('a[href],button,input,textarea,select,[role=button],[role=link],[role=tab],summary')) { const r = e.getBoundingClientRect(), s = getComputedStyle(e);
          if (r.width < 4 || r.height < 4 || s.visibility == 'hidden' || s.display == 'none' || e.type == 'hidden' || e.disabled) continue; const t = (e.innerText || e.value && e.type != 'password' && e.value || e.placeholder || e.getAttribute('aria-label') || e.title || e.name || '').trim().replace(/\\s+/g, ' ').slice(0, 80); if (!t || seen.has(t + e.tagName)) continue; seen.add(t + e.tagName);
          const field = /^(INPUT|TEXTAREA|SELECT)$/.test(e.tagName) && !/^(button|submit|checkbox|radio|image)$/.test(e.type), f = e.form; l.push({ t, field, secret: e.type == 'password' || /^cc-/.test(e.autocomplete || ''), search: field && (e.type == 'search' || e.getAttribute('role') == 'searchbox' || /^(q|s|query|search|searchterm|keywords?|wd|text)$/i.test(e.name || '') || !!f && f.method == 'get' && f.querySelectorAll('input:not([type=hidden]):not([type=submit])').length == 1), post: !!f && f.method == 'post' && e.type == 'submit', x: r.x + r.width / 2, y: r.y + r.height / 2, in: r.top >= 0 && r.bottom <= innerHeight }); e.setAttribute('data-qiu', l.length - 1); if (l.length >= 120) break; }
          return JSON.stringify({ title: document.title, url: location.href, text: (document.body ? document.body.innerText : '').replace(/\\n{3,}/g, '\\n\\n').slice(0, 20000), list: l, at: Math.round(scrollY), all: document.documentElement.scrollHeight }); })()""";

    private static synchronized JSONObject send(String method, JSONObject params) throws Exception {
        int id = next.incrementAndGet(); CompletableFuture<JSONObject> f = new CompletableFuture<>(); wait.put(id, f); JSONObject o = new JSONObject().put("id", id).put("method", method).put("params", params == null ? new JSONObject() : params); if (!session.isEmpty() && !method.startsWith("Target.") && !method.startsWith("Browser.")) o.put("sessionId", session);
        write(o); try { JSONObject r = f.get(25, TimeUnit.SECONDS); if (r.has("error")) throw new IOException(r.getJSONObject("error").optString("message")); return r.optJSONObject("result") == null ? new JSONObject() : r.getJSONObject("result"); } finally { wait.remove(id); }
    }
    private static void quietly(String method, JSONObject params) { try { write(new JSONObject().put("id", next.incrementAndGet()).put("method", method).put("params", params).put("sessionId", session)); } catch (Exception e) { Pc.log("eyes write " + e); } }
    /** One after the other, and never behind the lock that waits for an answer. */
    private static void write(JSONObject o) throws Exception { synchronized (pen) { ws.sendText(o.toString(), true).get(10, TimeUnit.SECONDS); } }
    private static void heard(JSONObject o) {
        if (o.has("id")) { CompletableFuture<JSONObject> f = wait.get(o.getInt("id")); if (f != null) f.complete(o); return; } String m = o.optString("method"); JSONObject a = o.optJSONObject("params");
        if (m.equals("Page.loadEventFired")) loaded.complete(null); else if (m.equals("Fetch.requestPaused")) { String id = a.getString("requestId"); String h; try { h = String.valueOf(new URI(a.getJSONObject("request").getString("url").replaceAll("[\\s|{}^`\"<>\\\\].*$", "")).getHost()); } catch (Exception e) { h = "localhost"; } final boolean no = h.matches(HOME); Link.run(() -> { try { if (no) quietly("Fetch.failRequest", new JSONObject().put("requestId", id).put("errorReason", "AccessDenied")); else quietly("Fetch.continueRequest", new JSONObject().put("requestId", id)); } catch (Exception ignored) {} }); }
        else if (m.equals("Page.javascriptDialogOpening")) Link.run(() -> quietly("Page.handleJavaScriptDialog", new JSONObject().put("accept", false)));
    }
    private static File program() {
        String own = System.getProperty("qiu.eyes", ""); if (!own.isEmpty()) return new File(own);
        for (String q : new String[]{"Microsoft/Edge/Application/msedge.exe", "Google/Chrome/Application/chrome.exe"}) for (String v : new String[]{"ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA"}) { String r = System.getenv(v); if (r != null && new File(r, q).isFile()) return new File(r, q); } return null;
    }
    private static void start() throws Exception {
        used = System.currentTimeMillis(); if (p != null && p.isAlive() && ws != null && !ws.isInputClosed()) return; stop(); File f = program(); if (f == null) throw new Exception("there is no browser on this computer"); File d = new File(Own.dir.getParentFile(), "eyes"), port = new File(d, "DevToolsActivePort"); d.mkdirs(); port.delete();
        p = new ProcessBuilder(f.getPath(), "--headless=new", "--disable-gpu", "--remote-debugging-port=0", "--user-data-dir=" + d.getPath(), "--window-size=" + W + "," + H, "--no-first-run", "--no-default-browser-check", "--disable-extensions", "--disable-sync", "--disable-background-networking", "--disable-component-update", "--mute-audio", "--hide-scrollbars", "--renderer-process-limit=2", "--lang=he", "about:blank").redirectErrorStream(true).redirectOutput(new File(Own.dir.getParentFile(), "eyes.log")).start(); p.getOutputStream().close();
        for (int i = 0; i < 120 && !(port.isFile() && port.length() > 5); i++) { if (!p.isAlive()) throw new Exception("the browser did not start"); Thread.sleep(100); } if (!port.isFile()) { stop(); throw new Exception("the browser did not start"); } String[] l = Files.readString(port.toPath()).trim().split("\\s+"); session = "";
        ws = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build().newWebSocketBuilder().buildAsync(URI.create("ws://127.0.0.1:" + l[0] + l[1]), new WebSocket.Listener() { final StringBuilder b = new StringBuilder(); @Override public CompletionStage<?> onText(WebSocket w, CharSequence s, boolean last) { b.append(s); if (last) { String t = b.toString(); b.setLength(0); try { heard(new JSONObject(t)); } catch (Exception e) { Pc.log("eyes " + e); } } w.request(1); return null; } }).get(10, TimeUnit.SECONDS);
        JSONArray t = send("Target.getTargets", null).getJSONArray("targetInfos"); String id = ""; for (int i = 0; i < t.length(); i++) if (t.getJSONObject(i).optString("type").equals("page")) id = t.getJSONObject(i).getString("targetId"); session = send("Target.attachToTarget", new JSONObject().put("targetId", id).put("flatten", true)).getString("sessionId");
        send("Browser.setDownloadBehavior", new JSONObject().put("behavior", "deny")); send("Page.enable", null); send("Emulation.setDeviceMetricsOverride", new JSONObject().put("width", W).put("height", H).put("deviceScaleFactor", 1).put("mobile", false)); JSONArray deny = new JSONArray(); for (String s : new String[]{"http", "https"}) for (String h : new String[]{"localhost", "127.", "10.", "192.168.", "172.", "169.254.", "0.", "["}) deny.put(new JSONObject().put("urlPattern", s + "://" + h + "*")); deny.put(new JSONObject().put("urlPattern", "*").put("resourceType", "Document")); send("Fetch.enable", new JSONObject().put("patterns", deny));
        send("Page.addScriptToEvaluateOnNewDocument", new JSONObject().put("source", "addEventListener('click',e=>{const a=e.target.closest&&e.target.closest('a[target]');if(a)a.target='_self'},true);window.open=u=>{if(u)location.href=u;return null}"));
        final Process mine = p; Link.run(() -> { try { while (mine.isAlive()) { Thread.sleep(5000); if (System.currentTimeMillis() - used > 90000) { synchronized (Eyes.class) { if (p == mine) stop(); } return; } } } catch (InterruptedException ignored) {} });
    }
    static synchronized void stop() { try { if (ws != null) ws.abort(); } catch (Exception ignored) {} ws = null; if (p != null) { p.descendants().forEach(ProcessHandle::destroyForcibly); p.destroyForcibly(); } p = null; }

    private static JSONObject look() throws Exception { return new JSONObject(send("Runtime.evaluate", new JSONObject().put("expression", LOOK).put("returnByValue", true)).getJSONObject("result").getString("value")); }
    private static void frame(Consumer<JSONObject> eye, String what, boolean press) { if (eye == null) return; try { used = System.currentTimeMillis(); JSONObject q = new JSONObject(send("Runtime.evaluate", new JSONObject().put("expression", "JSON.stringify({u:location.href,t:document.title})").put("returnByValue", true)).getJSONObject("result").getString("value")); String b = send("Page.captureScreenshot", new JSONObject().put("format", "jpeg").put("quality", 62)).getString("data"); eye.accept(new JSONObject().put("img", "data:image/jpeg;base64," + b).put("url", q.optString("u")).put("title", q.optString("t")).put("x", mx / W).put("y", my / H).put("press", press).put("t", what)); } catch (Exception e) { Pc.log("eyes frame " + e.getMessage()); } }
    private static void settle() throws Exception { try { loaded.get(9, TimeUnit.SECONDS); } catch (TimeoutException ignored) {} Thread.sleep(350); }
    private static void mouse(String type, double x, double y) throws Exception { JSONObject o = new JSONObject().put("type", type).put("x", x).put("y", y); if (!type.equals("mouseMoved")) o.put("button", "left").put("clickCount", 1); send("Input.dispatchMouseEvent", o); mx = x; my = y; }

    /** do: open url, click words, type words into field, scroll. Returns the page in words. */
    static synchronized String act(JSONObject a, Consumer<JSONObject> eye) throws Exception {
        String k = a.optString("do"), to = a.optString("to").trim(); boolean fresh = p == null || !p.isAlive(); start(); if (fresh && !k.equals("open")) throw new Exception("no page is open. open_page first"); loaded = new CompletableFuture<>();
        switch (k) {
            case "open": {
                if (!to.matches("(?i)https?://.+")) to = "https://" + to; URL u = new URL(to); if (u.getHost().matches(HOME)) throw new Exception("addresses of the home network are closed"); for (InetAddress i : InetAddress.getAllByName(u.getHost())) if (i.isLoopbackAddress() || i.isSiteLocalAddress() || i.isLinkLocalAddress() || i.isAnyLocalAddress()) if (System.getProperty("qiu.eyes") == null) throw new Exception("addresses of the home network are closed");
                JSONObject r = send("Page.navigate", new JSONObject().put("url", to)); if (r.has("errorText")) throw new Exception("the page did not open: " + r.getString("errorText")); settle(); frame(eye, "פתח את " + u.getHost().replaceFirst("^www\\.", ""), false); break; }
            case "scroll": { mouse("mouseMoved", W / 2.0, H / 2.0); send("Runtime.evaluate", new JSONObject().put("expression", "scrollBy(0," + (to.equals("up") ? "-" : "") + "innerHeight*.85)")); Thread.sleep(350); frame(eye, "גולל", false); break; }
            case "click": case "type": {
                JSONObject l = look(), e = null; JSONArray v = l.getJSONArray("list"); int at = -1; for (int pass = 0; pass < 3 && e == null; pass++) for (int i = 0; i < v.length() && e == null; i++) { String t = v.getJSONObject(i).getString("t").toLowerCase(), w = to.toLowerCase(); if (v.getJSONObject(i).getBoolean("field") != k.equals("type") && pass < 2) continue; if (pass == 0 ? t.equals(w) : t.contains(w)) { e = v.getJSONObject(i); at = i; } }
                if (e == null && k.equals("type") && to.isEmpty()) for (int i = 0; i < v.length() && e == null; i++) if (v.getJSONObject(i).getBoolean("search")) { e = v.getJSONObject(i); at = i; } if (e == null) throw new Exception("there is nothing with the words " + to + " on the page"); String t = e.getString("t");
                if (e.getBoolean("secret")) throw new Exception("passwords and cards are never typed here. Tell the user to do that themselves"); if (k.equals("click") && (Policy.HARD.matcher(t).find() || e.getBoolean("post") || Policy.SOFT.matcher(t).find())) throw new Exception("\"" + t + "\" sends, buys or agrees to something. That is for the user to press. Say so, and go on without it");
                if (!e.getBoolean("in")) { send("Runtime.evaluate", new JSONObject().put("expression", "document.querySelector('[data-qiu=\"" + at + "\"]').scrollIntoView({block:'center'})")); Thread.sleep(250); e = look().getJSONArray("list").getJSONObject(at); } double x = e.getDouble("x"), y = e.getDouble("y"); mouse("mouseMoved", x, y); frame(eye, (k.equals("click") ? "לוחץ על " : "כותב ב") + Web.cut(t, 40), true); mouse("mousePressed", x, y); mouse("mouseReleased", x, y);
                if (k.equals("type")) { send("Runtime.evaluate", new JSONObject().put("expression", "(e=>{if(e&&e.select)e.select()})(document.activeElement)")); send("Input.insertText", new JSONObject().put("text", Web.cut(a.optString("text"), 2000))); frame(eye, "כתב: " + Web.cut(a.optString("text"), 60), false); if (a.optBoolean("enter", true) && e.getBoolean("search")) { for (String d : new String[]{"keyDown", "keyUp"}) send("Input.dispatchKeyEvent", new JSONObject().put("type", d).put("key", "Enter").put("code", "Enter").put("text", d.equals("keyDown") ? "\r" : "").put("windowsVirtualKeyCode", 13)); settle(); frame(eye, "מחכה לתוצאות", false); } }
                else { try { loaded.get(2500, TimeUnit.MILLISECONDS); } catch (TimeoutException ignored) {} Thread.sleep(400); frame(eye, "הגיע לדף", false); } break; }
            default: throw new Exception("open, click, type or scroll");
        }
        JSONObject l = look(); StringBuilder b = new StringBuilder(l.optString("title")).append('\n').append(l.optString("url")).append("\n\n").append(Web.cut(l.optString("text"), 7000)).append("\n\nCan be pressed or filled:\n"); JSONArray v = l.getJSONArray("list"); for (int i = 0; i < Math.min(45, v.length()); i++) b.append(v.getJSONObject(i).getBoolean("field") ? "[field] " : "- ").append(v.getJSONObject(i).getString("t")).append('\n'); return b.toString();
    }
}
