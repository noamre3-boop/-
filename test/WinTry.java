package com.noam.qwen4;
import java.io.*; import java.util.*;
/** The same page in Chrome, in Edge and in the window of Qiu: does it open, and how much memory does each take. */
public class WinTry {
    static long mem(String mark) throws Exception {
        File f = File.createTempFile("mem", ".ps1"); java.nio.file.Files.writeString(f.toPath(), "$m='" + mark + "'\n$s=0;$n=0\n$ids=@(Get-CimInstance Win32_Process | Where-Object { $_.CommandLine -and $_.CommandLine.Contains($m) -and $_.Name -notlike 'powershell*' -and $_.Name -notlike 'java*' } | ForEach-Object { $_.ProcessId })\nforeach ($c in Get-CimInstance Win32_PerfFormattedData_PerfProc_Process) { if ($ids -contains $c.IDProcess) { $s += $c.WorkingSetPrivate; $n++ } }\nWrite-Output \"$([int]($s/1MB)) $n\"\nGet-Process -Id $ids -ErrorAction SilentlyContinue | Where-Object MainWindowTitle | ForEach-Object { 'title ' + $_.MainWindowTitle }\n");
        Process p = new ProcessBuilder("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", f.getPath()).redirectErrorStream(true).start(); String t = new String(p.getInputStream().readAllBytes()).trim(); System.out.println("   MB and programs: " + t.replace('\n', ' ')); return t.matches("(?s)\\d+ [1-9].*") ? Long.parseLong(t.split(" ")[0]) : -1; }
    public static void main(String[] a) throws Exception {
        File at = new File(a[0]).getCanonicalFile(); Pc.data = new File(at, "data"); Pc.home = new File(at, "home"); Pc.www = new File(a[1]).getCanonicalFile(); Own.dir = new File(at, "qiu/engine"); Own.dir.mkdirs(); Pc.data.mkdirs(); String url = a[2]; int bad = 0;
        for (String b : new String[]{"C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe", "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe"}) { if (!new File(b).isFile()) { System.out.println("no " + b); continue; } String m = "mark" + Math.abs(b.hashCode()); Process p = new ProcessBuilder(b, "--app=" + url, "--window-size=1320,880", "--user-data-dir=" + new File(at, m).getPath(), "--no-first-run").start(); Thread.sleep(15000); System.out.println(b); mem(m); p.descendants().forEach(ProcessHandle::destroyForcibly); p.destroyForcibly(); Thread.sleep(2000); }
        try { Process p = Win.open(url, 1320, 880, "try"); Thread.sleep(12000); System.out.println("the window of Qiu, alive " + p.isAlive()); if (!p.isAlive()) bad++; if (mem("data-try") < 0) bad++; System.out.println("   its own program:"); mem("window\\Qiu.exe"); p.descendants().forEach(ProcessHandle::destroyForcibly); p.destroyForcibly(); } catch (Exception e) { bad++; System.out.println("WINDOW " + e.getMessage()); }
        System.out.println(bad == 0 ? "ALL GOOD" : "BAD " + bad); System.exit(bad);
    }
}
