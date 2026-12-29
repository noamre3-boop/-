package com.noam.qwen4;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Runs the small connection program (engine/road) that brings the phone and the computer together from anywhere, with no account.
 * They talk directly when the networks allow it, else through a free relay of iroh, which carries encrypted bytes. Who may use the computer is still decided in Link.
 */
final class Road {
    static final Pattern ID = Pattern.compile("[0-9a-f]{64}");
    /** Where the program is; each side sets it. */ static volatile File bin; static volatile java.util.function.Consumer<String> log = s -> {};
    /** The public key of this computer, "direct" or "relay" on the phone, and what went wrong last. */ volatile String id = "", way = "", error = ""; volatile boolean online;
    private volatile Process p; private volatile boolean on; private int turn, port; private String to = "";

    private Process start(String... a) throws IOException { String[] c = new String[a.length + 1]; c[0] = bin.getPath(); System.arraycopy(a, 0, c, 1, a.length); return new ProcessBuilder(c).redirectErrorStream(true).start(); }
    private void hear(String l) {
        if (l.startsWith("ID ")) id = l.substring(3).trim(); else if (l.startsWith("ONLINE")) { online = true; error = ""; } else if (l.startsWith("WAY ")) { way = l.split(" ")[1]; error = ""; log.accept("road " + l); }
        else { if (l.startsWith("LOST ") || l.startsWith("ERROR ")) error = Web.cut(l.substring(l.indexOf(' ') + 1), 200); log.accept("road " + Web.cut(l, 300)); }
    }
    /** The computer: keeps the way open. What arrives goes to this port of the computer itself and nowhere else. */
    synchronized void open(File key, int port, Runnable changed) {
        if (on) return; on = true; final int me = ++turn; Link.run(() -> { int bad = 0; while (on && me == turn) { long t = System.currentTimeMillis();
            try { Process q = start("open", key.getPath(), "" + port); p = q; try (BufferedReader r = new BufferedReader(new InputStreamReader(q.getInputStream(), StandardCharsets.UTF_8))) { String l; while ((l = r.readLine()) != null) { hear(l); changed.run(); } } finally { q.destroy(); } } catch (Exception e) { error = String.valueOf(e.getMessage()); log.accept("road " + e); }
            if (me == turn) { online = false; changed.run(); } if (!on || me != turn) break; if (System.currentTimeMillis() - t > 300000) bad = 0; try { Thread.sleep(Math.min(60000, 2000L << Math.min(5, bad++))); } catch (InterruptedException e) { break; } } });
    }
    boolean running() { return on; }
    /** The phone: a socket whose other end is the computer with this public key. */
    Socket dial(String who, int ms) throws IOException {
        if (!ID.matcher(who).matches()) throw new IOException("not an address of the link"); int at; synchronized (this) {
            Process q = p; if (q == null || !q.isAlive() || !to.equals(who)) {
                if (q != null) q.destroy(); q = start("dial", who); p = q; to = who; way = ""; error = ""; BufferedReader r = new BufferedReader(new InputStreamReader(q.getInputStream(), StandardCharsets.UTF_8)); String l; port = 0;
                while (port == 0 && (l = r.readLine()) != null) if (l.startsWith("PORT ")) port = Integer.parseInt(l.substring(5).trim()); else hear(l); if (port == 0) { p = null; throw new IOException(error.isEmpty() ? "the connection program did not start" : error); }
                Link.run(() -> { try { String x; while ((x = r.readLine()) != null) hear(x); } catch (IOException ignored) {} });
            } at = port; }
        Socket s = new Socket(); try { s.connect(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), at), ms); return s; } catch (IOException e) { Link.close(s); throw e; }
    }
    /** "net": the phone moved to another network. "again": the connection is stale, make a new one. */
    void tell(String word) { Process q = p; if (q != null && q.isAlive()) try { OutputStream o = q.getOutputStream(); synchronized (o) { o.write((word + "\n").getBytes(StandardCharsets.US_ASCII)); o.flush(); } } catch (IOException ignored) {} }
    synchronized void kill() { on = false; turn++; online = false; Process q = p; p = null; if (q != null) { try { q.getOutputStream().close(); } catch (IOException ignored) {} if (q.isAlive()) q.destroy(); } }
}
