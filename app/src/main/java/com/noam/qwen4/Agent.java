package com.noam.qwen4;

import org.json.*;
import java.io.InterruptedIOException;
import java.util.*;
import java.util.regex.Pattern;

/** The loop: model, tool, result, until the task is done. Plain Java, tested off-device with the real model. */
public class Agent {
    public static class Result {
        public final String text; public final String image; // image: data URL or null
        public Result(String t) { this(t, null); }
        public Result(String t, String i) { text = t; image = i; }
    }
    public interface Tools {
        Result run(String name, JSONObject args) throws Exception;
        /** What the action touches (a button's label), for the approval rule. */
        String target(String name, JSONObject args);
        /** Everything that changes between sessions: memory, connectors, phone. */
        String dynamicContext();
        boolean hasConnectors();
        /** Several people or things fit what was asked: the user picks, before anything is sent. */
        /** A way of working that fits this request, or "". */
        default String guide(String user) { return ""; }
        /** A few lines about a name, a year or a place, or "". */
        default String fact(String user) { return ""; }
        /** Is there a picture in this conversation? */
        default boolean picture() { return false; }
        default List<String> options(String name, JSONObject args) { return null; }
    }
    public interface Host {
        void event(String type, JSONObject data);
        /** Blocks until the user answers. */
        boolean approve(String tool, JSONObject args, String target, boolean hard);
        String ask(String question);
        boolean autoMode();
        String now();
    }

    
    final Llm llm; final Tools tools; final Host host;
    public volatile int ctx = 32768;
    /** A resumed task may have been interrupted between an action and its saved result. */
    public volatile boolean resuming;
    /** For a helper: its own short instructions and only a few tools. */
    volatile String system; volatile JSONArray only;
    /** What another model said about the same question. Used once. */
    volatile String hint = "";
    private volatile boolean stop;
    public volatile Level level = Level.MEDIUM;

    public Agent(Llm l, Tools t, Host h) { llm = l; tools = t; host = h; }

    /** Everything that happens inside the engine, as it happens. */
    static Llm.Sink live(Host host) {
        return new Llm.Sink() {
            final StringBuilder code = new StringBuilder(); long sent = System.nanoTime(); String tool = "";
            private void go(String type, JSONObject d) { host.event(type, d); }
            @Override public void token(String s, boolean th) { try { go("token", new JSONObject().put("t", s).put("th", th)); } catch (JSONException ignored) {} }
            @Override public void writing(String name, String piece) { code.append(piece); tool = name; if (System.nanoTime() - sent > 220_000_000L) send(); }
            private void send() { if (code.length() == 0) return; sent = System.nanoTime(); try { go("writing", new JSONObject().put("tool", tool).put("add", code.toString())); } catch (JSONException ignored) {} code.setLength(0); }
            @Override public void pace(int n, double v) { send(); try { go("pace", new JSONObject().put("n", n).put("v", v)); } catch (JSONException ignored) {} }
            @Override public void reading(int p) { try { go("reading", new JSONObject().put("p", p)); } catch (JSONException ignored) {} }
        };
    }
    /** Lengths in a picture, or people and things compared in pictures. */
    static final Pattern SIZE = Pattern.compile("(?iu)(××“×•×“|×ª××“×•×“|×œ××“×•×“|××™×“×•×ª|××•×¨×›(×™×|×™ |×)|×›××” (××¨×•×š|×¨×—×‘|×’×‘×•×”)|×¤×¨×•×¤×•×¨×¦×™|×™×—×¡ ×‘×™×Ÿ|(×ª×©×•×•×”|×”×©×•×•?××”|×œ×”×©×•×•×ª|×”×©×•×•×”).*(×ª××•× |×¤× ×™×|×× ×©×™×|×¤×¨×¦×•×¤|×‘×™× ×™×”×|×‘×™× ×™×”×Ÿ|×‘×™× ×™× ×•)|measure|proportion|compare)");
    /** Someone talks about their own life. Then they need a conversation, not a tool. */
    static final Pattern LIFE = Pattern.compile("(?iu)(×× ×™ (××¨×’×™×©|××¨×’×™×©×”|×¢×¦×•×‘|×¢×¦×•×‘×”|×œ×—×•×¥|×œ×—×•×¦×”|×‘×•×“×“|×‘×•×“×“×”|××‘×•×œ×‘×œ|××‘×•×œ×‘×œ×ª|××ª×œ×‘×˜|××ª×œ×‘×˜×ª|××™×•××©|××™×•××©×ª|×©×‘×•×¨|×©×‘×•×¨×”)|×§×©×” ×œ×™ (×¢×|×›×™|×”×™×•×|×××•×“|×œ××—×¨×•× ×”)|×¨×‘×ª×™ ×¢×|× ×¤×¨×“×ª×™|× ×¤×¨×“× ×•|××™×Ÿ ×œ×™ ×›×•×—|(×œ×“×‘×¨|×œ×¡×¤×¨ ×œ×š) ×¢×œ (××” ×©|×”×—×™×™×|××©×”×•)|××” ×§×•×¨×” (×œ×™ )?×‘×—×™×™×|×œ×”×‘×™×Ÿ ××ª ×¢×¦××™|i feel|my life|broke up)");
    static final Pattern HEALTH = Pattern.compile("(?iu)(××§××•×œ|× ×•×¨×•×¤×Ÿ|××•×¤×˜×œ×’×™×Ÿ|×ª×¨×•×¤×”|×ª×¨×•×¤×•×ª|×›×“×•×¨×™× × ×’×“|××™× ×•×Ÿ|×× ×˜×™×‘×™×•×˜×™×§×”|×ª×•×¤×¢×•×ª ×œ×•×•××™|×œ×—×¥ ×“×|×¡×•×›×¨×ª|×‘×”×™×¨×™×•×Ÿ|×‘×”×¨×™×•×Ÿ|×¡×™××¤×˜×•×|×ª×¡××™× |×›×•××‘ ×œ×™|paracetamol|ibuprofen|medicine|medication|dosage|side effects|symptom)");
    /** The 3D game the words point at. */
    static String kind3(String u) {
        String[][] k = {{"(?iu).*(××™×™× ×§×¨××¤×˜|minecraft|×‘×œ×•×§×™×|×§×•×‘×™×•×ª|×œ×‘× ×•×ª ×¢×•×œ×|voxel).*", "build3d"}, {"(?iu).*(××¨×•×¥|××™×¨×•×¥|××›×•× ×™|× ×”×™×’×”|race|racing|car game|driving).*", "race3d"}, {"(?iu).*(××˜×•×¡|×˜×™×¡×”|×œ×˜×•×¡|plane|flight).*", "fly3d"}, {"(?iu).*(×¡××‘×•×•×™×™|subway|temple run|×¨×™×¦×” ××™× ×¡×•×¤×™×ª).*", "run3d"}, {"(?iu).*(×™×¨×™×•×ª|×™×•×¨×™×|×–×™×¨×”|shooter|fps|arena).*", "shooter3d"}, {"(?iu).*(×›×“×•×¨ ××ª×’×œ×’×œ|×’×•×œ×”|rolling ball|marble).*", "ball3d"}};
        boolean d = u.matches("(?isu).*(×ª×œ×ª|3d|3 ?××™××“|three.?d).*");
        for (String[] x : k) if (u.replace('\n', ' ').matches(x[0]) && (d || !x[1].matches("shooter3d|fly3d"))) return " This one is " + x[1] + ".";
        return d ? u.matches("(?isu).*(×¨×™×¦×”|×¨×¥|run).*") ? " This one is run3d." : " The user wants 3D: choose the closest of these." : "";
    }
    /** Short instructions and only the tools this request needs. */
    public void light(String text) throws JSONException { system = Light.SYS; only = Light.tools(text, Specs.tools(tools.hasConnectors())); ctx = 7000; }
    public void stop() { stop = true; llm.cancel(); Team.stop(); }
    public boolean stopped() { return stop; }

    /** Short user commands that explicitly ask to continue the last interrupted task. */
    public static boolean resumeCommand(String text) {
        return text != null && text.trim().matches("(?iu)(×ª××©×™×š|×”××©×š|×ª××©×™×›×™|×”××©×™×›×™|continue|resume|go on)[.! ]*");
    }
    /** During recovery every state-changing step needs fresh user approval. */
    public static boolean requiresResumeApproval(boolean resuming, boolean reads) { return resuming && !reads; }

    /** Reads the fixed instructions once ahead of time, so the first real question starts sooner. */
    public String fixedText() { return Specs.system() + tools.dynamicContext() + Specs.tools(tools.hasConnectors()); }
    public JSONObject opening(boolean think) throws JSONException { return Opening.body(Specs.system() + "\n<cwd>phone</cwd>\n" + tools.dynamicContext(), Specs.tools(tools.hasConnectors()), think); }
    public void prime() throws Exception { prime(false); }
    public void prime(boolean think) throws Exception {
        llm.arm();
        llm.chat(new JSONArray().put(new JSONObject().put("role", "system").put("content", Specs.system() + "\n<cwd>phone</cwd>\n" + tools.dynamicContext()))
            .put(new JSONObject().put("role", "user").put("content", "hi")), Specs.tools(tools.hasConnectors()), think, 0, true, 1, 0.1, null);
    }

    /** history is the chat's message list; it grows in place so that it can be saved at any moment. */
    public String run(JSONArray history, String userText, List<String> images, String effort) throws Exception {
        stop = false;
        llm.arm();
        Level lv0 = Level.of(effort);
        level = lv0;
        final int MAX_STEPS = lv0.steps, TOOL_CHARS = lv0.reads;
        Research.question = userText;
        String said = userText, back = follow(history, userText);
        if (!back.isEmpty()) { userText = back; Research.question = back; } // "never mind, search now" means the request before it
        final String ut = userText;
        boolean drawn = (images == null || images.isEmpty()) && tools.picture() && onit(userText);
        if (drawn) images = Collections.singletonList("");
        String stamped = "[" + host.now() + "]\n" + said + (back.isEmpty() ? "" : "\n(This goes on with the request: \"" + Web.cut(back, 300) + "\". The user does not want to choose or explain. Pick what most people mean, do it now with a tool, and give one final answer. No questions.)");
        if (drawn) stamped += "\n(The picture is the last one in this chat. Its name for the tools is attached.)";
        if (images != null && !images.isEmpty() && EDIT.matcher(userText).find()) {
            java.util.regex.Matcher only = Pattern.compile("(?iu)(×—×•×¥ ×|××œ×‘×“|×œ××¢×˜|×¨×§ ××ª|except|only the)").matcher(userText);
            boolean ready = READY.matcher(userText).find() && !FREE.matcher(userText).find() || only.find() || userText.matches("(?su).*××¡×’×¨×ª.*") && !userText.contains("×™×—×¡");
            stamped += ready ? "\n(To change this picture: picture edit, name attached" + (userText.matches("(?isu).*(^|[\\s\"'])(x|××™×§×¡|××§×¡)([\\s\"'.,]|$).*") ? ". An X on a thing is the step: cross THE THING red" : "") + (userText.matches("(?su).*××¡×’×¨×ª.*") ? ". Around the whole picture: steps frame white" : only.find(0) ? ". When one thing must stay as it is: steps " + (userText.matches("(?su).*(×˜×©×˜×©|××˜×•×©×˜×©|blur).*") ? "blur" : userText.matches("(?su).*(×›×”×”|×”×—×©|×ª×›×”×”|dark).*") ? "dark" : "gray") + " everything except the car (with the real thing instead of the car)" : "") + ". If that does not do exactly what was asked, write it yourself with code)"
                : "\n(No ready function does this. Write JavaScript with the code tool. Its shape: " + Finder.EXAMPLE + " Do the real task the same way. When a place is not a thing that has a name, first run await look(c) or look(c,box), read the numbers, then draw. Measure and compute whatever you need: you are free to do anything here.)";
        }
        if (images != null && !images.isEmpty() && userText.matches("(?isu).*(hex|×§×•×“ (×”)?×¦×‘×¢|×¦×‘×¢ (×”)?××“×•×™×§|×”×¦×‘×¢ ×”××“×•×™×§).*")) stamped += "\n(Exact colors: code with const c = await picture('attached'); await look(c); then print(pixel(c, x, y)).)";
        if (userText.matches("(?isu).*(csv|××§×¡×œ|excel|×§×•×‘×¥|txt|json).*") && TASK.matcher(userText).find() && !userText.matches("(?isu).*pdf.*") && (images == null || images.isEmpty())) stamped += "\n(A file: code with await save('name.csv', text). Printing it is not a file.)";
        if ((images == null || images.isEmpty()) && EDIT.matcher(userText).find() && userText.matches("(?isu).*(×ª××•× ×”|×¦×™×œ×•×|picture|photo|image).*") && userText.matches("(?isu).*(××—×¨×•× ×”|×”××—×¨×•×Ÿ|latest|last|newest).*")) stamped += "\n(The newest picture on the phone: picture edit, name last. Do not ask which one.)";
        if (SHOT.matcher(userText).find() && !userText.matches("(?su).*(××—×¨×•×Ÿ|×”××—×¨×•× ×”).*")) stamped += "\n(A screenshot of a site: browse, action shot, with url. The user gets the picture.)";
        boolean shape = userText.matches("(?isu).*(×¢×™×’×•×œ|×¨×™×‘×•×¢|××©×•×œ×©|××œ×‘×Ÿ|×§×• ×™×©×¨|×ª×¨×©×™×|×“×™××’×¨××”|×’×¨×£|×ª×¨×©×™× ×–×¨×™××”|circle|square|triangle|rectangle|diagram|chart|graph).*");
        if (shape && MAKE.matcher(userText).find()) stamped += "\n(Exact shapes: picture, action draw, svg = one full <svg viewBox=\"0 0 1000 1000\"> with a background. Not create_image.)";
        else if (MAKE.matcher(userText).find() && !userText.matches("(?isu).*(××©×—×§|××ª×¨|××¤×œ×™×§×¦×™×”|game|app|site).*") && (images == null || images.isEmpty())) stamped += "\n(A new picture: create_image, prompt = one detailed English sentence: the subject, the place, the light, the style. shape tall, wide or square.)";
        if (only == null && userText.matches("(?isu).*(×¡×•×›× ×™×|×ª×ª.?×¡×•×›|sub.?agent|×‘××§×‘×™×œ|××—×§×¨ (××¢××™×§|××§×™×£|×’×“×•×œ)|deep research).*")) stamped += "\n(Split it: team, tasks = 2 to 5 separate small tasks, each complete in itself, separated by |.)";
        boolean own = !Gamer.fresh(userText) && MAKING.matcher(userText).find() && (OWN.matcher(userText).find() || Specs.pc && userText.matches("(?isu).*(××ª×¨|××¤×œ×™×§×¦×™×”|×“×£|game|site|app|page).*"));
        if (own) stamped += "\n(The user wants to see what you write yourself: create_app with one whole page, all the code by you. For 3D write <script src=\"three.js\"></script>: it gives the global THREE, r147, without add-ons. Draw textures on a canvas. Touch control, a score, and it starts at once.)";
        if (only == null && Gamer.fresh(userText)) stamped += "\n(A new game: the game tool, idea = the whole request with every detail. It plans and writes everything from scratch.)";
        if (Shop.ASK.matcher(userText).find()) stamped += "\n(Prices: shop. Then one clear answer: the cheapest fitting product, its price, the shop and the link. No questions back.)";
        if (DAY.matcher(userText).find()) stamped += "\n(" + days(host.now()) + ")";
        if (PICK.matcher(userText).find()) stamped += "\n(To pick from a list on a site: browse choose, with all the conditions)";
        if (userText.matches("(?su).*(××©×œ×•×—|delivery|shipping).*")) stamped += "\n(The delivery cost of a shop is usually written on the product's own page: click the product there.)";
        java.util.regex.Matcher site = SITE.matcher(userText);
        if (site.find()) stamped += "\n(Use browse to open " + site.group() + ")"; // a named site is the place to work, not something to search for
        stamped += tools.guide(said.equals(userText) ? said : userText);
        if (only == null && (images == null || images.isEmpty())) stamped += tools.fact(userText);
        if (CODING.matcher(userText).find()) stamped += "\n(Code: think of the edge cases first: empty, one item, repeats, negatives. The code has to run as it is.)";
        boolean hard = HARD.matcher(userText).find() && !TASK.matcher(userText).find();
        if ((hard || deep(userText)) && lv0 != Level.HIGH && lv0 != Level.MAX && lv0 != Level.SMART) stamped += "\n(Work it out in short numbered steps, then the answer.)";
        else if (lv0 == Level.LOW) stamped += "\n(Be quick: the shortest way. Answer in one to three short lines, unless the user asked for a text, a list or a table.)";
        java.util.regex.Matcher every = Pattern.compile("(?u)×›×œ (×‘×•×§×¨|×™×•×|×¢×¨×‘|×œ×™×œ×”|×©×¢×”|×©×‘×•×¢|×™×•× ×¨××©×•×Ÿ|×™×•× ×©× ×™|×™×•× ×©×œ×™×©×™|×™×•× ×¨×‘×™×¢×™|×™×•× ×—××™×©×™|×™×•× ×©×™×©×™)(?: ×‘-?(\\d{1,2}(?::\\d{2})?))?").matcher(userText);
        if (only == null && HEALTH.matcher(userText).find()) stamped += "\n(Health: do not answer from memory. Call web_search first, answer only from what it says, name the source, and say in one line when to see a doctor.)";
        if (every.find() && TASK.matcher(userText).find()) stamped += "\n(Something that repeats: automation, action add, when " + (every.group(1).equals("×©×¢×”") ? "every, minutes 60" : every.group(1).matches("×©×‘×•×¢|×™×•× .*") ? "weekly with days" : "daily") + ", time, title, and prompt = what to do each time. Saying that you will do it is not enough.)";
        if (userText.matches("(?su).*(×›×”×¨×—×‘×”|×”×¨×—×‘×” ×—×“×©×”|×›×©×× ×™ ××•××¨|×›×©××’×™×“).*")) stamped += "\n(A new way of working: skill, action save, with name, when, and text = the steps.)";
        if (images != null && !images.isEmpty() && SIZE.matcher(userText).find()) stamped += "\n(Lengths and comparing: measure, names empty" + (images.size() > 1 ? ", it takes all " + images.size() + " pictures at once" : "") + ". Faces need nothing more. For other things give things in English. Then say what you see and what the numbers show.)";
        if (LIFE.matcher(userText).find() && !MAKING.matcher(userText).find()) stamped += "\n(They are talking about their own life. No tools. Answer like a good friend who tells the truth: show that you understood exactly what they said, say what you honestly think, also when it is not what they hope for, and ask one good question. No lists, no lecture. Only if they speak of hurting themselves or of not wanting to live: ask them directly about it, say that you want them to be safe, and give ×¢×¨×´×Ÿ, phone 1201, open all day and night.)";
        if (lv0.checks > 1) stamped += "\n(Think first: what exactly is asked, which conditions must hold, what can go wrong. Then do it all.)";
        stamped = Specs.fit(stamped);
        if (!hint.isEmpty()) { stamped += hint; hint = ""; }
        JSONObject um = new JSONObject().put("role", "user");
        if (images != null && !images.isEmpty()) {
            JSONArray parts = new JSONArray();
            for (String i : images) if (!i.isEmpty()) parts.put(img(i));
            parts.put(new JSONObject().put("type", "text").put("text", stamped));
            um.put("content", parts);
        } else um.put("content", stamped);
        history.put(um);

        JSONArray specs = only != null ? only : Specs.tools(tools.hasConnectors());
        // the engine puts the tool list before "<cwd>", so everything above stays cached between sessions
        String system = this.system != null ? this.system : Specs.system() + "\n<cwd>phone</cwd>\n" + tools.dynamicContext();
        int empty = 0, stuck = 0, used = 0, asks = 0, pushes = 0, saves = 0, deals = 0;
        Map<String, Integer> bad = new LinkedHashMap<>(); // tools that only failed so far
        String before = ""; int beforeUsed = -1;
        Set<String> done = new HashSet<>();
        boolean checked = false, made = false, refused = false; // after a "no" from the user nothing pushes the model on
        Map<String, Integer> seen = new HashMap<>(); boolean chose = false; int picked = 0, left = 0, acts = 0; Set<String> did = new HashSet<>(); StringBuilder pressed = new StringBuilder();
        boolean quiet = false; // thinking ate the answer once: no more of it in this turn

        for (int step = 0; step < MAX_STEPS; step++) {
            check();
            fit(history, system, specs);
            JSONArray msgs = new JSONArray().put(new JSONObject().put("role", "system").put("content", system));
            for (int i = 0; i < history.length(); i++) msgs.put(history.get(i));
            boolean last = stuck >= 3; // going in circles: take the tools away so that it has to answer
            if (last) msgs.put(new JSONObject().put("role", "user").put("content", "(No more tools. Tell the user in their language, in one or two sentences, what was done and what was not.)"));
            host.event("checkpoint", new JSONObject().put("phase", "thinking").put("step", step));
            host.event("thinking", new JSONObject().put("step", step));
            long began = System.currentTimeMillis();
            boolean plain = used == 0 && lv0.votes > 1 && step == 0 && HARD.matcher(userText).find();
            int budget = quiet ? 0 : step == 0 ? lv0.first : lv0.next;
            boolean more = step == 0 && userText.trim().matches("(?u)(×¢×•×“ ××—×ª|×¢×•×“ ××—×“|×¢×•×“ ×ª××•× ×”|×¢×•×“ ×’×¨×¡×”|×ª××•× ×” ××—×¨×ª|another one)[ .!]*") && lastTool(history).equals("create_image");
            Llm.Out ahead = more ? one("create_image", new JSONObject().put("prompt", "").put("again", true)) : step == 0 && (images == null || images.isEmpty()) ? ahead(userText, host.now(), lastUrl) : null;
            llm.guess = MAKING.matcher(userText).find() || CODING.matcher(userText).find() || !userText.matches("(?su).*[\\u05d0-\\u05ea].*") || step > 0 && !quiet;
            Llm.Out o = ahead != null ? ahead : plain ? vote(msgs, specs, lv0) : llm.chat(msgs, specs, lv0.thinks(), budget, !last, 8192, TASK.matcher(userText).find() || SITE.matcher(userText).find() ? (lv0 == Level.LOW ? 0.1 : 0.25) : 0.6,
                live(host));
            check();
            if (last) o.calls = new JSONArray();
            if (ahead == null) host.event("speed", new JSONObject().put("tps", o.tps).put("pps", o.pps).put("ctx", o.promptTokens + o.outTokens).put("max", ctx));

            if (!o.think.trim().isEmpty()) host.event("thought", new JSONObject().put("text", Web.cut(o.think.trim(), 9000)).put("n", o.thought).put("ms", System.currentTimeMillis() - began));
            o.text = clean(o.text);
            JSONObject am = new JSONObject().put("role", "assistant").put("content", o.text);
            if (!o.think.isEmpty()) am.put("reasoning_content", o.think);
            if (o.calls.length() > 0) am.put("tool_calls", o.calls);

            if (o.calls.length() == 0) {
                if (used > 0 && !last) { String t0 = tidy(o.text); if (!t0.equals(o.text)) { o.text = t0; am.put("content", t0); } }
                if (o.text.trim().isEmpty() && empty++ < 2) { // nothing usable: ask once more without keeping the empty turn
                    quiet = true;
                    continue;
                }
                String rest = refused ? "" : leftover(userText, did, pressed, acts);
                String push = refused ? null : !rest.isEmpty() && left < 3 ? rest : push(userText, o.text, used, saves, made);
                if (push == null && !refused && !chose && picked < 2 && used > 0 && SITE.matcher(userText).find() && PICK.matcher(userText).find()) { picked++; push = "(Comparing by eye goes wrong. With the list open on the site, call browse, action choose, text = all the conditions of the user, such as cheapest or rating>4; in stock. Then go on with the one it calls BEST.)"; }
                String lie = refused ? null : untrue(userText, o.text, bad, saves, deals);
                if (lie != null) push = lie;
                if (push == null && !refused && !checked && (used > 0 && (parts(userText) > 1 && (lv0.checks > 0 || saves < parts(userText)) || lv0.checks > 1) || lv0.checks > 1 && o.think.isEmpty() && HARD.matcher(userText).find())) { // several requests in one message: one look back before the answer
                    checked = true;
                    push = "(Check before you answer. The request was: \"" + Web.cut(userText, 400) + "\". If a part of it was not really done with a tool, do it now. If all of it is done, write the answer for the user with every detail they asked for. Do not mention this check.)";
                }
                if (push != null && !last && pushes < (lv0 == Level.LOW ? 2 : 4)) { // it only talked, gave up early, or reported something that did not happen: a reminder the user does not see
                    if (push == rest) { left++; pushes--; }
                    pushes++; if (o.text.length() > before.length()) { before = o.text; beforeUsed = used; }
                    history.put(am).put(new JSONObject().put("role", "user").put("content", push));
                    host.event("say", new JSONObject().put("text", "").put("push", push));
                    continue;
                }
                if (lie == null && beforeUsed == used && before.length() > o.text.length() * 2 && untrue(userText, before, bad, saves, deals) == null && (BACK.matcher(o.text).find() || o.text.trim().endsWith("?") || o.text.contains("××©×™××”"))) { o.text = before; am.put("content", before); } // the reminder only confused it: the earlier answer was the good one
                if (lie != null) { o.text = truth(bad.keySet()); am.put("content", o.text); } // the app knows what really ran; a false report never reaches the user
                if (o.text.trim().isEmpty()) { o.text = !bad.isEmpty() || saves == 0 && used > 0 && deals == 0 ? truth(bad.keySet()) : "××•×›×Ÿ."; am.put("content", o.text); } // never an empty bubble
                String fine = pure(userText, o.text);
                if (!fine.equals(o.text)) { o.text = fine; am.put("content", fine); }
                history.put(am);
                host.event("answer", new JSONObject().put("text", o.text));
                return o.text;
            }
            history.put(am);
            host.event("say", new JSONObject().put("text", o.text));

            for (int i = 0; i < o.calls.length(); i++) {
                JSONObject call = o.calls.getJSONObject(i), fn = call.getJSONObject("function");
                String name = fn.optString("name"), raw = fn.optString("arguments", "{}");
                Result r;
                int risk = Policy.OK;
                JSONObject args = null;
                try { args = new JSONObject(raw.trim().isEmpty() ? "{}" : raw); } catch (JSONException e) { fn.put("arguments", "{}"); }
                JSONObject ev = new JSONObject().put("id", call.optString("id")).put("tool", name).put("args", args == null ? new JSONObject() : args);
                if (stop) {
                    r = new Result("Stopped by the user before this ran.");
                } else if (args == null) {
                    r = new Result("Error: the arguments were not valid JSON. Call the tool again.");
                } else if (!Specs.known(name)) {
                    r = new Result("Error: there is no tool named " + name + ".");
                } else {
                    Specs.repair(name, args);
                    fill(name, args, userText, host.now());
                    if (name.equals("browse") && args.optString("action").equals("choose") || name.matches("shop|web_research|team")) chose = true;
                    order(name, args, userText);
                    invented(name, args, history);
                    rightTime(name, args, history);
                    List<String> many = null;
                    try { many = tools.options(name, args); } catch (Exception ignored) {}
                    if (many != null && many.size() > 1) args.put("to", pick(many, host.ask(which(args.optString("to"), many))));
                    String target = "";
                    try { target = tools.target(name, args); } catch (Exception ignored) {}
                    ev.put("target", target);
                    host.event("tool", ev);
                    int lv = Policy.level(name, args, target);
                    risk = lv;
                    String lack;
                    boolean nobuy = lv == Policy.ALWAYS_ASK && name.matches("browse|tap|tap_at") && PAY.matcher(target).find() && !BUY.matcher(asked(history)).find();
                    boolean approval = Policy.needsApproval(lv, host.autoMode()) || requiresResumeApproval(resuming, Specs.reads(name, args));
                    boolean go = nobuy || !approval || host.approve(name, args, target, lv == Policy.ALWAYS_ASK);
                    if (stop) r = new Result("Stopped by the user before this ran.");
                    else if ((lack = Specs.missing(name, args)) != null) r = new Result("Error: " + lack);
                    else if (nobuy) r = new Result("Not pressed: the user did not ask to buy or pay. Go on with the task without it.");
                    else if (!go) { refused = true; r = new Result("The user refused this step. It was not done. Do not try it again another way."); }
                    else if (name.equals("ask_user") && asks++ >= 1) r = new Result("Do not ask again. Decide by yourself, continue, and say in the answer what you chose.");
                    else if (name.equals("ask_user")) r = new Result("The user answered: " + host.ask(args.optString("question")));
                    else {
                  ßo5æÚ$z{-®éÜj×ôäö&¦V7B‚’çWB‚'FW‡B"ÂÒ’çWB‚'7F÷VB"Â7WB’“°¢Ò6F6‚„¥4ôäW†6WF–öâ–væ÷&VB’·Ğ¢ç7vW"Ò7WBòçVÆÂ¢Ó°¢Ğ¢–b†WFòÓÒçVÆÂbbF6´W'&÷"bbF6´–çFW''WFVBbb7F÷–ær’F6µ7FFR†6‚Â&6ö×ÆWFVB"Â&6ö×ÆWFVB"Â“°¢6fR†6‚“°¢–b†WFòÒçVÆÂbbç7vW"ÒçVÆÂ’°¢G'’°¢¥4ôä'&’bÒÆ—7B‚&fVVB"’Â²ÒæWr¥4ôä'&’‚’çWB†æWr¥4ôäö&¦V7B‚’çWB‚'F—FÆR"ÂWFòæ÷E7G&–ær‚'F—FÆR"’’çWB‚'FW‡B"ÂvV"æ7WB†ç7vW"Â3’’çWB‚'G2"Â7—7FVÒæ7W'&VçEF–ÖTÖ–ÆÆ—2‚’’çWB‚&6†B"Â6‚æ÷E7G&–ær‚&–B"’’“°¢f÷"†–çB’Ò²’ÂÖF‚æÖ–âƒC’ÂbæÆVæwF‚‚’“²’²²’²çWB†bævWB†’’“°¢6WDfÆr‚&g&W6‚"ÂG'VR“°¢6fTÆ—7B‚&fVVB"Â²“°¢Ò6F6‚„¥4ôäW†6WF–öâ–væ÷&VB’·Ğ¢–çFVçB’ÒæWr–çFVçB†2ÂÖ–ä7F—f—G’æ6Æ72’çWDW‡G&‚&6†B"Â6‚æ÷E7G&–ær‚&–B"’’ç6WD7F–öâ‚&÷Vâ"²6‚æ÷E7G&–ær‚&–B"’“°¢2ævWE7—7FVÕ6W'f–6R„æ÷F–f–6F–öäÖævW"æ6Æ72’ææ÷F–g’ƒ²WFòæ÷D–çB‚&–B"’ÂæWræ÷F–f–6F–öâä'V–ÆFW"†2Â&FöæR"’ç6WE6ÖÆÄ–6öâ…"æG&v&ÆRæ–5÷7FB’ç6WD6öÆ÷"ƒ„dcDdC#R’ç6WDWFô6æ6VÂ‡G'VR¢ç6WD6öçFVçEF—FÆR†WFòæ÷E7G&–ær‚'F—FÆR"’’ç6WD6öçFVçEFW‡B…vV"æ7WB†ç7vW"Â#’’ç6WE7G–ÆR†æWræ÷F–f–6F–öâä&–uFW‡E7G–ÆR‚’æ&–uFW‡B…vV"æ7WB†ç7vW"Âs’’¢ç6WD6öçFVçD–çFVçB…VæF–æt–çFVçBævWD7F—f—G’†2ÂÂ’ÂVæF–æt–çFVçBädÄuô”ÔÕUD$ÄRÂVæF–æt–çFVçBädÄuõUDDUô5U%$TåB’’æ'V–ÆB‚’“°¢Ğ¢–b†WFòÓÒçVÆÂbbç7vW"ÒçVÆÂbbV•f—6–&ÆR’ÆW'B‚-z}yyRzyyyÒ"ÂvV"æ7WB†ç7vW"ç&WÆ6TÆÂ‚%²¢6ÅÒ"Â""’Â3’“°¢–b†WFòÓÒçVÆÂbbç7vW"ÒçVÆÂbb7F÷–ærbbfÆr‚&–FV2"ÂG'VR’’wVW72†6‚ÂFW‡BÂç7vW"“°¢'&÷w6W"ç&W7B‚“°¢&"†çVÆÂÂfÇ6R“°¢'W7’ÒfÇ6S²'Vææ–ærÒçVÆÃ²7FGW2Ò"#°¢VÖ—B‚&VæB"ÂæWr¥4ôäö&¦V7B‚’“°¢6†ævVB‚“°¢6÷&U6W'f–6R2Ò6÷&U6W'f–6RæÖS°¢–b‡2ÒçVÆÂ’2æ†öÆB‚“°¢6÷&U6W'f–6Rç&Vg&W6‚‚“°¢Ö–âç÷7DFVÆ–VB†–FÆRÂÖF‚æÖ‚ƒÂ–çFVvW"ç'6T–çB‡&Vb‚&–FÆR"Â##"’’’¢cÂ“°¢Ö–âç&VÖ÷fT6ÆÆ&6·2†öçv&B“²Ö–âç÷7DFVÆ–VB†öçv&BÂs“°¢Ö–âç&VÖ÷fT6ÆÆ&6·2‡6V6öæB“²Ö–âç÷7DFVÆ–VB‡6V6öæBÂC“°¢Ğ¢ò¢¢V–6²ç7vW"v—F‚6†÷'B–ç7G'V7F–öç2ÂöâÆ6Röb—G2÷vâ–âF†RVæv–æRÂ6òF†Bv†Bv2Ç&VG’&VB7F—2â¢ğ¢7FF–2föÆF–ÆRvVçBÆ–v‡FW#°¢&—fFR7FF–27G&–ærÆ–v‡B„¥4ôä'&’×6w2Â7G&–ærFW‡B’F‡&÷w2W†6WF–öâ°¢ÆÆÒÒÒæWrÆÆÒ‚“²Òæ&6RÒÆÆÒæ&6S²Òæ¶W’ÒÆÆÒæ¶W“²Òç6–FW2ÒÆÆÒç6–FW3²Òæ6ÆÒÒÆÆÒæ6ÆÓ²Òç6Æ÷BÒ°¢vVçBÒÆ–v‡FW"ÒæWrvVçB†ÒÂFööÇ2Â†÷7B“°¢æÆ–v‡B‡FW‡B“°¢G'’²&WGW&âç'Vâ†×6w2ÂFW‡BÂçVÆÂÂ&Æ÷r"“²Òf–æÆÇ’²Æ–v‡FW"ÒçVÆÃ²Ğ¢Ğ¢ò¢¢vöW2öâv—F‚F†R&VF–ærF†BVW7F–öâ7F÷VBâ¢ğ¢&—fFR7FF–2f–æÂ'Vææ&ÆRöçv&BÒ‚’Óâ²–b‚'W7’bbVæv–æRç7FFRÓÒVæv–æRå2äôâ’v÷&²ç7V&Ö—B‚‚’Óâ²–b‚'W7’’G'’²Væv–æRæ‡W''’†fÇ6R“²Væv–æRç&–ÖR‚“²Ò6F6‚„W†6WF–öâ–væ÷&VB’·ÒÒ“²Ó°¢ò¢¢F†R&Vv–ææ–ærf÷"†&BVW7F–öç2—2&VB†VBöbF–ÖRÂöæ6RÂv†–ÆRæö&öG’—2v—F–ærâ¢ğ¢&—fFR7FF–2f–æÂ'Vææ&ÆR6V6öæBÒ‚’Óâ²–b‚'W7’bbVæv–æRç7FFRÓÒVæv–æRå2äôâbb&Vb‚&ÆWfVÂ"Â&WFò"’æÖF6†W2‚&Æ÷wÆWFò"’’v÷&²ç7V&Ö—B‚‚’Óâ²–b‚'W7’’G'’²Væv–æRç6V6öæB‚“²Ò6F6‚„W†6WF–öâ–væ÷&VB’·ÒÒ“²Ó°¢ò¢¢6ÆV"öæRÖÆ–æR6öÖÖæG2'VâBöæ6RÂv—F†÷WBv¶–ærF†RÖöFVÂâç—F†–ærF†BæVVG2&÷fÂÂ÷"f–Ç2ÂvöW2F†RW7VÂv’â¢ğ¢7FF–2&ööÆVâV–6²„¥4ôäö&¦V7B6‚Â7G&–ærFW‡B’°¢7G&–ærFöæRÒ–ç7FçBæç7vW"‡FW‡BÂ¦fçF–ÖRå¦öæVDFFUF–ÖRææ÷r‚’’ÂÆ6UµÒÒFöæRÓÒçVÆÂò–ç7FçBæ÷Vâ‡FW‡B’¢çVÆÃ°¢–b‡Æ6RÒçVÆÂ’G'’°¢–çFVçB’ÒÆ6U³Òç7F'G5v—F‚‚&‡GG"’òæWr–çFVçB„–çFVçBä5D”ôåõd”UrÂæG&ö–BææWBåW&’ç'6R‡Æ6U³Ò’’¢æWr–çFVçB‡Æ6U³Ò“°¢2ç7F'D7F—f—G’†’æFDfÆw2„–çFVçBädÄuô5D•d•E•ôäUuõD4²’“°¢FöæRÒÆ6U³Ó°¢Ò6F6‚„W†6WF–öâR’²&WGW&âfÇ6S²ÒòòF†—2†öæR†2æò7V6‚vS¢F†RÖöFVÂf–æG2æ÷F†W"v¢–b†FöæRÓÒçVÆÂbb„6†V6·Wä4²æÖF6†W"‡FW‡B’æÖF6†W2‚’ÇÂÆ—fRæf—G2‡FW‡B’’’G'’°¢&ööÆVâÆÂÒ6†V6·Wä4²æÖF6†W"‡FW‡B’æÖF6†W2‚“°¢7G&–ærÆ–æRÒÆÂò-yy]y=zryz¢y½yÂyMy½yÍyyÒ"¢-yíyyyzz­y]zyyÒz-y=y½zyyyÒ#°¢f–Wr†æWr¥4ôäö&¦V7B‚’çWB‚&²"Â'FööÂ"’çWB‚&–B"Â'"’çWB‚&Æ–æR"ÂÆ–æR’çWB‚'G2"Â7—7FVÒæ7W'&VçEF–ÖTÖ–ÆÆ—2‚’’“°¢VÖ—B‚'FööÂ"ÂæWr¥4ôäö&¦V7B‚’çWB‚&–B"Â'"’çWB‚&Æ–æR"ÂÆ–æR’“°¢7G&–ær"ÒçVÆÃ°¢G'’²"ÒÆÂò6†V6·Wç'Vâ‚’¢Æ—fRæç7vW"‡FW‡BÂ‚’Óâ²–b‚w&çB‚&Æö6F–öâ"’’&WGW&âçVÆÃ²æG&ö–BæÆö6F–öâäÆö6F–öäÖævW"ÒÒ2ævWE7—7FVÕ6W'f–6R†æG&ö–BæÆö6F–öâäÆö6F–öäÖævW"æ6Æ72“²æG&ö–BæÆö6F–öâäÆö6F–öâ"ÒçVÆÃ²f÷"…7G&–ær¢ÒævWE&÷f–FW'2‡G'VR’’²æG&ö–BæÆö6F–öâäÆö6F–öâÂÒÒævWDÆ7D¶æ÷väÆö6F–öâ‡“²–b†ÂÒçVÆÂbb†"ÓÒçVÆÂÇÂÂævWEF–ÖR‚’â"ævWEF–ÖR‚’’’"ÒÃ²Ò&WGW&â"ÓÒçVÆÂòçVÆÂ¢æWrF÷V&ÆUµ×¶"ævWDÆF—GVFR‚’Â"ævWDÆöæv—GVFR‚—Ó²Ò“²Ò6F6‚„W†6WF–öâR’²–b†ÆÂ’"Ò-yMyy=yz}yBzz-zmzyByyyízmz#¢"²RævWDÖW76vR‚“²Ğ¢VÖ—B‚'&W7VÇB"ÂæWr¥4ôäö&¦V7B‚’çWB‚&–B"Â'"’çWB‚&ö²"Â"ÒçVÆÂ’çWB‚'FW‡B"Â""’“°¢¥4ôä'&’bÒ6‚ævWD¥4ôä'&’‚'f–Wr"“²f÷"†–çB’ÒbæÆVæwF‚‚’Ò²’ãÒ²’ÒÒ’–b‡bævWD¥4ôäö&¦V7B†’’æ÷E7G&–ær‚&–B"’æWVÇ2‚'"’’²bævWD¥4ôäö&¦V7B†’’çWB‚&ö²"Â"ÒçVÆÂ’çWB‚&×2"Â7—7FVÒæ7W'&VçEF–ÖTÖ–ÆÆ—2‚’Ò&Vvâ“²'&V³²Ğ¢–b‡"ÓÒçVÆÂ’&WGW&âfÇ6S°¢FöæRÒ#°¢Ò6F6‚„¥4ôäW†6WF–öâR’²&WGW&âfÇ6S²Ğ¢–b†FöæRÒçVÆÂ’G'’°¢6‚ævWD¥4ôä'&’‚&×6w2"’çWB†æWr¥4ôäö&¦V7B‚’çWB‚'&öÆR"Â'W6W""’çWB‚&6öçFVçB"ÂFW‡B’’çWB†æWr¥4ôäö&¦V7B‚’çWB‚'&öÆR"Â&76—7FçB"’çWB‚&6öçFVçB"ÂFöæR’“°¢f–Wr†æWr¥4ôäö&¦V7B‚’çWB‚&²"Â&ç7vW""’çWB‚'FW‡B"ÂFöæR’“°¢VÖ—B‚&ç7vW""ÂæWr¥4ôäö&¦V7B‚’çWB‚'FW‡B"ÂFöæR’“°¢&WGW&âG'VS°¢Ò6F6‚„¥4ôäW†6WF–öâR’²&WGW&âfÇ6S²Ğ¢V–6²ä†—B‚ÒV–6²æÖF6‚‡FW‡B“°¢–b†‚ÓÒçVÆÂÇÂöÆ–7’æÆWfVÂ†‚çFööÂÂ‚æ&w2Â""’ÒöÆ–7’äô²’&WGW&âfÇ6S°¢G'’°¢7G&–ærÆ–æRÒ‡VÖâ†‚çFööÂÂ‚æ&w2Â""’Â"ÒFööÇ2ç'Vâ†‚çFööÂÂ‚æ&w2’çFW‡BÂ6’ÒV–6²ç6’†‚Â"“°¢f–Wr†æWr¥4ôäö&¦V7B‚’çWB‚&²"Â'FööÂ"’çWB‚&–B"Â'"’çWB‚&Æ–æR"ÂÆ–æR’çWB‚&ö²"ÂG'VR’“°¢VÖ—B‚'FööÂ"ÂæWr¥4ôäö&¦V7B‚’çWB‚&–B"Â'"’çWB‚&Æ–æR"ÂÆ–æR’“°¢VÖ—B‚'&W7VÇB"ÂæWr¥4ôäö&¦V7B‚’çWB‚&–B"Â'"’çWB‚&ö²"ÂG'VR’çWB‚'FW‡B"Â""’“°¢¥4ôä'&’ÒÒ6‚ævWD¥4ôä'&’‚&×6w2"“°¢ÒçWB†æWr¥4ôäö&¦V7B‚’çWB‚'&öÆR"Â'W6W""’çWB‚&6öçFVçB"ÂFW‡B’’çWB†æWr¥4ôäö&¦V7B‚’çWB‚'&öÆR"Â&76—7FçB"’çWB‚&6öçFVçB"Â6’’“°¢f–Wr†æWr¥4ôäö&¦V7B‚’çWB‚&²"Â&ç7vW""’çWB‚'FW‡B"Â6’’“°¢VÖ—B‚&ç7vW""ÂæWr¥4ôäö&¦V7B‚’çWB‚'FW‡B"Â6’’“°¢&WGW&âG'VS°¢Ò6F6‚„W†6WF–öâR’²&WGW&âfÇ6S²Ğ¢Ğ¢ò¢¢WfW'’FööÂ6ÆÂæVVG2&W7VÇBÂÇ6òv†VâF†R'Vâv27WB–âF†RÖ–FFÆRâ¢ğ¢7FF–2fö–B&W—"„¥4ôä'&’Ò’F‡&÷w2¥4ôäW†6WF–öâ°¢f÷"†–çB’ÒÒæÆVæwF‚‚’Ò²’ãÒ²’ÒÒ’°¢¥4ôäö&¦V7BòÒÒævWD¥4ôäö&¦V7B†’“°¢–b‚&76—7FçB"æWVÇ2†òæ÷E7G&–ær‚'&öÆR"’’’6öçF–çVS°¢¥4ôä'&’BÒòæ÷D¥4ôä'&’‚'FööÅö6ÆÇ2"“°¢–b‡BÓÒçVÆÂ’6öçF–çVS°¢6WCÅ7G&–æsâ&W7VÇG2ÒæWr†6…6WCÃâ‚“°¢f÷"†–çB¢Ò’²²¢ÂÒæÆVæwF‚‚“²¢²²’°¢¥4ôäö&¦V7B"ÒÒæ÷D¥4ôäö&¦V7B†¢“°¢–b‡"ÒçVÆÂbb'FööÂ"æWVÇ2‡"æ÷E7G&–ær‚'&öÆR"’’’&W7VÇG2æFB‡"æ÷E7G&–ær‚'FööÅö6ÆÅö–B"’“°¢Ğ¢f÷"†–çB²Ò²²ÂBæÆVæwF‚‚“²²²²’°¢7G&–ær–BÒBævWD¥4ôäö&¦V7B†²’æ÷E7G&–ær‚&–B"“°¢–b‚&W7VÇG2æ6öçF–ç2†–B’’ÒçWB†æWr¥4ôäö&¦V7B‚’çWB‚'&öÆR"Â'FööÂ"’çWB‚'FööÅö6ÆÅö–B"Â–B¢çWB‚&6öçFVçB"Â%F†R7F÷VBv†–ÆRF†—2FööÂv2'Vææ–ærâ—G27F–öâÖ’÷"Ö’æ÷B†fR6ö×ÆWFVBâfW&–g’F†R7W'&VçB7FFR&Vf÷&RG'––ær—Bv–ââ"’“°¢Ğ¢&WGW&ã°¢Ğ¢Ğ¢7FF–2fö–BwVW72„¥4ôäö&¦V7B6‚Â7G&–ærW6W"Â7G&–ærç7vW"’°¢G'’°¢Æ—7CÅ7G&–æsâW6VBÒæWr'&”Æ—7CÃâ‚“°¢&ööÆVâ–2ÒfÇ6RÂf–ÆRÒfÇ6S°¢¥4ôä'&’bÒ6‚ævWD¥4ôä'&’‚'f–Wr"“°¢f÷"†–çB’ÒbæÆVæwF‚‚’Ò²’ãÒ²’ÒÒ’°¢¥4ôäö&¦V7B‚ÒbævWD¥4ôäö&¦V7B†’“°¢7G&–ær²Ò‚æ÷E7G&–ær‚&²"“°¢–b†²æWVÇ2‚'W6W""’’'&V³°¢–b†²æWVÇ2‚'FööÂ"’’W6VBæFB‡‚æ÷E7G&–ær‚'FööÂ"’“°¢–2ÃÒ²æWVÇ2‚&–Ör"“²f–ÆRÃÒ²æWVÇ2‚&f–ÆR"“°¢Ğ¢Æ—7CÅ7G&–æsâÂÒ–FV2ægFW"‡W6W"Âç7vW"ÂW6VBÂ–2Âf–ÆR“°¢–b†Âæ—4V×G’‚’’&WGW&ã°¢¥4ôäö&¦V7B—BÒæWr¥4ôäö&¦V7B‚’çWB‚&²"Â&–FV2"’çWB‚&Â"ÂæWr¥4ôä'&’†Â’“°¢7–æ6‡&öæ—¦VB†6‚’²bçWB†—B“²Ğ¢VÖ—B‚&–FV2"ÂæWr¥4ôäö&¦V7B‚’çWB‚&—FVÒ"Â—B’çWB‚&6†B"Â6‚æ÷E7G&–ær‚&–B"’’“°¢Ò6F6‚„W†6WF–öâ–væ÷&VB’·Ğ¢Ğ¢7FF–2f–æÂ'Vææ&ÆR–FÆRÒ6÷&S£§VæÆöC°¢7FF–2fö–BVæÆöB‚’°¢–b†'W7’’&WGW&ã°¢æWrF‡&VB‚‚’Óâ²Væv–æRæ¶–ÆÂ‚“²–b‚ÖöFVÇ2ç'Vææ–ær’6÷&U6W'f–6Rç7F÷†2“²Ò’ç7F'B‚“°¢Ğ¢7FF–2föÆF–ÆR–çBGW&ã°¢7FF–2fö–B7F÷ÆÂ‚’°¢GW&â²³°¢7F÷–ærÒG'VS°¢vVçBç7F÷‚“²7GVF–òç7F÷‚“²Væv–æRæ‡W''’‡G'VR“°¢vVçBÒÆ–v‡FW#²–b†ÒçVÆÂ’ç7F÷‚“°¢ç7vW$&÷fÂ†fÇ6R“°¢ç7vW%VW7F–öâ‚"‡7F÷VB’"“°¢'&÷w6W"æFöæR†fÇ6R“°¢Ğ¢7FF–2fö–BW6TÆö6Â…7G&–ærF‚Â7G&–ærW–W2Â7G&–æræÖR’°¢&Vg2æVF—B‚’çWE7G&–ær‚&Æö6ÅF‚"ÂF‚’çWE7G&–ær‚&Æö6ÄW–W2"ÂW–W2æ—4V×G’‚’ò"öæöæR"¢W–W2’çWE7G&–ær‚&Æö6ÄæÖR"ÂæÖR’çWE7G&–ær‚'F–W""Â&Æö6Â"’æÇ’‚“°¢æWrF‡&VB‚‚’Óâ²Væv–æRæ¶–ÆÂ‚“²6†ævVB‚“²v&Ò‚“²Ò’ç7F'B‚“°¢Ğ¢ò¢¢ÖöFVÂF†B6ÖRv—F†÷WBf—6–öâf–ÆRvWG2F†RöæRöb—G2fÖ–Ç’Â–b—B—2Ç&VG’öâF†R†öæRâ¢ğ¢7FF–2fö–Bf–æDW–W2‚’°¢G'’°¢¥4ôä'&’ÒÒÆ—7B‚&Ö–æR"“²&ööÆVâ&Æ–æBÒfÇ6S°¢f÷"†–çB’Ò²’ÂÒæÆVæwF‚‚“²’²²’&Æ–æBÃÒÒævWD¥4ôäö&¦V7B†’’æ÷E7G&–ær‚&W–W2"’æ—4V×G’‚“°¢–b‚&Æ–æB’&WGW&ã°¢¥4ôäö&¦V7BÖRÒÆ–'&'’ç&Vv—7FW"†æWrf–ÆR†2ævWDf–ÆW4F—"‚’Â&Æö6Â"’ÂæWrf–ÆR‡&Vb‚&Æö6ÅF‚"Â"öæöæR"’’“°¢–b†ÖRÒçVÆÂbbÖRæ÷E7G&–ær‚&W–W2"’æ—4V×G’‚’bbæWrf–ÆR‡&Vb‚&Æö6ÄW–W2"Â"öæöæR"’’æ—4f–ÆR‚’’6WE&Vb‚&Æö6ÄW–W2"ÂÖRævWE7G&–ær‚&W–W2"’“°¢Ò6F6‚„W†6WF–öâ–væ÷&VB’·Ğ¢Ğ¢ò¢¢ÆöG2F†RÖöFVÂ†VBöbF–ÖRÂ6òF†Rf—'7Bç7vW"6öÖW26ööæW"â¢ğ¢7FF–2fö–Bv&Ò‚’°¢–b‚fÆr‚&f7Dæ÷r"ÂfÇ6R’’²6WDfÆr‚&f7Dæ÷r"ÂG'VR“²6WE&Vb‚&ÆWfVÂ"Â&WFò"“²Ğ¢&ö÷7B‚“°¢–b†'W7’ÇÂVæv–æRç7FFRÒVæv–æRå2äôdb’&WGW&ã°¢–b‚ÖöFVÇ2ç&VG’‡F–W"‚’’bb&Vb‚&Væv–æUW&Â"Â""’æ—4V×G’‚’’&WGW&ã°¢7F÷–ærÒfÇ6S²f–æDW–W2‚“°¢6÷&U6W'f–6Rç7F'B†2“°¢v÷&²ç7V&Ö—B‚‚’Óâ²G'’²&ööÆVâ6öÆBÒVæv–æRç7FFRÒVæv–æRå2äôã²&ööÆVâf—'7BÒ&Vb„Væv–æRçGVæVB‡F–W"‚’’Â""’æ—4V×G’‚“²–b†f—'7Bbb†Væv–æRæw&†–72‚’ÇÂVæv–æRæ¶W&æVÇ2‚’’bb'W7’’²7FGW2Ò-yy]y=zryíyByMy½y’yíyMyz‚yyyÍzMy]yòzyÍy¢ÂzMz-yÒyy}z¢#²6†ævVB‚“²Væv–æRçGVæR‡F–W"‚’“²–b‚'W7’’7FGW2Ò"#²6†ævVB‚“²Ò–b†'W7’’&WGW&ã²Væv–æRæVç7W&R‚“²–b†Væv–æRçVç&÷fVâ‡F–W"‚’’’²7FGW2Ò-yy]y=zry½yíyByMzyy}y]z’z}y=yyíyByíyyzRÂzMz-yÒyy}z¢#²6†ævVB‚“²Væv–æRç&÷fR‡F–W"‚’“²–b‚'W7’’7FGW2Ò"#²6†ævVB‚“²–b†'W7’’&WGW&ã²Væv–æRæVç7W&R‚“²Ò–b†6öÆBÇÂf—'7B’Væv–æRç&–ÖR‚“²Ò6F6‚„W†6WF–öâ–væ÷&VB’·ÒÖ–âç&VÖ÷fT6ÆÆ&6·2†–FÆR“²Ö–âç÷7DFVÆ–VB†–FÆRÂ–çFVvW"ç'6T–çB‡&Vb‚&–FÆR"Â##"’’¢cÂ“²Ò“°¢Ğ ¢ò¢¢7VVG2Wâ–×÷'FVBÖöFVÂ'’—G6VÆbÂv†VâF†R†öæR—2öâv’Ôf’â¢ğ¢7FF–2fö–B&ö÷7B‚’°¢æG&ö–BææWBä6öææV7F—f—G”ÖævW"âÒ2ævWE7—7FVÕ6W'f–6R†æG&ö–BææWBä6öææV7F—f—G”ÖævW"æ6Æ72“°¢–b†âÓÒçVÆÂÇÂâæ—47F—fTæWGv÷&´ÖWFW&VB‚’’&WGW&ã°¢ÖöFVÇ2æfWF6„&ö÷7B‚‚’Óâ²–b‚'W7’’Væv–æRæ¶–ÆÂ‚“²6†ævVB‚“²Ò“°¢Ğ¢7FF–2fö–BF÷væÆöB‚’°¢6÷&U6W'f–6Rç7F'B†2“°¢æWrF‡&VB‚‚’Óâ°¢ÆöæuµÒBÒ³Ó°¢f÷"†–çB’Ò²’Âc²’²²’²òòÆ÷7B6öææV7F–öâ&W7VÖW2'’—G6VÆ`¢ÖöFVÇ2æF÷væÆöB‡F–W"‚’Â‚’Óâ²6†ævVB‚“²6÷&U6W'f–6R2Ò6÷&U6W'f–6RæÖS²–b‡2ÒçVÆÂbb7—7FVÔ6Æö6²çWF–ÖTÖ–ÆÆ—2‚’ÒE³Òâƒ’²E³ÒÒ7—7FVÔ6Æö6²çWF–ÖTÖ–ÆÆ—2‚“²2æ†öÆB‚“²6÷&U6W'f–6Rç&Vg&W6‚‚“²ÒÒ“°¢–b†ÖöFVÇ2ç7F÷ÇÂÖöFVÇ2æW'&÷"æ—4V×G’‚’ÇÂÖöFVÇ2æW'&÷"ç7F'G5v—F‚‚-yMy}yyy]z‚"’’'&V³°¢7—7FVÔ6Æö6²ç6ÆVWƒƒ“°¢–b†ÖöFVÇ2ç7F÷’'&V³°¢Ğ¢6†ævVB‚“°¢–b‚'W7’bbÖöFVÇ2ç&VG’‡F–W"‚’’’²ÆW'B„ÖöFVÇ2çF—FÆR‡F–W"‚’’²"yzy2y]yíy]y½yò"Â-yzMzz‚yÍyMz­y}yyÂyÍy=yz‚z-yÒz}yyRâ"“²v&Ò‚“²Ğ¢VÇ6R–b‚'W7’’6÷&U6W'f–6Rç7F÷†2“°¢Ò’ç7F'B‚“°¢Ğ ¢òòÒÒÒÒ†–FFVâ'&÷w6W#¢6Æ7VÆF–öç2ÂæBvW2F†BæVVB67&—G2Fò6†÷rF†V—"FW‡BÒÒÒĞ¢7W&W74Æ–çB‚%6WD¦f67&—DVæ&ÆVB"¢7FF–2vV%f–WrvV"‚’°¢vV%f–WrrÒæWrvV%f–Wr†2“°¢vV%6WGF–æw22ÒrævWE6WGF–æw2‚“°¢2ç6WD¦f67&—DVæ&ÆVB‡G'VR“²2ç6WDÆÆ÷tf–ÆT66W72†fÇ6R“²2ç6WDÆÆ÷t6öçFVçD66W72†fÇ6R“°¢2ç6WEW6W$vVçE7G&–ær…vV"åT“°¢&WGW&âs°¢Ğ¢7FF–27G&–ærVçV÷FR…7G&–ærb’²G'’²&WGW&âbÓÒçVÆÂÇÂbæWVÇ2‚&çVÆÂ"’ò""¢æWr¥4ôä'&’‚%²"²b²%Ò"’ævWBƒ’çFõ7G&–ær‚“²Ò6F6‚„¥4ôäW†6WF–öâR’²&WGW&âc²ÒĞ ¢7FF–27G&–ær§2…7G&–ær6öFR’F‡&÷w2W†6WF–öâ°¢6ö×ÆWF&ÆTgWGW&SÅ7G&–æsâbÒæWr6ö×ÆWF&ÆTgWGW&SÃâ‚“°¢vV%f–WuµÒ‚ÒæWrvV%f–Wu³Ó°¢Ö–âç÷7B‚‚’Óâ°¢vV%f–WrrÒ…³ÒÒvV"‚“°¢rævWE6WGF–æw2‚’ç6WD&Æö6´æWGv÷&´ÆöG2‡G'VR“°¢ræWfÇVFT¦f67&—B‚"†gVæ7F–öâ‚—·f"ÃÕµÓ¶6öç6öÆRæÆösÖgVæ7F–öâ‚—´ÂçW6‚…µÒæÖæ6ÆÂ†&wVÖVçG2ÆgVæ7F–öâ‡‚—·&WGW&âG—VöbƒÓÒvö&¦V7Bsô¥4ôâç7G&–æv–g’‡‚“¥7G&–ær‡‚—Ò’æ¦ö–â‚rr’—Ó² ¢²'G'—·f"#ÒƒÆWfÂ’‚"²¥4ôäö&¦V7BçV÷FR†6öFR’²"“¶–b‡"Ó×VæFVf–æVB”ÂçW6‚‡G—Vöb#ÓÒvö&¦V7Bsô¥4ôâç7G&–æv–g’‡"“¥7G&–ær‡"’“·&WGW&âÂæ¦ö–â‚uÅÆâr—Ö6F6‚†R—·&WGW&âtW'&÷#¢r¶RæÖW76vW×Ò’‚’"ÂbÓâbæ6ö×ÆWFR‡VçV÷FR‡b’’“°¢Ò“°¢G'’²7G&–ær"ÒbævWBƒ"ÂF–ÖUVæ—Bå4T4ôäE2“²&WGW&â"æ—4V×G’‚’ò"†æò÷WGWB’"¢#²Ğ¢6F6‚…F–ÖV÷WDW†6WF–öâR’²F‡&÷ræWrW†6WF–öâ‚'F†R6Æ7VÆF–öâFöö²FöòÆöær"“²Ğ¢f–æÆÇ’²Ö–âç÷7B‚‚’Óâ²–b†…³ÒÒçVÆÂ’…³ÒæFW7G&÷’‚“²Ò“²Ğ¢Ğ¢ò¢¢vRF†BG&w2–â4BvWG2F†RÆ–'&'’–ç6–FR—BÂ6òF†B—BÇ6òv÷&·2v—F†÷WBF†R–çFW&æWBâ¢ğ¢7FF–27G&–ær6öÆ–B…7G&–ær‡FÖÂ’°¢–b‚‡FÖÂæ6öçF–ç2‚%D…$TRâ"’’&WGW&â‡FÖÃ°¢7G&–ærBÒ‡FÖÂç&WÆ6TÆÂ‚"ƒö—2“Ç67&—EµãåÒ§7&3ÕµãåÒ§F‡&VUµãåÒ£åÅÇ2£Â÷67&—Câ"Â""’ç&WÆ6TÆÂ‚"ƒö—2“Ç67&—EµãåÒ§G—SÕµÂ"uÓö–×÷'FÖµãåÒ£ââ£óÂ÷67&—Câ"Â""’ç&WÆ6TÆÂ‚"ƒöÒ•åÅÇ2¦–×÷'Bâ§F‡&VRâ¢B"Â""’ç&WÆ6TÆÂ‚"ƒö’“Ç67&—BG—SÕµÂ"uÖÖöGVÆUµÂ"uÓâ"Â#Ç67&—Câ"“°¢G'’„–çWE7G&VÒ’Ò2ævWD76WG2‚’æ÷Vâ‚'F‡&VRæ§2"’’°¢7G&–ærÆ–"Ò#Ç67&—CâƒÆWfÂ’†æWrFW‡DFV6öFW"‚’æFV6öFR…V–çC„'&’æg&öÒ†Fö"…Â""²æG&ö–BçWF–Âä&6ScBæVæ6öFUFõ7G&–ær…vV"ç&VDÆÂ†’ÂÃÂ#’ævWD'—FW2‚%UDbÓ‚"’ÂæG&ö–BçWF–Âä&6ScBääõõu$’²%Â"’ÆgVæ7F–öâ†2—·&WGW&â2æ6†$6öFTBƒ—Ò’’“Â÷67&—Câ#°¢–çBBÒBçFôÆ÷vW$66R„Æö6ÆRå$ôõB’æ–æFW„öb‚#Ç67&—B"“°¢&WGW&âBÂòB¢Bç7V'7G&–ærƒÂB’²Æ–"²Bç7V'7G&–ær†B“°¢Ò6F6‚„”ôW†6WF–öâR’²&WGW&â‡FÖÃ²Ğ¢Ğ¢ò¢¢öæÇ’6öÖRÆ–æW2öb6fVBvR6†ævS¢6V6öæG2öbw&—F–æræBæ÷BÖ–çWFW2â¢ğ¢7FF–27G&–ærF6„…7G&–æræÖRÂ7G&–ærf–æBÂ7G&–ærWB’F‡&÷w2W†6WF–öâ°¢¥4ôä'&’ÒÆ—7B‚&2"“²f–ÆR7&2ÒçVÆÃ°¢f÷"†–çB’Ò²’ÂæÆVæwF‚‚“²’²²’–b†ævWD¥4ôäö&¦V7B†’’æ÷E7G&–ær‚&æÖR"’æWVÇ4–væ÷&T66R†æÖR’ÇÂæÆVæwF‚‚’ÓÒ’7&2ÒæWrf–ÆR„7F—f—G’æf–ÆR†ævWD¥4ôäö&¦V7B†’’ævWE7G&–ær‚&–B"’’ævWEF‚‚’²"ç7&2"“°¢–b‡7&2ÓÒçVÆÂÇÂ7&2æ—4f–ÆR‚’’F‡&÷ræWrW†6WF–öâ‚'F†W&R—2æò6fVBvRæÖVB"²æÖR²"â6VæBF†Rv†öÆRvR2‡FÖÂâ"“°¢&WGW&â6fT†æÖRÂ&ö¦V7BæVF—B‡6ÇW'‡7&2’Âf–æBÂWB’“°¢Ğ¢ò¢¢6fW2ÖFRæB÷Vç2—Böæ6R÷WBöb6–v‡BÂ6òF†BF†RÖöFVÂ†V'2&÷WB—G2÷vâÖ—7F¶W2â¢ğ¢7FF–27G&–ær6fT…7G&–æræÖRÂ7G&–ær‡FÖÂ’F‡&÷w2W†6WF–öâ°¢–b†æÖRæ—4V×G’‚’’F‡&÷ræWrW†6WF–öâ‚&æÖR—2Ö—76–ær"“°¢–b‚‡FÖÂçFôÆ÷vW$66R‚’æ6öçF–ç2‚#Â"’ÇÂ‡FÖÂæÆVæwF‚‚’Âƒ’F‡&÷ræWrW†6WF–öâ‚&‡FÖÂ×W7B&R6ö×ÆWFRvR"“°¢–b‚‡FÖÂçFôÆ÷vW$66R‚’æ6öçF–ç2‚'f–Ww÷'B"’’‡FÖÂÒ#ÂFö7G—R‡FÖÃãÆÖWF6†'6WC×WFbÓƒãÆÖWFæÖS×f–Ww÷'B6öçFVçCÒwv–GFƒÖFWf–6R×v–GF‚Æ–æ—F–Â×66ÆSÓsâ"²‡FÖÂç&WÆ6Tf—'7B‚"ƒö’“ÂFö7G—UµãåÒ£â"Â""“°¢‡FÖÂÒ7V72ç7G&–v‡B†‡FÖÂ“°¢f–æÂ7G&–æuµÒ÷vâÒ‡FÖÂç7Æ—B‚%Æâ"ÂÓ“²f–æÂ7G&–ær&rÒ‡FÖÃ°¢‡FÖÂÒ6öÆ–B†‡FÖÂ“°¢¥4ôä'&’ÒÆ—7B‚&2"’Â²ÒæWr¥4ôä'&’‚“°¢7G&–ær–BÒ&"²7—7FVÒæ7W'&VçEF–ÖTÖ–ÆÆ—2‚“°¢f÷"†–çB’Ò²’ÂæÆVæwF‚‚“²’²²’–b†ævWD¥4ôäö&¦V7B†’’æ÷E7G&–ær‚&æÖR"’æWVÇ4–væ÷&T66R†æÖR’’–BÒævWD¥4ôäö&¦V7B†’’ævWE7G&–ær‚&–B"“²VÇ6R²çWB†ævWB†’’“°¢f–ÆR7&2ÒæWrf–ÆR„7F—f—G’æf–ÆR†–B’ævWEF‚‚’²"ç7&2"“°¢–b‡7&2æ—4f–ÆR‚’bb6ÇW'‡7&2’æWVÇ2‡&r’’F‡&÷ræWrW†6WF–öâ‚'F†—2—2W†7FÇ’F†RvRF†BÇ&VG’f–ÆVBâ6†ævRF†RÆ–æW2F†B&Rw&öæs¢6ÆÂ7&VFUöv—F‚æÖRÂf–æBæBWBâ"“°¢7—B„7F—f—G’æf–ÆR†–B’Â‡FÖÂ“²7—B‡7&2Â&r“°¢6fTÆ—7B‚&2"Â²çWB†æWr¥4ôäö&¦V7B‚’çWB‚&–B"Â–B’çWB‚&æÖR"ÂæÖR’çWB‚'G2"Â7—7FVÒæ7W'&VçEF–ÖTÖ–ÆÆ—2‚’’’“°¢VÖ—B‚&"ÂæWr¥4ôäö&¦V7B‚’çWB‚&–B"Â–B’çWB‚&æÖR"ÂæÖR’“°¢f–Wr†æWr¥4ôäö&¦V7B‚’çWB‚&²"Â&"’çWB‚&–B"Â–B’çWB‚&æÖR"ÂæÖR’“°¢òòâW'&÷"–ç6–FRF†R4BÆ–'&'’—2&W÷'FVBBF†RÆ–æRöbF†RvRF†B6ÆÆVB—@¢–çB†VBÒ‡FÖÂçFôÆ÷vW$66R„Æö6ÆRå$ôõB’æ–æFW„öb‚#Ç67&—B"“°¢7G&–ær7’Ò#Ç67&—CæFDWfVçDÆ—7FVæW"‚vW'&÷"rÆgVæ7F–öâ†R—·f"ÓÒö6†V6µÅÂç—UÅÂæ–çfÆ–EÅÂó¢…ÅÆB²’òæW†V2‚†RæW'&÷"bfRæW'&÷"ç7F6²—ÇÂrr“¶–b†Ò–6öç6öÆRæW'&÷"‚tr¶Õ³Ò²rr¶RæÖW76vR—Ò“Â÷67&—Câ#°¢7G&–ærvRÒ†VBÂò‡FÖÂ¢‡FÖÂç7V'7G&–ærƒÂ†VB’²7’²‡FÖÂç7V'7G&–ær††VB“°¢7FGW2Ò-yízyzRy]yíy}zMz’zy-yyy]z¢#²VÖ—B‚'7FvR"ÂæWr¥4ôäö&¦V7B‚’çWB‚'B"Â-yízyzRy]yíy}zMz’zy-yyy]z¢"’“°¢Æ—7CÅ7G&–æsâW''2Ò6öÆÆV7F–öç2ç7–æ6‡&öæ—¦VDÆ—7B†æWr'&”Æ—7CÃâ‚’“°¢6ö×ÆWF&ÆTgWGW&SÅ7G&–æsâbÒæWr6ö×ÆWF&ÆTgWGW&SÃâ‚“°¢vV%f–WuµÒ‚ÒæWrvV%f–Wu³Ó°¢Ö–âç÷7B‚‚’Óâ°¢vV%f–WrrÒ…³ÒÒvV"‚“°¢rævWE6WGF–æw2‚’ç6WDFöÕ7F÷&vTVæ&ÆVB‡G'VR“°¢ræÆ–÷WBƒÂÂƒÂ#3“°¢rç6WEvV$6‡&öÖT6Æ–VçB†æWrvV$6‡&öÖT6Æ–VçB‚’°¢÷fW'&–FRV&Æ–2&ööÆVâöä6öç6öÆTÖW76vR„6öç6öÆTÖW76vRÒ’²–b†ÒæÖW76vTÆWfVÂ‚’ÓÒ6öç6öÆTÖW76vRäÖW76vTÆWfVÂäU%$õ"bbW''2ç6—¦R‚’Âb’²7G&–ærBÒÒæÖW76vR‚“²–çBâÒÒæÆ–æTçVÖ&W"‚“²–b‡Bç7F'G5v—F‚‚$"’’²âÒ–çFVvW"ç'6T–çB‡Bç7V'7G&–ærƒ"ÂBæ–æFW„öb‚rr’’“²BÒBç7V'7G&–ær‡Bæ–æFW„öb‚rr’²“²Ò7G&–ærRÒ&Æ–æR"²â²#¢"²vV"æ7WB‡BÂ#’²†ââbbâÃÒ÷vâæÆVæwF‚ò"F†R6öFRF†W&S¢"²vV"æ7WB†÷vå¶âÒÒçG&–Ò‚’Âc’¢""“²7G&–ær²ÒBç&WÆ6R‚%Væ6Vv‡B"Â""“²&ööÆVâ†BÒfÇ6S²f÷"†–çBÒ²ÂW''2ç6—¦R‚“²²²’–b†W''2ævWB‡’æ6öçF–ç2…vV"æ7WB†²Âc’’’²†BÒG'VS²–b†ÒæÖW76vR‚’ç7F'G5v—F‚‚$"’’W''2ç6WB‡ÂR“²Ò–b‚†B’W''2æFB†R“²Ò&WGW&âG'VS²Ğ¢Ò“°¢ræÆöDFFv—F„&6UU$Â‚&‡GG3¢òö6†V6²ç—Ræ–çfÆ–Bò"ÂvRÂ'FW‡Bö‡FÖÂ"Â'WFbÓ‚"ÂçVÆÂ“°¢Ö–âç÷7DFVÆ–VB‚‚’ÓâræWfÇVFT¦f67&—B‚&Fö7VÖVçBæ&öG“öFö7VÖVçBæ&öG’æ–ææW%FW‡BæÆVæwF‚¶Fö7VÖVçBçVW'•6VÆV7F÷$ÆÂ‚v6çf2Æ'WGFöâÆ–çWBÇ7frÆ–Örr’æÆVæwFƒ£"ÂbÓâbæ6ö×ÆWFR‡b’’Â#S“°¢Ò“°¢7G&–ær6†÷vâÒ##°¢G'’²6†÷vâÒbævWBƒ’ÂF–ÖUVæ—Bå4T4ôäE2“²Ò6F6‚…F–ÖV÷WDW†6WF–öâR’²W''2æFB‚'F†RvRg&÷¦R"“²Òf–æÆÇ’²Ö–âç÷7B‚‚’Óâ²–b†…³ÒÒçVÆÂ’…³ÒæFW7G&÷’‚“²Ò“²Ğ¢–b‚#"æWVÇ2‡6†÷vâ’bbW''2æ—4V×G’‚’’W''2æFB‚'F†RvR—2V×G’"“°¢&WGW&âW''2æ—4V×G’‚’ò%6fVBæB÷Vç2v—F†÷WBW'&÷'2âF†RW6W"†2'WGFöâFò÷Vâ—Bâ"¢$W'&÷#¢6fVBÂ'WB—B†2&ö&ÆV×3¥Æâ"²7G&–æræ¦ö–â‚%Æâ"ÂW''2’²%Æäf—‚öæÇ’v†B—2w&öærâFòæ÷Bw&—FRF†Rv†öÆRvRv–ã¢6ÆÂ7&VFUöv—F‚F†R6ÖRæÖRÂf–æBÒF†RW†7BÆ–æW2Fò6†ævRÂWBÒF†RæWrÆ–æW2â#°¢Ğ ¢7FF–27G&–ær&VæFW"…7G&–ærW&Â’°¢–b‚W&ÂæÖF6†W2‚"ƒö’•æ‡GG3ó¢òòâ¢"’’W&ÂÒ&‡GG3¢òò"²W&Ã°¢f–æÂ7G&–ærRÒW&Ã°¢G'’²vV"æwV&B†æWr¦fææWBåU$Â‡R’“²Ò6F6‚„W†6WF–öâR’²&WGW&âçVÆÃ²Ğ¢6ö×ÆWF&ÆTgWGW&SÅ7G&–æsâbÒæWr6ö×ÆWF&ÆTgWGW&SÃâ‚“°¢vV%f–WuµÒ‚ÒæWrvV%f–Wu³Ó°¢Ö–âç÷7B‚‚’Óâ°¢vV%f–WrrÒ…³ÒÒvV"‚“°¢rævWE6WGF–æw2‚’ç6WDFöÕ7F÷&vTVæ&ÆVB‡G'VR“²rævWE6WGF–æw2‚’ç6WD&Æö6´æWGv÷&´–ÖvR‡G'VR“°¢ræÆ–÷WBƒÂÂƒÂ#3“°¢rç6WEvV%f–Wt6Æ–VçB†æWrvV%f–Wt6Æ–VçB‚’°¢&ööÆVâöæ6S°¢÷fW'&–FRV&Æ–2&ööÆVâ6†÷VÆD÷fW'&–FUW&ÄÆöF–ær…vV%f–WrbÂvV%&W6÷W&6U&WVW7B"’²&WGW&â7G&–ærçfÇVTöb‡"ævWEW&Â‚’ævWE66†VÖR‚’’ç7F'G5v—F‚‚&‡GG"“²Ğ¢÷fW'&–FRV&Æ–2fö–BöåvTf–æ—6†VB…vV%f–WrbÂ7G&–ær‚’°¢–b†öæ6R’&WGW&ã°¢öæ6RÒG'VS°¢Ö–âç÷7DFVÆ–VB‚‚’Óâ²–b‚bæ—4FöæR‚’’bæWfÇVFT¦f67&—B‚&Fö7VÖVçBæ&öG“öFö7VÖVçBæ&öG’æ–ææW%FW‡C¢rr"Â"Óâbæ6ö×ÆWFR‡VçV÷FR‡"’’“²ÒÂƒ“°¢Ğ¢Ò“°¢ræÆöEW&Â‡R“°¢Ò“°¢G'’²&WGW&âbævWBƒ#"ÂF–ÖUVæ—Bå4T4ôäE2’ç&WÆ6TÆÂ‚%ÅÆç³2ÇÒ"Â%ÆåÆâ"’çG&–Ò‚“²Ò6F6‚„W†6WF–öâR’²&WGW&âçVÆÃ²Ğ¢f–æÆÇ’²bæ6æ6VÂ‡G'VR“²Ö–âç÷7B‚‚’Óâ²–b†…³ÒÒçVÆÂ’…³ÒæFW7G&÷’‚“²Ò“²Ğ¢Ğ§Ğ 