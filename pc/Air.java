package com.noam.qwen4;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.json.*;

/** What else takes the memory and the graphics card of this computer, so the model can have as much of both as possible. It only looks; a program is closed when the user presses it. */
final class Air {
    static volatile String last = ""; private static volatile boolean busy;
    /** Parts of Windows, Qiu itself and what protects the computer are never offered. */
    private static final String KEEP = "(?i)(system|idle|registry|memory compression|secure system|smss|csrss|wininit|winlogon|services|lsass|svchost|dwm|explorer|fontdrvhost|sihost|taskhostw|ctfmon|runtimebroker|startmenuexperiencehost|searchhost|searchapp|shellexperiencehost|textinputhost|audiodg|spoolsv|conhost|cmd|powershell|java|javaw|llama-server|road|nvcontainer|nvdisplay.*|claude.*|msmpeng|nissrv|securityhealth.*|qhactivedefense|360.*|qhsafe.*|wmiprvse|dllhost|applicationframehost|lockapp|systemsettings)";
    private static final String LOOK = "$ErrorActionPreference='SilentlyContinue';[Console]::OutputEncoding=[Text.Encoding]::UTF8;$c=Get-Counter '\\GPU Process Memory(*)\\Dedicated Usage','\\GPU Process Memory(*)\\Shared Usage','\\GPU Engine(*)\\Utilization Percentage';$g=@{};$h=@{};$u=@{};foreach($s in $c.CounterSamples){if($s.InstanceName -match 'pid_(\\d+)_'){$i=[int]$matches[1];if($s.Path -match 'dedicated'){$g[$i]+=$s.CookedValue}elseif($s.Path -match 'shared'){$h[$i]+=$s.CookedValue}else{$u[$i]+=$s.CookedValue}}};$a=@{};foreach($p in Get-Process){$n=$p.ProcessName;if(-not $a[$n]){$a[$n]=@{n=$n;num=0;ram=0;card=0;shared=0;use=0;win=''}};$o=$a[$n];$o.num++;$o.ram+=$p.PrivateMemorySize64/1MB;$o.card+=$g[$p.Id]/1MB;$o.shared+=$h[$p.Id]/1MB;$o.use+=$u[$p.Id];if($p.MainWindowTitle){$o.win='1'}};$l=$a.Values|Where-Object{$_.ram -gt 120 -or $_.card -gt 25}|ForEach-Object{[pscustomobject]@{n=$_.n;num=$_.num;ram=[int]$_.ram;card=[int]$_.card;shared=[int]$_.shared;use=[int]$_.use;win=$_.win}};$m=Get-CimInstance Win32_OperatingSystem;[pscustomobject]@{list=@($l);cards=@(Get-CimInstance Win32_VideoController|ForEach-Object{$_.Name});free=[int]($m.FreePhysicalMemory/1024);all=[int]($m.TotalVisibleMemorySize/1024);page=[int](($m.TotalVirtualMemorySize-$m.FreeVirtualMemory)/1024);cpu=(Get-CimInstance Win32_Processor).Name;sticks=@(Get-CimInstance Win32_PhysicalMemory|ForEach-Object{''+[int]($_.Capacity/1GB)+' GB '+$_.ConfiguredClockSpeed})}|ConvertTo-Json -Depth 4 -Compress";
    static void look() {
        if (busy) return; busy = true; Link.run(() -> { try {
            File ps = new File(System.getenv("SystemRoot") + "/System32/WindowsPowerShell/v1.0/powershell.exe"); if (!ps.isFile()) return;
            Process p = new ProcessBuilder(ps.getPath(), "-NoProfile", "-NonInteractive", "-EncodedCommand", Base64.getEncoder().encodeToString(LOOK.getBytes(StandardCharsets.UTF_16LE))).redirectError(ProcessBuilder.Redirect.DISCARD).start(); p.getOutputStream().close();
            String t = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim(); if (!p.waitFor(30, TimeUnit.SECONDS)) p.destroy(); int i = t.indexOf('{'); if (i < 0) return; JSONObject o = new JSONObject(t.substring(i)); JSONArray l = o.optJSONArray("list"), n = new JSONArray(); List<JSONObject> s = new ArrayList<>(); if (l != null) for (int k = 0; k < l.length(); k++) s.add(l.getJSONObject(k));
            s.sort((a, b) -> Long.compare(b.optLong("card") * 2 + b.optLong("ram"), a.optLong("card") * 2 + a.optLong("ram"))); for (JSONObject x : s) if (n.length() < 25) n.put(x.put("may", !x.optString("n").matches(KEEP) && x.optString("win").equals("1"))); o.put("list", n).put("gpu", Own.card()); last = o.toString(); Pc.spit(new File(Own.dir, "air.txt"), o.toString(1)); Pc.emit("air", new JSONObject());
        } catch (Exception e) { Pc.log("air " + e); } finally { busy = false; } });
    }
    /** The numbers of the computer, every two seconds while there is work and somebody looks. */
    static void meter() {
        com.sun.management.OperatingSystemMXBean os = (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean(); Process p = null; BufferedReader r = null; boolean none = false;
        while (true) try {
            if (!Pc.busy || Pc.ears.isEmpty()) { if (p != null) { p.destroy(); p = null; } Thread.sleep(700); continue; }
            JSONObject o = new JSONObject(); if (p == null && !none) try { p = new ProcessBuilder("nvidia-smi", "--query-gpu=utilization.gpu,memory.used,memory.total,temperature.gpu,power.draw", "--format=csv,noheader,nounits", "--loop=2").redirectErrorStream(true).start(); r = new BufferedReader(new InputStreamReader(p.getInputStream())); } catch (IOException e) { none = true; }
            String l = p == null ? null : r.readLine(); if (p != null && l == null) { p.destroy(); p = null; none = true; } if (p == null) Thread.sleep(2000);
            if (l != null) { String[] v = l.split("\\s*,\\s*"); String[] k = {"gu", "gm", "gmAll", "gt", "w"}; for (int i = 0; i < Math.min(5, v.length); i++) try { double d = Double.parseDouble(v[i].trim()); o.put(k[i], i == 1 || i == 2 ? Math.round(d / 102.4) / 10.0 : d); } catch (NumberFormatException ignored) {} }
            double all = os.getTotalMemorySize() / 1073741824.0, free = os.getFreeMemorySize() / 1073741824.0, c = os.getCpuLoad(); o.put("ram", Math.round((all - free) * 10) / 10.0).put("ramAll", Math.round(all)); if (c >= 0) o.put("cpu", Math.round(c * 100)); Pc.emit("meter", o);
        } catch (InterruptedException e) { return; } catch (Exception e) { Pc.log("meter " + e); p = null; none = true; }
    }
    /** Asks the program to close, as its X does: it may still ask to save. */
    static String close(String n) throws Exception {
        if (last.isEmpty() || n.matches(KEEP) || !n.matches("[\\p{L}\\d ._()+-]{1,60}")) return "את זה לא סוגרים מכאן"; JSONArray l = new JSONObject(last).getJSONArray("list"); boolean in = false; for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).optString("n").equals(n) && l.getJSONObject(i).optBoolean("may")) in = true; if (!in) return "התוכנה כבר לא ברשימה";
        new ProcessBuilder(new File(System.getenv("SystemRoot"), "System32/taskkill.exe").getPath(), "/IM", n + ".exe").redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start(); Link.run(() -> { try { Thread.sleep(3500); } catch (InterruptedException ignored) {} look(); }); return "";
    }
}
