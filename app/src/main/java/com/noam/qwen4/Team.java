package com.noam.qwen4;

import org.json.*;

/** Helpers for a big task: each one gets one part, a short memory of its own and only tools that look things up, and gives back its findings.
 *  The main conversation stays short, so it stays fast and does not lose the thread. */
public final class Team {
    static final String SYS = "You are one of several researchers. You get one small task. Look it up with a tool at once, and answer in the language of the task: only the findings, as short lines with names, numbers, dates and the link of each source. Never guess. No introduction and no questions.";
    static volatile Agent now;
    static void stop() { Agent a = now; if (a != null) a.stop(); }
    public static String run(String tasks, Llm main, Agent.Tools tools, Agent.Host host) throws Exception {
        String[] l = tasks.split("\\s*[|\\n]\\s*"); StringBuilder b = new StringBuilder(); int n = 0, all = 0;
        for (String t : l) if (!t.trim().isEmpty()) all++;
        if (all == 0) throw new Exception("tasks is empty");
        String kept = Research.question;
        JSONArray only = new JSONArray(), full = Specs.tools(false);
        for (int i = 0; i < full.length(); i++) if (full.getJSONObject(i).getJSONObject("function").getString("name").matches("web_research|web_read|shop")) only.put(full.get(i));
        try {
            for (String t : l) {
                if (t.trim().isEmpty() || n >= 5) continue;
                final int k = ++n; final int of = Math.min(5, all);
                Llm m = new Llm(); m.base = main.base; m.key = main.key; m.sides = main.sides; m.exact = main.exact; m.one = main.one; m.calm = main.calm; m.slot = 1;
                Agent a = now = new Agent(m, new Agent.Tools() {
                    @Override public Agent.Result run(String name, JSONObject x) throws Exception { if (!name.matches("web_research|web_read|shop")) throw new Exception("not available here"); return tools.run(name, x); }
                    @Override public String target(String name, JSONObject x) { return ""; }
                    @Override public String dynamicContext() { return ""; }
                    @Override public boolean hasConnectors() { return false; }
                }, new Agent.Host() {
                    @Override public void event(String type, JSONObject d) { if (type.equals("tool")) try { host.event("agent", new JSONObject().put("n", k).put("of", of).put("task", t.trim()).put("tool", d.optString("tool")).put("args", d.optJSONObject("args"))); } catch (JSONException ignored) {} }
                    @Override public boolean approve(String tool, JSONObject x, String target, boolean hard) { return false; }
                    @Override public String ask(String q) { return "(no answer: decide by yourself)"; }
                    @Override public boolean autoMode() { return false; }
                    @Override public String now() { return host.now(); }
                });
                a.system = SYS; a.only = only; a.ctx = 7000;
                String r;
                try { host.event("agent", new JSONObject().put("n", k).put("of", of).put("task", t.trim())); r = a.run(new JSONArray(), t.trim(), null, "low"); }
                catch (java.io.InterruptedIOException e) { throw e; }
                catch (Exception e) { r = "This part failed: " + e.getMessage(); }
                b.append("## ").append(t.trim()).append('\n').append(Web.cut(r, 2200)).append("\n\n");
            }
        } finally { now = null; Research.question = kept; }
        return b.append("(All parts are here. Now write one answer for the user: the conclusion first, then the findings with their links. Say which part failed, if one did.)").toString();
    }
}
