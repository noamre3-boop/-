package com.noam.qwen4;

import java.io.File;
import org.json.*;

/**
 * How much of the computer's memory holds the parts of the model that are used often. The engine leaves 4 GB alone, which is a lot on a computer of 16.
 * A larger share is tried in real work, and it stays only when it is really quicker than what was measured before it.
 */
final class Host {
    private static volatile boolean big, back; private static int seen, counted; private static double sum;
    private static double before() { double s = 0; int n = 0; String[] l = Pc.slurp(new File(Pc.data, "speeds.csv")).split("\n"); for (int i = Math.max(0, l.length - 40); i < l.length; i++) { String[] c = l[i].split(","); if (c.length > 2) try { s += Double.parseDouble(c[2]); n++; } catch (NumberFormatException ignored) {} } return n < 4 ? 0 : s / n; }

    static String more(String way) {
        big = back = false; seen = counted = 0; sum = 0; if (!Pc.OWNAPP || !way.contains("--moe-cache-fit") || way.contains("host-mib") || Own.tuning) return ""; String known = Pc.pref("hostShare", ""); if (known.equals("no")) return "";
        long free = ((com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean()).getFreeMemorySize() >> 20, mine = Math.min(9000, free - 3300); if (mine < 2500 || mine - Math.max(0, free - 4700) < 500) return "";
        if (known.isEmpty() && Pc.pref("hostWas", "").isEmpty()) Pc.setPref("hostWas", "" + Math.round(before() * 10) / 10.0); big = true; Pc.log("memory for the model: " + mine + " of " + free + " MB that are free. It wrote " + Pc.pref("hostWas", "") + " t/s before"); return " --moe-cache-host-mib " + mine;
    }
    /** The first answers after a start are slow in every way, so they do not count. */
    static void note(double tps, int tokens) {
        if (!big || ++seen < 4) return; sum += tps; if (++counted != 10 || !Pc.pref("hostShare", "").isEmpty()) return; double was = 0; try { was = Double.parseDouble(Pc.pref("hostWas", "0")); } catch (NumberFormatException ignored) {}
        boolean good = sum / counted >= was * .98; Pc.setPref("hostShare", good ? "yes" : "no"); back = !good; Pc.log("the larger share of memory: " + Math.round(sum) / 10.0 + " t/s, before it " + was + (good ? ". It stays" : ". Back to what the engine chooses"));
    }
    /** Asked between two steps, when nothing is being written. */
    static boolean change() { boolean b = back; back = false; return b; }
}
