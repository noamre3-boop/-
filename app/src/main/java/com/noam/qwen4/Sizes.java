package com.noam.qwen4;

import java.util.*;

/** Lengths in a picture: works them out from points, draws them and writes them down. No Android here, so it is tested on a computer. */
public final class Sizes {
    public static final class Line {
        public final String key, name; public final float x1, y1, x2, y2;
        public Line(String key, String name, float x1, float y1, float x2, float y2) { this.key = key; this.name = name; this.x1 = x1; this.y1 = y1; this.x2 = x2; this.y2 = y2; }
        public double len() { return Math.hypot(x2 - x1, y2 - y1); }
    }
    /** One picture, or one face in it. Everything in pixels of the original picture. */
    public static final class Shape {
        public String label = "", note = ""; public int w, h; public float[] crop; // left, top, right, bottom
        public double cm; // centimetres in one pixel, 0 when unknown
        public final List<Line> lines = new ArrayList<>();
        Line get(String k) { for (Line l : lines) if (l.key.equals(k)) return l; return null; }
        double base() { Line l = get("face_w"); if (l == null && !lines.isEmpty()) l = lines.get(0); return l == null ? 1 : Math.max(1, l.len()); }
    }
    static final String[] COLORS = {"#ff3b30", "#0a84ff", "#34c759", "#ff9500", "#bf5af2", "#00b8c4", "#ff2d92", "#8a6d00", "#5e5ce6", "#30a46c", "#d14900", "#6e6e73"};
    static final Map<String, String> EN = new HashMap<>();
    static { String[] e = {"face_w", "face width", "face_h", "face height", "eyes", "between the eyes", "eye_l", "eye on the left side of the picture", "eye_r", "eye on the right side of the picture", "nose_h", "nose length", "nose_w", "nose width", "mouth", "mouth width", "jaw", "jaw width", "chin", "mouth to chin"}; for (int i = 0; i < e.length; i += 2) EN.put(e[i], e[i + 1]); }

    /** Ten lengths of a face. Every part is a list of x,y points; the lengths follow the tilt of the head. */
    public static List<Line> face(Map<String, float[]> p) {
        List<Line> o = new ArrayList<>();
        float[] oval = p.get("oval"), a = p.get("eyeA"), b = p.get("eyeB"), nb = p.get("noseTop"), nd = p.get("noseBottom"), up = p.get("lipTop"), low = p.get("lipBottom");
        if (oval == null || oval.length < 12) return o;
        if (a != null && b != null && mid(a)[0] > mid(b)[0]) { float[] t = a; a = b; b = t; }
        double turn = a != null && b != null ? Math.atan2(mid(b)[1] - mid(a)[1], mid(b)[0] - mid(a)[0]) : 0;
        float[] f = box(oval, turn);
        if (a != null) { float[] m = spin(mid(a), turn); add(o, "face_w", "רוחב הפנים", f[0], m[1] + (f[3] - f[1]) * .13f, f[2], m[1] + (f[3] - f[1]) * .13f, turn); }
        else add(o, "face_w", "רוחב הפנים", f[0], (f[1] + f[3]) / 2, f[2], (f[1] + f[3]) / 2, turn);
        float cx = (f[0] + f[2]) / 2;
        if (nb != null && nd != null) cx = (spin(mid(nb), turn)[0] + spin(mid(nd), turn)[0]) / 2;
        float side = f[0] - (f[2] - f[0]) * .07f; // beside the face, so that it does not cross it
        add(o, "face_h", "גובה הפנים", side, f[1], side, f[3], turn);
        if (a != null && b != null) {
            float[] x = box(a, turn), y = box(b, turn); float ya = (x[1] + x[3]) / 2, yb = (y[1] + y[3]) / 2;
            add(o, "eyes", "המרחק בין העיניים", x[2], (ya + yb) / 2, y[0], (ya + yb) / 2, turn);
            add(o, "eye_l", "עין בצד שמאל בתמונה", x[0], ya, x[2], ya, turn); add(o, "eye_r", "עין בצד ימין בתמונה", y[0], yb, y[2], yb, turn);
        }
        if (nb != null && nd != null) { float[] x = box(nb, turn), y = box(nd, turn); add(o, "nose_h", "אורך האף", cx, x[1], cx, y[3], turn); add(o, "nose_w", "רוחב האף", y[0], y[3], y[2], y[3], turn); }
        if (up != null && low != null) {
            float[] x = box(up, turn), y = box(low, turn); float my = (x[1] + y[3]) / 2, l = Math.min(x[0], y[0]), r = Math.max(x[2], y[2]);
            add(o, "mouth", "רוחב הפה", l, my, r, my, turn);
            float[] j = at(oval, turn, my); if (j != null) { float jy = y[3] + (f[3] - y[3]) * .12f; float[] k = at(oval, turn, jy); if (k != null) j = k; add(o, "jaw", "רוחב הלסת", j[0], jy, j[1], jy, turn); }
            add(o, "chin", "מהפה לסנטר", cx, y[3], cx, f[3], turn);
        }
        return o;
    }
    private static void add(List<Line> o, String k, String n, float x1, float y1, float x2, float y2, double turn) { float[] a = spin(new float[]{x1, y1}, -turn), b = spin(new float[]{x2, y2}, -turn); o.add(new Line(k, n, a[0], a[1], b[0], b[1])); }
    static float[] mid(float[] p) { float x = 0, y = 0; for (int i = 0; i < p.length; i += 2) { x += p[i]; y += p[i + 1]; } return new float[]{x * 2 / p.length, y * 2 / p.length}; }
    /** Turned so that a tilted head stands straight. */
    static float[] spin(float[] p, double t) { double c = Math.cos(t), s = Math.sin(t); return new float[]{(float) (p[0] * c + p[1] * s), (float) (-p[0] * s + p[1] * c)}; }
    static float[] box(float[] p, double t) { float l = 1e9f, u = 1e9f, r = -1e9f, d = -1e9f; for (int i = 0; i < p.length; i += 2) { float[] q = spin(new float[]{p[i], p[i + 1]}, t); l = Math.min(l, q[0]); r = Math.max(r, q[0]); u = Math.min(u, q[1]); d = Math.max(d, q[1]); } return new float[]{l, u, r, d}; }
    /** Where the outline is cut by a level line: left and right. */
    static float[] at(float[] p, double t, float y) {
        float l = 1e9f, r = -1e9f; int n = p.length / 2;
        for (int i = 0; i < n; i++) {
            float[] a = spin(new float[]{p[i * 2], p[i * 2 + 1]}, t), b = spin(new float[]{p[(i + 1) % n * 2], p[(i + 1) % n * 2 + 1]}, t);
            if ((a[1] - y) * (b[1] - y) > 0 || a[1] == b[1]) continue;
            float x = a[0] + (b[0] - a[0]) * (y - a[1]) / (b[1] - a[1]); l = Math.min(l, x); r = Math.max(r, x);
        }
        return r > l ? new float[]{l, r} : null;
    }

    static final int W = 1400, GAP = 40, ROW = 62;
    /** Where every picture goes on the sheet: x, y, width, height. The last one is only the height of the whole sheet. */
    public static List<float[]> places(List<Shape> s) {
        List<float[]> o = new ArrayList<>(); int n = s.size(); float pw = n == 1 ? 1000 : (W - GAP * (n + 1f)) / n, top = GAP + (n > 1 ? 66 : 0), max = 0;
        for (int i = 0; i < n; i++) {
            float[] c = s.get(i).crop; float r = (c[3] - c[1]) / Math.max(1, c[2] - c[0]), h = Math.min(pw * r, n == 1 ? 1250 : 1000), w = h / r;
            float x = n == 1 ? (W - w) / 2 : W - (GAP + pw) * (i + 1) + (pw - w) / 2; // the first one on the right, as Hebrew is read
            o.add(new float[]{x, top, w, h}); max = Math.max(max, h);
        }
        LinkedHashSet<String> k = new LinkedHashSet<>(); for (Shape x : s) for (Line l : x.lines) k.add(l.key);
        o.add(new float[]{0, 0, W, top + max + 40 + (n > 1 ? ROW : 0) + k.size() * ROW + 30});
        return o;
    }
    static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
    static String n(double v) { return String.format(Locale.US, v >= 100 ? "%.0f" : v >= 10 ? "%.0f" : "%.1f", v); }
    static String size(Shape s, Line l) { return s.cm > 0 ? n(l.len() * s.cm) + " ס״מ" : Math.round(l.len()) + " פיקסלים"; }
    public static String svg(List<Shape> s) {
        List<float[]> at = places(s); float H = at.get(s.size())[3]; int n = s.size();
        StringBuilder b = new StringBuilder("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + W + " " + Math.round(H) + "\" font-family=\"sans-serif\">");
        List<String> keys = new ArrayList<>(); Map<String, String> names = new HashMap<>();
        for (Shape x : s) for (Line l : x.lines) if (!keys.contains(l.key)) { keys.add(l.key); names.put(l.key, l.name); }
        float low = 0;
        for (int i = 0; i < n; i++) {
            Shape x = s.get(i); float[] r = at.get(i); float k = r[2] / (x.crop[2] - x.crop[0]); low = Math.max(low, r[1] + r[3]);
            if (n > 1) b.append(text(r[0] + r[2] / 2, r[1] - 22, 38, "#111", "middle", 700, x.label));
            for (Line l : x.lines) {
                String c = COLORS[keys.indexOf(l.key) % COLORS.length]; float x1 = r[0] + (l.x1 - x.crop[0]) * k, y1 = r[1] + (l.y1 - x.crop[1]) * k, x2 = r[0] + (l.x2 - x.crop[0]) * k, y2 = r[1] + (l.y2 - x.crop[1]) * k;
                double d = Math.max(1, Math.hypot(x2 - x1, y2 - y1)); float tx = (float) (-(y2 - y1) / d * 11), ty = (float) ((x2 - x1) / d * 11);
                for (int z = 0; z < 2; z++) { // white under the color, so that it is seen on every picture
                    String st = z == 0 ? "\" stroke=\"#fff\" stroke-opacity=\".85\" stroke-width=\"10\"/>" : "\" stroke=\"" + c + "\" stroke-width=\"5\"/>";
                    b.append(seg(x1, y1, x2, y2, st)).append(seg(x1 - tx, y1 - ty, x1 + tx, y1 + ty, st)).append(seg(x2 - tx, y2 - ty, x2 + tx, y2 + ty, st));
                }
            }
            List<float[]> used = new ArrayList<>();
            for (Line l : x.lines) { // the number stands at the end of its line, moved when another one is already there
                int q = keys.indexOf(l.key); float x2 = r[0] + (Math.max(l.x1, l.x2) - x.crop[0]) * k + 27, y2 = r[1] + ((l.x1 > l.x2 ? l.y1 : l.y2) - x.crop[1]) * k;
                if (Math.abs(l.x1 - l.x2) < Math.abs(l.y1 - l.y2)) { x2 = r[0] + ((l.x1 + l.x2) / 2 - x.crop[0]) * k; y2 = r[1] + ((l.y1 + l.y2) / 2 - x.crop[1]) * k; }
                if (l.key.startsWith("eye")) { x2 = r[0] + ((l.x1 + l.x2) / 2 - x.crop[0]) * k; y2 = r[1] + ((l.y1 + l.y2) / 2 - x.crop[1]) * k - 46; } // above the eyes, so that they stay visible
                x2 = Math.max(r[0] + 22, Math.min(r[0] + r[2] - 22, x2));
                for (int t = 0; t < 12; t++) { boolean hit = false; for (float[] u : used) if (Math.hypot(u[0] - x2, u[1] - y2) < 42) hit = true; if (!hit) break; y2 += 14; }
                used.add(new float[]{x2, y2});
                b.append("<circle cx=\"").append(f(x2)).append("\" cy=\"").append(f(y2)).append("\" r=\"20\" fill=\"").append(COLORS[q % COLORS.length]).append("\" stroke=\"#fff\" stroke-width=\"3\"/>").append(text(x2, y2 + 9, 25, "#fff", "middle", 700, "" + (q + 1)));
            }
        }
        float y = low + 40; float col = n == 1 ? 0 : (W - 520f) / n;
        if (n > 1) { if (s.get(0).cm == 0) b.append(text(W - 100, y + 42, 28, "#666", "start", 400, s.get(0).get("face_w") != null ? "באחוזים מרוחב הפנים" : "באחוזים מהמידה הראשונה")); for (int i = 0; i < n; i++) b.append(text(W - 520 - col * i - col / 2, y + 42, 32, "#111", "middle", 700, s.get(i).label)); y += ROW; }
        for (int q = 0; q < keys.size(); q++, y += ROW) {
            if (q % 2 == 0) b.append("<rect x=\"20\" y=\"").append(f(y)).append("\" width=\"").append(W - 40).append("\" height=\"").append(ROW).append("\" rx=\"10\" fill=\"#f2f2f4\"/>");
            b.append("<circle cx=\"").append(W - 62).append("\" cy=\"").append(f(y + 31)).append("\" r=\"20\" fill=\"").append(COLORS[q % COLORS.length]).append("\"/>").append(text(W - 62, y + 40, 25, "#fff", "middle", 700, "" + (q + 1)));
            b.append(text(W - 100, y + 42, 32, "#111", "start", 400, names.get(keys.get(q))));
            for (int i = 0; i < n; i++) {
                Line l = s.get(i).get(keys.get(q)); if (l == null) continue; String pc = Math.round(l.len() / s.get(i).base() * 100) + "%";
                if (n == 1) { b.append(text(620, y + 42, 34, "#111", "start", 700, size(s.get(i), l))); b.append(text(250, y + 42, 32, "#666", "start", 400, pc)); }
                else b.append(text(W - 520 - col * i - col / 2, y + 42, 32, "#111", "middle", 700, s.get(i).cm > 0 ? size(s.get(i), l) : pc));
            }
        }
        return b.append("</svg>").toString();
    }
    private static String f(float v) { return String.format(Locale.US, "%.1f", v); }
    private static String seg(float a, float b, float c, float d, String st) { return "<line stroke-linecap=\"round\" x1=\"" + f(a) + "\" y1=\"" + f(b) + "\" x2=\"" + f(c) + "\" y2=\"" + f(d) + st; }
    private static String text(float x, float y, int size, String color, String anchor, int weight, String t) { return "<text direction=\"rtl\" x=\"" + f(x) + "\" y=\"" + f(y) + "\" font-size=\"" + size + "\" font-weight=\"" + weight + "\" fill=\"" + color + "\" text-anchor=\"" + anchor + "\">" + esc(t) + "</text>"; }

    /** The same numbers in words for the model. */
    public static String words(List<Shape> s) {
        StringBuilder b = new StringBuilder();
        for (Shape x : s) {
            b.append(x.label.isEmpty() ? "Measured" : x.label).append(": ");
            for (Line l : x.lines) b.append(EN.getOrDefault(l.key, l.name)).append(' ').append(x.cm > 0 ? n(l.len() * x.cm) + " cm" : Math.round(l.len()) + " px").append(" (").append(Math.round(l.len() / x.base() * 100)).append("%), ");
            b.setLength(b.length() - 2); if (!x.note.isEmpty()) b.append(". ").append(x.note); b.append('\n');
        }
        if (s.size() == 2) {
            Shape p = s.get(0), q = s.get(1); List<String[]> d = new ArrayList<>();
            for (Line l : p.lines) { Line m = q.get(l.key); if (m == null || l.key.equals("face_w")) continue; double u = p.cm > 0 && q.cm > 0 ? l.len() * p.cm : l.len() / p.base(), v = p.cm > 0 && q.cm > 0 ? m.len() * q.cm : m.len() / q.base(); double r = (u / v - 1) * 100; if (Math.abs(r) >= 5) d.add(new String[]{String.valueOf(Math.abs(r)), EN.getOrDefault(l.key, l.name) + ": " + (r > 0 ? p.label : q.label) + " is " + Math.round(Math.abs(r > 0 ? r : (v / u - 1) * 100)) + "% bigger"}); }
            d.sort((u, v) -> Double.compare(Double.parseDouble(v[0]), Double.parseDouble(u[0])));
            b.append(d.isEmpty() ? "No real differences (all under 5%).\n" : "Biggest differences, compared with the width of each face or thing: "); for (int i = 0; i < Math.min(4, d.size()); i++) b.append(d.get(i)[1]).append(i < Math.min(4, d.size()) - 1 ? "; " : ".\n");
        }
        return b.toString();
    }
}
