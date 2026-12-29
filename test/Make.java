import com.noam.qwen4.*;
import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
/** Megamix builds a whole game with the real planner; a browser plays it. Everything it wrote is printed, so it can be seen elsewhere. */
public class Make {
    public static void main(String[] z) throws Exception {
        Specs.lite = true; Llm l = new Llm(); l.base = "http://127.0.0.1:8080"; l.sides = true; l.calm = true; Path d = Path.of(z[1]); Files.createDirectories(d); long t0 = System.nanoTime();
        for (String f : new String[]{"three.js", "probe.js"}) Files.copy(Path.of("app/src/main/assets/" + f), d.resolve(f), StandardCopyOption.REPLACE_EXISTING);
        Agent.Host h = new Agent.Host() { public void event(String t, JSONObject x) {} public boolean approve(String a, JSONObject b, String c, boolean e) { return false; } public String ask(String q) { return ""; } public boolean autoMode() { return false; } public String now() { return ""; } };
        Studio s = new Studio(l, new Studio.Place() {
            public void write(String f, String t) throws Exception { Files.writeString(d.resolve(f), t); }
            public JSONObject play() throws Exception { Process p = new ProcessBuilder("node", "test/speed/play.js", d.toString()).redirectErrorStream(true).start(); String o = new String(p.getInputStream().readAllBytes()); p.waitFor(); int i = o.indexOf('{'); System.out.println("      seen: " + o.trim().substring(0, Math.min(700, o.trim().length()))); return i < 0 ? null : new JSONObject(o.substring(i)); }
            public String picture(String n, String w, boolean t) { return ""; }
            public String about(String n) throws Exception { JSONArray r = Web.search(n + " video game gameplay overview"); StringBuilder b = new StringBuilder(); for (int i = 0; i < Math.min(4, r.length()); i++) b.append(r.getJSONObject(i).getString("snippet")).append('\n'); System.out.println("      web: " + b.toString().replace('\n', ' ').substring(0, Math.min(500, b.length()))); return b.toString(); }
            public void changed(String x, JSONArray h) { int a = 0, b = 0; for (int i = 0; i < h.length(); i++) { a += h.optJSONObject(i).optString("a").split("\n").length; b += h.optJSONObject(i).optString("b").split("\n").length; } System.out.println("      changed " + h.length() + " places, " + a + " lines became " + b); }
            public void step(String x) { System.out.printf("[%.0fs] %s%n", (System.nanoTime() - t0) / 1e9, x); }
            public boolean stopped() { return false; }
        }, z.length > 2 && z[2].equals("max"), h);
        try { System.out.println("PLAN " + s.plan(z[0])); System.out.println("END " + s.build(z[0])); System.out.println("NOTES " + s.notes + " " + s.result); System.out.printf("took %.0fs%n", (System.nanoTime() - t0) / 1e9); }
        catch (Exception e) { System.out.println("FAILED " + e); }
        for (File f : d.toFile().listFiles()) if (!f.getName().matches("three.js|probe.js")) { System.out.println("@@FILE " + f.getName()); System.out.println(Files.readString(f.toPath())); }
        System.out.println("@@END");
    }
}
