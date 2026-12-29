import com.noam.qwen4.*;
import org.json.*;
import java.io.*;
import java.util.*;

/** The first minutes with a new model, with the app's own code: reading in bites, a question in the middle, and coming back later. */
public class Begin {
    static Llm llm() { Llm l = new Llm(); l.base = "http://127.0.0.1:8080"; l.sides = true; return l; }
    static String mem = "";
    static Agent.Tools T = new Agent.Tools() {
        public Agent.Result run(String n, JSONObject a) throws Exception { System.out.println("      tool " + n + " " + a); switch (n) { case "device": return new Agent.Result("Battery 64%, not charging."); case "shop": return new Agent.Result("1. JBL Tune 520BT | 179 ILS | KSP | https://ksp.co.il/item/1\n2. Sony WH-CH520 | 199 ILS | Ivory | https://ivory.co.il/2"); case "automation": return new Agent.Result("Done. Saved: " + a.optString("title") + " at " + a.optString("time")); case "game": return new Agent.Result("The game is ready: Snake. It runs without errors."); default: return new Agent.Result("ok"); } }
        public String target(String n, JSONObject a) { return ""; }
        public String dynamicContext() { return "Phone: samsung SM-S942B, language he, time zone Asia/Jerusalem\n" + mem; }
        public boolean hasConnectors() { return false; }
    };
    static Agent agent(Llm l) { return new Agent(l, T, new Agent.Host() {
        public void event(String t, JSONObject d) { if (t.equals("speed")) System.out.printf("      wrote %.1f/s, read %.0f/s, conversation %d%n", d.optDouble("tps"), d.optDouble("pps"), d.optInt("ctx")); }
        public boolean approve(String a, JSONObject b, String c, boolean h) { return true; } public String ask(String q) { return "yes"; } public boolean autoMode() { return false; } public String now() { return "2026-12-29 12:30 (Tuesday)"; } }); }
    static double s(long t) { return (System.nanoTime() - t) / 1e9; }
    static void ask(Agent a, String q) { long t = System.nanoTime(); String r; try { r = a.run(new JSONArray(), q, null, "low"); } catch (Exception e) { r = "ERROR " + e; } System.out.printf("   [%.1fs] %s%n        => %s%n", s(t), q, r == null ? "" : r.replace("\n", " / ")); }
    public static void main(String[] z) throws Exception {
        Specs.lite = true; File dir = new File("slots");
        Llm l = llm(); Agent full = agent(l); Opening o = new Opening(l, dir, "model");
        if (z[0].equals("first")) {
            long t = System.nanoTime(); final int[] n = {0};
            o.tick = () -> { if (o.done < 100 && ++n[0] % 4 == 1) System.out.printf("   %.1fs read %d%%%n", s(t), o.done); };
            Thread q = new Thread(() -> { try { Thread.sleep(9000); } catch (InterruptedException ignored) {} System.out.println("   a question arrives"); o.wait = true; }); q.start();
            boolean r = o.ready(full.opening(false), true); q.join(); o.wait = false; System.out.printf("stopped after %.1fs, ready=%b%n", s(t), r);
            for (String x : new String[]{"היי מה קורה?", "כמה סוללה יש לי?", "תזכיר לי מחר ב-8 לקנות חלב", "חפש לי אוזניות אלחוטיות עד 200 שקל"}) { Llm m = llm(); m.slot = 1; Agent a = agent(m); a.light(x); ask(a, x); }
            long t1 = System.nanoTime(); r = o.ready(full.opening(false), true); System.out.printf("the rest was read in %.1fs, ready=%b%n", s(t1), r);
        } else { long t = System.nanoTime(); boolean r = o.ready(full.opening(false), false); System.out.printf("after closing and opening: %.2fs, ready=%b%n", s(t), r); }
        for (String x : new String[]{"היי מה קורה?", "כמה סוללה יש לי?", "תזכיר לי מחר ב-8 לקנות חלב", "תבנה לי משחק נחש"}) ask(full, x);
        System.out.println("thinking beginning known already: " + o.known(full.opening(true)));
        mem = "Facts to remember about the user:\n- שם: נועם\n- אוהב כדורגל\n"; long t2 = System.nanoTime(); boolean r2 = o.ready(full.opening(false), true); System.out.printf("a new fact about the user: %.1fs, ready=%b%n", s(t2), r2); ask(full, "איך קוראים לי?");
    }
}
