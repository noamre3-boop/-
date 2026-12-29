import com.noam.qwen4.*;
import org.json.*;
import java.util.*;
/** Watches one game being written, the way the screen of the app sees it. */
public class Watch {
    public static void main(String[] z) throws Exception {
        Specs.lite = true; Llm l = new Llm(); l.base = "http://127.0.0.1:8080"; l.sides = true; l.calm = true;
        final int[] n = new int[8]; final StringBuilder code = new StringBuilder(); final long t0 = System.nanoTime(); final String[] page = {""};
        Agent a = new Agent(l, new Agent.Tools() {
            public Agent.Result run(String name, JSONObject x) throws Exception {
                System.out.printf("[%.0fs] tool %s %s%n", (System.nanoTime() - t0) / 1e9, name, x.toString().substring(0, Math.min(260, x.toString().length())));
                if (!name.equals("create_app")) return new Agent.Result("ok");
                if (x.optString("html").length() > 80) { page[0] = x.getString("html"); return new Agent.Result("Error: saved, but it has problems:\nline 1: Uncaught ReferenceError: bestScore is not defined   the code there: " + page[0].split("\n")[Math.min(40, page[0].split("\n").length - 1)].trim() + "\nFix only what is wrong. Do not write the whole page again: call create_app with the same name, find = the exact lines to change, put = the new lines."); }
                System.out.println("   PATCH, find is in the page: " + page[0].contains(x.optString("find")) + ", put: " + x.optString("put")); return new Agent.Result("Saved and opens without errors. The user has a button to open it.");
            }
            public String target(String t, JSONObject x) { return ""; } public String dynamicContext() { return "Phone: samsung SM-S942B, language he\n"; } public boolean hasConnectors() { return false; }
        }, new Agent.Host() {
            public void event(String t, JSONObject d) { switch (t) { case "writing": n[0]++; code.append(d.optString("add")); break; case "pace": if (++n[1] % 40 == 1) System.out.printf("   pace %d at %.1f/s%n", d.optInt("n"), d.optDouble("v")); break; case "reading": if (++n[2] % 3 == 1) System.out.println("   reading " + d.optInt("p") + "%"); break; case "token": n[3]++; break; case "speed": System.out.printf("   engine says %.1f/s%n", d.optDouble("tps")); break; case "say": System.out.println("   push " + d.optString("push")); } }
            public boolean approve(String x, JSONObject b, String c, boolean h) { return true; } public String ask(String q) { return "yes"; } public boolean autoMode() { return false; } public String now() { return "2026-12-29 13:40 (Tuesday)"; }
        });
        a.light(z[0]); JSONArray all = Specs.tools(false), few = new JSONArray(); for (int i = 0; i < all.length(); i++) if (all.getJSONObject(i).getJSONObject("function").getString("name").equals("create_app")) few.put(all.get(i));
        java.lang.reflect.Field f = Agent.class.getDeclaredField("only"); f.setAccessible(true); f.set(a, few);
        System.out.println("ANSWER " + a.run(new JSONArray(), z[0], null, "low"));
        System.out.printf("events: writing %d (%d letters), pace %d, reading %d, token %d. first letters: %s%n", n[0], code.length(), n[1], n[2], n[3], code.substring(0, Math.min(120, code.length())).replace("\n", " "));
    }
}
