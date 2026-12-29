package com.noam.qwen4;

import android.graphics.*;
import org.json.JSONObject;
import java.util.*;

/** Measures faces and things in pictures and puts pictures side by side with the same numbers. */
final class Measure {
    private static final String[] ABC = {"א", "ב", "ג", "ד"};
    static Agent.Result run(JSONObject a) throws Exception {
        List<Bitmap> pics = new ArrayList<>();
        for (String n : PhoneTools.str(a, "names").split("\\|")) if (!n.trim().isEmpty() && !n.trim().matches("(?i)(attached|last|image|picture)s?\\d*") && pics.size() < 4) pics.add(Picture.get(n.trim(), 2000));
        List<String> at = Picture.attached;
        if (pics.isEmpty()) for (int i = Math.max(0, at.size() - 4); i < at.size(); i++) pics.add(Picture.decode(at.get(i)));
        if (pics.isEmpty()) pics.add(Picture.get("last", 2000));
        String things = PhoneTools.str(a, "things").trim(), known = PhoneTools.str(a, "known").trim();
        List<Sizes.Shape> s = new ArrayList<>(); List<Bitmap> of = new ArrayList<>(); StringBuilder missing = new StringBuilder();
        boolean faces = things.isEmpty() || things.matches(Cut.FACE);
        for (int i = 0; i < pics.size() && s.size() < 4; i++) {
            Bitmap b = pics.get(i);
            double cm = scale(b, known);
            if (faces) {
                List<Map<String, float[]>> l = Cut.points(b, pics.size() > 1 ? 1 : 4);
                if (l.isEmpty()) missing.append(pics.size() > 1 ? "No face was found in picture " + (i + 1) + ". " : "No face was found. ");
                for (Map<String, float[]> p : l) {
                    Sizes.Shape x = new Sizes.Shape(); x.w = b.getWidth(); x.h = b.getHeight(); x.cm = cm; x.lines.addAll(Sizes.face(p));
                    if (x.lines.isEmpty() || s.size() >= 4) continue;
                    float[] f = Sizes.box(p.get("oval"), 0); float w = f[2] - f[0], h = f[3] - f[1];
                    x.crop = new float[]{Math.max(0, f[0] - w * .32f), Math.max(0, f[1] - h * .25f), Math.min(x.w, f[2] + w * .32f), Math.min(x.h, f[3] + h * .2f)};
                    float yaw = p.get("turn")[0], pitch = p.get("turn")[1];
                    if (Math.abs(yaw) > 12 || Math.abs(pitch) > 14) x.note = "The head is turned " + (Math.abs(yaw) > 12 ? "sideways" : "up or down") + ", so " + (Math.abs(yaw) > 12 ? "widths" : "heights") + " look smaller than they are";
                    s.add(x); of.add(b);
                }
            } else {
                Sizes.Shape x = new Sizes.Shape(); x.w = b.getWidth(); x.h = b.getHeight(); x.cm = cm; x.crop = new float[]{0, 0, x.w, x.h};
                int q = 0;
                for (String t : things.split("\\|")) { String w = t.trim(); if (w.isEmpty() || q > 11) continue; int had = x.lines.size(); thing(b, w, x, q++); if (x.lines.size() == had) missing.append(w).append(" was not found").append(pics.size() > 1 ? " in picture " + (i + 1) : "").append(". "); }
                if (!x.lines.isEmpty()) { s.add(x); of.add(b); }
            }
        }
        if (s.isEmpty()) throw new Exception(missing + (faces ? "To measure something else give things = its names in English, separated by |, such as: table | chair, or: shoulder to elbow." : "Use other, simpler names in English."));
        for (int i = 0; i < s.size() && s.size() > 1; i++) s.get(i).label = (pics.size() > 1 ? "תמונה " : "פנים ") + ABC[i];
        List<float[]> r = Sizes.places(s);
        Bitmap k = Bitmap.createBitmap(Sizes.W, Math.round(r.get(s.size())[3]), Bitmap.Config.ARGB_8888); Canvas v = new Canvas(k); v.drawColor(Color.WHITE);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        for (int i = 0; i < s.size(); i++) { float[] c = s.get(i).crop, d = r.get(i); v.drawBitmap(of.get(i), new Rect((int) c[0], (int) c[1], (int) c[2], (int) c[3]), new RectF(d[0], d[1], d[0] + d[2], d[1] + d[3]), p); }
        Agent.Result o = Picture.save(Picture.svg(Sizes.svg(s), k));
        Picture.attached = at; // the next question is about the pictures themselves, not about the sheet
        return new Agent.Result("Measured from the picture itself. The user sees it with the lines drawn and a table of the numbers.\n" + Sizes.words(s) + missing
            + "Now answer in the user's language: what stands out, in a few plain sentences with the numbers that matter, and your honest opinion if they asked for one. Percent is compared with the width of the face or the first thing. Pictures from another distance or angle are not exact. Do not say who the people are, and do not guess character, health or origin from a face.", o.image);
    }
    /** Centimetres in one pixel, from one thing whose size the user knows, such as "door=200". */
    private static double scale(Bitmap b, String known) {
        String[] k = known.split("="); if (k.length != 2) return 0;
        try { double cm = Double.parseDouble(k[1].replaceAll("[^\\d.]", "")); Sizes.Shape x = new Sizes.Shape(); thing(b, k[0].trim(), x, 0); double m = 0; for (Sizes.Line l : x.lines) m = Math.max(m, l.len()); return m < 2 ? 0 : cm / m; } catch (Exception e) { return 0; }
    }
    private static float[] find(Bitmap b, String what) throws Exception {
        List<float[]> l = Cut.face(b, what); if (l != null && !l.isEmpty()) return px(b, l.get(0));
        l = Finder.find(Core.llm, v -> Picture.part(b, v), what); if (l.isEmpty()) return null;
        float[] t = Cut.tight(b, l.get(0)); return px(b, t == null ? l.get(0) : t);
    }
    private static float[] px(Bitmap b, float[] v) { float w = b.getWidth() / 1000f, h = b.getHeight() / 1000f; return new float[]{v[1] * w, v[0] * h, v[3] * w, v[2] * h}; }
    private static void thing(Bitmap b, String what, Sizes.Shape x, int q) throws Exception {
        String[] two = what.split("(?i)\\s+to\\s+|\\s+עד\\s+");
        if (two.length == 2) { // from the middle of one to the middle of the other
            float[] f = find(b, two[0]), t = find(b, two[1]); if (f == null || t == null) return;
            x.lines.add(new Sizes.Line("t" + q, what, (f[0] + f[2]) / 2, (f[1] + f[3]) / 2, (t[0] + t[2]) / 2, (t[1] + t[3]) / 2)); return;
        }
        float[] f = find(b, what); if (f == null) return; float w = f[2] - f[0], h = f[3] - f[1];
        if (h > w / 3) x.lines.add(new Sizes.Line("h" + q, what + ", גובה", (f[0] + f[2]) / 2, f[1], (f[0] + f[2]) / 2, f[3]));
        if (w > h / 3) x.lines.add(new Sizes.Line("w" + q, what + ", רוחב", f[0], f[3] - h * .06f, f[2], f[3] - h * .06f));
    }
}
