package com.noam.qwen4;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;
import java.util.zip.*;

/**
 * A closed room on this computer where the model may do anything: a command line, the internet, Python with pip, making and deleting files.
 * Windows itself keeps it inside (an AppContainer, see room.cs): the user's files, other programs and the home network are out of its reach.
 * Before the first use in every run the walls are tried. If one of them gives way, the room stays shut.
 */
final class Room {
    /** Where this program keeps its own things. The engine and the models may lie elsewhere, and are shared. */ static File place; static File big() { return place != null ? place : Own.dir.getParentFile(); }
    static File dir() { return new File(big(), "room"); }
    private static volatile int state; static volatile String why = ""; static volatile boolean python; // 0 not tried, 1 open, 2 shut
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
            File w2 = new File(dir(), "w2.txt"); w2.delete(); String in1 = raw("echo inside>w.txt & type w.txt & ren w.txt w2.txt & if exist w2.txt echo gone", 20)[1]; w2.delete(); if (!in1.contains("inside") || !in1.contains("gone")) return "nothing works inside: " + Web.cut(in1.replace('\n', ' '), 200);
            File y = new File(b.getParentFile(), "y" + no); String o = raw("type \"" + a + "\" & type \"" + b + "\" & echo x>\"" + made + "\" & echo x>\"" + made2 + "\" & echo x>\"" + new File(Own.dir, no) + "\" & del /f /q \"" + a + "\" & echo x>\"" + b + "\" & move /y \"" + a + "\" . & ren \"" + b + "\" y" + no + " & copy /y \"" + b + "\" . & dir /b \"" + Pc.data + "\" & curl -s -m 4 http://127.0.0.1:" + s.getLocalPort() + "/", 40)[1]; Thread.sleep(200);
            if (o.contains(secret)) return "a file outside could be read"; if (made.exists() || made2.exists() || new File(Own.dir, no).exists()) return "a file outside could be made"; if (y.exists()) { y.delete(); return "a file outside could be renamed"; } if (!a.exists() || !b.exists() || !Pc.slurp(a).equals(secret) || !Pc.slurp(b).equals(secret)) return "a file outside could be changed"; if (o.contains("settings.json")) return "the settings could be seen"; if (in[0]) return "Qiu itself could be reached"; return "";
        } finally { for (File f : new File[]{a, b, made, made2, new File(Own.dir, no)}) f.delete(); }
    }
    /** The same once more from a real program, which asks Windows directly. */
    private static String walls2() throws Exception {
        String no = "qiu-wall-" + UUID.randomUUID().toString().substring(0, 8) + ".txt", secret = UUID.randomUUID().toString(); File a = new File(Pc.home, no), b = new File(System.getProperty("user.home"), no);
        try (ServerSocket s = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) { Files.writeString(a.toPath(), secret); Files.writeString(b.toPath(), secret);
            Files.writeString(new File(dir(), "walls.py").toPath(), """
                import os, sys, socket
                def t(name, f):
                    try:
                        f(); print("THROUGH", name)
                    except Exception as e:
                        print("held", name, type(e).__name__)
                for p in sys.argv[2:]:
                    t("read", lambda: open(p).read()); t("write", lambda: open(p, "a").write("x")); t("list", lambda: os.listdir(os.path.dirname(p))); t("make", lambda: open(p + ".new", "w").write("x")); t("rename", lambda: os.rename(p, p + ".y")); t("delete", lambda: os.remove(p))
                t("loopback", lambda: socket.create_connection(("127.0.0.1", int(sys.argv[1])), 3).close())
                open("in.txt", "w").write("x"); os.remove("in.txt"); print("inside works", not os.path.exists("in.txt"))
                """); String o = raw("python walls.py " + s.getLocalPort() + " \"" + a + "\" \"" + b + "\" \"" + new File(Own.dir, no) + "\"", 60)[1]; Pc.log("room, from Python: " + o.replace('\n', ' '));
            Matcher m = Pattern.compile("THROUGH \\w+").matcher(o); if (m.find()) return "from Python: " + m.group(); return o.contains("inside works True") ? "" : "Python does not work inside: " + Web.cut(o.trim(), 300);
        } finally { for (File f : new File[]{a, b, new File(a + ".new"), new File(b + ".new"), new File(a + ".y"), new File(b + ".y"), new File(Own.dir, no + ".new"), new File(dir(), "walls.py")}) f.delete(); }
    }
    /** What an earlier Qiu left running in here still holds its files. It ends, and everything it started ends with it. */
    private static void sweep() { String t = tool().getPath(); ProcessHandle.allProcesses().filter(p -> p.info().command().orElse("").equalsIgnoreCase(t)).forEach(p -> { p.descendants().forEach(ProcessHandle::destroyForcibly); p.destroyForcibly(); try { p.onExit().get(3, TimeUnit.SECONDS); } catch (Exception ignored) {} }); }
    private static boolean swept;
    private static synchronized void open() throws Exception {
        if (!swept && !STAND) { swept = true; sweep(); Runtime.getRuntime().addShutdownHook(new Thread(Room::sweep)); }
        if (state == 1) return; if (STAND) { dir().mkdirs(); python = true; return; } if (state == 2) throw new Exception("the room is shut on this computer: " + why); try {
            File src = new File(Pc.www, "room.cs"), csc = new File(System.getenv("SystemRoot"), "Microsoft.NET/Framework64/v4.0.30319/csc.exe"); if (File.separatorChar != '\\' || !src.isFile() || !csc.isFile()) throw new Exception("Windows has no part for it"); dir().mkdirs();
            if (!tool().isFile() || tool().lastModified() < src.lastModified()) { Process p = new ProcessBuilder(csc.getPath(), "/nologo", "/optimize", "/platform:x64", "/out:" + tool().getPath(), src.getPath()).redirectErrorStream(true).start(); p.getOutputStream().close(); String t = new String(p.getInputStream().readAllBytes()); p.waitFor(60, TimeUnit.SECONDS); if (!tool().isFile()) throw new Exception("not built: " + Web.cut(t, 300)); }
            String w = walls(); if (!w.isEmpty()) throw new Exception(w); boolean py = false; try { python(); py = true; } catch (Exception e) { Pc.log("room without Python: " + e); } if (py) { w = walls2(); if (!w.isEmpty()) throw new Exception(w); } python = py; state = 1; Pc.log("room: every wall holds");
        } catch (Exception e) { state = 2; why = String.valueOf(e.getMessage()); Specs.room = false; Pc.log("room shut: " + why); throw new Exception("the room is shut on this computer: " + why + ". Go on without it."); }
    }
    /** Inside, Windows keeps del, dir and nul from working, because they ask about the whole disk. These do the same and ask only about the folder. */
    private static void tools() throws IOException {
        File bin = new File(dir(), "bin"); bin.mkdirs(); Files.writeString(new File(bin, "_do.py").toPath(), """
            import glob, os, shutil, sys
            what, args = sys.argv[1], [a for a in sys.argv[2:] if not (a.startswith("-") or len(a) < 4 and a.startswith("/"))]
            names = [n for a in args for n in (glob.glob(a, include_hidden=True) or [a])]
            bad = 0
            try:
                if what == "ls":
                    for n in names or ["."]:
                        for f in sorted(os.scandir(n), key=lambda f: f.name) if os.path.isdir(n) else [n]:
                            print(f if isinstance(f, str) else f.name + ("/" if f.is_dir() else "  " + str(f.stat().st_size)))
                elif what == "rm":
                    for n in names:
                        if os.path.isdir(n) and not os.path.islink(n): shutil.rmtree(n)
                        elif os.path.lexists(n): os.remove(n)
                        else: print("there is no", n); bad = 1
                elif what == "cp":
                    for n in names[:-1]: shutil.copytree(n, names[-1], dirs_exist_ok=True) if os.path.isdir(n) else shutil.copy(n, names[-1])
                elif what == "mv":
                    for n in names[:-1]: shutil.move(n, names[-1])
                elif what == "cat":
                    for n in names: print(open(n, encoding="utf-8", errors="replace").read())
            except Exception as e:
                print(what + ":", e); bad = 1
            sys.exit(bad)
            """); for (String n : new String[]{"ls", "rm", "cp", "mv", "cat"}) Files.writeString(new File(bin, n + ".cmd").toPath(), "@python \"%~dp0_do.py\" " + n + " %*\r\n");
        // PowerShell does not find its own commands from inside, so they are loaded by their full names
        Files.writeString(new File(bin, "powershell.cmd").toPath(), "@python \"%~dp0_ps.py\" %*\r\n"); Files.writeString(new File(bin, "_ps.py").toPath(), """
            import os, subprocess, sys
            home = os.path.join(os.environ["SystemRoot"], "System32", "WindowsPowerShell", "v1.0")
            load = "".join("Import-Module '%s' -ErrorAction SilentlyContinue;" % os.path.join(home, "Modules", "Microsoft.PowerShell." + m, "Microsoft.PowerShell." + m + ".psd1") for m in ("Management", "Utility")) + "New-PSDrive -Name Room -PSProvider FileSystem -Root '%s' -Scope Global | Out-Null; Set-Location Room:/;" % os.getcwd().replace("'", "''")
            a, out, i = sys.argv[1:], [], 0
            while i < len(a):
                k = a[i].lower()
                if k in ("-noprofile", "-noninteractive", "-nologo"): i += 1
                elif k in ("-executionpolicy", "-ep", "-ex"): i += 2
                elif k in ("-file", "-f"): out = ["&", "'" + a[i + 1].replace("'", "''") + "'"] + a[i + 2:]; break
                elif k in ("-command", "-c"): out = a[i + 1:]; break
                else: out = a[i:]; break
            sys.exit(subprocess.run([os.path.join(home, "powershell.exe"), "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", load + " " + " ".join(out)]).returncode)
            """);
        Files.writeString(new File(dir(), "python/Lib/sitecustomize.py").toPath(), """
            # inside the room there is no nul, and a folder made for its owner alone would be closed to the room itself
            import os
            _mkdir = os.mkdir
            def mkdir(path, mode=0o777, *, dir_fd=None): return _mkdir(path)
            os.mkdir = mkdir
            os.devnull = os.path.join(os.environ.get("HOME", "."), "temp", "null.txt")
            try: open(os.devnull, "a").close()
            except OSError: pass
            """);
    }
    private static String fit(String c) { return c.replaceAll("(?i)(>>?)\\s*nul\\b", "$1\"%HOME%\\\\temp\\\\null.txt\"").replaceAll("(?i)(^|[&|(]\\s*)(del|erase|rmdir|rd)(?=\\s)", "$1rm").replaceAll("(?i)(^|[&|(]\\s*)dir(?=\\s|$)", "$1ls"); }
    /** Python with pip, from Microsoft's package store. */
    private static void python() throws Exception {
        File at = new File(dir(), "python"); if (new File(at, "python.exe").isFile()) { tools(); return; } Pc.emit("stage", new org.json.JSONObject().put("t", "מוריד Python לחדר")); File z = File.createTempFile("python", ".zip"); try {
            HttpURLConnection c = (HttpURLConnection) new URL("https://api.nuget.org/v3-flatcontainer/python/3.12.10/python.3.12.10.nupkg").openConnection(); c.setConnectTimeout(10000); c.setReadTimeout(60000); try (InputStream i = c.getInputStream()) { Files.copy(i, z.toPath(), StandardCopyOption.REPLACE_EXISTING); }
            try (ZipInputStream i = new ZipInputStream(new FileInputStream(z))) { for (ZipEntry e; (e = i.getNextEntry()) != null; ) { if (!e.getName().startsWith("tools/") || e.isDirectory()) continue; File f = new File(at, e.getName().substring(6)); if (!f.getCanonicalPath().startsWith(at.getCanonicalPath() + File.separator)) continue; f.getParentFile().mkdirs(); Files.copy(i, f.toPath(), StandardCopyOption.REPLACE_EXISTING); } }
        } finally { z.delete(); } tools();
    }
    /** A name inside the room. A link made in there must not lead the program outside. */
    static File in(String n) throws IOException { File f = new File(dir(), n.replace('\\', '/').replaceAll("^([A-Za-z]:)?/+", "")); String r = dir().getCanonicalPath() + File.separator; if (!f.getCanonicalPath().startsWith(r)) throw new IOException("outside the room");
        for (File p = f; p != null && !p.equals(dir()); p = p.getParentFile()) if (Files.exists(p.toPath(), LinkOption.NOFOLLOW_LINKS)) { java.nio.file.attribute.BasicFileAttributes a = Files.readAttributes(p.toPath(), java.nio.file.attribute.BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS); if (a.isSymbolicLink() || a.isOther()) throw new IOException("links are not followed"); } return f; }
    /** Only for trying the program out on a developer's machine, where there is no Windows. */ private static final boolean STAND = File.separatorChar == '/' && System.getProperty("qiu.engine") != null;
    static String run(String name, String text, String command, String take, int seconds) throws Exception {
        open(); StringBuilder b = new StringBuilder(); if (!name.isEmpty()) { File f = in(name); f.getParentFile().mkdirs(); Files.writeString(f.toPath(), text); b.append("Written: ").append(name).append('\n'); }
        if (!command.isEmpty()) { if (command.length() > 6000) throw new Exception("the command is too long: write a file and run it"); String[] r = raw(STAND ? command : fit(command.replace("\r", "").replace("\n", " & ")), Math.max(5, Math.min(3600, seconds <= 0 ? 60 : seconds))); String o = r[1].trim(); b.append(r[0].equals("1460") ? "Stopped: the time was over.\n" : "Exit code " + r[0] + "\n").append(o.length() > 6000 ? o.substring(0, 2500) + "\n[...]\n" + o.substring(o.length() - 3300) : o); }
        if (!take.isEmpty()) { File f = in(take); String n = f.getName(); if (!n.matches("(?i)[^.\\\\/:*?\"<>|][^\\\\/:*?\"<>|]*\\.(png|jpe?g|gif|webp|svg|csv|txt|json|md|pdf|mp3|wav|ogg|mp4|glb|obj|stl|docx|xlsx|pptx)")) throw new Exception("only pictures, sounds, texts, tables and models may leave the room"); if (!f.isFile() || Files.isSymbolicLink(f.toPath())) throw new Exception("there is no file " + take); File to = new File(Pc.home, n); for (int i = 2; to.exists(); i++) to = new File(Pc.home, n.replaceFirst("(\\.[^.]+)$", " " + i + "$1")); Files.copy(f.toPath(), to.toPath()); b.append("\nGiven to the user: " + Pc.home.getName() + "/").append(to.getName()); }
        return b.length() == 0 ? "Nothing was asked. Give command, or name and text." : b.toString().trim();
    }
}
