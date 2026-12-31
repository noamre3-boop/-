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
 * everywhere else through Road. Whoever carries the bytes there cannot read them: the encryption here goes from the phone to the computer.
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
        Pipe(Socket s) throws IOException { this.s = s; s.setTcpNoDelay(true); in = new DataInputStream(new BufferedInputStream(s.getInputStream(), MAX)); out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream(), MAX)); }
        void keys(byte[] secret, byte[] salt, boolean phone) throws GeneralSecurityException { byte[] a = derive(secret, salt, "qiu phone to computer"), b = derive(secret, salt, "qiu computer to phone"); tx = new SecretKeySpec(phone ? a : b, "AES"); rx = new SecretKeySpec(phone ? b : a, "AES"); }
        private static Cipher cipher(int mode, SecretKeySpec k, long n) throws GeneralSecurityException { byte[] iv = new byte[12]; for (int i = 0; i < 8; i++) iv[11 - i] = (byte) (n >>> 8 * i); Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(mode, k, new GCMParameterSpec(128, iv)); return c; }
        synchronized void send(byte[] b, int n) throws IOException { try { byte[] e = cipher(Cipher.ENCRYPT_MODE, tx, nt++).doFinal(b, 0, n); out.writeInt(e.length); out.write(e); out.flush(); } catch (GeneralSecurityException e) { throw new IOException(e); } }
        void send(JSONObject o) throws IOException { byte[] b = utf(o.toString()); send(b, b.length); }
        /** null when the other side closed. */
        byte[] next() throws IOException { int n; try { n = in.readInt(); } catch (EOFException e) { return null; } if (n < 16 || n > MAX + 16) throw new IOException("bad piece"); byte[] b = new byte[n]; in.readFully(b); try { return cipher(Cipher.DECRYPT_MODE, rx, nr++).doFinal(b); } catch (GeneralSecurityException e) { throw new IOException("the keys do not fit"); } }
        JSONObject json() throws IOException { byte[] b = next(); if (b == null) throw new IOException("closed"); try { return new JSONObject(new String(b, StandardCharsets.UTF_8)); } catch (JSONException e) { throw new IOException(e); } }
        @Override public void close() { try { s.close(); } catch (IOException ignored) {} }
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
        /** Changes to the larger model that builds games, and back. */ default JSONObject build(boolean on) throws Exception { return engine(); }
        /** The window of Qiu on the computer, for a paired phone: {ui, pages, key}. */ default JSONObject window() throws Exception { throw new Exception("no window"); }
        void used(String phone);
        /** A phone has just joined. */ void joined(String phone);
        /** The public key that leads to this computer from anywhere, or "". */ String web();
    }
    public static final class Computer {
        final Home home; private ServerSocket door; private DatagramSocket ear; /** Until when a new phone may ask to join. */ volatile long open; private final Semaphore room = new Semaphore(24);
        /** The secret in the picture code on the screen, for one phone and a few minutes. */ volatile byte[] ticket; volatile long till; private ServerSocket back;
        Computer(Home h) { home = h; }
        /** Listens only to this computer itself; Road leads here. Returns the port. */
        synchronized int web() throws IOException {
            if (back != null) return back.getLocalPort(); back = new ServerSocket(0, 32, InetAddress.getByName("127.0.0.1")); final ServerSocket d = back;
            run(() -> { while (!d.isClosed()) { Socket s; try { s = d.accept(); } catch (IOException x) { break; } if (!room.tryAcquire()) { close(s); continue; } run(() -> { try { s.setSoTimeout(12000); serve(new Pipe(s), false); } catch (Exception ignored) {} finally { close(s); room.release(); } }); } }); return d.getLocalPort();
        }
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
            if (q.optString("op").equals("window")) { JSONObject v; try { v = home.window(); } catch (Exception x) { v = new JSONObject().put("error", String.valueOf(x.getMessage())); } p.send(v); return; }
            if (q.optString("op").equals("pipe") && q.optString("to").matches("ui|pages")) { int at = home.window().getInt(q.getString("to")); s.setSoTimeout(0); carry(p, new Socket(InetAddress.getLoopbackAddress(), at)); return; }
            JSONObject e; String op = q.optString("op"); try { e = op.equals("build") ? home.build(true) : op.equals("talk") ? home.build(false) : home.engine(); } catch (Exception x) { p.send(new JSONObject().put("error", String.valueOf(x.getMessage()))); return; }
            if (op.matches("engine|build|talk")) { p.send(e); return; }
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
    /** The phone's end of the way that works from anywhere. */ static final Road road = new Road();
    /** Joins with what the picture code on the computer says. */
    static JSONObject scan(String id, String secret, String me) throws Exception {
        try (Pipe p = new Pipe(road.dial(id, 3000))) { p.s.setSoTimeout(20000); KeyPair k = pair(); byte[] mine = k.getPublic().getEncoded(), na = random(16); p.out.write(HELLO); p.out.writeByte('Q'); put(p.out, mine); put(p.out, utf(Web.cut(me, 50))); put(p.out, na); p.out.flush();
            byte[] his, nb; try { his = take(p.in, 200); nb = take(p.in, 16); } catch (EOFException e) { throw new IOException(road.error.isEmpty() ? "הקוד כבר לא בתוקף. צריך לסרוק קוד חדש מהמחשב." : "לא הגעתי למחשב. לבדוק שהוא דלוק, שקיו פתוח בו ושיש לו אינטרנט."); }
            byte[] both = join(meet(k, his), unhex(secret)), salt = sha(utf("qiu ticket"), mine, his, na, nb); p.keys(both, salt, true); p.send(new JSONObject().put("ok", "yes")); JSONObject r; try { r = p.json(); } catch (IOException e) { throw new IOException("הקוד לא התאים. צריך לסרוק שוב."); }
            return new JSONObject().put("id", r.getString("id")).put("key", hex(derive(both, salt, "qiu pair"))).put("name", r.optString("name")).put("host", "").put("web", id); }
    }
    /** The quickest way that works now: directly at home, else over the web. The answer says which in "via". null when the computer is off. */
    static JSONObject reach(JSONObject pc, int ms) {
        ExecutorService e = Executors.newFixedThreadPool(2, r -> { Thread t = new Thread(r, "link"); t.setDaemon(true); return t; });
        try {
            boolean out = pc.optString("via").equals("web"); CompletionService<JSONObject> c = new ExecutorCompletionService<>(e);
            Future<JSONObject> near = c.submit(() -> { JSONObject t = new JSONObject(pc.toString()).put("via", "home"), r = null; try { if (!t.optString("host").isEmpty()) r = say(t, "ping", 900, 2500); } catch (Exception x) { /* it may have another address now */ }
                if (r == null) { JSONArray l = search(900); for (int i = 0; r == null && i < l.length(); i++) if (l.getJSONObject(i).optString("name").equals(pc.optString("name"))) try { r = say(t.put("host", l.getJSONObject(i).getString("host")), "ping", 900, 2500); } catch (Exception ignored) {} } if (r == null) throw new IOException("not at home"); if (Road.ID.matcher(r.optString("web")).matches()) t.put("web", r.getString("web")); return t; });
            c.submit(() -> { if (!out) Thread.sleep(500); JSONObject t = new JSONObject(pc.toString()).put("via", "web"); if (t.optString("web").isEmpty()) throw new IOException("no way yet"); try { say(t, "ping", 3000, 6000); } catch (Exception x) { road.tell("again"); say(t, "ping", 3000, 8000); } return t; });
            long end = System.currentTimeMillis() + ms; for (int i = 0; i < 2; i++) { Future<JSONObject> f = c.poll(Math.max(1, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS); if (f == null) return null; JSONObject r; try { r = f.get(); } catch (ExecutionException x) { continue; }
                if (r.getString("via").equals("web")) try { return near.get(250, TimeUnit.MILLISECONDS); } catch (Exception ignored) {} return r; } return null;
        } catch (Exception x) { return null; } finally { e.shutdownNow(); }
    }
    static Pipe dial(JSONObject to, int ms) throws Exception {
        boolean far = to.optString("via").equals("web"); Socket s = far ? road.dial(to.getString("web"), 3000) : new Socket(); try { Pipe p; if (far) { s.setSoTimeout(14000); p = new Pipe(s); } else { s.connect(new InetSocketAddress(to.getString("host"), PORT), ms); if (!home(s.getInetAddress())) throw new IOException("not at home"); s.setSoTimeout(5000); p = new Pipe(s); } KeyPair k = pair(); byte[] mine = k.getPublic().getEncoded(), id = unhex(to.getString("id")), na = random(16);
            p.out.write(HELLO); p.out.writeByte('C'); put(p.out, id); put(p.out, mine); put(p.out, na); p.out.flush(); byte[] his = take(p.in, 200), nb = take(p.in, 16); p.keys(join(meet(k, his), unhex(to.getString("key"))), sha(id, mine, his, na, nb), true); return p; }
        catch (Exception e) { if (s != null) close(s); throw e; }
    }
    static JSONObject say(JSONObject to, String op, int ms, int wait) throws Exception { try (Pipe p = dial(to, ms)) { p.send(new JSONObject().put("op", op)); p.s.setSoTimeout(wait); return p.json(); } }
    /** A door on the phone itself that leads to the engine on the computer. */
    static final class Door implements Closeable {
        final ServerSocket s; volatile JSONObject to; Door(JSONObject t) throws IOException { this(t, 0, ""); }
        /** at: the same port as on the computer, so that every address in its window is right on the phone too. */
        private Pipe spare; private long spareAt; private boolean making;
        /** Making a connection takes a few trips over the network, so one for the window always stands ready. */
        private Pipe open(String what) throws Exception { Pipe p = dial(to, 2500); p.send(new JSONObject().put("op", "pipe").put("to", what)); p.s.setSoTimeout(0); return p; }
        private Pipe take(String what) throws Exception { Pipe p; synchronized (this) { p = spare; spare = null; if (p != null && System.currentTimeMillis() - spareAt > 22000) { p.close(); p = null; } } if (!what.isEmpty()) ready(what); return p != null ? p : open(what); }
        void ready(String what) { synchronized (this) { if (making || s.isClosed() || spare != null && System.currentTimeMillis() - spareAt < 15000) return; making = true; } run(() -> { Pipe p = null; try { p = open(what); } catch (Exception ignored) {} synchronized (this) { making = false; if (spare != null) spare.close(); spare = p; spareAt = System.currentTimeMillis(); if (s.isClosed() && p != null) { p.close(); spare = null; } } }); }
        Door(JSONObject t, int at, String what) throws IOException { to = t; s = new ServerSocket(at, 32, InetAddress.getByName("127.0.0.1")); run(() -> { while (!s.isClosed()) { Socket c; try { c = s.accept(); } catch (IOException e) { break; } run(() -> { try { Pipe p = take(what); c.setTcpNoDelay(true); carry(p, c); } catch (Exception e) { Link.close(c); } }); } }); }
        int port() { return s.getLocalPort(); }
        @Override public void close() { Link.close(s); synchronized (this) { if (spare != null) spare.close(); spare = null; } }
    }
}
