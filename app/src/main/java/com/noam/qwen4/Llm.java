package com.noam.qwen4;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Streaming client for the local engine's chat API. Plain Java, so it is also tested off-device. */
public class Llm {
    public interface Sink {
        void token(String text, boolean thinking);
        /** Pieces of a tool call while it is being written, for example the code of a game. */
        default void writing(String tool, String piece) {}
        /** Pieces so far and pieces per second. */
        default void pace(int n, double perSecond) {}
        /** How much of the text before the answer was read, in percent. */
        default void reading(int percent) {}
    }
    /** Models that wander when they are too free: less chance, and no words that are hardly likely. */
    public volatile boolean calm;
    /** exact: always the likeliest word, nothing is left to chance. one: a large model that answers one question at a time. */
    public volatile boolean exact, one;
    /** The thinking level that is written in the first line of the conversation. It stays the same from question to question: another word there, and the engine has to read everything again from the beginning. How long it really thinks is set by the budget. */
    public volatile String mood = "";
    /** Settings of the user: how free the words are, and how much is planned before code is written. */
    public static volatile double heat = 0; public static volatile int plan = 1500;
    /** Stops a tool call while it is still being written: tool name, what was written so far. */
    public volatile java.util.function.BiPredicate<String, String> bar;
    /** The levels this model knows, in its own words. Learned from its first refusal. */
    private static volatile String levels = "";
    private static final List<String> RANK = Arrays.asList("none", "minimal", "low", "medium", "high", "xhigh", "max");
    static String pick(String want) {
        String l = levels; if (l.isEmpty() || want.equals("none")) return want; List<String> has = Arrays.asList(l.split("\\s*,\\s*")); int at = RANK.indexOf(want); if (has.contains(want) || at < 0) return want;
        for (int i = at; i > 0; i--) if (has.contains(RANK.get(i))) return RANK.get(i); for (int i = at; i < RANK.size(); i++) if (has.contains(RANK.get(i))) return RANK.get(i); return has.get(0);
    }
    /** Hears about every answer that was finished. */
    public static volatile java.util.function.Consumer<Out> done;
    /** What the engine calls the model. LM Studio wants the exact name. */
    public volatile String model = "qwen4";
    /** An engine that knows only the ordinary fields. Found out by itself when it refuses the others. */
    public volatile boolean bare;
    /** The form the answer must have, as a JSON schema, or null. */
    /** On the computer the phone has places of its own, so that the two do not push each other out. */
    static volatile int shift;
    public volatile JSONObject shape;
    /** May the engine guess ahead? In free Hebrew almost every guess is wrong and only costs time. */
    public volatile boolean guess = true;
    /** After an answer that went round in circles: long passages that were already written cost more, so the next try has to go another way. */
    public volatile boolean fresh;
    /** Does the end of this text repeat itself? Returns where the repeating starts, or -1. Rows of a map or a table may look alike, so it has to go on for a while. */
    static int circle(CharSequence t) {
        int n = t.length(), w = Math.min(n, 3200); if (w < 520) return -1; char[] a = new char[w], d = new char[w]; for (int i = 0; i < w; i++) { a[i] = t.charAt(n - w + i); d[i] = Character.isDigit(a[i]) ? '0' : a[i]; }
        for (int k = 0; k < 2; k++) { char[] s = k == 0 ? a : d; for (int p = 5; p <= 700 && p * 3 < w; p++) { int i = w - 1; while (i >= p && s[i] == s[i - p]) i--; int run = w - 1 - i; if (run >= (k == 0 ? Math.max(3 * p, 520) : Math.max(5 * p, 1500))) return n - w + i + 1; } }
        return -1;
    }

    /** Marks of a conversation format. Seen as plain text they mean that the model went on to write the user's side. */
    static final java.util.regex.Pattern MARK = java.util.regex.Pattern.compile("<\\|im_(start|end)\\|>|<(start|end)_of_turn>|<\\|turn>|<turn\\|>|<\\|(start|end)_header_id\\|>|<\\|eot_id\\|>");

    public static class Out {
        public String text = "", think = "", finish = "";
        public JSONArray calls = new JSONArray();
        public int promptTokens, outTokens;
        public double tps, pps; public int thought;
    }

    public volatile String base = "http://127.0.0.1:8391", key = "";
    private volatile HttpURLConnection live;
    private volatile boolean cancelled;

    public void cancel() {
        cancelled = true;
        HttpURLConnection c = live;
        if (c != null) new Thread(() -> { try { c.disconnect(); } catch (Exception ignored) {} }).start();
    }
    public void arm() { cancelled = false; }

    /** A quick build: how many tokens it may think before the page. Later steps get less. */ public static volatile int cap;
    public volatile int slot; // a helper has a place of its own in the engine
    /** The computer with the large model: no limit on thinking, only the effort the model knows. */
    public static volatile boolean natural;
    public volatile boolean sides; // the engine keeps two conversations apart
    public Out chat(JSONArray messages, JSONArray tools, String effort, int maxTokens, double temperature, Sink sink) throws Exception { return chat(messages, tools, !effort.equals("none"), effort.equals("none") ? 0 : 1200, true, maxTokens, temperature, sink); }
    /** deep: the instructions that allow thinking are in place. budget: how many tokens it may take; the engine itself ends it there. */
    public Out chat(JSONArray messages, JSONArray tools, boolean deep, int budget, boolean mayCall, int maxTokens, double temperature, Sink sink) throws Exception {
        boolean fixed = exact && !bare; String effort = pick(fixed ? mood.isEmpty() ? "low" : mood : !deep ? "none" : budget > 1500 ? "high" : budget > 600 ? "medium" : "low");
        final boolean pure = natural && fixed && !mood.equals("") && slot == 0; JSONObject req = new JSONObject();
        if (sides) req.put("id_slot", (slot > 0 || tools == null && messages.length() == 1 ? 1 : 0) + shift);
        if (sides && sink != null) req.put("return_progress", true);
        int few = cap; if (pure && few > 0) { req.put("reasoning_budget_tokens", few).put("reasoning_budget_message", "\nI know enough. The rest I decide while writing.\n"); cap = Math.min(few, 250); } else if (pure) { } else if (deep) req.put("reasoning_budget_tokens", budget).put("reasoning_budget_message", "\nThat is enough thinking. Now the answer.\n");
        else if (fixed) req.put("reasoning_budget_tokens", 0).put("reasoning_budget_message", "");
        if (!mayCall && tools != null && tools.length() > 0) req.put("tool_choice", "none");
        req.put("model", model).put("messages", messages).put("stream", true).put("max_tokens", maxTokens)
           .put("temperature", pure && !effort.equals("low") ? 0.6 : exact ? fresh ? Math.max(0.4, heat) : heat : calm ? temperature * 0.55 : temperature).put("top_p", pure && !effort.equals("low") ? 0.95 : exact && !fresh ? 1 : 0.9)
           .put("stop", new JSONArray().put("<|im_start|>").put("<|im_end|>").put("<start_of_turn>").put("<|turn>"))
           .put("stream_options", new JSONObject().put("include_usage", true));
        if (!bare) req.put("min_p", pure && !effort.equals("low") ? 0 : exact ? 0.1 : calm ? 0.08 : 0.02).put("reasoning_effort", effort).put("chat_template_kwargs", new JSONObject().put("enable_thinking", !effort.equals("none")));
        else for (String k : new String[]{"reasoning_budget_tokens", "reasoning_budget_message", "id_slot", "return_progress"}) req.remove(k);
        if (sides) req.put("guess", guess);
        if (fresh && !bare) req.put("dry_multiplier", 0.7).put("dry_base", 1.75).put("dry_allowed_length", 28).put("dry_penalty_last_n", 1600);
        if (shape != null) req.put("response_format", new JSONObject().put("type", "json_schema").put("json_schema", new JSONObject().put("name", "answer").put("strict", true).put("schema", shape)));
        if (tools != null && tools.length() > 0) req.put("tools", tools);
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/v1/chat/completions").openConnection();
        live = c;
        try {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(5000);
            c.setReadTimeout(900000); // a cold prompt on a phone can take a while before the first byte
            c.setRequestProperty("Content-Type", "application/json");
            if (!key.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + key);
            byte[] body = req.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(body.length);
            try (OutputStream o = c.getOutputStream()) { o.write(body); }
            int code = c.getResponseCode();
            if (code != 200) {
                InputStream es = c.getErrorStream(); String told0 = es == null ? "" : Web.readAll(es, 4000); es = new ByteArrayInputStream(told0.getBytes(StandardCharsets.UTF_8));
                java.util.regex.Matcher lv = java.util.regex.Pattern.compile("supported levels: ([a-z, ]+)").matcher(told0); if (code == 400 && lv.find() && !lv.group(1).trim().equals(levels)) { levels = lv.group(1).trim(); return chat(messages, tools, deep, budget, mayCall, maxTokens, temperature, sink); }
                if ((code == 400 || code == 422) && !bare && !sides) { String why = es == null ? "" : Web.readAll(es, 4000); if (!why.matches("(?is).*(context|too long|exceed|not found|no models?|load).*")) { bare = true; return chat(messages, tools, deep, budget, mayCall, maxTokens, temperature, sink); } throw new IOException("engine " + code + ": " + why); }
                throw new IOException("engine " + code + ": " + (es == null ? "" : Web.readAll(es, 4000)));
            }
            Out out = new Out();
            StringBuilder text = new StringBuilder(), think = new StringBuilder();
            Bytes tb = new Bytes(), hb = new Bytes();
            TreeMap<Integer, JSONObject> calls = new TreeMap<>();
            Bytes cb = new Bytes(); int made = 0; long first = 0, told = 0, last = 0; StringBuilder seen = new StringBuilder(); boolean round = false;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.ISO_8859_1))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (cancelled) throw new InterruptedIOException("cancelled");
                    if (!line.startsWith("data:")) continue;
                    String d = line.substring(5).trim();
                    if (d.equals("[DONE]")) break;
                    if (d.isEmpty()) continue;
                    JSONObject j = new JSONObject(d);
                    if (j.has("error")) throw new IOException("engine: " + j.opt("error"));
                    JSONObject u = j.optJSONObject("usage");
                    if (u != null) { out.promptTokens = u.optInt("prompt_tokens"); out.outTokens = u.optInt("completion_tokens"); }
                    JSONObject t = j.optJSONObject("timings");
                    if (t != null) { out.tps = t.optDouble("predicted_per_second", 0); out.pps = t.optDouble("prompt_per_second", 0); }
                    JSONObject pp = j.optJSONObject("prompt_progress");
                    if (pp != null && sink != null) { int all = pp.optInt("total") - pp.optInt("cache"), did = pp.optInt("processed") - pp.optInt("cache"); if (all > 150) sink.reading(Math.max(0, Math.min(99, did * 100 / Math.max(1, all)))); }
                    JSONArray ch = j.optJSONArray("choices");
                    if (ch == null || ch.length() == 0) continue;
                    JSONObject c0 = ch.getJSONObject(0);
                    if (!c0.isNull("finish_reason")) out.finish = c0.optString("finish_reason", "");
                    JSONObject delta = c0.optJSONObject("delta");
                    if (delta == null) continue;
                    if (!delta.isNull("content") || !delta.isNull("reasoning_content") || delta.has("tool_calls")) {
                        long now = last = System.nanoTime();
                        if (made++ == 0) first = now;
                        else if (sink != null && now - told > 400_000_000L && made > 3) { told = now; sink.pace(made, (made - 1) / ((now - first) / 1e9)); }
                    }
                    for (String q : new String[]{"content", "reasoning_content"}) if (!delta.isNull(q)) seen.append(delta.optString(q, ""));
                    if (!delta.isNull("reasoning_content")) {
                        String s = hb.add(delta.optString("reasoning_content", ""));
                        out.thought++; if (!s.isEmpty()) { think.append(s); if (sink != null) sink.token(s, true); }
                    }
                    if (!delta.isNull("content")) {
                        String s = tb.add(delta.optString("content", ""));
                        if (!s.isEmpty()) { text.append(s); if (sink != null) sink.token(s, false); }
                    }
                    JSONArray tc = delta.optJSONArray("tool_calls");
                    if (tc != null) for (int i = 0; i < tc.length(); i++) {
                        JSONObject d1 = tc.getJSONObject(i);
                        int idx = d1.optInt("index", 0);
                        JSONObject cur = calls.get(idx);
                        if (cur == null) {
                            cur = new JSONObject().put("id", "").put("type", "function")
                                .put("function", new JSONObject().put("name", "").put("arguments", ""));
                            calls.put(idx, cur);
                        }
                        if (!d1.isNull("id") && !d1.optString("id").isEmpty()) cur.put("id", d1.optString("id"));
                        JSONObject f = d1.optJSONObject("function");
                        if (f != null) {
                            JSONObject cf = cur.getJSONObject("function");
                            if (!f.isNull("name") && !f.optString("name").isEmpty()) cf.put("name", f.optString("name"));
                            if (!f.isNull("arguments")) {
                                Object a = f.opt("arguments");
                                cf.put("arguments", cf.getString("arguments") + (a == null ? "" : a.toString()));
                                if (a != null) seen.append(a); if (sink != null && a != null) { String s = cb.add(a.toString()); if (!s.isEmpty()) sink.writing(cf.getString("name"), s); }
                            }
                        }
                    }
                    java.util.function.BiPredicate<String, String> no = bar; if (no != null && made % 12 == 0 && !calls.isEmpty()) { JSONObject f = calls.lastEntry().getValue().getJSONObject("function"); if (no.test(f.getString("name"), f.getString("arguments"))) { out.finish = "barred"; calls.clear(); new Thread(c::disconnect).start(); return out; } }
                    if (made % 24 == 0 && circle(seen) >= 0) { round = true; break; } // it writes the same thing again and again: stop here
                }
            }
            if (round) { out.finish = "loop"; calls.clear(); int cut = circle(text); if (cut > 0) text.setLength(cut); cut = circle(think); if (cut > 0) think.setLength(cut); if (out.tps == 0 && made > 3) out.tps = (made - 1) / ((last - first) / 1e9); new Thread(c::disconnect).start(); }
            if (out.tps == 0 && made > 3 && last > first) out.tps = (made - 1) / ((last - first) / 1e9); // an engine that does not tell its speed
            if (cancelled) throw new InterruptedIOException("cancelled");
            java.util.regex.Matcher mark = MARK.matcher(text);
            if (mark.find()) text.setLength(mark.start());
            out.text = text.toString();
            out.think = think.toString();
            int n = 0;
            for (JSONObject o : calls.values()) {
                if (o.getString("id").isEmpty()) o.put("id", "c" + System.nanoTime() + "_" + n);
                n++;
                JSONObject cf = o.getJSONObject("function");
                cf.put("name", Bytes.fix(cf.getString("name"))).put("arguments", Bytes.fix(cf.getString("arguments")));
                out.calls.put(o);
            }
            if (out.calls.length() == 0) salvage(out);
            if (out.calls.length() == 0) written(out);
            java.util.function.Consumer<Out> d = done; if (d != null) try { d.accept(out); } catch (RuntimeException ignored) {}
            return out;
        } catch (IOException e) {
            if (cancelled) throw new InterruptedIOException("cancelled");
            throw e;
        } finally {
            live = null;
            c.disconnect();
        }
    }

    /** The engine may cut a Hebrew letter in two between messages. Bytes are kept as they are and joined before they become text. */
    static class Bytes {
        private String wait = "";
        String add(String s) {
            s = wait + s;
            int cut = s.length();
            for (int i = 1; i <= 3 && i <= s.length(); i++) {
                char c = s.charAt(s.length() - i);
                if (c < 0x80 || c > 0xFF) break;
                if (c >= 0xC0) { if (i < (c >= 0xF0 ? 4 : c >= 0xE0 ? 3 : 2)) cut = s.length() - i; break; }
            }
            wait = s.substring(cut);
            return fix(s.substring(0, cut));
        }
        static String fix(String s) {
            StringBuilder o = new StringBuilder();
            for (int i = 0; i < s.length(); ) {
                int j = i;
                boolean one = s.charAt(i) <= 0xFF;
                while (j < s.length() && (s.charAt(j) <= 0xFF) == one) j++;
                String run = s.substring(i, j);
                if (one) {
                    String u = new String(run.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
                    o.append(u.indexOf('\uFFFD') >= 0 && run.indexOf("\u00EF\u00BF\u00BD") < 0 && !run.matches("(?s).*[\\x80-\\xBF].*") ? run : u.replace("\uFFFD", ""));
                } else o.append(run);
                i = j;
            }
            return o.toString();
        }
    }

    static final java.util.regex.Pattern WRITTEN = java.util.regex.Pattern.compile("(?s)^\\s*(?:<\\|tool_call>)?\\s*(?:call:)?\\s*([A-Za-z_]+)(?:[. ]([a-z_]+))?\\s*[{(](.*)[})]\\s*(?:<tool_call\\|>)?\\s*$");
    static final java.util.regex.Pattern ARG = java.util.regex.Pattern.compile("(?s)([a-z_]+)\\s*[:=]\\s*(?:<\\|\"\\|>(.*?)<\\|\"\\|>|\"((?:[^\"\\\\]|\\\\.)*)\"|'([^']*)'|(-?\\d+|true|false)|([^\"'<{\\[][^\"{}]*?))\\s*(?:,\\s*(?=[a-z_]+\\s*[:=])|,?\\s*$)");

    /** Gemma at times writes the call as its whole answer, without the opening mark. It then goes through the same approval as any call. */
    static void written(Out out) throws JSONException {
        java.util.regex.Matcher m = WRITTEN.matcher(out.text);
        if (!m.find()) return;
        String name = m.group(1).toLowerCase();
        if (!Specs.known(name)) return;
        JSONObject args = new JSONObject();
        if (m.group(2) != null) args.put("action", m.group(2));
        java.util.regex.Matcher a = ARG.matcher(m.group(3));
        int end = 0;
        while (a.find()) {
            if (!m.group(3).substring(end, a.start()).trim().isEmpty()) return; // something here is not understood: do nothing
            end = a.end();
            String s = a.group(2) != null ? a.group(2) : a.group(3) != null ? a.group(3).replace("\\\"", "\"").replace("\\n", "\n") : a.group(4);
            if (s == null && a.group(6) != null) s = a.group(6).trim();
            if (s != null) args.put(a.group(1), s);
            else if (a.group(5).matches("true|false")) args.put(a.group(1), a.group(5).equals("true"));
            else args.put(a.group(1), Long.parseLong(a.group(5)));
        }
        if (!m.group(3).substring(end).trim().isEmpty()) return;
        out.calls.put(new JSONObject().put("id", "w" + System.nanoTime()).put("type", "function").put("function", new JSONObject().put("name", name).put("arguments", args.toString())));
        out.text = "";
    }

    /** A call the engine left inside the text (broken tag or JSON) is still picked up. */
    static void salvage(Out out) throws JSONException {
        int from = 0;
        String t = out.text;
        int first = t.indexOf("<tool_call>");
        if (first < 0) return;
        while (true) {
            int a = t.indexOf("<tool_call>", from);
            if (a < 0) break;
            int s = t.indexOf('{', a);
            if (s < 0) break;
            int e = t.indexOf("</tool_call>", s);
            String raw = t.substring(s, e < 0 ? t.length() : e).trim();
            from = e < 0 ? t.length() : e;
            JSONObject o;
            try { o = new JSONObject(raw); } catch (JSONException bad) { continue; }
            Object args = o.opt("arguments");
            out.calls.put(new JSONObject().put("id", "s" + System.nanoTime()).put("type", "function")
                .put("function", new JSONObject().put("name", o.optString("name")).put("arguments", args == null ? "{}" : args.toString())));
        }
        if (out.calls.length() > 0) out.text = t.substring(0, first).trim();
    }
}
