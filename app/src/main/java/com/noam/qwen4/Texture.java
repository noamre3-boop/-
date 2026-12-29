package com.noam.qwen4;

import android.graphics.*;
import java.util.*;

/** Turns a picture into what a game needs: a material that repeats without a seam, or a figure without its background. */
final class Texture {
    /** The part of the picture in the box (or its middle), evened out and closed on itself on all four sides. */
    static Bitmap material(Bitmap src, float[] box) {
        int W = src.getWidth(), H = src.getHeight(), x0 = 0, y0 = 0, w = W, h = H;
        if (box != null) { x0 = (int) (box[1] * W / 1000); y0 = (int) (box[0] * H / 1000); w = Math.max(8, (int) ((box[3] - box[1]) * W / 1000)); h = Math.max(8, (int) ((box[2] - box[0]) * H / 1000)); }
        int q = Math.min(w, h); x0 += (w - q) / 2; y0 += (h - q) / 2; q = Math.max(4, Math.min(q, Math.min(W - x0, H - y0)));
        final int N = 512, O = 128, S = N + O;
        Bitmap b = Bitmap.createScaledBitmap(Bitmap.createBitmap(src, x0, y0, q, q), S, S, true);
        int[] a = new int[S * S]; b.getPixels(a, 0, S, 0, 0, S, S);
        // light that changes across the picture would show as a grid: only the slow change is taken out
        Bitmap t = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, 5, 5, true), S, S, true); int[] l = new int[S * S]; t.getPixels(l, 0, S, 0, 0, S, S);
        long r = 0, g = 0, u = 0; for (int v : l) { r += v >> 16 & 255; g += v >> 8 & 255; u += v & 255; }
        int mr = (int) (r / l.length), mg = (int) (g / l.length), mb = (int) (u / l.length);
        for (int i = 0; i < a.length; i++) a[i] = 0xff000000 | c((a[i] >> 16 & 255) + (mr - (l[i] >> 16 & 255)) * 7 / 10) << 16 | c((a[i] >> 8 & 255) + (mg - (l[i] >> 8 & 255)) * 7 / 10) << 8 | c((a[i] & 255) + (mb - (l[i] & 255)) * 7 / 10);
        int[] m = new int[N * S];
        for (int y = 0; y < S; y++) for (int x = 0; x < N; x++) m[y * N + x] = x < O ? mix(a[y * S + x + N], a[y * S + x], x / (float) O) : a[y * S + x];
        int[] o = new int[N * N];
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) o[y * N + x] = y < O ? mix(m[(y + N) * N + x], m[y * N + x], y / (float) O) : m[y * N + x];
        return Bitmap.createBitmap(o, N, N, Bitmap.Config.ARGB_8888);
    }
    private static int c(int v) { return Math.max(0, Math.min(255, v)); }
    private static int mix(int a, int b, float k) { k = k * k * (3 - 2 * k); int o = 0xff000000; for (int s = 0; s <= 16; s += 8) o |= c(Math.round((a >> s & 255) * (1 - k) + (b >> s & 255) * k)) << s; return o; }

    /** Only the figure, cut along its edge and trimmed. When no edge is found: a round piece of the picture. */
    static Bitmap figure(Bitmap src, float[] box) {
        Bitmap o = Cut.out(src, box);
        if (o == null) {
            int W = src.getWidth(), H = src.getHeight(); float[] v = box != null ? box : new float[]{0, 0, 1000, 1000};
            int x = (int) (v[1] * W / 1000), y = (int) (v[0] * H / 1000), w = Math.max(8, (int) ((v[3] - v[1]) * W / 1000)), h = Math.max(8, (int) ((v[2] - v[0]) * H / 1000)), q = Math.min(w, h);
            Bitmap r = Bitmap.createBitmap(q, q, Bitmap.Config.ARGB_8888); Canvas k = new Canvas(r); Path p = new Path(); p.addCircle(q / 2f, q / 2f, q / 2f, Path.Direction.CW); k.clipPath(p); k.drawBitmap(src, -(x + (w - q) / 2f), -(y + (h - q) / 2f), null); o = r;
        }
        int W = o.getWidth(), H = o.getHeight(), x0 = W, y0 = H, x1 = -1, y1 = -1; int[] a = new int[W];
        for (int y = 0; y < H; y++) { o.getPixels(a, 0, W, 0, y, W, 1); for (int x = 0; x < W; x++) if ((a[x] >>> 24) > 60) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); } }
        if (x1 > x0 && y1 > y0) o = Bitmap.createBitmap(o, x0, y0, x1 - x0 + 1, y1 - y0 + 1);
        float k = Math.min(1, 420f / Math.max(o.getWidth(), o.getHeight()));
        return k < 1 ? Bitmap.createScaledBitmap(o, Math.max(1, Math.round(o.getWidth() * k)), Math.max(1, Math.round(o.getHeight() * k)), true) : o;
    }
    /** What a word like "attached", "the dog" or "stone wall" stands for: a color, or a finished picture. note says what was done. */
    static Object of(String spec, String kind, StringBuilder note) throws Exception {
        String s = spec == null ? "" : spec.trim();
        if (s.isEmpty() || s.matches("(?i)none|no|null|default")) return null;
        if (s.matches("#[0-9a-fA-F]{6}") || s.matches("(?i)(red|green|blue|yellow|white|black|orange|pink|purple|brown|gray|grey|gold)")) return s.toLowerCase(Locale.ROOT);
        String low = s.toLowerCase(Locale.ROOT); Bitmap b = null; float[] box = null; String thing = "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?iu)^(attached|last|original|latest|page|the picture|the photo|התמונה|תמונה)(?:\\s*[:,-]?\\s*(.*))?$").matcher(s);
        if (m.matches()) { b = Picture.get(m.group(1).matches("(?iu)the picture|the photo|התמונה|תמונה") ? "attached" : m.group(1), 1600); thing = m.group(2) == null ? "" : m.group(2).trim(); }
        else if (low.matches(".*\\.(png|jpe?g|webp)")) b = Picture.get(s, 1600);
        else if (Picture.attached.isEmpty() || low.startsWith("new ") || low.startsWith("make")) {
            if (!Artist.ready()) { note.append("\"").append(s).append("\" was drawn simply, because the picture model is not on the phone yet. "); return null; }
            String p = s.replaceFirst("(?i)^(new|make):?\\s+(an? )?", "");
            if (java.util.regex.Pattern.compile("[\\u05d0-\\u05ea]").matcher(p).find()) throw new Exception("describe " + kind + " in English: " + p);
            b = Artist.make(kind.equals("tile") ? "seamless texture of " + p + ", flat, top view, even light, high detail" : kind.equals("sprite") ? p + ", single character, full body, centered, plain white background, game art" : p, 512, 512);
        } else { b = Picture.get("attached", 1600); thing = s; }
        if (!thing.isEmpty()) {
            List<float[]> l = Cut.face(b, thing); final Bitmap z = b;
            if (l == null || l.isEmpty()) l = Finder.find(Core.llm, v -> Picture.part(z, v), thing);
            if (l.isEmpty()) note.append("\"").append(thing).append("\" was not found in the picture, so all of it was used. "); else box = l.get(0);
        }
        return kind.equals("tile") ? material(b, box) : kind.equals("sprite") ? figure(b, box) : b;
    }
}
