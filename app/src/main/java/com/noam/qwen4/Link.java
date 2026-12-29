package com.noam.qwen4;

import org.json.*;
import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/**
 * Phone and computer as one: the phone shows and acts, the model runs on the computer's graphics card. At home they talk directly;
 * everywhere else through a free Cloudflare address that leads to the computer. Cloudflare carries the bytes and cannot read them: the encryption here goes from the phone to the computer.
 * They meet once: both show the same number and the user says yes on both sides (the numeric comparison known from Bluetooth, so nobody in the middle can pass for the other).
 * From then on every connection has new keys (P-256), is tied to the secret from that meeting, and everything is encrypted with AES-GCM. Through it one can reach the model's engine and nothing else on the computer.
 */
public final class Link {
    static final int PORT = 48620; static final byte[] HELLO = "QIU1".getBytes(StandardCharsets.US_ASCII); private static final SecureRandom RND = new SecureRandom(); private static final int MAX = 1 << 16;

    // ---- arithmetic ----
    static byte[] random(int n) { byte[] b = new byte[n]; RND.nextBytes(b); return b; }
    static byte[] sha(byte[]... p) throws GeneralSecurityException { MessageDigest d = MessageDigest.getInstance("SHA-256"); for (byte[] x : p) { d.update(new byte[]{(byte) (x.length >> 8), (byte) x.length}); d.update(x); } return d.digest(); }
    static byte[] mac(byte[] k, byte[]... p) throws GeneralSecurityException { Mac m = Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(k, "HmacSHA256")); for (byte[] x : p) m.update(x); return m.doFinal(); }
    /** HKDF, one block. */
    static byte[] derive(byte[] secret, byte[] salt, String what) throws GeneralSecurityException { return mac(mac(salt, secret), what.getBytes(StandardCharsets.UTF_8), new byte[]{1}); }
    static byte[] utf(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    static String hex(byte[] b) { return String.format("%0" + b.length * 2 + "x", new BigInteger(1, b)); }
    static byte[] unhex(String s) { byte[] b = new byte[s.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16); return b; }
    private static KeyPair pair() throws GeneralSecurityException { KeyPairGenerator g = KeyPairGenerator.getInstance("EC"); g.initialize(new java.security.spec.ECGenParameterSpec("secp256r1")); return g.generateKeyPair(); }
    private static byte[] meet(KeyPair mine, byte[] other) throws GeneralSecurityException { KeyAgreement a = KeyAgreement.getInstance("ECDH"); a.init(mine.getPrivate()); a.doPhase(KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(other)), true); return a.generateSecret(); }
    private static void put(DataOutputStream o, byte[] b) throws IOException { o.writeShort(b.length); o.write(b); }
    private static byte[] take(DataInputStream i, int max) throws IOException { int n = i.readUnsignedShort(); if (n > max) throw new IOException("too long"); byte[] b = new byte[n]; i.readFully(b); return b; }

    /** One encrypted connection. Every piece has its number, so nothing can be repeated, dropped or swapped. */
    static final class Pipe implements Closeable {
        final Socket s; final DataInputStream in; final DataOutputStream out; private SecretKeySpec tx, rx; private long nt, nr;
        Pipe(Socket s) throws IOException { this(s, s.getInputStream(), s.getOutputStream()); }
        Pipe(Socket s, InputStream i, OutputStream o) throws IOException { this.s = s; s.setTcpNoDelay(true); in = new DataInputStream(new BufferedInputStream(i, MAX)); out = new DataOutputStream(new BufferedOutputStream(o, MAX)); }
        void keys(byte[] secret, byte[] salt, boolean phone) throws GeneralSecurityException { byte[] a = derive(secret, salt, "qiu phone to computer"), b = derive(secret, salt, "qiu computer to phone"); tx = new SecretKeySpec(phone ? a : b, "AES"); rx = new SecretKeySpec(phone ? b : a, "AES"); }
        private static Cipher cipher(int mode, SecretKeySpec k, long n) throws GeneralSecurityException { byte[] iv = new byte[12]; for (int i = 0; i < 8; i++) iv[11 - i] = (byte) (n >>> 8 * i); Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(mode, k, new GCMParameterSpec(128, iv)); return c; }
        synchronized void send(byte[] b, int n) throws IOException { try { byte[] e = cipher(Cipher.ENCRYPT_MODE, tx, nt++).doFinal(b, 0, n); out.writeInt(e.length); out.write(e); out.flush(); } catch (GeneralSecurityException e) { throw new IOException(e); } }
        void send(JSONObject o) throws IOException { byte[] b = utf(o.toString()); send(b, b.length); }
        /** null when the other side closed. */
        byte[] next() throws IOException { int n; try { n = in.readInt(); } catch (EOFException e) { return null; } if (n < 16 || n > MAX + 16) throw new IOException("bad piece"); byte[] b = new byte[n]; in.readFully(b); try { return cipher(Cipher.DECRYPT_MODE, rx, nr++).doFinal(b); } catch (GeneralSecurityException e) { throw new IOException("the keys do not fit"); } }
        JSONObject json() throws IOException { byte[] b = next(); if (b == null) throw new IOException("closed"); try { return new JSONObject(new String(b, StandardCharsets.UTF_8)); } catch (JSONException e) { throw new IOException(e); } }
        @Override public void close() { try { s.close(); } catch (IOException ignored) {} }
    }
    /** Bytes inside a WebSocket: what a free address on the web lets through. */
    static final class Ws {
        private final InputStream raw; private final OutputStream to; private final boolean mask; private long left; private byte[] key; private int at; volatile boolean shut;
        Ws(InputStream i, OutputStream o, boolean phone) { raw = i; to = o; mask = phone; }
        private int one() throws IOException { int b = raw.read(); if (b < 0) throw new EOFException(); return b; }
        private boolean head() throws IOException { // the next piece with data; what belongs to the WebSocket itself is answered here
            while (true) { int a, b; try { a = one(); b = one(); } catch (EOFException e) { return false; } int op = a & 15; long n = b & 127; if (n == 126) n = one() << 8 | one(); else if (n == 127) { n = 0; for (int i = 0; i < 8; i++) n = n << 8 | one(); }
                byte[] k = null; if ((b & 128) != 0) { k = new byte[4]; for (int i = 0; i < 4; i++) k[i] = (byte) one(); }
                if (op <= 2) { if (n == 0) continue; left = n; key = k; at = 0; return true; } if (n > 125) throw new IOException("bad frame"); byte[] p = new byte[(int) n]; for (int i = 0; i < p.length; i++) p[i] = (byte) (one() ^ (k == null ? 0 : k[i & 3])); if (op == 8) return false; if (op == 9) frame(10, p, 0, p.length); }
        }
        synchronized void frame(int op, byte[] b, int off, int n) throws IOException {
            ByteArrayOutputStream o = new ByteArrayOutputStream(n + 14); o.write(128 | op); int m = mask ? 128 : 0; if (n < 126) o.write(m | n); else if (n < 65536) { o.write(m | 126); o.write(n >> 8); o.write(n); } else { o.write(m | 127); for (int i = 7; i >= 0; i--) o.write((int) ((long) n >>> 8 * i)); }
            if (mask) { byte[] k = random(4); o.write(k, 0, 4); byte[] x = new byte[n]; for (int i = 0; i < n; i++) x[i] = (byte) (b[off + i] ^ k[i & 3]); o.write(x, 0, n); } else o.write(b, off, n); to.write(o.toByteArray()); to.flush();
        }
        final InputStream in = new InputStream() {
            @Override public int read() throws IOException { byte[] b = new byte[1]; return read(b, 0, 1) < 1 ? -1 : b[0] & 255; }
            @Override public int read(byte[] b, int off, int n) throws IOException { if (n == 0) return 0; if (left == 0 && !head()) return -1; int g = raw.read(b, off, (int) Math.min(n, left)); if (g < 0) return -1; if (key != null) for (int i = 0; i < g; i++) b[off + i] ^= key[at++ & 3]; left -= g; return g; }
        };
        final OutputStream out = new OutputStream() { @Override public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); } @Override public void write(byte[] b, int off, int n) throws IOException { frame(2, b, off, n); } };
        /** A sign of life now and then, so that nobody on the way closes a quiet connection. */
        void alive(Socket s) { run(() -> { while (!shut && !s.isClosed()) try { Thread.sleep(25000); frame(9, new byte[0], 0, 0); } catch (Exception e) { break; } }); }
    }
    static final java.util.regex.Pattern ROAD = java.util.regex.Pattern.compile("[a-z0-9]+(-[a-z0-9]+)+\\.trycloudflare\\.com");
    static String line(InputStream i) throws IOException { StringBuilder b = new StringBuilder(); int c; while ((c = i.read()) >= 0 && c != '\n') { if (c != '\r') b.append((char) c); if (b.length() > 8000) throw new IOException("too long"); } if (c < 0 && b.length() == 0) throw new EOFException(); return b.toString(); }
    /** Asks Cloudflare itself where the address is. A new address is not known everywhere at once, and a "no such name" would be remembered for minutes. null when it is not there yet. */
    static InetAddress where(String host) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("https://1.1.1.1/dns-query?type=A&name=" + host).openConnection(); c.setConnectTimeout(5000); c.setReadTimeout(5000); c.setRequestProperty("Accept", "application/dns-json");
        try (InputStream i = c.getInputStream()) { ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] p = new byte[4096]; int n; while ((n = i.read(p)) > 0 && b.size() < 60000) b.write(p, 0, n); JSONArray a = new JSONObject(b.toString("UTF-8")).optJSONArray("Answer"); for (int k = 0; a != null && k < a.length(); k++) if (a.getJSONObject(k).optInt("type") == 1 && a.getJSONObject(k).optString("data").matches("[\\d.]{7,15}")) return InetAddress.getByName(a.getJSONObject(k).getString("data")); return null; } catch (JSONException e) { return null; }
    }
    /** From the phone to the computer over the web. */
    private static Pipe web(String host, int ms) throws Exception {
        if (!ROAD.matcher(host).matches()) throw new IOException("not an address of the link"); Socket t = new Socket(); javax.net.ssl.SSLSocket s = null;
        try { InetAddress at; try { at = InetAddress.getByName(host); } catch (UnknownHostException x) { at = where(host); if (at == null) throw x; } t.connect(new InetSocketAddress(at, 443), ms); s = (javax.net.ssl.SSLSocket) ((javax.net.ssl.SSLSocketFactory) javax.net.ssl.SSLSocketFactory.getDefault()).createSocket(t, host, 443, true); s.setSoTimeout(8000); javax.net.ssl.SSLParameters q = s.getSSLParameters(); q.setEndpointIdentificationAlgorithm("HTTPS"); s.setSSLParameters(q); s.startHandshake();
            OutputStream o = s.getOutputStream(); InputStream i = new BufferedInputStream(s.getInputStream(), MAX); String k = Base64.getEncoder().encodeToString(random(16));
            o.write(("GET /link HTTP/1.1\r\nHost: " + host + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: " + k + "\r\nSec-WebSocket-Version: 13\r\nUser-Agent: Qiu\r\n\r\n").getBytes(StandardCharsets.US_ASCII)); o.flush();
            String l = line(i); if (!l.contains(" 101")) throw new IOException("the way answered " + l); while (!line(i).isEmpty()) {} Ws w = new Ws(i, o, true); return new Pipe(s, w.in, w.out);
        } catch (Exception e) { close(s == null ? t : s); throw e; }
    }
    // ---- where the computer is now: its free address changes, so it is written, encrypted, on a public board under a name that only the two of them can work out ----
    static String topic(String key) throws GeneralSecurityException { return "qiu" + hex(derive(unhex(key), utf("qiu board"), "topic")).substring(0, 40); }
    static String hide(String key, JSONObject o) throws GeneralSecurityException { byte[] iv = random(12); Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(derive(unhex(key), utf("qiu board"), "words"), "AES"), new GCMParameterSpec(128, iv)); return Base64.getEncoder().encodeToString(join(iv, c.doFinal(utf(o.toString())))); }
    static JSONObject show(String key, String t) throws Exception { byte[] b = Base64.getDecoder().decode(t.trim()); Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(derive(unhex(key), utf("qiu board"), "words"), "AES"), new GCMParameterSpec(128, Arrays.copyOf(b, 12))); return new JSONObject(new String(c.doFinal(b, 12, b.length - 12), StandardCharsets.UTF_8)); }
    static void write(String key, String host) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://ntfy.sh/" + topic(key)).openConnection(); c.setRequestMethod("POST"); c.setDoOutput(true); c.setConnectTimeout(8000); c.setReadTimeout(8000); c.setRequestProperty("Content-Type", "text/plain");
        try (OutputStream o = c.getOutputStream()) { o.write(utf(hide(key, new JSONObject().put("h", host).put("t", System.currentTimeMillis())))); } int n = c.getResponseCode(); c.disconnect(); if (n >= 300) throw new IOException("board " + n);
    }
    static String read(String key) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://ntfy.sh/" + topic(key) + "/json?poll=1&since=12h").openConnection(); c.setConnectTimeout(6000); c.setReadTimeout(6000); String best = ""; long at = 0;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) { String l; while ((l = r.readLine()) != null) try { JSONObject o = show(key, new JSONObject(l).getString("message")); if (o.getLong("t") > at && ROAD.matcher(o.getString("h")).matches()) { at = o.getLong("t"); best = o.getString("h"); } } catch (Exception ignored) {} }
        return best;
    }

    /** Carries a plain connection over the encrypted one, both ways, until one side ends. */
    static void carry(Pipe p, Socket plain) {
        Thread t = new Thread(() -> { byte[] b = new byte[MAX]; try { InputStream i = plain.getInputStream(); int n; while ((n = i.read(b)) > 0) p.send(b, n); } catch (IOException ignored) {} finally { p.close(); close(plain); } }, "link"); t.setDaemon(true); t.start();
        try { OutputStream o = plain.getOutputStream(); byte[] b; while ((b = p.next()) != null) { o.write(b); o.flush(); } } catch (IOException ignored) {} finally { p.close(); close(plain); }
    }
    static void close(Closeable c) { try { c.close(); } catch (IOException ignored) {} }

    // ---- the computer ----
    public interface Home {
        String name(); /** Paired phones: [{id, key, name, ts}] */ JSONArray phones(); void phones(JSONArray l);
        /** Both numbers are on the screens; true when the user pressed yes on the computer. Waits. */ boolean same(String phone, String number);
        /** Wakes the engine and says how to use it: port, key, ctx, model, card. */ JSONObject engine() throws Exception;
        void used(String phone);
        /** A phone has just joined. */ void joined(String phone);
        /** The web address of this computer now, or "". */ String web();
    }
    public static final class Computer {
        final Home home; private ServerSocket door; private DatagramSocket ear; /** Until when a new phone may ask to join. */ volatile long open; private final Semaphore room = new Semaphore(24);
        /** The secret in the picture code on the screen, for one phone and a few minutes. */ volatile byte[] ticket; volatile long till; private ServerSocket back;
        Computer(Home h) { home = h; }
        /** Listens only to this computer itself; the web address leads here. Returns the port. */
        synchronized int web() throws IOException {
            if (back != null) return back.getLocalPort(); back = new ServerSocket(0, 32, InetAddress.getByName("127.0.0.1")); final ServerSocket d = back;
            run(() -> { while (!d.isClosed()) { Socket s; try { s = d.accept(); } catch (IOException x) { break; } if (!room.tryAcquire()) { close(s); continue; } run(() -> { try { visit(s); } catch (Exception ignored) {} finally { close(s); room.release(); } }); } }); return d.getLocalPort();
        }
        private void visit(Socket s) throws Exception {
            s.setSoTimeout(8000); InputStream i = new BufferedInputStream(s.getInputStream(), MAX); OutputStream o = s.getOutputStream(); String q = line(i), k = null, l; int n = 0; while (!(l = line(i)).isEmpty()) { if (++n > 80) return; if (l.toLowerCase(Locale.ROOT).startsWith("sec-websocket-key:")) k = l.substring(18).trim(); }
            if (q.startsWith("GET /link ") && k != null) { String a = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((k + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
                o.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + a + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII)); o.flush(); Ws w = new Ws(i, o, false); w.alive(s); try { serve(new Pipe(s, w.in, w.out), false); } finally { w.shut = true; } return; }
            boolean page = q.startsWith("GET /j ") || q.startsWith("GET /j?"); byte[] b = utf(page ? PAGE : ""); o.write(("HTTP/1.1 " + (page ? "200 OK" : "404 Not Found") + "\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII)); o.write(b); o.flush();
        }
        /** What the camera opens on the phone: one button that opens Qiu. The secret stays after the #, which is never sent. */
        static final String PAGE = "<!doctype html><html lang=he dir=rtl><meta charset=utf-8><meta name=viewport content='width=device-width'><title>קיו</title><style>body{background:#000;color:#eef5f2;font:18px/1.5 sans-serif;margin:0;min-height:100vh;display:grid;place-content:center;text-align:center;padding:24px;box-sizing:border-box}a{display:block;background:#4fd1b5;color:#04211a;text-decoration:none;font-weight:700;padding:16px 28px;border-radius:99px;margin:24px 0}p{color:#9db0a9;margin:0}</style><h1>לחבר את קיו למחשב</h1><p>הכפתור פותח את קיו בטלפון הזה.</p><a id=a>לפתוח בקיו</a><p>לא נפתח? צריך את גרסה 237 ומעלה.</p><script>var k=location.hash.slice(1);if(/^[0-9a-f]{64}$/.test(k))document.getElementById('a').href='qiu://link?h='+location.host+'&k='+k;else document.getElementById('a').textContent='לסרוק שוב את הקוד'</script></html>";
        synchronized void start() throws IOException {
            if (door != null) return; door = new ServerSocket(PORT, 16); ear = new DatagramSocket(PORT); final ServerSocket d = door; final DatagramSocket e = ear;
            run(() -> { while (!d.isClosed()) { Socket s; try { s = d.accept(); } catch (IOException x) { break; } if (!home(s.getInetAddress()) || !room.tryAcquire()) { close(s); continue; } run(() -> { try { s.setSoTimeout(8000); serve(new Pipe(s), true); } catch (Exception ignored) {} finally { close(s); room.release(); } }); } });
            run(() -> { byte[] b = new byte[64]; while (!e.isClosed()) try { DatagramPacket p = new DatagramPacket(b, b.length); e.receive(p); if (p.getLength() == 4 && Arrays.equals(Arrays.copyOf(b, 4), HELLO) && home(p.getAddress())) { byte[] r = utf(new JSONObject().put("qiu", 1).put("name", home.name()).put("join", System.currentTimeMillis() < open).toString()); e.send(new DatagramPacket(r, r.length, p.getSocketAddress())); } } catch (Exception x) { if (e.isClosed()) break; } });
        }
        synchronized void stop() { if (door == null) return; close(door); ear.close(); door = null; }
        private JSONObject find(String id) { JSONArray a = home.phones(); for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optString("id").equals(id)) return a.optJSONObject(i); return null; }
        private void serve(Pipe p, boolean near) throws Exception {
            Socket s = p.s; byte[] m = new byte[4]; p.in.readFully(m); if (!Arrays.equals(m, HELLO)) return; int kind = p.in.readByte(); KeyPair k = pair(); byte[] mine = k.getPublic().getEncoded();
            if (kind == 'Q') { // whoever knows the secret from the picture on the screen
                byte[] t = ticket; if (t == null || System.currentTimeMillis() > till) return; byte[] his = take(p.in, 200); String name = new String(take(p.in, 120), StandardCharsets.UTF_8).replaceAll("[^\\p{L}\\p{N} ._()-]", ""); byte[] na = take(p.in, 16), nb = random(16); if (na.length != 16) return; put(p.out, mine); put(p.out, nb); p.out.flush();
                byte[] both = join(meet(k, his), t), salt = sha(utf("qiu ticket"), his, mine, na, nb); p.keys(both, salt, false); if (!p.json().optString("ok").equals("yes")) return; synchronized (this) { if (ticket != t) return; ticket = null; }
                String id = hex(random(16)); JSONArray l = home.phones(); l.put(new JSONObject().put("id", id).put("key", hex(derive(both, salt, "qiu pair"))).put("name", name).put("ts", System.currentTimeMillis())); home.phones(l); p.send(new JSONObject().put("id", id).put("name", home.name())); home.joined(name); return;
            }
            if (kind == 'P') { if (!near) return;
                if (System.currentTimeMillis() > open) return; open = 0; // one at a time
                byte[] his = take(p.in, 200); String name = new String(take(p.in, 120), StandardCharsets.UTF_8).replaceAll("[^\\p{L}\\p{N} ._()-]", ""); byte[] nb = random(16);
                put(p.out, mine); put(p.out, sha(utf("qiu commit"), mine, his, nb)); p.out.flush(); byte[] na = take(p.in, 16); if (na.length != 16) return; put(p.out, nb); put(p.out, utf(home.name())); p.out.flush();
                byte[] key = derive(meet(k, his), sha(his, mine, na, nb), "qiu pair"); if (!home.same(name, number(his, mine, na, nb))) return;
                p.keys(key, sha(utf("qiu first"), na, nb), false); s.setSoTimeout(120000); if (!p.json().optString("ok").equals("yes")) return; // the phone said yes as well
                String id = hex(random(16)); JSONArray l = home.phones(); l.put(new JSONObject().put("id", id).put("key", hex(key)).put("name", name).put("ts", System.currentTimeMillis())); home.phones(l); p.send(new JSONObject().put("id", id).put("name", home.name())); home.joined(name); return;
            }
            if (kind != 'C') return;
            byte[] id = take(p.in, 16), his = take(p.in, 200), na = take(p.in, 16), nb = random(16); JSONObject phone = find(hex(id)); if (phone == null || na.length != 16) return; put(p.out, mine); put(p.out, nb); p.out.flush();
            p.keys(join(meet(k, his), unhex(phone.getString("key"))), sha(id, his, mine, na, nb), false); JSONObject q = p.json(); home.used(phone.optString("name")); // it could be read, so it is really that phone
            if (q.optString("op").equals("bye")) { JSONArray l = home.phones(), n = new JSONArray(); for (int i = 0; i < l.length(); i++) if (!l.optJSONObject(i).optString("id").equals(hex(id))) n.put(l.opt(i)); home.phones(n); p.send(new JSONObject().put("ok", "yes")); return; }
            if (q.optString("op").equals("ping")) { p.send(new JSONObject().put("ok", "yes").put("name", home.name()).put("web", home.web())); return; }
            JSONObject e; try { e = home.engine(); } catch (Exception x) { p.send(new JSONObject().put("error", String.valueOf(x.getMessage()))); return; }
            if (q.optString("op").equals("engine")) { p.send(e); return; }
            if (!q.optString("op").equals("pipe")) return; s.setSoTimeout(0); carry(p, new Socket(InetAddress.getLoopbackAddress(), e.getInt("port")));
        }
    }
    /** Only addresses of a home network. */
    static boolean home(InetAddress a) { return a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a instanceof Inet6Address && (a.getAddress()[0] & 0xfe) == 0xfc; }
    private static byte[] join(byte[] a, byte[] b) { byte[] r = Arrays.copyOf(a, a.length + b.length); System.arraycopy(b, 0, r, a.length, b.length); return r; }
    static String number(byte[]... all) throws GeneralSecurityException { byte[][] p = new byte[all.length + 1][]; p[0] = utf("qiu number"); System.arraycopy(all, 0, p, 1, all.length); byte[] h = sha(p); long n = 0; for (int i = 0; i < 6; i++) n = n << 8 | h[i] & 255; return String.format(Locale.US, "%06d", n % 1000000); }
    static void run(Runnable r) { Thread t = new Thread(r, "link"); t.setDaemon(true); t.start(); }

    // ---- the phone ----
    /** The computers with Qiu in this network: [{name, host, join}] */
    static JSONArray search(int ms) {
        JSONArray o = new JSONArray(); Set<String> had = new HashSet<>();
        try (DatagramSocket s = new DatagramSocket()) {
            s.setBroadcast(true); List<InetAddress> to = new ArrayList<>(); to.add(InetAddress.getByName("255.255.255.255"));
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) if (n.isUp() && !n.isLoopback()) for (InterfaceAddress a : n.getInterfaceAddresses()) if (a.getBroadcast() != null) to.add(a.getBroadcast());
            long end = System.currentTimeMillis() + ms, ask = 0; byte[] b = new byte[600]; s.setSoTimeout(150);
            while (System.currentTimeMillis() < end) { if (System.currentTimeMillis() - ask > 400) { ask = System.currentTimeMillis(); for (InetAddress a : to) try { s.send(new DatagramPacket(HELLO, 4, a, PORT)); } catch (IOException ignored) {} }
                try { DatagramPacket p = new DatagramPacket(b, b.length); s.receive(p); String h = p.getAddress().getHostAddress(); if (!had.add(h)) continue; JSONObject j = new JSONObject(new String(b, 0, p.getLength(), StandardCharsets.UTF_8)); if (j.optInt("qiu") == 1) o.put(new JSONObject().put("name", Web.cut(j.optString("name"), 60)).put("host", h).put("join", j.optBoolean("join"))); } catch (SocketTimeoutException ignored) {} catch (JSONException ignored) {} }
        } catch (Exception ignored) {}
        return o;
    }
    public interface Ask { /** Shows the number; true when the user says that the computer shows the same one. Waits. */ boolean same(String computer, String number); }
    /** The first meeting. Returns {id, key, name, host}, which is kept on the phone. */
    static JSONObject meet(String host, String me, Ask ask) throws Exception {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, PORT), 3000); if (!home(s.getInetAddress())) throw new IOException("זו לא כתובת ברשת הביתית"); s.setSoTimeout(9000); Pipe p = new Pipe(s); KeyPair k = pair(); byte[] mine = k.getPublic().getEncoded(), na = random(16);
            p.out.write(HELLO); p.out.writeByte('P'); put(p.out, mine); put(p.out, utf(Web.cut(me, 50))); p.out.flush(); byte[] his, seal; try { his = take(p.in, 200); seal = take(p.in, 32); } catch (EOFException e) { throw new IOException("במחשב צריך ללחוץ קודם על \"לחבר טלפון\"."); }
            put(p.out, na); p.out.flush(); byte[] nb = take(p.in, 16); String name = new String(take(p.in, 200), StandardCharsets.UTF_8); if (!MessageDigest.isEqual(seal, sha(utf("qiu commit"), his, mine, nb))) throw new IOException("החיבור לא בטוח, אז עצרתי.");
            byte[] key = derive(meet(k, his), sha(mine, his, na, nb), "qiu pair"); if (!ask.same(name, number(mine, his, na, nb))) throw new IOException("בוטל.");
            p.keys(key, sha(utf("qiu first"), na, nb), true); s.setSoTimeout(125000); p.send(new JSONObject().put("ok", "yes")); JSONObject r; try { r = p.json(); } catch (IOException e) { throw new IOException("במחשב לא אישרו את המספר."); }
            return new JSONObject().put("id", r.getString("id")).put("key", hex(key)).put("name", name).put("host", host);
        }
    }
    /** Joins with what the picture code on the computer says. */
    static JSONObject scan(String host, String secret, String me) throws Exception {
        try (Pipe p = web(host, 8000)) { KeyPair k = pair(); byte[] mine = k.getPublic().getEncoded(), na = random(16); p.out.write(HELLO); p.out.writeByte('Q'); put(p.out, mine); put(p.out, utf(Web.cut(me, 50))); put(p.out, na); p.out.flush();
            byte[] his, nb; try { his = take(p.in, 200); nb = take(p.in, 16); } catch (EOFException e) { throw new IOException("הקוד כבר לא בתוקף. צריך לסרוק קוד חדש מהמחשב."); }
            byte[] both = join(meet(k, his), unhex(secret)), salt = sha(utf("qiu ticket"), mine, his, na, nb); p.keys(both, salt, true); p.send(new JSONObject().put("ok", "yes")); JSONObject r; try { r = p.json(); } catch (IOException e) { throw new IOException("הקוד לא התאים. צריך לסרוק שוב."); }
            return new JSONObject().put("id", r.getString("id")).put("key", hex(derive(both, salt, "qiu pair"))).put("name", r.optString("name")).put("host", "").put("web", host); }
    }
    /** The quickest way that works now: directly at home, else over the web. The answer says which in "via". null when the computer is off. */
    static JSONObject reach(JSONObject pc, int ms) {
        ExecutorService e = Executors.newFixedThreadPool(2, r -> { Thread t = new Thread(r, "link"); t.setDaemon(true); return t; });
        try {
            boolean out = pc.optString("via").equals("web"); CompletionService<JSONObject> c = new ExecutorCompletionService<>(e);
            Future<JSONObject> near = c.submit(() -> { JSONObject t = new JSONObject(pc.toString()).put("via", "home"), r = null; try { if (!t.optString("host").isEmpty()) r = say(t, "ping", 900, 2500); } catch (Exception x) { /* it may have another address now */ }
                if (r == null) { JSONArray l = search(900); for (int i = 0; r == null && i < l.length(); i++) if (l.getJSONObject(i).optString("name").equals(pc.optString("name"))) try { r = say(t.put("host", l.getJSONObject(i).getString("host")), "ping", 900, 2500); } catch (Exception ignored) {} } if (r == null) throw new IOException("not at home"); if (ROAD.matcher(r.optString("web")).matches()) t.put("web", r.getString("web")); return t; });
            c.submit(() -> { if (!out) Thread.sleep(500); JSONObject t = new JSONObject(pc.toString()).put("via", "web"); if (!t.optString("web").isEmpty()) try { say(t, "ping", 4000, 8000); return t; } catch (Exception x) { /* the address may have changed */ } String h = read(pc.getString("key")); if (h.isEmpty() || h.equals(t.optString("web"))) throw new IOException("no web address"); t.put("web", h); say(t, "ping", 5000, 8000); return t; });
            long end = System.currentTimeMillis() + ms; for (int i = 0; i < 2; i++) { Future<JSONObject> f = c.poll(Math.max(1, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS); if (f == null) return null; JSONObject r; try { r = f.get(); } catch (ExecutionException x) { continue; }
                if (r.getString("via").equals("web")) try { return near.get(250, TimeUnit.MILLISECONDS); } catch (Exception ignored) {} return r; } return null;
        } catch (Exception x) { return null; } finally { e.shutdownNow(); }
    }
    static Pipe dial(JSONObject to, int ms) throws Exception {
        boolean far = to.optString("via").equals("web"); Socket s = far ? null : new Socket(); try { Pipe p; if (far) { p = web(to.getString("web"), Math.max(ms, 5000)); s = p.s; } else { s.connect(new InetSocketAddress(to.getString("host"), PORT), ms); if (!home(s.getInetAddress())) throw new IOException("not at home"); s.setSoTimeout(5000); p = new Pipe(s); } KeyPair k = pair(); byte[] mine = k.getPublic().getEncoded(), id = unhex(to.getString("id")), na = random(16);
            p.out.write(HELLO); p.out.writeByte('C'); put(p.out, id); put(p.out, mine); put(p.out, na); p.out.flush(); byte[] his = take(p.in, 200), nb = take(p.in, 16); p.keys(join(meet(k, his), unhex(to.getString("key"))), sha(id, mine, his, na, nb), true); return p; }
        catch (Exception e) { if (s != null) close(s); throw e; }
    }
    static JSONObject say(JSONObject to, String op, int ms, int wait) throws Exception { try (Pipe p = dial(to, ms)) { p.send(new JSONObject().put("op", op)); p.s.setSoTimeout(wait); return p.json(); } }
    /** A door on the phone itself that leads to the engine on the computer. */
    static final class Door implements Closeable {
        final ServerSocket s; volatile JSONObject to; Door(JSONObject t) throws IOException { to = t; s = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1")); run(() -> { while (!s.isClosed()) { Socket c; try { c = s.accept(); } catch (IOException e) { break; } run(() -> { try { Pipe p = dial(to, 2500); p.send(new JSONObject().put("op", "pipe")); p.s.setSoTimeout(0); c.setTcpNoDelay(true); carry(p, c); } catch (Exception e) { Link.close(c); } }); } }); }
        int port() { return s.getLocalPort(); }
        @Override public void close() { Link.close(s); }
    }
}
