package com.noam.qwen4;

import org.json.*;
import java.util.*;
import java.util.regex.*;

/** Finds a named thing in a picture. Gemma was trained to answer exactly this question with boxes, so it hits far better than when it writes numbers by itself. */
public class Finder {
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
    static final String BOXED = "crop|circle|box|fill|highlight|blur|pixelate|arrow", COLOR = "red|green|blue|yellow|white|black|orange|pink|purple|#[0-9a-fA-F]{6}";
    public interface Look { List<float[]> at(String what) throws Exception; }

    /** Turns "blur the license plate" into "blur 700,400,760,600", and "text top ..." into numbers. */
    public static String steps(String steps, Look look) throws Exception {
        StringBuilder b = new StringBuilder();
        for (String raw : steps.split("[;\\n]")) {
            String s = raw.trim().replaceAll("[\\[\\]()]", "").replaceAll("\\s*,\\s*", ",");
            if (s.isEmpty()) continue;
            Matcher t = Pattern.compile("(?i)^text\\s+(?:at\\s+)?(?:the\\s+)?(top|bottom|middle|center)\\b[,:]?\\s*(.*)$").matcher(s);
            if (t.matches()) { b.append("text ").append(t.group(1).equalsIgnoreCase("top") ? "90,500 " : t.group(1).equalsIgnoreCase("bottom") ? "910,500 " : "500,500 ").append(t.group(2)).append("; "); continue; }
            Matcher m = Pattern.compile("(?i)^(" + BOXED + ")\\s+(?!all$)(?![\\d.]+,)(.+?)(?:\\s+(?:in\\s+)?(" + COLOR + "))?$").matcher(s);
            if (!m.matches()) { b.append(s).append("; "); continue; }
            String op = m.group(1).toLowerCase(), what = m.group(2).replaceAll("(?i)^(to|around|on|over)\\s+", "").replaceAll("^[\"']|[\"']$", "");
            List<float[]> l = look.at(what);
            if (l.isEmpty()) throw new Exception("\"" + what + "\" was not found in the picture. Look at it with see and name something that is there.");
            for (float[] v : l) {
                float pad = op.matches("blur|pixelate|fill|circle") ? 12 : 0;
                String c = m.group(3) == null ? "" : " " + m.group(3);
                if (op.equals("arrow")) { float y = (v[0] + v[2]) / 2, x = (v[1] + v[3]) / 2, fx = x > 500 ? Math.max(30, v[1] - 280) : Math.min(970, v[3] + 280), fy = Math.max(40, y - 160); b.append("arrow ").append(n(fy)).append(',').append(n(fx)).append(',').append(n(y)).append(',').append(n(x > 500 ? v[1] : v[3])).append(c).append("; "); }
                else b.append(op).append(' ').append(n(Math.max(0, v[0] - pad))).append(',').append(n(Math.max(0, v[1] - pad))).append(',').append(n(Math.min(1000, v[2] + pad))).append(',').append(n(Math.min(1000, v[3] + pad))).append(c).append("; ");
                if (op.equals("crop")) break;
            }
        }
        return b.toString();
    }
    static String n(float v) { return String.valueOf(Math.round(v)); }
}
