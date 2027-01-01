package com.noam.qwen4;

import java.io.*;
import java.nio.file.*;

/** The closed room on a real Windows: its walls, Python, the internet and the bare chatbot. */
public class RoomTry {
    static int bad; static void say(String t, boolean ok, String more) { if (!ok) bad++; System.out.println((ok ? "ok   " : "BAD  ") + t + (more.isEmpty() ? "" : "\n" + more.indent(6))); }
    static void run(String t, String c, String want) { try { String o = Room.run("", "", c, "", 240); say(t, o.contains(want), o); } catch (Exception e) { say(t, false, String.valueOf(e)); } }
    public static void main(String[] a) throws Exception {
        File at = new File(a[0]).getCanonicalFile(); Pc.data = new File(at, "data"); Pc.home = new File(at, "home"); Pc.www = new File(a[1]).getCanonicalFile(); Own.dir = new File(at, "qiu/engine"); Pc.chat = new org.json.JSONObject().put("id", "x"); for (File f : new File[]{Pc.data, Pc.home, Own.dir}) f.mkdirs();
        run("the room opens and every wall holds", "echo hello", "hello"); if (bad > 0) { System.out.println("why: " + Room.why); System.exit(1); }
        run("Python", "python -c \"import sys,tempfile;print(sys.version);print(tempfile.gettempdir());print('שלום')\"", "שלום");
        run("a page from the internet", "python -c \"import urllib.request as u;print(len(u.urlopen('https://example.com').read())>200)\"", "True");
        run("pip", "python -m pip install --quiet cowsay && python -c \"import cowsay;print('got it')\"", "got it");
        run("a program of his starts a program", "python -c \"import subprocess,sys;print(subprocess.run([sys.executable,'-c','print(6*7)'],capture_output=True,text=True).stdout)\"", "42");
        run("git of his own folder", "mkdir x & cd x & echo hi>a.txt & type a.txt & cd .. & rmdir /s /q x & if not exist x echo cleaned", "cleaned");
        run("a link that leads out is made or refused", "mklink /J out \"" + Pc.home + "\" & dir /b out & echo end", "end"); try { Room.in("out/x.txt"); say("it is not followed", !Files.exists(Room.dir().toPath().resolve("out"), LinkOption.NOFOLLOW_LINKS), ""); } catch (IOException e) { say("it is not followed", true, e.getMessage()); }
        Free.prepare(); Files.createDirectories(Room.in("free/memory").toPath()); Free.copy(Free.version().toPath(), new File(Room.dir(), "free").toPath(), "free", ""); run("the harness passes its own tests", "cd free && python -B tests/all.py", "Exit code 0");
        String o = Env.probe("hello"); say("the harness asks the model and hears back", o.contains("RuntimeError"), o); // there is no model on this machine, so what comes back is an error, through the same way
        Files.writeString(Room.in("free/agent.py").toPath(), "import sys,os\nf=sys.argv[1]\nopen(os.path.join(f,'answer.txt'),'w',encoding='utf-8').write('התשובה '+open(os.path.join(f,'task.txt'),encoding='utf-8').read())\n"); o = Env.probe("שאלה"); say("an answer in Hebrew", o.contains("התשובה שאלה"), o);
        run("dir, del and nul, as he is used to", "echo 1>k.txt & echo 2>nul & dir & del /q k.txt & if not exist k.txt echo deleted", "deleted"); run("a program thrown to nul", "python -c \"import subprocess,sys;print(subprocess.run([sys.executable,'-c','1'],stdout=subprocess.DEVNULL,stdin=subprocess.DEVNULL).returncode)\"", "0"); run("a larger package", "python -m pip install --quiet numpy pillow && python -c \"import numpy,PIL;print(numpy.arange(5).sum())\"", "10");
        run("PowerShell", "powershell -NoProfile -Command \"1+41; Get-ChildItem -Name; ('ab'+'cd') | Out-File p.txt; Get-Content p.txt; 'end'; rm.cmd p.txt\"", "abcd\nend");
        o = Free.compiles(); say("a good program passes", o.isEmpty(), o); Files.writeString(Room.in("free/bad.py").toPath(), "def main(:\n"); o = Free.compiles(); say("a broken one is named", o.contains("bad.py"), o); Files.delete(Room.in("free/bad.py").toPath());
        o = Free.look(""); say("his files can be seen", o.contains("agent.py"), o); run("copy and type, as he does it", "cd free & copy /Y agent.py two.py & type two.py & rm two.py", "answer.txt");
        Thread th = new Thread(() -> { try { Room.run("", "", "python -c \"import time;f=open('held.txt','w');time.sleep(120)\"", "", 150); } catch (Exception ignored) {} }); th.setDaemon(true); th.start(); Thread.sleep(4000); var sw = Room.class.getDeclaredMethod("sweep"); sw.setAccessible(true); sw.invoke(null); Thread.sleep(500); say("what was left behind lets go of its files", new File(Room.dir(), "held.txt").delete(), "");
        long t = System.nanoTime(); Room.run("", "", "echo 1", "", 20); System.out.println("one command takes " + (System.nanoTime() - t) / 1000000 + " ms"); System.out.println(bad == 0 ? "ALL GOOD" : bad + " BAD"); System.exit(bad == 0 ? 0 : 1);
    }
}
