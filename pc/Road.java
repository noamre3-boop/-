package com.noam.qwen4;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import org.json.*;

/** The free way from anywhere to this computer: Cloudflare's own small program opens an address that leads to Link's door and nowhere else. No account. The address changes, so the phones are told where it is. */
final class Road {
    static final String URL = "https://github.com/cloudflare/cloudflared/releases/download/2026.10.7/cloudflared-windows-amd64.exe", SHA = "2493dbc168923bb3e59e5e7716f71deced92992eea9acd6e9d74f84ac7751343";
    static volatile String host = "", error = ""; /** Until when a new phone may still come, while none is paired. */ static volatile long want; private static volatile int turn; private static volatile boolean on; private static Process p;
    static File file() { return new File(Own.dir, "cloudflared.exe"); }
    private static void bring() throws Exception {
        File f = file(); if (f.isFile() && Own.print(f).equals(SHA)) return; f.getParentFile().mkdirs(); File n = new File(f.getPath() + ".part"); String u = URL; HttpURLConnection c = null;
        for (int i = 0; i < 6; i++) { c = (HttpURLConnection) new URL(u).openConnection(); c.setInstanceFollowRedirects(false); c.setConnectTimeout(20000); c.setReadTimeout(40000); c.setRequestProperty("User-Agent", "Qiu"); int s = c.getResponseCode(); if (s < 300 || s >= 400) break; u = new URL(new URL(u), c.getHeaderField("Location")).toString(); if (!u.startsWith("https://")) throw new IOException("address is not safe"); }
        try (InputStream i = c.getInputStream()) { Files.copy(i, n.toPath(), StandardCopyOption.REPLACE_EXISTING); } if (!Own.print(n).equals(SHA)) { n.delete(); throw new IOException("the file arrived damaged"); } Files.move(n.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
    /** Opens the way and keeps it open. */
    static boolean running() { return on; }
    static synchronized void open() { if (on) return; on = true; final int me = ++turn; Link.run(() -> { int bad = 0; while (on && me == turn) { long t = System.currentTimeMillis(); try { once(); } catch (Exception e) { error = String.valueOf(e.getMessage()); Pc.log("road " + e); } if (me == turn) { host = ""; Pc.changed(); } if (!on || me != turn) break; if (System.currentTimeMillis() - t > 300000) bad = 0; try { Thread.sleep(Math.min(120000, 4000L << Math.min(5, bad++))); } catch (InterruptedException e) { break; } } }); }
    private static void once() throws Exception {
        bring(); int port = Pc.link.web(); File none = new File(Own.dir, "road.yml"); Files.writeString(none.toPath(), "no-autoupdate: true\n"); // an own empty settings file, so that settings of another tunnel on this computer are left alone
        Process q = p = new ProcessBuilder(file().getPath(), "tunnel", "--no-autoupdate", "--config", none.getPath(), "--url", "http://127.0.0.1:" + port).redirectErrorStream(true).start(); q.getOutputStream().close(); ArrayDeque<String> last = new ArrayDeque<>(); String h = ""; boolean up = false; Pattern a = Pattern.compile("https://(" + Link.ROAD.pattern() + ")");
        ScheduledExecutorService again = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "road"); t.setDaemon(true); return t; });
        try (BufferedReader r = new BufferedReader(new InputStreamReader(q.getInputStream()))) { String l; while ((l = r.readLine()) != null) { last.add(Web.cut(l, 300)); if (last.size() > 12) last.poll();
            Matcher m = a.matcher(l); if (h.isEmpty() && m.find() && !m.group(1).startsWith("api.")) h = m.group(1); if (l.contains("ERR")) Pc.log("road: " + Web.cut(l, 200));
            if (!up && !h.isEmpty() && l.contains("Registered tunnel connection")) { up = true; final String now = h; InetAddress at = null; for (int i = 0; i < 40 && at == null; i++) { Thread.sleep(2000); try { at = Link.where(now); } catch (IOException x) { if (i > 4) break; } } host = now; error = ""; Pc.log("road open"); Pc.changed(); again.scheduleWithFixedDelay(Road::tell, 0, 3, TimeUnit.HOURS); } } }
        finally { again.shutdownNow(); q.destroyForcibly(); }
        for (String x : last) Pc.log("road> " + x); throw new IOException("the way was closed, " + (q.waitFor(3, TimeUnit.SECONDS) ? q.exitValue() : -1));
    }
    /** Tells every phone, in words only it can read, where the computer is now. */
    static void tell() { String h = host; JSONArray l = Pc.list("phones"); if (!h.isEmpty()) for (int i = 0; i < l.length(); i++) for (int k = 0; k < 3; k++) try { Link.write(l.getJSONObject(i).getString("key"), h); break; } catch (Exception e) { Pc.log("board " + e); try { Thread.sleep(3000); } catch (InterruptedException x) { return; } } }
    static synchronized void kill() { on = false; host = ""; Process q = p; if (q != null) q.destroyForcibly(); }
}
