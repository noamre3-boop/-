package com.noam.qwen4;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;

/** Qiu in a window of its own: a small Windows program around the part that Windows already has for showing pages. When that is not possible, the browser does it as before. */
final class Win {
    private static final String V = "1.0.3179.45"; private static File dir() { return new File(Room.big(), "window"); } private static File exe() { return new File(dir(), (Pc.OWNAPP ? "OpenGI" : "Qiu") + ".exe"); }
    static Process open(String url, int w, int h, String name) throws Exception {
        make(); Process p = new ProcessBuilder(exe().getPath(), url, "" + w, "" + h, new File(dir(), "data-" + name).getPath(), new File(Pc.www, Pc.OWNAPP ? "opengi.ico" : "qiu.ico").getCanonicalPath(), name.equals("own") && Pc.OWNAPP ? "bare" : "-").directory(dir()).redirectErrorStream(true).redirectOutput(new File(dir(), name + ".log")).start(); p.getOutputStream().close();
        if (p.waitFor(3500, TimeUnit.MILLISECONDS)) { String t = Pc.slurp(new File(dir(), name + ".log")).trim(); throw new Exception(p.exitValue() == 3 ? "Windows has no WebView2 here" : "the window closed, " + p.exitValue() + " " + t); } return p;
    }
    /** Built once on this computer. Microsoft's part comes from Microsoft's package store. */
    private static synchronized void make() throws Exception {
        File src = new File(Pc.www, "window.cs"), csc = new File(String.valueOf(System.getenv("SystemRoot")), "Microsoft.NET/Framework64/v4.0.30319/csc.exe"); if (File.separatorChar != '\\' || !src.isFile() || !csc.isFile()) throw new Exception("not on this system"); if (exe().isFile() && exe().lastModified() >= src.lastModified()) return; dir().mkdirs();
        Map<String, String> want = Map.of("lib/net462/Microsoft.Web.WebView2.Core.dll", "Microsoft.Web.WebView2.Core.dll", "lib/net462/Microsoft.Web.WebView2.WinForms.dll", "Microsoft.Web.WebView2.WinForms.dll", "runtimes/win-x64/native/WebView2Loader.dll", "WebView2Loader.dll");
        if (!want.values().stream().allMatch(n -> new File(dir(), n).length() > 10000)) { HttpURLConnection c = (HttpURLConnection) new URL("https://api.nuget.org/v3-flatcontainer/microsoft.web.webview2/" + V + "/microsoft.web.webview2." + V + ".nupkg").openConnection(); c.setConnectTimeout(6000); c.setReadTimeout(20000); try (ZipInputStream i = new ZipInputStream(new BufferedInputStream(c.getInputStream()))) { for (ZipEntry e; (e = i.getNextEntry()) != null; ) { String n = want.get(e.getName()); if (n != null) Files.copy(i, new File(dir(), n).toPath(), StandardCopyOption.REPLACE_EXISTING); } } }
        File ico = new File(Pc.www, Pc.OWNAPP ? "opengi.ico" : "qiu.ico"); List<String> l = new ArrayList<>(List.of(csc.getPath(), "/nologo", "/optimize", "/target:winexe", "/platform:x64", "/r:" + new File(dir(), "Microsoft.Web.WebView2.Core.dll"), "/r:" + new File(dir(), "Microsoft.Web.WebView2.WinForms.dll"), "/out:" + exe())); if (ico.isFile()) l.add("/win32icon:" + ico); l.add(src.getPath());
        Process p = new ProcessBuilder(l).redirectErrorStream(true).start(); p.getOutputStream().close(); String t = new String(p.getInputStream().readAllBytes()); if (!p.waitFor(60, TimeUnit.SECONDS) || p.exitValue() != 0 || !exe().isFile()) { exe().delete(); throw new Exception("not built: " + Web.cut(t, 600)); }
    }
}
