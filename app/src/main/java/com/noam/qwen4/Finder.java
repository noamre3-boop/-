package com.noam.qwen4;

import org.json.*;
import java.util.*;
import java.util.regex.*;

/** Finds a named thing in a picture. Gemma was trained to answer exactly this question with boxes, so it hits far better than when it writes numbers by itself. */
public class Finder {
    /** Gives a part of the picture (top,left,bottom,right 0-1000), enlarged, as a data URL. */
    public interface Zoom { String part(float[] box); }
    /** Two looks: a wide one, then a close one around each hit, which is what makes small things exact. */
    public static List<float[]> find(Llm llm, Zoom z, String what) throws Exception {
        List<float[]> wide = find(llm, z.part(new float[]{0, 0, 1000, 1000}), what);
        if (wide.size() != 1) return wide;
        float[] w = wide.get(0);
        float mh = Math.max(170, (w[2] - w[0]) * .8f), mw = Math.max(170, (w[3] - w[1]) * .8f);
        float[] a = {Math.max(0, w[0] - mh), Math.max(0, w[1] - mw), Math.min(1000, w[2] + mh), Math.min(1000, w[3] + mw)};
        if (a[2] - a[0] > 850 && a[3] - a[1] > 850) return wide; // it already fills the picture
        List<float[]> near = find(llm, z.part(a), what);
        if (near.size() != 1) return wide;
        float[] n = near.get(0), o = new float[4];
        for (int i = 0; i < 4; i++) { float lo = a[i % 2], hi = a[i % 2 + 2]; o[i] = lo + n[i] * (hi - lo) / 1000; }
        return new ArrayList<>(Collections.singletonList(o));
    }
    public static List<float[]> find(Llm llm, String image, String what) throws Exception {
        JSONArray m = new JSONArray().put(new JSONObject().put("role", "user").put("content", new JSONArray()
            .put(new JSONObject().put("type", "image_url").put("image_url", new JSONObject().put("url", image)))
            .put(new JSONObject().put("type", "text").put("text", "Detect: " + what + ". Output only a JSON list, each item {\"box_2d\": [y_min, x_min, y_max, x_max], \"label\": \"...\"}. If it is not in the image output []."))));
        return boxes(llm.chat(m, null, "none", 400, 0.1, null).text);
    }
    public static List<float[]> boxes(String t) {
        List<float[]> out = new ArrayList<>();
        Matcher b = Pattern.compile("\\[\\s*([\\d.]+)\\s*,\\s*([\\d.]+)\\s*,\\s*([\\d.]+)\\s*,\\s*([\\d.]+)\\s*\\]").matcher(t);
        while (b.find() && out.size() < 20) {
            float[] v = new float[4];
            for (int i = 0; i < 4; i++) v[i] = Math.max(0, Math.min(1000, Float.parseFloat(b.group(i + 1))));
            if (v[2] > v[0] && v[3] > v[1]) out.add(v);
        }
        return out;
    }
    static final String BOXED = "outline|glow|sticker|spotlight|cutout|crop|circle|box|fill|highlight|blur|pixelate|arrow|cross|underline", COLOR = "red|green|blue|yellow|white|black|orange|pink|purple|#[0-9a-fA-F]{6}";
    public interface Look { List<float[]> at(String what) throws Exception; }

    /** Turns "blur the license plate" into "blur 700,400,760,600", and "text top ..." into numbers. */
    public static String steps(String steps, Look look) throws Exception {
        StringBuilder b = new StringBuilder();
        for (String raw : steps.split("[;\\n]")) {
            String s = plain(raw);
            if (s.isEmpty()) continue;
            Matcher fr = Pattern.compile("(?iu)^\\s*(?:add |put |draw )?(?:an? )?(?:(?:thick|big|wide|" + COLOR + ")\\s+)*(?:frame|border|מסגרת)(?:\\s+(?:(?:thick|big|wide|around|the|whole|picture|image|\\d+|in)\\s*)*(" + COLOR + ")?\\s*)?$").matcher(raw.trim());
            if (fr.matches()) { Matcher c = Pattern.compile("(?i)\\b(" + COLOR + ")\\b").matcher(raw); b.append("frame ").append(c.find() ? c.group(1).toLowerCase() : "white").append("; "); continue; }
            Matcher w = Pattern.compile("(?i)^text\\s+(?![\\d.]+,)(?:[\"'](.+?)[\"']|(.+?))\\s+(?:on|over|under|near|at|על)\\s+(?:the )?(?!top\\b|bottom\\b|middle\\b|center\\b)(.+?)(?:\\s+(?:in\\s+)?(" + COLOR + "))?$").matcher(s);
            if (w.matches()) { // words on a thing: "text X on the face red"
                String words = w.group(1) != null ? w.group(1) : w.group(2), c = w.group(4) == null ? "" : w.group(4) + " ";
                List<float[]> l = look.at(w.group(3));
                if (l.isEmpty()) throw new Exception("\"" + w.group(3) + "\" was not found in the picture. Name something that is there.");
                for (float[] v : l) b.append(words.trim().equalsIgnoreCase("x") ? "cross " + n(v[0]) + "," + n(v[1]) + "," + n(v[2]) + "," + n(v[3]) + " " + (c.isEmpty() ? "red" : c.trim()) : "text " + n((v[0] + v[2]) / 2) + "," + n((v[1] + v[3]) / 2) + " " + c + words).append("; ");
                continue;
            }
            if (s.matches("(?iu)(?:box|frame|border|מסגרת)\\b.*(?:whole|entire|picture|image|edges?|border|תמונה).*") || s.matches("(?iu)(?:frame|border|מסגרת)(?:\\s+(?:thick\\s+)?(?:" + COLOR + "))?(?:\\s+(?:thick|\\d+))*")) {
                Matcher c = Pattern.compile("(?i)\\b(" + COLOR + ")\\b").matcher(s); b.append("frame ").append(c.find() ? c.group(1).toLowerCase() : "white").append("; "); continue;
            }
            if (s.matches("(?iu)(?:cutout|cut ?out|remove(?: the)? background|no background|(?:תסיר|הסר|תוריד|בלי)(?: את)? ה?רקע).{0,3}")) { b.append("cutout all; "); continue; }
            Matcher rest = Pattern.compile("(?iu)^(blur|pixelate|gray|dark|bright|sepia|invert|vivid|contrast|warm|cool)\\s+(.*)$").matcher(s);
            if (rest.matches()) {
                Matcher x = REST.matcher(rest.group(2));
                if (x.find()) { // all but one thing
                    String thing = rest.group(2).substring(x.end()).trim();
                    List<float[]> k = look.at(thing);
                    if (k.isEmpty()) throw new Exception("\"" + thing + "\" was not found in the picture. Name something that is there.");
                    float[] v = k.get(0).clone();
                    for (float[] o : k) v = new float[]{Math.min(v[0], o[0]), Math.min(v[1], o[1]), Math.max(v[2], o[2]), Math.max(v[3], o[3])};
                    b.append("keep ").append(n(v[0])).append(',').append(n(v[1])).append(',').append(n(v[2])).append(',').append(n(v[3])).append(' ').append(rest.group(1).toLowerCase()).append("; ");
                    continue;
                }
                if (rest.group(1).matches("(?i)blur|gray|dark") && rest.group(2).matches("(?iu)(the )?(whole )?(background|surroundings|everything else|the rest|הרקע|רקע|השאר)")) { b.append("background ").append(rest.group(1).toLowerCase()).append("; "); continue; }
                if (rest.group(2).matches("(?iu)(the )?(whole )?(background|surroundings|everything else|the rest|הרקע|רקע|השאר)")) throw new Exception("Say what stays as it is, in one step: " + rest.group(1) + " everything except the car (with the real thing instead of the car).");
            }
            String first = s.split("[\\s,]")[0].toLowerCase();
            if (!READY.contains(first) || first.equals("line") && !s.matches("(?i)line\\s+[\\d.]+,.*")) throw new Exception("picture has no ready step for \"" + Web.cut(s, 60) + "\". Write it yourself with the code tool: " + EXAMPLE);
            Matcher t = Pattern.compile("(?i)^text\\s+(?:at\\s+)?(?:the\\s+)?(top|bottom|middle|center)\\b[,:]?\\s*(.*)$").matcher(s);
            if (t.matches()) { b.append("text ").append(t.group(1).equalsIgnoreCase("top") ? "90,500 " : t.group(1).equalsIgnoreCase("bottom") ? "910,500 " : "500,500 ").append(t.group(2)).append("; "); continue; }
            Matcher m = Pattern.compile("(?i)^(" + BOXED + ")\\s+(?!all$)(?![\\d.]+,)(.+?)(?:\\s+(?:in\\s+)?(" + COLOR + "))?$").matcher(s);
            if (s.matches("(?i)text\\s+(?![\\d.]+,).+")) { b.append("text 910,500 ").append(s.substring(5)).append("; "); continue; } // no place given: at the bottom
            if (!m.matches()) { b.append(s).append("; "); continue; }
            String op = m.group(1).toLowerCase(), what = m.group(2).replaceAll("(?i)^(to|around|on|over|at|את|על|סביב)\\s+", "").replaceAll("^[\"']|[\"']$", "");
            List<float[]> l = look.at(what);
            if (l.isEmpty()) throw new Exception("\"" + what + "\" was not found in the picture. Name something that is there, or measure and draw it yourself with the code tool.");
            for (float[] v : l) {
                if (op.matches("blur|pixelate|fill")) { // hiding: rather too wide than a readable edge
                    float h = (v[2] - v[0]) * .3f + 14, w2 = (v[3] - v[1]) * .12f + 14;
                    v = new float[]{Math.max(0, v[0] - h), Math.max(0, v[1] - w2), Math.min(1000, v[2] + h), Math.min(1000, v[3] + w2)};
                }
                float pad = op.equals("circle") ? 10 : 0;
                if (op.equals("circle")) { float h = (v[2] - v[0]) * .12f, w3 = (v[3] - v[1]) * .12f; v = new float[]{v[0] - h, v[1] - w3, v[2] + h, v[3] + w3}; }
                String c = m.group(3) == null ? "" : " " + m.group(3);
                if (op.equals("arrow")) { float y = (v[0] + v[2]) / 2, x = (v[1] + v[3]) / 2, fx = x > 500 ? Math.max(30, v[1] - 280) : Math.min(970, v[3] + 280), fy = Math.max(40, y - 160); b.append("arrow ").append(n(fy)).append(',').append(n(fx)).append(',').append(n(y)).append(',').append(n(x > 500 ? v[1] : v[3])).append(c).append("; "); }
                else b.append(op).append(' ').append(n(Math.max(0, v[0] - pad))).append(',').append(n(Math.max(0, v[1] - pad))).append(',').append(n(Math.min(1000, v[2] + pad))).append(',').append(n(Math.min(1000, v[3] + pad))).append(c).append("; ");
                if (op.equals("crop")) break;
            }
        }
        return b.toString();
    }
    /** Other words for the same steps, in English and Hebrew. */
    static String plain(String raw) {
        String s = raw.trim().replaceAll("[\\[\\]()]", "").replaceAll("\\s*,\\s*", ",").replaceAll("^\\d+[.)]\\s+", "").replaceAll("[.]$", "").trim();
        String[][] a = {{"(?:draw|put|add|place|mark|make|write|צייר|תצייר|שים|תשים|סמן)?\\s*(?:an?\\s+|את\\s+)?(?:big |large |red )?[\"']?(?:x|איקס|cross)[\"']?(?:\\s+mark)?\\s+(?:on|over|through|across|to|על)\\s+(?:top of )?", "cross "}, {"(?:x|cross ?out|strike)\\s+", "cross "},
            {"(?:draw|put|add|make|צייר|תצייר|שים|תשים)\\s+(?:an?\\s+)?(?:red )?(?:circle|עיגול)\\s+(?:around|on|over|סביב|על)\\s+", "circle "}, {"(?:הקף|תקיף|תסמן|סמן|mark|encircle)\\s+(?:את\\s+)?", "circle "},
            {"(?:draw|put|add|צייר|תצייר|שים)\\s+(?:an?\\s+)?(?:red )?(?:arrow|חץ)\\s+(?:to|at|toward|pointing (?:to|at)|אל|ל|על)\\s*", "arrow "}, {"(?:draw|put|add)\\s+(?:an?\\s+)?(?:red )?(?:box|rectangle|frame|square)\\s+(?:around|on|over)\\s+", "box "}, {"(?:rect|rectangle|frame|square)\\s+", "box "},
            {"(?:טשטש|תטשטש|hide|censor|blur out)\\s+(?:את\\s+)?", "blur "}, {"(?:חתוך|תחתוך|cut)\\s+(?:את\\s+)?", "crop "}, {"(?:הדגש|תדגיש)\\s+(?:את\\s+)?", "highlight "}, {"(?:write|add text|put text|add|כתוב|תכתוב|caption)\\s*:?\\s+", "text "},
            {"(?:grayscale|greyscale|grey|black and white|שחור לבן)(?=$|\\s)", "gray"}, {"(?:brighten|brighter|בהיר יותר)$", "bright"}, {"(?:darken|darker)$", "dark"}, {"(?:mirror|היפוך)$", "flip"}, {"(?:(?:replace|change|make|set)(?: the)? background(?: to| with)?|background to|(?:תחליף|החלף|תשנה|שנה)(?: את)? ה?רקע(?: ל-?)?)\\s*", "background "}, {"(?:blur(?: the)? background|(?:תטשטש|טשטש)(?: את)? ה?רקע)$", "background blur"}, {"(?:improve|auto|תשפר|שפר|שיפור)(?: .*)?$", "enhance"}, {"(?:before and after|before/after|לפני ואחרי)$", "compare"}, {"(?:make a sticker(?: of)?|מדבקה של|תעשה מדבקה(?: מ)?)\\s*", "sticker "}};
        for (String[] x : a) { Matcher m = Pattern.compile("(?iu)^" + x[0]).matcher(s); if (m.find()) return (x[1] + s.substring(m.end())).trim(); }
        return s;
    }
    static final Set<String> READY = new HashSet<>(Arrays.asList("crop", "rotate", "flip", "resize", "circle", "cross", "box", "frame", "keep", "cutout", "underline", "fill", "highlight", "line", "arrow", "blur", "pixelate", "text", "gray", "invert", "bright", "dark", "contrast", "warm", "cool", "sepia", "vivid", "outline", "glow", "sticker", "background", "spotlight", "enhance", "sharpen", "upscale", "vignette", "round", "passport", "compare"));
    /** The shape of code that works on a picture. */
    public static final String EXAMPLE = "const c = await picture('attached'); const f = await find('the thing'); /* f.at(a,b) is a point inside it: a from 0 left to 1 right, b from 0 top to 1 bottom */ const p = f.at(0.5,0), q = f.at(0.5,1); line(c,p.x,p.y,q.x,q.y,'gold'); label(c,'words',f.cx,f.top); await show(c); Also ready: effect(c,'grayscale(1)') and mirror(c) give new canvases; paste(to,from,f) copies the box f from one canvas to the same place in another, so paste(effect(c,'blur(9px)'), await cut(c,'the thing')) changes everything except the thing; canvas(w,h) is an empty white one.";
    static final Pattern REST = Pattern.compile("(?iu)^(?:the )?(?:all|everything|everything else|whole picture|whole image|background|picture|image|entire \\w+|rest|(?:את )?(?:כל )?(?:הכול|הכל|התמונה|הרקע|השאר))\\s*(?:around|except(?: for)?|but|apart from|besides|other than|outside|חוץ|מלבד|למעט|סביב)\\s*(?:the |מ(?=ה)|את )?");
    static String n(float v) { return String.valueOf(Math.round(v)); }
}
