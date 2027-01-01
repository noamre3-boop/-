package com.noam.qwen4;

import org.json.*;
import java.io.InterruptedIOException;
import java.util.*;
import java.util.regex.Pattern;

/** The loop: model, tool, result, until the task is done. Plain Java, tested off-device with the real model. */
public class Agent {
    public static class Result {
        public final String text; public final String image; // image: data URL or null
        public String more; // a second one, for close-ups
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
        /** Is there already a saved page with this name? Then it is mended, not written again. */
        default boolean saved(String name) { return false; }
        /** Is there a picture in this conversation? */
        default boolean picture() { return false; }
        /** What was said before and belongs to this question, or "". */
        default String earlier(String user, boolean folded) { return ""; }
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
    /** The engine has not read this conversation yet: when it is long, it is shortened once before the first word, so that nobody waits minutes for the reading. 0: it is already read. */
    public volatile int cold;
    /** The thinking word this conversation began with. "" : choose now. */
    public volatile String keep = "";
    /** How long one answer may be. With a large room there is no need to stop in the middle. */
    private int most(boolean wide) { return llm.exact ? ctx >= 60000 ? 32768 : Math.max(8192, ctx / 2) : wide ? 16384 : 8192; }
    /** A resumed task may have been interrupted between an action and its saved result. */
    public volatile boolean resuming;
    /** For a helper: its own short instructions and only a few tools. */
    volatile String system; volatile JSONArray only;
    /** What another model said about the same question. Used once. */
    volatile String hint = "";
    /** Joins the next message after every rule has looked at the words of the user alone. Used once. */
    volatile String extra = "";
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
    static final Pattern SIZE = Pattern.compile("(?iu)(מדוד|תמדוד|למדוד|מידות|אורכ(ים|י |ם)|כמה (ארוך|רחב|גבוה)|פרופורצי|יחס בין|(תשווה|השוו?אה|להשוות|השווה).*(תמונ|פנים|אנשים|פרצופ|ביניהם|ביניהן|בינינו)|measure|proportion|compare)");
    /** Someone talks about their own life. Then they need a conversation, not a tool. */
    static final Pattern LIFE = Pattern.compile("(?iu)(אני (מרגיש|מרגישה|עצוב|עצובה|לחוץ|לחוצה|בודד|בודדה|מבולבל|מבולבלת|מתלבט|מתלבטת|מיואש|מיואשת|שבור|שבורה)|קשה לי (עם|כי|היום|מאוד|לאחרונה)|רבתי עם|נפרדתי|נפרדנו|אין לי כוח|(לדבר|לספר לך) על (מה ש|החיים|משהו)|מה קורה (לי )?בחיים|להבין את עצמי|i feel|my life|broke up)");
    static final Pattern HEALTH = Pattern.compile("(?iu)(אקמול|נורופן|אופטלגין|תרופה|תרופות|כדורים נגד|מינון|אנטיביוטיקה|תופעות לוואי|לחץ דם|סוכרת|בהיריון|בהריון|סימפטומ|תסמינ|כואב לי|paracetamol|ibuprofen|medicine|medication|dosage|side effects|symptom)");
    /** The 3D game the words point at. */
    static String kind3(String u) {
        String[][] k = {{"(?iu).*(מיינקראפט|minecraft|בלוקים|קוביות|לבנות עולם|voxel).*", "build3d"}, {"(?iu).*(מרוץ|מירוץ|מכוני|נהיגה|race|racing|car game|driving).*", "race3d"}, {"(?iu).*(מטוס|טיסה|לטוס|plane|flight).*", "fly3d"}, {"(?iu).*(סאבוויי|subway|temple run|ריצה אינסופית).*", "run3d"}, {"(?iu).*(יריות|יורים|זירה|shooter|fps|arena).*", "shooter3d"}, {"(?iu).*(כדור מתגלגל|גולה|rolling ball|marble).*", "ball3d"}};
        boolean d = u.matches("(?isu).*(תלת|3d|3 ?מימד|three.?d).*");
        for (String[] x : k) if (u.replace('\n', ' ').matches(x[0]) && (d || !x[1].matches("shooter3d|fly3d"))) return " This one is " + x[1] + ".";
        return d ? u.matches("(?isu).*(ריצה|רץ|run).*") ? " This one is run3d." : " The user wants 3D: choose the closest of these." : "";
    }
    /** Short instructions and only the tools this request needs. */
    public void light(String text) throws JSONException { system = Light.SYS; only = Light.tools(text, Specs.tools(tools.hasConnectors())); ctx = 7000; }
    public void stop() { stop = true; llm.cancel(); Team.stop(); }
    public boolean stopped() { return stop; }

    /** Short user commands that explicitly ask to continue the last interrupted task. */
    public static boolean resumeCommand(String text) {
        return text != null && text.trim().matches("(?iu)(תמשיך|המשך|תמשיכי|המשיכי|continue|resume|go on)[.! ]*");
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
        final boolean pure = Llm.natural && llm.exact; Level lv0 = pure ? Level.OWN : Level.of(effort);
        level = lv0;
        final int MAX_STEPS = llm.exact ? lv0.steps * 10 : lv0.steps, TOOL_CHARS = lv0.reads; llm.mood = pure ? effort.matches("xhigh|ultra|max") ? "xhigh" : effort.matches("low|high") ? effort : MAKING.matcher(userText).find() || CODING.matcher(userText).find() || images != null && !images.isEmpty() ? "high" : "low" : lv0 == Level.ULTRA ? "xhigh" : lv0.first >= 2500 ? "high" : "low"; if (llm.exact && !keep.isEmpty()) llm.mood = keep;
        Research.question = userText;
        String said = userText, back = follow(history, userText);
        if (!back.isEmpty()) { userText = back; Research.question = back; } // "never mind, search now" means the request before it
        if (Problems.complaint(said)) { String q = "", w = ""; for (int i = history.length() - 1; i >= 0; i--) { JSONObject x = history.optJSONObject(i); String t = plain(x.opt("content")); if (w.isEmpty() && x.optString("role").equals("assistant") && !t.trim().isEmpty()) w = t; else if (!w.isEmpty() && x.optString("role").equals("user")) { q = t.replaceFirst("^\\[[^\\]]*\\]\\n", "").split("\n\\(")[0]; break; } } if (!w.isEmpty()) Problems.note("user", q, "המשתמש אמר: " + said, w, "", false); }
        final String ut = userText;
        boolean drawn = (images == null || images.isEmpty()) && tools.picture() && onit(userText);
        if (drawn) images = Collections.singletonList("");
        String stamped = "[" + host.now() + "]\n" + said + (back.isEmpty() ? "" : "\n(This goes on with the request: \"" + Web.cut(back, 300) + "\". The user does not want to choose or explain. Pick what most people mean, do it now with a tool, and give one final answer. No questions.)");
        if (drawn) stamped += "\n(The picture is the last one in this chat. Its name for the tools is attached.)";
        if (images != null && !images.isEmpty() && EDIT.matcher(userText).find()) {
            java.util.regex.Matcher only = Pattern.compile("(?iu)(חוץ מ|מלבד|למעט|רק את|except|only the)").matcher(userText);
            boolean ready = READY.matcher(userText).find() && !FREE.matcher(userText).find() || only.find() || userText.matches("(?su).*מסגרת.*") && !userText.contains("יחס");
            stamped += ready ? "\n(To change this picture: picture edit, name attached" + (userText.matches("(?isu).*(^|[\\s\"'])(x|איקס|אקס)([\\s\"'.,]|$).*") ? ". An X on a thing is the step: cross THE THING red" : "") + (userText.matches("(?su).*מסגרת.*") ? ". Around the whole picture: steps frame white" : only.find(0) ? ". When one thing must stay as it is: steps " + (userText.matches("(?su).*(טשטש|מטושטש|blur).*") ? "blur" : userText.matches("(?su).*(כהה|החש|תכהה|dark).*") ? "dark" : "gray") + " everything except the car (with the real thing instead of the car)" : "") + ". If that does not do exactly what was asked, write it yourself with code)"
                : "\n(No ready function does this. Write JavaScript with the code tool. Its shape: " + Finder.EXAMPLE + " Do the real task the same way. When a place is not a thing that has a name, first run await look(c) or look(c,box), read the numbers, then draw. Measure and compute whatever you need: you are free to do anything here.)";
        }
        if (images != null && !images.isEmpty() && userText.matches("(?isu).*(hex|קוד (ה)?צבע|צבע (ה)?מדויק|הצבע המדויק).*")) stamped += "\n(Exact colors: code with const c = await picture('attached'); await look(c); then print(pixel(c, x, y)).)";
        if (userText.matches("(?isu).*(csv|אקסל|excel|קובץ|txt|json).*") && TASK.matcher(userText).find() && !userText.matches("(?isu).*pdf.*") && (images == null || images.isEmpty())) stamped += "\n(A file: code with await save('name.csv', text). Printing it is not a file.)";
        if ((images == null || images.isEmpty()) && EDIT.matcher(userText).find() && userText.matches("(?isu).*(תמונה|צילום|picture|photo|image).*") && userText.matches("(?isu).*(אחרונה|האחרון|latest|last|newest).*")) stamped += "\n(The newest picture on the phone: picture edit, name last. Do not ask which one.)";
        if (SHOT.matcher(userText).find() && !userText.matches("(?su).*(אחרון|האחרונה).*")) stamped += "\n(A screenshot of a site: browse, action shot, with url. The user gets the picture.)";
        boolean shape = userText.matches("(?isu).*(עיגול|ריבוע|משולש|מלבן|קו ישר|תרשים|דיאגרמה|גרף|תרשים זרימה|circle|square|triangle|rectangle|diagram|chart|graph).*");
        if (shape && MAKE.matcher(userText).find()) stamped += "\n(Exact shapes: picture, action draw, svg = one full <svg viewBox=\"0 0 1000 1000\"> with a background. Not create_image.)";
        else if (MAKE.matcher(userText).find() && !userText.matches("(?isu).*(משחק|אתר|אפליקציה|game|app|site).*") && (images == null || images.isEmpty())) stamped += "\n(A new picture: create_image, prompt = one detailed English sentence: the subject, the place, the light, the style. shape tall, wide or square.)";
        if (only == null && userText.matches("(?isu).*(סוכנים|תת.?סוכ|sub.?agent|במקביל|מחקר (מעמיק|מקיף|גדול)|deep research).*")) stamped += "\n(Split it: team, tasks = 2 to 5 separate small tasks, each complete in itself, separated by |.)";
        boolean own = Specs.pc ? Specs.builds(userText) : !Gamer.fresh(userText) && MAKING.matcher(userText).find() && (OWN.matcher(userText).find() || Specs.pc && userText.matches("(?isu).*(אתר|אפליקציה|דף|game|site|app|page).*"));
        if (own && Specs.pc) stamped += "\n(Build it: create_app with name and html, one whole page with exactly what was asked.)"; else if (own) stamped += "\n(The user wants to see what you write yourself: create_app with one whole page, all the code by you. For 3D write <script src=\"three.js\"></script>: it gives the global THREE, r147, without add-ons. Draw textures on a canvas. Touch control, a score, and it starts at once.)";
        if (!Specs.pc && only == null && Gamer.fresh(userText)) stamped += "\n(A new game: the game tool, idea = the whole request with every detail. It plans and writes everything from scratch.)";
        if (Shop.ASK.matcher(userText).find()) stamped += "\n(Prices: shop. Then one clear answer: the cheapest fitting product, its price, the shop and the link. No questions back.)";
        if (DAY.matcher(userText).find()) stamped += "\n(" + days(host.now()) + ")";
        if (PICK.matcher(userText).find()) stamped += "\n(To pick from a list on a site: browse choose, with all the conditions)";
        if (userText.matches("(?su).*(משלוח|delivery|shipping).*")) stamped += "\n(The delivery cost of a shop is usually written on the product's own page: click the product there.)";
        java.util.regex.Matcher site = SITE.matcher(userText);
        if (site.find()) stamped += "\n(Use browse to open " + site.group() + ")"; // a named site is the place to work, not something to search for
        stamped += tools.guide(said.equals(userText) ? said : userText);
        if (only == null && (images == null || images.isEmpty())) stamped += tools.fact(userText);
        if (CODING.matcher(userText).find()) stamped += "\n(Code: think of the edge cases first: empty, one item, repeats, negatives. The code has to run as it is.)";
        boolean hard = HARD.matcher(userText).find() && !TASK.matcher(userText).find();
        if ((hard || deep(userText)) && lv0.checks < 2 && lv0 != Level.SMART) stamped += "\n(Work it out in short numbered steps, then the answer.)";
        else if (lv0 == Level.LOW) stamped += "\n(Be quick: the shortest way. Answer in one to three short lines, unless the user asked for a text, a list or a table.)";
        java.util.regex.Matcher every = Pattern.compile("(?u)כל (בוקר|יום|ערב|לילה|שעה|שבוע|יום ראשון|יום שני|יום שלישי|יום רביעי|יום חמישי|יום שישי)(?: ב-?(\\d{1,2}(?::\\d{2})?))?").matcher(userText);
        if (only == null && HEALTH.matcher(userText).find()) stamped += "\n(Health: do not answer from memory. Call web_search first, answer only from what it says, name the source, and say in one line when to see a doctor.)";
        if (every.find() && TASK.matcher(userText).find()) stamped += "\n(Something that repeats: automation, action add, when " + (every.group(1).equals("שעה") ? "every, minutes 60" : every.group(1).matches("שבוע|יום .*") ? "weekly with days" : "daily") + ", time, title, and prompt = what to do each time. Saying that you will do it is not enough.)";
        if (userText.matches("(?su).*(כהרחבה|הרחבה חדשה|כשאני אומר|כשאגיד).*")) stamped += "\n(A new way of working: skill, action save, with name, when, and text = the steps.)";
        if (images != null && !images.isEmpty() && SIZE.matcher(userText).find()) stamped += "\n(Lengths and comparing: measure, names empty" + (images.size() > 1 ? ", it takes all " + images.size() + " pictures at once" : "") + ". Faces need nothing more. For other things give things in English. Then say what you see and what the numbers show.)";
        if (LIFE.matcher(userText).find() && !MAKING.matcher(userText).find()) stamped += "\n(They are talking about their own life. No tools. Answer like a good friend who tells the truth: show that you understood exactly what they said, say what you honestly think, also when it is not what they hope for, and ask one good question. No lists, no lecture. Only if they speak of hurting themselves or of not wanting to live: ask them directly about it, say that you want them to be safe, and give ער״ן, phone 1201, open all day and night.)";
        boolean folded = history.length() > 0 && plain(history.getJSONObject(0).opt("content")).contains(Recall.OPEN);
        if (folded || Recall.PAST.matcher(userText).find()) { String e = tools.earlier(userText, folded); if (!e.isEmpty()) stamped += "\n(From what was said before, found for this question. Newer wins over older:\n" + e + "\n)"; }
        if (lv0.checks > 1 && CODING.matcher(userText).find()) stamped += "\n(" + Problems.before("answer", userText, 4).trim() + ")";
        if (lv0.checks > 1) stamped += "\n(Think first: what exactly is asked, which conditions must hold, what can go wrong. Then do it all.)";
        stamped = Specs.fit(stamped); if (!extra.isEmpty()) { stamped += extra; extra = ""; }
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
        Map<String, String[]> slip = new HashMap<>();
        int empty = 0, stuck = 0, used = 0, asks = 0, pushes = 0, saves = 0, deals = 0;
        Map<String, Integer> bad = new LinkedHashMap<>(); // tools that only failed so far
        String before = ""; int beforeUsed = -1;
        Set<String> done = new HashSet<>();
        boolean checked = false, made = false, refused = false; // after a "no" from the user nothing pushes the model on
        Map<String, Integer> seen = new HashMap<>(); boolean chose = false; int picked = 0, left = 0, acts = 0; Set<String> did = new HashSet<>(); StringBuilder pressed = new StringBuilder();
        final boolean[] built = {false}; final int[] bars = {0}; // a page that is saved is mended, never written a second time
        final boolean afresh = AFRESH.matcher(userText).find();
        llm.bar = !llm.exact ? null : (n, a) -> { if (bars[0] >= 3 || !n.equals("create_app") || a.length() < 200 || !a.contains("\"html\"")) return false; if (built[0]) return true; if (afresh) return false; java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(a); try { return m.find() && tools.saved(new JSONArray("[\"" + m.group(1) + "\"]").getString(0)); } catch (JSONException e) { return false; } };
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
            boolean wide = lv0 == Level.ULTRA && ctx >= 30000; int budget = quiet ? 0 : step == 0 ? wide ? lv0.first : Math.min(5000, lv0.first) : lv0.next;
            boolean more = step == 0 && userText.trim().matches("(?u)(עוד אחת|עוד אחד|עוד תמונה|עוד גרסה|תמונה אחרת|another one)[ .!]*") && lastTool(history).equals("create_image");
            Llm.Out ahead = more ? one("create_image", new JSONObject().put("prompt", "").put("again", true)) : step == 0 && (images == null || images.isEmpty()) ? ahead(userText, host.now(), lastUrl) : null;
            boolean planned = llm.exact && step == 0 && !quiet && Llm.plan > 0 && MAKING.matcher(userText).find(); if (planned) budget = Math.max(budget, Llm.plan);
            llm.guess = MAKING.matcher(userText).find() || CODING.matcher(userText).find() || !userText.matches("(?su).*[\\u05d0-\\u05ea].*") || step > 0 && !quiet;
            Llm.Out o = ahead != null ? ahead : plain ? vote(msgs, specs, lv0) : llm.chat(msgs, specs, lv0.thinks() || planned, budget, !last, most(wide), TASK.matcher(userText).find() || SITE.matcher(userText).find() ? (lv0 == Level.LOW ? 0.1 : 0.25) : 0.6,
                live(host));
            check();
            if (last) o.calls = new JSONArray();
            if (ahead == null) host.event("speed", new JSONObject().put("tps", o.tps).put("pps", o.pps).put("ctx", o.promptTokens + o.outTokens).put("max", ctx));

            if (!o.think.trim().isEmpty()) host.event("thought", new JSONObject().put("text", Web.cut(o.think.trim(), 9000)).put("n", o.thought).put("ms", System.currentTimeMillis() - began));
            if (o.finish.equals("barred")) { bars[0]++; history.put(new JSONObject().put("role", "user").put("content", "(The page is already saved. Do not write it again. If its code is not in front of you, look at the place first: file, action read, path = its name with .html, query = names of the functions. Then call create_app with the same name and code = only the functions that change, each one whole, or find and put for a few lines. If nothing is wrong, answer.)")); continue; }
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
                if (lie == null && beforeUsed == used && before.length() > o.text.length() * 2 && untrue(userText, before, bad, saves, deals) == null && (BACK.matcher(o.text).find() || o.text.trim().endsWith("?") || o.text.contains("משימה"))) { o.text = before; am.put("content", before); } // the reminder only confused it: the earlier answer was the good one
                if (lie != null) { o.text = truth(bad.keySet()); am.put("content", o.text); } // the app knows what really ran; a false report never reaches the user
                if (o.text.trim().isEmpty()) { o.text = !bad.isEmpty() || saves == 0 && used > 0 && deals == 0 ? truth(bad.keySet()) : "מוכן."; am.put("content", o.text); } // never an empty bubble
                if (lv0 == Level.ULTRA && !refused && !last && lie == null && o.text.length() > 30 && !LIFE.matcher(userText).find()) { String b = rounds(userText, o.text, history); if (!b.equals(o.text)) { o.text = b; am.put("content", b); } }
                String fine = pure(userText, o.text);
                if (!fine.equals(o.text)) { o.text = fine; am.put("content", fine); }
                history.put(am); for (Map.Entry<String, String[]> f : slip.entrySet()) Problems.note("tool", userText, f.getValue()[0], f.getValue()[1], "", false);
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
                try { args = new JSONObject(raw.trim().isEmpty() ? "{}" : raw); } catch (JSONException e) { if (llm.exact && name.equals("create_app") && o.finish.equals("length")) args = goOn(raw, userText); fn.put("arguments", args == null ? "{}" : args.toString()); }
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
                        used++;
                        String no = wrong(name, args, userText, images != null && !images.isEmpty());
                        innerRefused = false; innerDeals = innerSaves = 0; asked = asked(history);
                        try { if (no != null) throw new Exception(no); if (name.equals("open_url")) lastUrl = args.optString("url"); r = act1(name, args, userText); }
                        catch (InterruptedException e) { stop = true; r = new Result("Stopped by the user."); }
                        catch (Exception e) { r = new Result("Error: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())); }
                    }
                }
                if (name.equals("code")) { // code counts as a change only if something came out of it
                    if (innerRefused) refused = true;
                    deals += innerDeals;
                    if (r.text.startsWith("Error")) { if (!done.contains(name)) bad.merge(name, 1, Integer::sum); }
                    else { bad.remove(name); if (innerSaves > 0 || r.text.contains("Shown to the user") || r.text.contains("Saved ")) { saves++; done.add(name); bad.clear(); } }
                }
                if (args != null && !r.text.startsWith("Error") && !r.text.startsWith("The user refused") && !r.text.startsWith("Not pressed") && !r.text.contains("NOT DONE")) { did.add(name + ":" + args.optString("action")); if (name.equals("browse") && args.optString("action").matches("click|type")) { acts++; pressed.append(ev.optString("target")).append(" | "); } }
                if (name.equals("create_app") && r.text.matches("(?s)(Saved|Error: saved).*")) built[0] = true;
                String key = name + (args != null && args.has("action") ? ":" + args.optString("action") : "");
                if (args != null && !Specs.reads(name, args)) {
                    boolean failed = r.text.startsWith("Error") || r.text.startsWith("NOT DONE") || r.text.contains("NOT DONE YET");
                    if (failed) { if (!done.contains(key)) bad.merge(key, 1, Integer::sum); }
                    else if (!refused && !stop) { done.add(key); bad.remove(key); saves++; if (name.equals("document")) made = true; if (risk > Policy.OK) deals++; }
                }
                if (o.calls.length() == 1 && args != null && !stop && (name.equals("shop") && lv0.checks < 2 && Shop.asks(ut) && r.text.startsWith("**") || name.equals("browse") && args.optString("action").equals("shot") && r.text.startsWith("Done.") && parts(ut) < 3 && !ut.contains("?"))) { // the result is already the whole answer
                    String say = name.equals("shop") ? r.text : "הנה צילום המסך" + (args.optString("url").isEmpty() ? "." : " של " + args.optString("url").replaceAll("^https?://(www\\.)?([^/]+).*$", "$2") + ".");
                    if (name.equals("shop")) { java.util.regex.Matcher lk = Pattern.compile("\\]\\((https?://[^)]+)\\)").matcher(say); if (lk.find()) lastUrl = lk.group(1); }
                    history.put(new JSONObject().put("role", "tool").put("tool_call_id", call.optString("id")).put("content", "Shown to the user.")).put(new JSONObject().put("role", "assistant").put("content", say));
                    host.event("result", new JSONObject().put("id", call.optString("id")).put("tool", name).put("ok", true).put("text", ""));
                    host.event("answer", new JSONObject().put("text", say));
                    return say;
                }
                if (lv0 == Level.LOW && o.calls.length() == 1 && saves == 1 && bad.isEmpty() && !refused && !stop && args != null && !lookBack(userText)) { // done, and what was done is known exactly: no need to let the model say it again
                    String say = finished(name, args, r.text, userText);
                    if (say != null) {
                        history.put(new JSONObject().put("role", "tool").put("tool_call_id", call.optString("id")).put("content", Web.cut(r.text, 600))).put(new JSONObject().put("role", "assistant").put("content", say));
                        host.event("result", new JSONObject().put("id", call.optString("id")).put("tool", name).put("ok", true).put("text", Web.cut(r.text, 600)));
                        host.event("answer", new JSONObject().put("text", say));
                        return say;
                    }
                }
                String text = Web.cut(r.text, llm.exact && name.equals("file") ? Math.max(TOOL_CHARS, Math.min(110000, ctx * 3 / 2)) : TOOL_CHARS);
                int times = seen.merge(name + raw + "|" + r.text.hashCode(), 1, Integer::sum); // the same step with the same result
                if (times >= 2) {
                    stuck++;
                    text += "\n(You already did exactly this and got the same result. Do not repeat it. Answer the user now, or try something really different.)";
                }
                JSONObject tm = new JSONObject().put("role", "tool").put("tool_call_id", call.optString("id"));
                if (r.image != null) tm.put("content", (r.more == null ? new JSONArray().put(img(r.image)) : new JSONArray().put(img(r.image)).put(img(r.more))).put(new JSONObject().put("type", "text").put("text", text)));
                else tm.put("content", text);
                if (args != null && !stop && !refused) { // a tool that failed and then worked: the call that worked is kept as the solution
                    if (text.startsWith("Error")) slip.put(name, new String[]{Web.cut(text, 400), Web.cut(name + " " + args, 2000)});
                    else { String[] f = slip.remove(name); if (f != null) Problems.note("tool", userText, f[0], f[1], Web.cut(name + " " + args, 2000), true); }
                }
                history.put(tm);
                host.event("result", new JSONObject().put("id", call.optString("id")).put("tool", name).put("ok", !text.startsWith("Error") && !text.startsWith("The user refused"))
                    .put("text", Web.cut(text, 1500)));
            }
        }
        String t = "עצרתי אחרי " + MAX_STEPS + " צעדים בלי לסיים. אפשר לכתוב \"תמשיך\".";
        history.put(new JSONObject().put("role", "assistant").put("content", t));
        host.event("answer", new JSONObject().put("text", t));
        return t;
    }

    private String lastUrl = "";
    private Result act1(String name, JSONObject args, String user) throws Exception {
        try { return tools.run(name, args); }
        catch (Exception e) {
            if (!name.equals("browse") || !String.valueOf(e.getMessage()).contains("no page is open")) throw e;
            java.util.regex.Matcher s = SITE.matcher(user);
            String u = !lastUrl.isEmpty() ? lastUrl : s.find() ? s.group() : "";
            if (u.isEmpty()) throw e;
            Result page = tools.run("browse", new JSONObject().put("action", "open").put("url", u));
            return args.has("id") ? page : tools.run(name, args); // numbers from a page that was never open mean nothing
        }
    }
    private static String lastTool(JSONArray h) { for (int i = h.length() - 2; i >= 0; i--) { JSONObject o = h.optJSONObject(i); JSONArray t = o == null ? null : o.optJSONArray("tool_calls"); if (t != null && t.length() > 0) return t.optJSONObject(t.length() - 1).optJSONObject("function").optString("name"); } return ""; }
    private static Llm.Out one(String tool, JSONObject a) throws JSONException { Llm.Out o = new Llm.Out(); o.calls.put(new JSONObject().put("id", "a" + System.nanoTime()).put("type", "function").put("function", new JSONObject().put("name", tool).put("arguments", a.toString()))); return o; }
    static final Pattern KEEP = Pattern.compile("(?su)^(?:קיו[, ]+)?((?:אני|יש לי|אין לי|השם שלי|קוראים לי|אשתי|אמא|אבא|הבן|הבת|המספר|הכתובת).{3,150}?)[,.]? (?:ו)?(?:תזכור|זכור|תזכרי|שתזכור)(?: את)?(?: זה| זאת)?(?: תמיד| בבקשה| לתמיד)?[ .!]*$");
    static final Pattern REMEMBER = Pattern.compile("(?u)^\\s*(?:קיו[, ]+)?(?:תזכור|זכור|תזכרי|זכרי)(?: לי| בבקשה)?(?: ש| כי |: ?|, ?)(?=\\S)");
    static final Pattern CODING = Pattern.compile("(?iu)(פונקציה|פונקציית|סקריפט|אלגוריתם|באג|שאילתת|ביטוי רגולרי|(תכתוב|כתוב|תתקן|תן)[^.]{0,20} קוד|קוד (ב|ש|של)|\\b(python|javascript|typescript|java|c\\+\\+|c#|sql|regex|bash|html|css|function|algorithm|bug)\\b)");
    /** Worth half a minute of thinking even when the user chose the fast level: code, and questions that have to be worked out. */
    public static boolean hard(String t) { return HARD.matcher(t).find() && !TASK.matcher(t).find(); }
    public static boolean deep(String t) {
        if (t.length() < 18 || Shop.asks(t) || Live.fits(t) || Fact.fits(t) || SITE.matcher(t).find() || MAKE.matcher(t).find() || t.matches("(?isu).*(משחק|אפליקציה|מזג|תזכיר|תעיר|טיימר|ליומן|קובץ).*")) return false;
        return CODING.matcher(t).find() || HARD.matcher(t).find() && !TASK.matcher(t).find() && t.length() > 30;
    }
    /** A part of the request that no tool has touched yet, by its name, or "". The model often does the first part and reports all of them. */
    static String leftover(String user, Set<String> did, CharSequence pressed, int acts) {
        if (only(user) || user.matches("(?su).*(איך |האם |למה |אל ת(וסיף|שלח|קבע)).*")) return "";
        StringBuilder b = new StringBuilder();
        String u = " " + user + " ";
        boolean day = did.contains("calendar:add");
        if (Specs.pc && Specs.builds(user) && !did.contains("create_app:")) return "(Nothing was built yet. Build it now: create_app, with name and html, the whole page. Then answer in one sentence.)";
        if (!Specs.pc && Pattern.compile("(?iu)^[^?]{0,40}(תבנה|בנה|תיצור|צור|build|make|create)( לי| me)? [^?]{0,24}(משחק|אפליקציה|game|app)(?![\\p{L}])").matcher(u).find() && !did.contains("game:") && !did.contains("create_app:") && !did.contains("project:write"))
            return "(Nothing was built yet. This is a new one, not the project that is already open. Build it now: " + (Gamer.fresh(user) ? "game, with idea = the whole request" : "create_app, with name and html, the whole page") + ". Then answer in one sentence.)";
        if (Pattern.compile("(?u)(תשים|שים|תנמיך|תגביר|תעביר|תוריד|תעלה|תכוון|ו?)[^.]{0,12}(ה?עוצמה|ה?ווליום|ה?בהירות) (על|ל-?) ?\\d").matcher(u).find() && !did.contains("device:")) b.append("the volume or brightness (tool device, with setting and value)");
        else if (Pattern.compile("(?u)(ליומן|ביומן שלי)").matcher(u).find() && Pattern.compile("(?u)(תוסיף|תכניס|תרשום|תקבע|תשים|הוסף)").matcher(u).find() && !day || Pattern.compile("(?u)ו?תוסיף לי (אימון|פגישה|שיעור|תור|אירוע)").matcher(u).find() && !day) b.append("the calendar (tool calendar, action add, with title and from = YYYY-MM-DD HH:MM)");
        else if (Pattern.compile("(?u)(תעיר אותי|שעון מעורר)").matcher(u).find() && !did.contains("clock:alarm") && !did.contains("automation:add")) b.append("the alarm (tool clock, action alarm, time HH:MM)");
        else if (Pattern.compile("(?u) (ו)?(תשלח|שלח) ל(?!י |ך )[א-ת]{2,}").matcher(u).find() && did.size() > 0 && !u.matches("(?su).*(מייל|למייל|לסוכנ).*") && !did.contains("send_message:") && !did.contains("connector:") && !did.contains("service:") && !did.contains("notification:reply")) b.append("the message (tool send_message)");
        else if (SITE.matcher(u).find() && Pattern.compile("(?u)(לסל|לעגלה)").matcher(u).find() && acts > 0 && !Pattern.compile("(?iu)(סל|עגלה|cart|bag|basket)").matcher(pressed).find()) b.append("the cart: the product's page is open but the button that adds it was not pressed. Find that button on the page (browse see, or find with the text סל) and click it");
        else if (SITE.matcher(u).find() && Pattern.compile("(?u) ו?(תדווח|תפתח פנייה|תקבע|תזמין|תקנה|תמלא|תירשם|תוסיף לסל)").matcher(u).find() && acts < 2 && did.contains("browse:open")) b.append("the task on the site: you only opened it. Go on now with browse: click the fitting part, fill the fields with what the user wrote, choose what is missing yourself, and press the last button. The app asks the user before it is sent");
        return b.length() == 0 ? "" : "(Not done yet: " + b + ". Do it now, then answer about everything together.)";
    }
    private static boolean only(String u) { return u.length() > 600; }
    /** What the user already wrote and the model left out of the call. */
    static void fill(String name, JSONObject a, String user, String now) throws JSONException {
        if (name.equals("clock")) { java.util.regex.Matcher m = Pattern.compile("(\\d{1,2}:\\d{2})(?::\\d{2})?\\s*$").matcher(a.optString("time").trim()); if (m.find()) a.put("time", m.group(1)); }
        if (name.equals("calendar") && a.optString("action").equals("add") && a.optString("from").trim().matches("\\d{1,2}:\\d{2}")) {
            java.util.regex.Matcher n = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})").matcher(now);
            if (n.find()) a.put("from", date(user, java.time.LocalDate.parse(n.group(1))) + " " + a.optString("from").trim());
        }
        if (name.equals("automation") && a.optString("action").equals("add")) {
            java.util.regex.Matcher m = EVERY.matcher(user);
            if (m.find()) {
                String w = m.group(1); boolean hour = w.equals("שעה"), week = w.startsWith("שבוע") || w.startsWith("יום "), fits = a.optString("when").matches("|daily|weekly|every");
                if (fits && a.optString("when").isEmpty()) a.put("when", hour ? "every" : week ? "weekly" : "daily");
                if (hour && a.optInt("minutes") <= 0) a.put("minutes", 60);
                if (!hour && a.optString("time").trim().isEmpty()) { String t = m.group(2); a.put("time", t == null ? w.equals("ערב") ? "20:00" : w.equals("לילה") ? "22:00" : "08:00" : t.contains(":") ? t : t + ":00"); }
                if (week && a.optString("days").isEmpty()) { String[] d = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"}; for (int i = 0; i < 7; i++) if (w.contains(d[i])) a.put("days", "" + i); if (a.optString("days").isEmpty()) a.put("days", "0"); }
                String what = (user.substring(0, m.start()) + " " + user.substring(m.end())).replaceAll("^[ ,.:-]+", "").replaceAll("\\s+", " ").trim();
                if (a.optString("prompt").trim().isEmpty() && what.length() > 3) a.put("prompt", what);
                if (a.optString("title").trim().isEmpty() && what.length() > 3) a.put("title", Web.cut(what.replaceFirst("^(תגיד|תשלח|תביא|תספר|תזכיר|תבדוק|תסכם) לי ", ""), 34));
            }
        }
    }
    static final Pattern EVERY = Pattern.compile("(?u)כל (בוקר|יום (?:ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת)|יום|ערב|לילה|שעה|שבוע)(?: ב-?(?:שעה )?(\\d{1,2}(?::\\d{2})?))?");
    /** The day the user means: tomorrow, a day of the week, or today. */
    static java.time.LocalDate date(String u, java.time.LocalDate d) {
        if (u.contains("מחרתיים")) return d.plusDays(2);
        if (Pattern.compile("(?u)(?<![א-ת])ל?מחר(?![א-ת])").matcher(u).find()) return d.plusDays(1);
        String[] n = {"שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת", "ראשון"};
        for (int i = 0; i < 7; i++) if (Pattern.compile("(?u)(יום |ב)" + n[i] + "(?![א-ת])").matcher(u).find()) { java.time.LocalDate x = d.plusDays(1); while (x.getDayOfWeek().getValue() != i + 1) x = x.plusDays(1); return x; }
        return d;
    }
    /** "Write it by yourself": the ready engines stay out of it. */
    static final Pattern OWN = Pattern.compile("(?iu)(מאפס|בעצמך|לבד לגמרי|תכתוב (אותו |את זה )?לבד|קוד שלך|בלי (ה)?מנוע|from scratch|by yourself|your own code)");
    /** The user wants a new one instead of the old one. */
    static final Pattern AFRESH = Pattern.compile("(?iu)(מאפס|מהתחלה|מההתחלה|מחדש|from scratch|start over|rewrite)");
    static final Pattern MAKING = Pattern.compile("(?iu)(תבנה|בנה|תיצור|צור|תכין|הכן|תעשה|build|make|create)");
    static final Pattern SHOT = Pattern.compile("(?iu)(צילום מסך|צילומי מסך|צלם מסך|סקרינשוט|סקרין שוט|screen ?shot|תצלם (לי )?(את )?(ה)?(אתר|דף|מסך))");
    static final Pattern MAKE = Pattern.compile("(?iu)(((תיצור|צור|תכין|הכן|תייצר|תעשה|תביא|ליצור|create|generate|make)( לי)?( an?)? (תמונה|תמונות|ציור|איור|לוגו|רקע|טפט|picture|image|photo|wallpaper|logo))|תצייר|צייר לי|תאייר|\\bdraw me\\b)");
    /** Something to do to a picture that is already here. */
    private static final Pattern DO = Pattern.compile("(?iu)(טשטש|סמן|הקף|תקיף|חתוך|חתכ|כתוב|תוסיף|תשים|שים|תמחק|תסתיר|תהפוך|תשפר|תחדד|תגדיל|תסובב|תצייר|צייר|תחליף|החלף|תשנה|תסיר|תוריד|תעשה|blur|circle|crop|frame|add|remove|draw|make)"), HERE = Pattern.compile("(?iu)(תמונה|עליה|עליו|על זה|אותה|אותו|הרקע|מסגרת|לשחור.לבן|מדבקה|פספורט|לפני ואחרי|הפנים|picture|image|background|\\bit\\b)");
    static boolean onit(String t) { return DO.matcher(t).find() && HERE.matcher(t).find() && !MAKE.matcher(t).find() && !SITE.matcher(t).find(); }
    private static final Set<String> FILL = new HashSet<>(Arrays.asList(("לא לט משנה לך תבחר אתה תעשה בדיקה כללית חפש תחפש עכשיו כבר יאללה כן תמשיך המשך בסדר אוקיי אוקי סבבה קדימה פשוט הכל הכול כל דבר לי את זה תן תביא תוצאות מה שיש שבא לי מצאת תמצא נו טוב רק בלי שאלות ok yes go on").split(" ")));
    /** A short push such as "never mind, search now": the request it belongs to, or "". */
    static String follow(JSONArray h, String t) {
        String s = t.replaceAll("[^\\p{L} ]", " ").trim().toLowerCase();
        if (s.isEmpty() || s.length() > 60 || !s.matches("(?su).*(חפש|משנה|בדיקה|תמשיך|המשך|קדימה|יאללה|תוצאות|תמצא|שאלות).*")) return "";
        for (String w : s.split("\\s+")) if (!FILL.contains(w)) return "";
        for (int i = h.length() - 1; i >= 0; i--) {
            JSONObject o = h.optJSONObject(i);
            if (o == null || !"user".equals(o.optString("role"))) continue;
            String x = plain(o.opt("content")).replaceFirst("^\\[[^\\]]*\\]\\n", "").split("\n\\(")[0].trim();
            if (x.isEmpty() || x.startsWith("(") || !follow(new JSONArray().put(new JSONObject(Map.of("role", "user", "content", "x"))), x).isEmpty()) continue;
            return x;
        }
        return "";
    }
    private static final Pattern TAIL = Pattern.compile("(?isu)^[*\\s]*(אם (תרצה|תרצי|אתה רוצה|תגיד|תגידי|יש לך|תספר)|האם (תרצה|תרצי|אתה רוצה|להמשיך)|כדי (לקבוע|למצוא|שאוכל|לתת|לדייק)|אשמח (לדעת|אם)|רק תגיד|תגיד לי (אם|איזה|מה)|אנא ציין|רוצה ש|would you like|if you (want|tell|would)|let me know).*");
    /** An answer ends with the answer: closing offers and questions back are cut, when something is left. */
    static String tidy(String t) {
        List<String> p = new ArrayList<>(Arrays.asList(t.trim().split("\\n\\s*\\n")));
        while (p.size() > 1) {
            String l = p.get(p.size() - 1).trim(), only = l.replaceAll("[*_\\s]", "");
            boolean ask = true; for (String x : l.split("\n")) ask &= x.replaceAll("[*_\\s]+$", "").endsWith("?") || x.replaceAll("[*_\\s]+$", "").endsWith(":") && x.contains("לדעת");
            if (!only.isEmpty() && !TAIL.matcher(l).matches() && !ask) break;
            p.remove(p.size() - 1);
        }
        String o = String.join("\n\n", p).trim();
        return o.length() >= 25 && !TAIL.matcher(o).matches() ? o : t;
    }
    /** More than one thing was asked for, so the model has to go on. */
    static boolean lookBack(String t) { return parts(t) > 1 || t.contains("?") || t.matches("(?su).*(\\sוגם\\s|\\sואז\\s|ואחר כך|תגיד לי|תסביר|תספר).*"); }
    /** The first step, when a named site or a day in the calendar leaves only one. It saves a whole round of the model. */
    static Llm.Out ahead(String user, String now) { return ahead(user, now, ""); }
    static Llm.Out ahead(String user, String now, String open) {
        if (Specs.pc) return null; // these shortcuts lead to tools of the phone
        try {
            JSONObject a = Gamer.of(user); String tool = null;
            if (a != null && !Llm.natural) return one("game", a);
            java.util.regex.Matcher s = SITE.matcher(user);
            boolean at = user.length() < 400 && s.find();
            if (SHOT.matcher(user).find() && !user.matches("(?su).*(אחרון|האחרונה|כל (יום|בוקר)).*") && (at || !open.isEmpty())) { tool = "browse"; a = new JSONObject().put("action", "shot").put("url", at ? s.group() : open); }
            else if (KEEP.matcher(user.trim()).matches() && user.length() < 200) { java.util.regex.Matcher m = KEEP.matcher(user.trim()); m.matches(); tool = "memory"; a = new JSONObject().put("action", "save").put("text", m.group(1).trim()); }
            else if (REMEMBER.matcher(user).find() && user.length() < 200 && parts(user) < 2) { java.util.regex.Matcher m = REMEMBER.matcher(user); m.find(); tool = "memory"; a = new JSONObject().put("action", "save").put("text", user.substring(m.end()).trim()); }
            else if (!at && Shop.asks(user)) { tool = "shop"; a = new JSONObject().put("product", Shop.item(user)); if (Shop.limit(user) > 0) a.put("max", (int) Shop.limit(user)); }
            else if (at && !user.matches("(?isu).*(תזכיר|תשלח|כל (בוקר|יום|ערב|שעה|שבוע)|תודיע|תעקוב|מייל|אוטומציה|מחקר|קישור ל|@).*")) { tool = "browse"; a = new JSONObject().put("action", "open").put("url", s.group()); }
            else {
                java.util.regex.Matcher d = Pattern.compile("(?u)^\\s*(?:קיו[, ]+)?(?:מה (?:יש|יהיה) לי|יש לי משהו|מה (?:ה)?(?:לו\"?ז|לו״ז|תוכנית)(?: שלי)?|מה (?:רשום|כתוב|קורה)(?: לי)? ביומן)(?: ביומן)? ?(היום|מחר|מחרתיים|השבוע)?(?: ביומן)?(?=[ ?.!,]|$)").matcher(user);
                java.util.regex.Matcher n = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})").matcher(now);
                if (d.find() && (d.group(1) != null || user.matches("(?su).*(ביומן|לו[\"״]?ז).*")) && n.find()) {
                    java.time.LocalDate t = java.time.LocalDate.parse(n.group(1)), from = t, to = t;
                    String w = d.group(1) == null ? "היום" : d.group(1);
                    if (w.equals("מחר")) from = to = t.plusDays(1); else if (w.equals("מחרתיים")) from = to = t.plusDays(2); else if (w.equals("השבוע")) to = t.plusDays(6);
                    tool = "calendar"; a = new JSONObject().put("action", "list").put("from", from + " 00:00").put("to", to + " 23:59");
                }
            }
            if (tool == null) return null;
            Llm.Out o = new Llm.Out();
            o.calls.put(new JSONObject().put("id", "a" + System.nanoTime()).put("type", "function").put("function", new JSONObject().put("name", tool).put("arguments", a.toString())));
            return o;
        } catch (Exception e) { return null; }
    }
    /** What to say when one plain thing was asked for and it was done. null: let the model answer. */
    static String finished(String name, JSONObject a, String result, String user) {
        if (!HEB.matcher(user).find() || result.startsWith("Error") || result.contains("NOT DONE")) return null;
        String act = a.optString("action"), to = a.optString("to"), t = a.optString("title"), num = to.matches("[\\d+].*") ? "-" : "";
        // Only what the tool itself reported is said. Anything else goes back to the model.
        switch (name) {
            case "send_message":
                if (result.matches("(?s)(SMS sent to|Sent on WhatsApp to) .*")) return "שלחתי ל" + num + to + ": " + a.optString("text");
                return result.contains("Not sent yet") ? "ההודעה ל" + num + to + " מוכנה: " + a.optString("text") + "\nעוד לא נשלחה, נשאר רק ללחוץ על שליחה." : null;
            case "call": return result.startsWith("Calling ") ? "מחייג ל" + num + to + "." : result.startsWith("The dialer is open") ? "החייגן פתוח עם המספר של " + to + ". נשאר ללחוץ על חיוג." : null;
            case "clock": return !result.startsWith("Passed to the clock") ? null : act.equals("timer") ? "העברתי לשעון טיימר של " + a.optString("minutes") + " דקות." : "העברתי לשעון התראה ל-" + a.optString("time") + ".";
            case "calendar": return result.startsWith("Added: ") ? "הוספתי ליומן: " + t + ", " + when(a.optString("from")) + "." : null;
            case "device": {
                java.util.regex.Matcher p = Pattern.compile("(Media volume is now|Brightness set to) (\\d+)%\\.").matcher(result);
                if (p.matches()) return (p.group(1).startsWith("Media") ? "עוצמת הקול" : "הבהירות") + " עכשיו " + p.group(2) + "%.";
                p = Pattern.compile("(Flashlight|Do not disturb) is (on|off)\\.").matcher(result);
                return p.matches() ? (p.group(1).startsWith("Fl") ? "הפנס " + (p.group(2).equals("on") ? "דולק." : "כבוי.") : "נא לא להפריע " + (p.group(2).equals("on") ? "פועל." : "כבוי.")) : null;
            }
            case "navigate": return result.startsWith("Map opened") ? "פתחתי מפה אל " + a.optString("place") + "." : null;
            case "memory": return result.equals("Saved.") ? "אזכור את זה." : result.equals("Forgotten.") ? "שכחתי את זה." : null;
            case "document": return result.startsWith("Saved Download/") ? "המסמך מוכן: " + a.optString("name") + "." : null;
            case "automation": return result.matches("(?s)Automation \\d+ saved: .*") ? "קבעתי: " + (t.isEmpty() ? Web.cut(a.optString("prompt"), 60) : t) + (a.optString("time").isEmpty() ? "." : ", " + when(a.optString("time")) + ".") : null;
            case "game": { java.util.regex.Matcher g = Pattern.compile("^The game is ready: (.*?)\\. (2D|3D)\\.").matcher(result); if (result.startsWith("The game was changed")) return "שיניתי רק את השורות שצריך, והמשחק רץ."; boolean bad = result.contains("this is still wrong"); return g.find() ? "**" + g.group(1) + "** מוכן, " + (g.group(2).equals("3D") ? "בתלת־ממד" : "בדו־ממד") + ". הכול נכתב מאפס." + (bad ? " משהו אחד עוד לא עובד עד הסוף, אפשר לבקש שאתקן." : "") + " מה לשנות בו?" : null; }
            case "project": return act.matches("edit|write|undo") && result.contains("It runs without errors") && a.optString("path").matches("(?i)main\\.js|index\\.html|") ? "שיניתי והרצתי. בלי שגיאות." : null;
            case "skill": return act.equals("save") && result.startsWith("Saved.") ? "שמרתי את ההרחבה: " + a.optString("name") + "." : null;
            case "create_image": case "picture": return result.startsWith("Done. The user sees the picture") ? "הנה התמונה." : null;
            case "code": return result.trim().equals("Shown to the user and saved in the gallery.") ? "הנה התמונה." : null;
            default: return null;
        }
    }
    static String when(String s) {
        java.util.regex.Matcher m = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})[ T](\\d{2}:\\d{2}).*").matcher(s);
        return m.matches() ? Integer.parseInt(m.group(3)) + "." + Integer.parseInt(m.group(2)) + " ב-" + m.group(4) : s.matches("\\d{1,2}:\\d{2}") ? "ב-" + s : s;
    }

    /** The wrong tool for this request, caught before it makes something the user did not ask for. */
    static String wrong(String name, JSONObject a, String user, boolean pic) {
        if (name.equals("memory") && a.optString("action").equals("save") && user.matches("(?su).*(כהרחבה|הרחבה חדשה).*")) return "the user asked for an extension: use the skill tool, action save, with name, when, and text = the steps.";
        if (!name.equals("picture") || !pic) return null;
        boolean free = FREE.matcher(user).find(), draw = a.optString("action").equals("draw");
        if (draw && a.optString("name").isEmpty() && EDIT.matcher(user).find()) return "that would make a new drawing instead of working on the user's picture. " + (free ? "Write it with the code tool: " + Finder.EXAMPLE : "Use action edit, name attached, with steps.");
        if (user.matches("(?isu).*(קולאז|collage).*")) return "a collage is one picture, so write it with the code tool: const c = await picture('attached'), W = c.width, H = c.height; const big = canvas(W*2, H*2); [c, effect(c,'grayscale(1)'), mirror(c), effect(c,'brightness(1.4)')].forEach((p,i)=>paste(big,p,null,{x:(i%2)*W,y:Math.floor(i/2)*H,w:W,h:H})); await show(big); Put in it exactly the versions the user asked for.";
        return null;
    }
    /** A stray English word in front of a Hebrew answer. */
    /** Letters of a language nobody asked for, in the middle of Hebrew. Small models slip like that. */
    static final Pattern STRAY = Pattern.compile("[\\u0600-\\u06ff\\u0400-\\u04ff\\u3040-\\u30ff\\u4e00-\\u9fff\\uac00-\\ud7af\\u0e00-\\u0e7f\\u0900-\\u097f]|[a-z]{2,}[\\u05d0-\\u05ea]");
    String pure(String user, String t) {
        if (!HEB.matcher(t).find() || !STRAY.matcher(t).find() || STRAY.matcher(user).find() || Pattern.compile("(?iu)(תרגם|תרגום|translate|בערבית|בסינית|ברוסית|ביפנית|בקוריאנית|בתאית|בהינדי|איך אומרים)").matcher(user).find() || t.contains("```")) return t;
        String[] l = t.split("(?<=[.!?\\n])"); StringBuilder b = new StringBuilder(); int n = 0;
        for (String s : l) {
            if (!STRAY.matcher(s).find() || s.contains("http")) { b.append(s); continue; }
            String end = s.endsWith("\n") ? "\n" : "", fixed = null;
            if (n++ < 3) try {
                Llm.Out o = llm.chat(new JSONArray().put(new JSONObject().put("role", "user").put("content", "Rewrite this line in correct Hebrew only. Translate the words that are in another language. Keep names, numbers and marks. Give only the line.\n\n" + s.trim())), null, false, 0, false, 60 + s.length(), 0.2, null);
                String r = o.text.trim();
                if (!r.isEmpty() && !r.contains("\n") && HEB.matcher(r).find() && !STRAY.matcher(r).find() && r.length() < s.length() * 2 + 20 && r.length() * 3 > s.trim().length()) fixed = r;
            } catch (Exception ignored) {}
            b.append(fixed != null ? fixed + end + (end.isEmpty() ? " " : "") : s);
        }
        return b.toString().trim();
    }
    static String clean(String t) { return HEB.matcher(t).find() ? t.replaceFirst("^\\s*(?:I|The|A|In|It|Here|To)\\s+(?=[\\u05d0-\\u05ea])", "") : t; }
    /** Something to work out: numbers or a puzzle. Here several independent attempts are worth their time. */
    static final Pattern HARD = Pattern.compile("(?isu)(\\d.*(כמה|מה |מתי|איזה|באיזו|בכמה|how|what|when|which)|(כמה|מה |בכמה|how|what|which).*\\d|מי (מהם|ה)|חידה|תוכיח|היגיון|puzzle|riddle|prove|solve|prime|תפתור|חשב)");
    /** A page that was cut in the middle goes on from the place where it stopped. */
    private JSONObject goOn(String raw, String user) throws Exception {
        int at = raw.indexOf("\"html\""); if (at < 0) return null; String s = raw; JSONObject a = null; for (int i = 0; i < 8 && a == null; i++) try { a = new JSONObject(s + "\"}"); } catch (JSONException e) { s = s.substring(0, s.length() - 1); } if (a == null || a.optString("html").length() < 200) return null; String h = a.getString("html");
        for (int k = 0; k < 3 && !h.toLowerCase().contains("</html>"); k++) { String t = side("You finish a web page that was cut in the middle. You write only what is missing, from the very next character to </html>. No fences, no words around it, nothing that is already there.", "The request: " + user + "\n\nThe page so far:\n" + h, 0, 16000, 0).replaceAll("^```\\w*\\n|\\n?```$", ""); if (t.isEmpty()) break; h += t; }
        return a.put("html", h);
    }
    private String side(String sys, String user, int think, int max, double temp) throws Exception {
        check(); Llm.Out o = llm.chat(new JSONArray().put(new JSONObject().put("role", "system").put("content", sys)).put(new JSONObject().put("role", "user").put("content", user)), null, think > 0, think, false, max + think, temp, null); check(); return o.text.trim();
    }
    /** The highest level goes over its answer in rounds: one part looks for mistakes, another mends them. In the end the first and the last answer are compared, and the last one is taken only if it is really better. */
    private String rounds(String user, String first, JSONArray h) throws Exception {
        StringBuilder seen = new StringBuilder(); for (int i = Math.max(0, h.length() - 14); i < h.length(); i++) { JSONObject m = h.getJSONObject(i); if ("tool".equals(m.optString("role"))) seen.append(Web.cut(plain(m.opt("content")), 1600)).append('\n'); }
        String facts = seen.length() == 0 ? "" : "\nWhat the tools returned:\n" + Web.cut(seen.toString(), 9000), now = first; StringBuilder found = new StringBuilder(); String before = "";
        for (int k = 1; k <= 5; k++) {
            host.event("agent", new JSONObject().put("n", 0).put("of", 0).put("task", "סיבוב " + k + ": מחפש טעויות בתשובה של עצמו"));
            String c = side("You check answers. Look for real mistakes only: wrong facts, wrong steps, wrong numbers, code that would not run, a part of the request that was left out, a claim that nothing supports. Work every step out again by yourself. Style does not count. If there is no real mistake, answer with the single word OK. Otherwise list each mistake in one line, with the reason.",
                "The request: " + user + facts + "\n\nThe answer:\n" + now, 2500, 700, .2);
            if (c.isEmpty() || c.matches("(?is)^\\W*(ok|אין טעויות|no mistakes)\\b.*") || key(c).equals(before)) break; before = key(c); found.append(c).append('\n');
            host.event("agent", new JSONObject().put("n", 0).put("of", 0).put("task", "סיבוב " + k + ": מתקן. " + Web.cut(c.replaceAll("\\s+", " "), 70)));
            String n = side("You write the corrected answer for the user, in the language of the request, whole and ready to be read. Correct what is really wrong, keep what is right. Do not speak about the check or about an earlier answer.", "The request: " + user + facts + "\n\nThe answer so far:\n" + now + "\n\nWhat a checker found:\n" + c, 2500, 5000, .3);
            if (n.length() < 10 || n.equals(now)) break; now = clean(n);
        }
        if (now.equals(first)) return first;
        host.event("agent", new JSONObject().put("n", 0).put("of", 0).put("task", "משווה בין התשובה הראשונה לאחרונה")); int win = 0; // both orders, because a model leans to one place
        for (int k = 0; k < 2; k++) { String v = side("Two answers to one request. Which one is more correct and more complete? Answer with 1 or 2 only.", "The request: " + user + facts + "\n\nAnswer 1:\n" + (k == 0 ? first : now) + "\n\nAnswer 2:\n" + (k == 0 ? now : first), 1200, 8, 0); if (v.replaceAll("[^12]", "").startsWith(k == 0 ? "2" : "1")) win++; }
        if (win < 2) return first; Problems.note("answer", user, Web.cut(found.toString(), 480), first, now, true); return now;
    }
    /** Several independent solutions; the answer most of them reach wins. Stops as soon as two agree. */
    Llm.Out vote(JSONArray msgs, JSONArray specs, Level l) throws Exception {
        List<Llm.Out> all = new ArrayList<>();
        for (int i = 0; i < l.votes; i++) {
            if (i > 0) host.event("again", new JSONObject().put("n", i + 1));
            JSONArray q = msgs; if (i > 0 && llm.exact) { // the likeliest words again would be the same words again, so the second look goes by another road
                q = new JSONArray(); for (int k = 0; k < msgs.length(); k++) q.put(msgs.get(k)); JSONObject u = new JSONObject(msgs.getJSONObject(msgs.length() - 1).toString()); if (u.opt("content") instanceof String) q.put(msgs.length() - 1, u.put("content", u.getString("content") + (i == 1 ? "\n(Solve it by a different way than the first one that comes to mind, and put the result back into the question to see that every condition holds.)" : "\n(Start from the end: which result would hold for every condition? Test each possible one.)"))); }
            Llm.Out o = llm.chat(q, specs, true, ctx >= 30000 ? l.first : Math.min(5000, l.first), true, most(l == Level.ULTRA && ctx >= 30000), i == 0 ? 0.3 : 0.8, (s, th) -> { if (th) try { host.event("token", new JSONObject().put("t", s).put("th", true)); } catch (JSONException ignored) {} });
            check();
            if (o.calls.length() > 0) { if (all.isEmpty()) return o; continue; } // it wants to look something up: that is a task, not a riddle
            if (o.text.trim().isEmpty()) continue;
            String k = key(o.text);
            for (Llm.Out p : all) if (key(p.text).equals(k)) return p.text.length() >= o.text.length() ? p : o;
            all.add(o);
        }
        if (all.isEmpty()) return llm.chat(msgs, specs, true, 0, true, 4096, 0.3, null);
        if (all.size() == 1) return all.get(0);
        // no two agree: read them all once more and decide
        JSONArray m = new JSONArray();
        for (int i = 0; i < msgs.length(); i++) m.put(msgs.get(i));
        StringBuilder b = new StringBuilder("(Here are different solutions to this question. At least one is wrong. Find the mistake, work it out again carefully, and give the user only the correct answer, in their language, without mentioning these solutions.)\n");
        for (int i = 0; i < all.size(); i++) b.append("\n[").append(i + 1).append("] ").append(Web.cut(all.get(i).text, 1500)).append('\n');
        m.put(new JSONObject().put("role", "user").put("content", b.toString()));
        Llm.Out o = llm.chat(m, specs, true, l.first, false, 8192, 0.2, null);
        return o.text.trim().isEmpty() ? all.get(0) : o;
    }
    /** What an answer says in the end: its last number, or its last words. */
    public static String key(String t) {
        String s = t.replaceAll("[*_`#]", "").trim();
        java.util.regex.Matcher a = Pattern.compile("(?isu).*(?:תשובה|answer)[^:\\n]*:\\s*([^\\n]+)").matcher(s);
        if (a.find()) s = a.group(1).trim();
        java.util.regex.Matcher n = Pattern.compile("-?\\d[\\d,]*(?:[.:/]\\d+)?").matcher(s);
        String last = "";
        while (n.find()) last = n.group().replace(",", "");
        if (!last.isEmpty()) return last;
        return s.replaceAll("[^\\p{L}\\d ]", "").replaceAll("^.*?(\\S+(?: \\S+)?)$", "$1").toLowerCase();
    }

    static final java.util.regex.Pattern TASK = java.util.regex.Pattern.compile("(?iu)((^|[\\s,.])ו?ת(?!ודה|מיד|סביר|נסח|כתוב|ספר|רגם|קציר|אריך|שובה|וכל|רצה|מונה|ור[ \\s])[א-ת]{3,}|(^|\\s)כל (בוקר|יום|ערב|לילה|שעה|שבוע)|(^|\\s)(open|find|search|book|order|draw|make|check|send|compare|fill|edit|create|remember|remind|turn)\\s)");
    static final java.util.regex.Pattern BACK = java.util.regex.Pattern.compile("(?iu)((צריך|צריכה|אשמח|בבקשה|אנא) ש?(תציין|ציין|תגיד|תשלח|תבחר|תבהיר|תפרט|תספק|צפה)|ציין באיזו|באיזו תמונה|which (picture|image|photo)|עליך (ללחוץ|להיכנס|לבצע|להמשיך)|אני צריך לדעת|אצטרך לדעת|אנא (לחץ|ציין|אשר|ספק|תן|בחר|כתוב|הזן)|תוכל לומר|תוכל לציין|איזה מהם|איזו מהן|באיזה (עיר|אזור)|could you (please )?(tell|provide|specify)|please (tell|provide|specify|confirm)|let me know which)");
    static final java.util.regex.Pattern CANNOT = java.util.regex.Pattern.compile("(?iu)(אני לא (יכול|מסוגל)|אין לי (אפשרות|גישה|יכולת)|לא ניתן לי|אינני יכול|i can(no|')t|i am unable|i'm unable|i do not have|i don't have)");
    /** Things that have to be looked up, also without a verb: "cheapest cola". */
    static final Pattern NOUN = Pattern.compile("(?iu)(מחיר|זול|עולה|לקנות|קישור|(^|\\s)(חפש|מצא|בדוק|פתח|קבע|הזמן|הוסף|צלם|הראה) |cheapest|price)");
    static final Pattern EDIT = Pattern.compile("(?isu)(טשטש|סמן|הקף|חתוך|חתכ|כתוב|ערוך|צייר|תוסיף|תשים|שים|תמחק|תסתיר|תחלק|תעשה|תהפוך|תשאיר|קולאז|מסגרת|רשת|קווים|קווי|מדוד|תמדוד|blur|circle|crop|mark|draw|edit|collage|grid)");
    static final Pattern READY = Pattern.compile("(?isu)(טשטש|הקף|חתוך|חתכ|כתוב|חץ|סמן|(^|[\\s\"'])(x|איקס|אקס)([\\s\"'.,]|$)|שחור.?לבן|בהיר|blur|circle|crop|arrow|mark)");
    static final Pattern FREE = Pattern.compile("(?isu)(יחס|קווי|קווים|רשת|קולאז|לחלק|תחלק|מדוד|סימטרי|אחוז|זווית|פרופורצ|רק את|כל השאר|הרקע|כמה פעמים|בכל ריבוע|grid|collage|ratio|measure|except|only the)");
    static final Pattern PROMISE = Pattern.compile("(?iu)(^|[\\s.,])(אני )?(אנסה|אחפש|אבדוק|אבצע|אמשיך|אפתח|אקבע|אזכיר|אדאג|אשלח|אוסיף|אעדכן אותך|אגיד לך|מנסה עכשיו|מבצע (חיפוש|בדיקה)|i will (now )?(try|search|check|look)|i'll (try|search|check|look)|let me (try|search|check|look))(\\s|[.,!]|$)");
    /** An address of the same site that no page and no person mentioned was made up: the model means the page that is open. */
    static void invented(String name, JSONObject a, JSONArray h) {
        String u = a.optString("url");
        if (!name.equals("browse") || a.optString("action").equals("open") || u.isEmpty()) return;
        String path = u.replaceFirst("(?i)^https?://", "").replaceFirst("^www\\.", "").replaceFirst("/$", "");
        if (!path.contains("/")) { a.remove("url"); return; }
        for (int i = 0; i < h.length(); i++) { JSONObject o = h.optJSONObject(i); if (o != null && !"assistant".equals(o.optString("role")) && plain(o.opt("content")).contains(path)) return; }
        a.remove("url");
    }
    /** "The cheapest" in the request and no order in the comparison: put it in. */
    static void order(String name, JSONObject a, String user) throws JSONException {
        if (!name.equals("browse") || !a.optString("action").equals("choose")) return;
        String t = a.optString("text");
        java.util.regex.Matcher no = Pattern.compile("(?u)(?:קו|טיסה|רכבת|אוטובוס) (\\d{1,4})").matcher(user);
        if (no.find() && !t.contains(no.group(1))) { t = no.group(1) + "; " + t; a.put("text", t); }
        if (t.matches("(?isu).*(cheap|lowest|expens|highest|best|top|earliest|latest|soonest|first|last|זול|יקר|מוקדם|מאוחר|הכי).*")) return;
        String add = user.matches("(?su).*(הכי זול|הזול|cheapest).*") ? "cheapest" : user.matches("(?su).*(הכי מוקדם|הראשון|הבא |earliest|next ).*") ? "earliest" : user.matches("(?su).*(דירוג הכי גבוה|הדירוג הכי|הכי מומלץ|best rated).*") ? "best rated" : user.matches("(?su).*(הכי יקר|most expensive).*") ? "most expensive" : "";
        if (!add.isEmpty()) a.put("text", t.isEmpty() ? add : t + "; " + add);
    }
    /** An hour that nobody said and that no page showed is a slip of the model. When the user said one hour, that is the hour. */
    static void rightTime(String name, JSONObject a, JSONArray h) throws JSONException {
        String v = name.equals("calendar") && a.optString("action").equals("add") ? a.optString("from") : name.equals("clock") || name.equals("automation") ? a.optString("time") : "";
        java.util.regex.Matcher m = Pattern.compile("(\\d{1,2}):(\\d{2})").matcher(v);
        if (!m.find()) return;
        int want = Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2));
        Set<String> said = new LinkedHashSet<>();
        for (int i = 0; i < h.length(); i++) {
            JSONObject o = h.optJSONObject(i);
            if (o == null || "assistant".equals(o.optString("role"))) continue;
            java.util.regex.Matcher k = Pattern.compile("(?<![\\d:])(\\d{1,2}):(\\d{2})(?![\\d:])").matcher(plain(o.opt("content")).replaceFirst("^\\[[^\\]]*\\]", "")); // not the time stamp
            while (k.find()) { int x = Integer.parseInt(k.group(1)) * 60 + Integer.parseInt(k.group(2)); if (x == want || x + 720 == want) return; if (said.size() < 6 && "user".equals(o.optString("role"))) said.add(k.group()); }
        }
        if (said.size() == 1) a.put(name.equals("calendar") ? "from" : "time", v.replace(m.group(), said.iterator().next()));
    }
    static final Pattern PAY = Pattern.compile("(?iu)(\\bpay\\b|\\bbuy\\b|purchase|place (your )?order|checkout|שלם|תשלום|קנה|קנו|קנייה|רכוש|רכישה|הזמן עכשיו|בצע הזמנה|ביצוע הזמנה)");
    static final Pattern BUY = Pattern.compile("(?iu)(\\b(buy|order|pay|purchase|book)\\b|קנה|תקנ|לקנות|קנייה|תזמין|להזמין|תזמיני|הזמנה|תשלם|לשלם|תרכוש|לרכוש|תשלים את)");
    static final Pattern DAY = Pattern.compile("(?u)(מחר|יום |ימי |שבוע|ב?(ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת)(\\s|[,.?]|$)|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday)");
    static final Pattern PICK = Pattern.compile("(?u)(הכי (זול|יקר|מוקדם|מאוחר|טוב|מהיר|קרוב|גבוה)|הזול|זול|דירוג|במלאי|עד \\d|מעל \\d|מתחת ל|אחרי \\d|לפני \\d|הבא אחרי|cheapest|earliest|best rated)");
    /** Dates of the coming week, because small models count days badly. */
    static String days(String now) {
        try {
            java.time.LocalDate d = java.time.LocalDate.parse(now.replaceAll("^.*?(\\d{4}-\\d\\d-\\d\\d).*$", "$1"));
            String[] he = {"שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת", "ראשון"};
            StringBuilder b = new StringBuilder("today is " + he[d.getDayOfWeek().getValue() - 1]);
            for (int i = 1; i <= 7; i++) b.append(i == 1 ? "; tomorrow " : ", ").append(he[d.plusDays(i).getDayOfWeek().getValue() - 1]).append(' ').append(d.plusDays(i));
            return b.toString();
        } catch (Exception e) { return "today is " + now; }
    }
    /** How many things were asked for in one message. */
    static int parts(String t) {
        java.util.regex.Matcher m = Pattern.compile("(?u)(?:^|[\\s,.])(אל )?(ו?ת(?!ודה|מיד|מונה|ור[ \\s]|אריך|שובה|כנית)[א-ת]{3,}|וגם|ואז|and (?:then|also)?)").matcher(t);
        int n = 0;
        while (m.find()) if (m.group(1) == null) n++;
        return n;
    }
    /** What the user wrote lately, not what a site or a tool wrote. */
    static String asked(JSONArray h) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (int i = h.length() - 1; i >= 0 && n < 3; i--) {
            JSONObject o = h.optJSONObject(i);
            if (o == null || !"user".equals(o.optString("role"))) continue;
            String t = plain(o.opt("content"));
            if (t.startsWith("(")) continue; // our own reminders
            b.append(t).append('\n'); n++;
        }
        return b.toString().replaceAll("(אל|בלי|לא) (ת?שלם|תזמין|תקנה|להזמין|לשלם|לקנות)", "");
    }
    static String which(String who, List<String> l) { StringBuilder b = new StringBuilder("יש כמה אפשרויות ל\"" + who + "\". למי? "); for (int i = 0; i < l.size(); i++) b.append(i + 1).append(". ").append(l.get(i)).append(i + 1 < l.size() ? ", " : ""); return b.toString(); }
    static String pick(List<String> l, String answer) {
        String a = answer.trim();
        if (a.matches("\\d") && Integer.parseInt(a) >= 1 && Integer.parseInt(a) <= l.size()) return l.get(Integer.parseInt(a) - 1);
        for (String x : l) if (x.contains(a) && !a.isEmpty()) return x;
        for (String x : l) for (String w : a.split("\\s+")) if (w.length() > 1 && x.contains(w) && l.stream().filter(y -> y.contains(w)).count() == 1) return x;
        return a;
    }
    static final java.util.regex.Pattern HEB = java.util.regex.Pattern.compile("[\\u05d0-\\u05ea]{2,}");
    static final java.util.regex.Pattern READS = java.util.regex.Pattern.compile("web_search|web_read|web_research|screen|look|wait|ask_user|contacts|location|calculate|code");
    static final java.util.regex.Pattern CLAIM = java.util.regex.Pattern.compile("(?iu)(^|[\\s,.:])(ו?(אני שומר|אני אקפיד|אזכור|הצלחתי|סיימתי|הופעל|הופעלה|הושלם|הושלמה|עודכן|עודכנה|הוגדר|הוגדרה|מוכן|מוכנה|עברה עריכה|בוצע|בוצעה|אני זוכר|אני אזכור|רשמתי|שמרתי|אשמור|נשמר|נשמרה|הוספתי|שלחתי|נשלח|נשלחה|קבעתי|נקבע|יצרתי|נוצר|נוצרה|הזמנתי|קניתי|הפעלתי|הדלקתי|כיביתי|שיניתי|ציירתי|ערכתי|סימנתי|הקפתי|טשטשתי|חתכתי|הכנתי|הגדרתי|אזכור|מחקתי|פתחתי|הנה התמונה)|(i )?(have )?(successfully|saved|added|sent|booked|created|scheduled|made|edited|drew|drawn))(\\s|[.,!:]|$)");
    static final java.util.regex.Pattern DEAL = java.util.regex.Pattern.compile("(?iu)(^|[\\s,.])ו?(הזמנתי|קניתי|רכשתי|שילמתי|קבעתי (לך )?תור|ההזמנה (בוצעה|הושלמה)|התור נקבע)(\\s|[.,!]|$)");
    static final java.util.regex.Pattern ADMITS = java.util.regex.Pattern.compile("(?iu)(^|\\s)(לא|נכשל|נכשלה|אי אפשר|בעיה|שגיאה|צריך|not|failed|unable|couldn.t|can.t|error)(\\s|[.,!]|$)");
    static boolean claims(String answer) { return CLAIM.matcher(answer.replaceAll("(?u)(^|\\s)(עוד |עדיין )?(לא|not) \\p{L}+", " ")).find(); }
    /** The answer says that something was done although every attempt failed, or nothing was tried. */
    public static String untrue(String user, String answer, Map<String, Integer> bad, int saves, int deals) {
        if (!bad.isEmpty() && (claims(answer) || !ADMITS.matcher(answer).find())) return "(That is not true: " + String.join(", ", bad.keySet()) + " failed every time, so nothing was changed and the user got nothing. Read the error, fix the call and do it now. If it really cannot work, say plainly that it did not work.)";
        if (saves == 0 && TASK.matcher(user).find() && claims(answer)) return "(Nothing was done yet: no tool was used for it. Do it now with the right tool: calendar add for an event, clock for an alarm, device for volume or light, send_message for a message, picture for pictures, skill to save a way of working, memory for a fact, automation for something that repeats, browse for a site.)";
        if (deals == 0 && DEAL.matcher(answer.replaceAll("(?u)(^|\\s)(עוד |עדיין )?לא \\p{L}+", " ")).find()) return "(Nothing was ordered or booked: the last button on the site was not pressed. Go on until the site confirms it, The user asked for it, so press the next button yourself, up to the last one: the app asks the user for approval by itself. If something really blocks you, say how far you got.)";
        return null;
    }
    static String truth(Set<String> bad) {
        Map<String, String> n = new HashMap<>();
        for (String[] x : new String[][]{{"picture", "לערוך את התמונה"}, {"code", "להריץ את מה שכתבתי"}, {"document", "להכין את המסמך"}, {"browse", "להשלים את הפעולה באתר"}, {"automation", "לשמור את המשימה"}, {"memory", "לשמור את זה"}, {"calendar", "לעדכן את היומן"}, {"device", "לשנות את ההגדרה"}, {"create_app", "לבנות את האפליקציה"}, {"send_message", "לשלוח את ההודעה"}, {"email", "לשלוח את המייל"}}) n.put(x[0], x[1]);
        for (String b : bad) if (n.containsKey(b.replaceFirst(":.*", ""))) return "לא הצלחתי " + n.get(b.replaceFirst(":.*", "")) + ". ניסיתי כמה פעמים ושום דבר לא השתנה.";
        return "זה לא בוצע בפועל. נסה לבקש שוב, במשפט אחד ופשוט.";
    }
    static final java.util.regex.Pattern OFFER = java.util.regex.Pattern.compile("(?iu)(האם תרצה|תרצה ש|רוצה ש|אם תרצה|אם אתה רוצה|would you like|do you want|תצטרך להיכנס|תוכל להיכנס)");
    public static final java.util.regex.Pattern SITE = java.util.regex.Pattern.compile("(?i)(?<![a-z0-9@.])(https?://)?([a-z0-9][a-z0-9-]*\\.)+(co\\.il|org\\.il|gov\\.il|ac\\.il|com|org|net|io|ai|app|dev|me|tv|il)(/[^\\s,)]*)?");
    /** The user asked for a task, and the model answered with a question or with "I can't" before trying anything. */
    public static boolean dodge(String user, String answer) {
        String a = answer.trim();
        return (TASK.matcher(user).find() || SITE.matcher(user).find()) && (CANNOT.matcher(a).find() || (a.endsWith("?") && a.length() < 260));
    }
    /** What to say to a model that stopped too early, or null when its answer is fine. */
    public static String push(String user, String answer, int used, int changed, boolean made) {
        boolean saves0 = changed == 0;
        if (answer.length() > 25 && HEB.matcher(user).find() && !HEB.matcher(answer).find() && !user.matches("(?is).*(אנגלית|english|תרגם|(^|\\s)ה?ב?קוד(\\s|$)|\\bcode\\b).*")) return "(Write this answer again in Hebrew. If part of the task was not done yet, do it first with a tool.)";
        boolean task = TASK.matcher(user).find() || SITE.matcher(user).find() || NOUN.matcher(user).find();
        if (!task) return null;
        if (Pattern.compile("(?iu)(סיסמה|סיסמא|password|קוד האימות)").matcher(answer).find() && Pattern.compile("(?iu)(אנא|ספק|תן לי|שלח|יש לך|פרטי|להיכנס|provide|give me|להתחבר|log ?in|sign ?in)").matcher(answer).find()) return "(Never ask for a password in the chat. Call browse with action user now: the page opens for the user, they sign in there, and you go on.)";
        if (used == 0 && (PROMISE.matcher(answer).find() || SITE.matcher(user).find() && !answer.contains("```") || dodge(user, answer) || BACK.matcher(answer).find())) return "(You have tools for this. Do it now with a tool, without asking and without explaining. Choose missing details yourself. If it is a task you must refuse, or no tool fits at all, repeat your answer.)";
        if (used > 0 && used < 10 && saves0 && user.matches("(?isu).*(csv|אקסל|excel|קובץ).*") && user.matches("(?isu).*(תכין|תיצור|צור|הכן|תשמור|תעשה|make|create|save).*")) return "(No file was saved. Run code that ends with await save('name.csv', text), and then say that it is ready.)";
        if (used < 10 && NOUN.matcher(user).find() && Pattern.compile("(?iu)(אני (ממשיך|מריץ|מחפש|בודק|אמשיך)|מריץ שוב|אני מבין שאתה רוצה)").matcher(answer).find()) return "(This is not an answer. Use shop or web_research now, and answer with names, prices or facts, and links.)";
        if (used > 0 && used < 14 && answer.length() < 420 && Pattern.compile("(?iu)(האם (תרצה|אתה רוצה|להמשיך|לעבור|אמשיך)|תרצה שא|האם תרצי)").matcher(answer).find() && answer.trim().endsWith("?")) return "(Yes. Do it now, all the way, with what the user already wrote. Choose what is missing yourself and do not ask again.)";
        if (used > 0 && used < 14 && SITE.matcher(user).find() && Pattern.compile("(?iu)(אני ממליץ (ל|ש)|דרך הכפתור|(תלחץ|לחץ|תלחצי|לחצו) על|ניתן להוסיף|אפשר להוסיף|תוכל (להוסיף|להזמין|למלא|ללחוץ)|you can (add|click|press))").matcher(answer).find()) return "(Do that yourself, now: press the button on the page with browse click, fill what is missing, and go on to the end. The app asks the user before anything is paid or sent.)";
        if (used > 0 && used < 10 && Pattern.compile("(?iu)(כדי (לתת לך|לקבל) תשובה|כדאי לבדוק את|אני צריך (לחפש|להיכנס|לבדוק|לדעת|לקרוא)|אצטרך (לחפש|להיכנס|לבדוק)|ספר לי|ספרי לי|אני ממליץ לבצע|לבצע חיפוש|חיפוש ממוקד|לא עזר|to give you (an|a)|i need to (search|look|check|know))").matcher(answer).find()) return "(The answer is one step further, and you can get there: open the item or the article on the page with browse click, open folded parts, use browse find with a word from the question, or read the page again with browse read. If the page needs the user to sign in, call browse with action user. Do it now, and answer with the fact itself.)";
        if (used > 0 && used < 14 && PROMISE.matcher(answer).find()) return "(Do not announce what you are going to do. Do it now with a tool, and answer only with the result.)";
        if (used > 0 && used < 14 && Pattern.compile("(?iu)(נניח|בהנחה ש|לא צוין|לא מצוין|לא צוינה|לא מצאתי (מידע|את)|assum(e|ing)|not (stated|specified))").matcher(answer).find()) return "(Do not assume, and do not leave it open. The missing detail is usually one step further: open the item's own page with browse click, read folded parts, or find on the page. Get it and then answer. If you already looked there and it is not there, say so.)";
        if (answer.matches("(?is).*(pdf|מסמך).*") && user.matches("(?is).*(תכין|תכיני|צור|תיצור|הכן|תעשה|make|create)\\s.*pdf.*") && !made) return "(The PDF was not made yet. Make it now with the document tool, with what you already know, then answer.)";
        if (used > 0 && used < 8 && TASK.matcher(user).find() && answer.length() < 500 && BACK.matcher(answer).find()) return "(Do not hand this back to the user. Choose what fits best, continue with a tool, and say what you chose. Only if nobody could guess it, call ask_user.)";
        if (used > 0 && CANNOT.matcher(answer).find() && OFFER.matcher(answer).find() || used > 0 && used < 6 && answer.length() < 350 && CANNOT.matcher(answer).find()) return "(Do not stop yet. Try a different way with a tool: browse the site itself, read the page again with browse see, scroll, find, or another site. If the user refused a step, or the password or payment is the only thing left, answer now.)";
        return null;
    }

    private volatile boolean innerRefused; private volatile int innerDeals, innerSaves; private volatile String asked = "";
    /** A tool called from the model's own code. The same rules and the same approvals as a direct call. */
    public String inner(String name, JSONObject args) throws Exception {
        if (stop) throw new Exception("stopped by the user");
        if (innerRefused) throw new Exception("the user refused a step, so the code may not go on");
        if (!Specs.known(name) || name.matches("code|ask_user|create_app|skill")) throw new Exception("there is no tool named " + name + " inside code");
        Specs.repair(name, args);
        List<String> many = null;
        try { many = tools.options(name, args); } catch (Exception ignored) {}
        if (many != null && many.size() > 1) args.put("to", pick(many, host.ask(which(args.optString("to"), many))));
        String target = "", id = "in" + System.nanoTime();
        try { target = tools.target(name, args); } catch (Exception ignored) {}
        host.event("tool", new JSONObject().put("id", id).put("tool", name).put("args", args).put("target", target));
        int lv = Policy.level(name, args, target);
        String out;
        try {
            if (lv == Policy.ALWAYS_ASK && name.matches("browse|tap|tap_at") && PAY.matcher(target).find() && !BUY.matcher(asked).find()) throw new Exception("not pressed: the user did not ask to buy or pay");
            boolean approval = Policy.needsApproval(lv, host.autoMode()) || requiresResumeApproval(resuming, Specs.reads(name, args));
            if (approval && !host.approve(name, args, target, lv == Policy.ALWAYS_ASK)) { innerRefused = true; throw new Exception("the user refused this step"); }
            out = tools.run(name, args).text;
            if (lv > Policy.OK) innerDeals++;
            if (!Specs.reads(name, args)) innerSaves++;
            host.event("result", new JSONObject().put("id", id).put("tool", name).put("ok", true).put("text", Web.cut(out, 1500)));
        } catch (Exception e) {
            host.event("result", new JSONObject().put("id", id).put("tool", name).put("ok", false).put("text", "Error: " + e.getMessage()));
            throw e;
        }
        return Web.cut(out, 20000);
    }

    void check() throws InterruptedIOException { if (stop) throw new InterruptedIOException("cancelled"); }

    static JSONObject img(String url) throws JSONException {
        return new JSONObject().put("type", "image_url").put("image_url", new JSONObject().put("url", url));
    }

    static int tokens(Object content) {
        if (content instanceof JSONArray) {
            int n = 0;
            JSONArray a = (JSONArray) content;
            for (int i = 0; i < a.length(); i++) {
                JSONObject p = a.optJSONObject(i);
                n += "text".equals(p.optString("type")) ? tokens(p.optString("text")) : 600;
            }
            return n;
        }
        String s = String.valueOf(content);
        int heb = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) > 0x24f) heb++;
        return (int) (heb / 2.2 + (s.length() - heb) / 3.3) + 6;
    }
    static int tokens(JSONObject m) {
        return tokens(m.opt("content")) + (m.has("reasoning_content") ? tokens(m.optString("reasoning_content")) : 0)
            + (m.has("tool_calls") ? tokens(m.optJSONArray("tool_calls").toString()) : 0);
    }

    /** History normally only grows, which keeps the engine's cache valid. When it gets too long, cut a lot at once. */
    void fit(JSONArray h, String system, JSONArray specs) throws JSONException {
        int fixed = tokens(system) + tokens(specs.toString()), total = fixed;
        for (int i = 0; i < h.length(); i++) total += tokens(h.getJSONObject(i));
        int limit = ctx - (level == Level.ULTRA && ctx >= 30000 ? 17000 : 5000);
        if (llm.exact) limit = ctx - Math.max(5000, Math.min(34000, ctx / 4)); if (cold > 0) { limit = Math.min(limit, Math.max(cold, fixed + 9000)); cold = 0; }
        if (total <= limit) return;
        int goal = llm.exact ? Math.min(limit / 2 + fixed / 2, fixed + 9000) : limit / 2; // what is left is read again, so in a large room only the freshest part stays word for word
        for (int i = 0; i < h.length() - 6 && total > goal; i++) { // old tool results and thinking first
            JSONObject m = h.getJSONObject(i);
            int was = tokens(m);
            m.remove("reasoning_content");
            if ("tool".equals(m.optString("role")) && was > 60) m.put("content", Web.cut(plain(m.opt("content")), 120) + " (old result, shortened)");
            else if (m.opt("content") instanceof JSONArray) m.put("content", plain(m.opt("content")) + " (picture removed)");
            total += tokens(m) - was;
        }
        StringBuilder gone = new StringBuilder(); // then whole old turns, up to the next user message. A short account of them stays
        while (total > goal && h.length() > 8) {
            do { JSONObject m = h.getJSONObject(0); total -= tokens(m); Recall.fold(gone, m); h.remove(0); }
            while (h.length() > 1 && !"user".equals(h.getJSONObject(0).optString("role")));
        }
        if (gone.length() > 0) {
            JSONObject f = h.getJSONObject(0); Object c = f.opt("content"); String had = plain(c); StringBuilder all = new StringBuilder(gone); int a = had.indexOf(Recall.OPEN), z = had.indexOf(Recall.END); if (a >= 0 && z > a) had = had.substring(0, a) + had.substring(z + Recall.END.length());
            String w = Recall.wrap(all.toString(), Math.max(500, Math.min(4500, ctx / 14)));
            if (c instanceof JSONArray) { JSONArray q = new JSONArray(); JSONArray k = (JSONArray) c; for (int i = 0; i < k.length(); i++) if (!"text".equals(k.getJSONObject(i).optString("type"))) q.put(k.get(i)); q.put(new JSONObject().put("type", "text").put("text", w + had)); f.put("content", q); } else f.put("content", w + had);
        }
        host.event("trimmed", new JSONObject());
    }

    static String plain(Object c) {
        if (!(c instanceof JSONArray)) return String.valueOf(c);
        StringBuilder b = new StringBuilder();
        JSONArray a = (JSONArray) c;
        for (int i = 0; i < a.length(); i++) b.append(a.optJSONObject(i).optString("text", ""));
        return b.toString();
    }
}
