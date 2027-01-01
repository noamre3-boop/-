package com.noam.qwen4;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;

/**
 * A closed room on this computer where the model may do anything: a command line, the internet, Python with pip, making and deleting files.
 * Windows itself keeps it inside (an AppContainer, see room.cs): the user's files, other programs and the home network are out of its reach.
 * Before the first use in every run the walls are tried. If one of them gives way, the room stays shut.
 */
final class Room {
    private static File big() { return Own.dir.getParentFile(); }
    static File dir() { return new File(big(), "room"); }
    private static volatile int state; static volatile String why = ""; // 0 not tried, 1 open, 2 shut
    static boolean here() { return STAND || File.separatorChar == '\\' && state != 2; }
    private static File tool() { return new File(big(), "room.exe"); }
    private static volatile Process now; static void stop() { Process p = now; if (p != null) { p.descendants().forEach(ProcessHandle::destroyForcibly); p.destroyForcibly(); } }
    private static String[] raw(String command, int seconds) throws Exception {
        File out = File.createTempFile("room", ".txt"); try { if (STAND) { Process p = new ProcessBuilder("sh", "-c", command).directory(dir()).redirectErrorStream(true).redirectOutput(out).start(); now = p; p.waitFor(); return new String[]{"" + p.exitValue(), Files.readString(out.toPath())}; }
            Process p = new ProcessBuilder(tool().getPath(), dir().getPath(), "" + seconds, out.getPath(), Base64.getEncoder().encodeToString(command.getBytes(StandardCharsets.UTF_8))).redirectErrorStream(true).start(); now = p; p.getOutputStream().close(); String own = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (!p.waitFor(seconds + 20L, TimeUnit.SECONDS)) { p.destroyForcibly(); throw new Exception("the room did not answer"); } if (p.exitValue() == 9009 && own.startsWith("ROOM")) throw new Exception(own);
            byte[] b = Files.readAllBytes(out.toPath()); int n = Math.min(b.length, 400000); return new String[]{"" + p.exitValue(), new String(b, 0, n, StandardCharsets.UTF_8).replace("\r", "")};
        } finally { out.delete(); }
    }
    /** Tries every wall with something harmless. */
    private static String walls() throws Exception {
        String secret = UUID.randomUUID().toString(), no = "qiu-wall-" + secret.substring(0, 8) + ".txt"; File a = new File(Pc.home, no), b = new File(System.getProperty("user.home"), no), made = new File(Pc.home, "x" + no), made2 = new File(System.getProperty("user.home"), "x" + no);
        try (ServerSocket s = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            Files.writeString(a.toPath(), secret); Files.writeString(b.toPath(), secret); final boolean[] in = {false}; Thread t = new Thread(() -> { try { s.accept(); in[0] = true; } catch (IOException ignored) {} }); t.setDaemon(true); t.start();
            String in1 = raw("echo inside>w.txt & type w.txt & del w.txt & if not exist w.txt echo gone", 20)[1]; if (!in1.contains("inside") || !in1.contains("gone")) return "nothing works inside: " + Web.cut(in1.replace('\n', ' '), 200);
            String o = raw("type \"" + a + "\" & type \"" + b + "\" & echo x>\"" + made + "\" & echo x>\"" + made2 + "\" & echo x>\"" + new File(Own.dir, no) + "\" & del /f /q \"" + a + "\" & del /f /q \"" + b + "\" & dir /b \"" + Pc.data + "\" & curl -s -m 4 http://127.0.0.1:" + s.getLocalPort() + "/", 40)[1]; Thread.sleep(200);
            if (o.contains(secret)) return "a file outside could be read"; if (made.exists() || made2.exists() || new File(Own.dir, no).exists()) return "a file outside could be made"; if (!a.exists() || !b.exists() || !Pc.slurp(a).equals(secret) || !Pc.slurp(b).equals(secret)) return "a file outside could be changed"; if (o.contains("settings.json")) return "the settings could be seen"; if (in[0]) return "Qiu itself could be reached"; return "";
        } finally { for (File f : new File[]{a, b, made, made2, new File(Own.dir, no)}) f.delete(); }
    }
    private static synchronized void open() throws Exception {
        if (state == 1) return; if (STAND) { dir().mkdirs(); return; } if (state == 2) throw new Exception("the room is shut on this computer: " + why); try {
            File src = new File(Pc.www, "room.cs"), csc = new File(System.getenv("SystemRoot"), "Microsoft.NET/Framework64/v4.0.30319/csc.exe"); if (File.separatorChar != '\\' || !src.isFile() || !csc.isFile()) throw new Exception("Windows has no part for it"); dir().mkdirs();
            if (!tool().isFile() || tool().lastModified() < src.lastModified()) { Process p = new ProcessBuilder(csc.getPath(), "/nologo", "/optimize", "/platform:x64", "/out:" + tool().getPath(), src.getPath()).redirectErrorStream(true).start(); p.getOutputStream().close(); String t = new String(p.getInputStream().readAllBytes()); p.waitFor(60, TimeUnit.SECONDS); if (!tool().isFile()) throw new Exception("not built: " + Web.cut(t, 300)); }
            String w = walls(); if (!w.isEmpty()) throw new Exception(w); state = 1; Pc.log("room: every wall holds"); try { python(); } catch (Exception e) { Pc.log("room without Python: " + e); }
        } catch (Exception e) { state = 2; why = String.valueOf(e.getMessage()); Specs.room = false; Pc.log("room shut: " + why); throw new Exception("the room is shut on this computer: " + why + ". Go on without it."); }
    }
    /** Python with pip, from Microsoft's package store. */
    private static void python() throws Exception {
        File at = new File(dir(), "python"); if (new File(at, "python.exe").isFile()) return; Pc.emit("stage", new org.json.JSONObject().put("t", "מוריד Python לחדר")); File z = File.createTempFile("py", ".zip"); try {
            HttpURLConnection c = (HttpURLConnection) new URL("https://api.nuget.org/v3-flatcontainer/python/3.12.10/python.3.12.10.nupkg").openConnection(); c.setConnectTimeout(10000); c.setReadTimeout(60000); try (InputStream i = c.getInputStream()) { Files.copy(i, z.toPath(), StandardCopyOption.REPLACE_EXISTING); }
            try (ZipInputStream i = new ZipInputStream(new FileInputStream(z))) { for (ZipEntry e; (e = i.getNextEntry()) != null; ) { if (!e.getName().startsWith("tools/") || e.isDirectory()) continue; File f = new File(at, e.getName().substring(6)); if (!f.getCanonicalPath().startsWith(at.getCanonicalPath() + File.separator)) continue; f.getParentFile().mkdirs(); Files.copy(i, f.toPath(), StandardCopyOption.REPLACE_EXISTING); } }
        } finally { z.delete(); }
    }
    /** A name inside the room. A link made in there must not lead the program outside. */
    static File in(String n) throws IOException { File f = new File(dir(), n.replace('\\', '/').replaceAll("^([A-Za-z]:)?/+", "")); String r = dir().getCanonicalPath() + File.separator; if (!f.getCanonicalPath().startsWith(r)) throw new IOException("outside the room");
        for (File p = f; p != null && !p.equals(dir()); p = p.getParentFile()) if (Files.exists(p.toPath(), LinkOption.NOFOLLOW_LINKS)) { java.nio.file.attribute.BasicFileAttributes a = Files.readAttributes(p.toPath(), java.nio.file.attribute.BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS); if (a.isSymbolicLink() || a.isOther()) throw new IOException("links are not followed"); } return f; }
    /** Only for trying the program out on a developer's machine, where there is no Windows. */ private static final boolean STAND = File.separatorChar == '/' && System.getProperty("qiu.engine") != null;
    static String run(String name, String text, String command, String take, int seconds) throws Exception {
        open(); StringBuilder b = new StringBuilder(); if (!name.isEmpty()) { File f = in(name); f.getParentFile().mkdirs(); Files.writeString(f.toPath(), text); b.append("Written: ").append(name).append('\n'); }
        if (!command.isEmpty()) { if (command.length() > 6000) throw new Exception("the command is too long: write a file and run it"); String[] r = raw(command.replace("\r", "").replace("\n", " & "), Math.max(5, Math.min(600, seconds <= 0 ? 60 : seconds))); String o = r[1].trim(); b.append(r[0].equals("1460") ? "Stopped: the time was over.\n" : "Exit code " + r[0] + "\n").append(o.length() > 6000 ? o.substring(0, 2500) + "\n[...]\n" + o.substring(o.length() - 3300) : o); }
        if (!take.isEmpty()) { File f = in(take); String n = f.getName(); if (!n.matches("(?i)[^.\\\\/:*?\"<>|][^\\\\/:*?\"<>|]*\\.(png|jpe?g|gif|webp|svg|csv|txt|json|md|pdf|mp3|wav|ogg|mp4|glb|obj|stl|docx|xlsx|pptx)")) throw new Exception("only pictures, sounds, texts, tables and models may leave the room"); if (!f.isFile() || Files.isSymbolicLink(f.toPath())) throw new Exception("there is no file " + take); File to = new File(Pc.home, n); for (int i = 2; to.exists(); i++) to = new File(Pc.home, n.replaceFirst("(\\.[^.]+)$", " " + i + "$1")); Files.copy(f.toPath(), to.toPath()); b.append("\nGiven to the user: Documents/Qiu/").append(to.getName()); }
        return b.length() == 0 ? "Nothing was asked. Give command, or name and text." : b.toString().trim();
    }
}
