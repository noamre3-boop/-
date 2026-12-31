package com.noam.qwen4;

import android.graphics.*;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.*;
import com.google.mlkit.vision.barcode.*;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.segmentation.subject.*;
import java.nio.FloatBuffer;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Exact work on pictures with Google's small on-phone models: the outline of a thing, the parts of a face, codes. null whenever they are not available. */
final class Cut {
    static final int SIDE = 1024;
    private static Bitmap small(Bitmap b) { int m = Math.max(b.getWidth(), b.getHeight()); return m <= SIDE ? b : Bitmap.createScaledBitmap(b, Math.max(1, b.getWidth() * SIDE / m), Math.max(1, b.getHeight() * SIDE / m), true); }

    /** Only the thing itself, along its real outline, on a see-through picture of the same size. box: top,left,bottom,right 0-1000, or null for everything in front. */
    static Bitmap out(Bitmap src, float[] box) {
        try {
            Bitmap b = small(src).copy(Bitmap.Config.ARGB_8888, false);
            int W = b.getWidth(), H = b.getHeight();
            SubjectSegmenter s = SubjectSegmentation.getClient(new SubjectSegmenterOptions.Builder().enableMultipleSubjects(new SubjectSegmenterOptions.SubjectResultOptions.Builder().enableConfidenceMask().build()).build());
            List<Subject> l = Tasks.await(s.process(InputImage.fromBitmap(b, 0)), 25, TimeUnit.SECONDS).getSubjects();
            s.close();
            int[] a = new int[W * H];
            boolean any = false;
            for (Subject x : l) {
                float x0 = x.getStartX(), y0 = x.getStartY(), x1 = x0 + x.getWidth(), y1 = y0 + x.getHeight();
                if (box != null) { // does this one belong to what was asked for?
                    float bx0 = box[1] * W / 1000, by0 = box[0] * H / 1000, bx1 = box[3] * W / 1000, by1 = box[2] * H / 1000;
                    float w = Math.min(x1, bx1) - Math.max(x0, bx0), h = Math.min(y1, by1) - Math.max(y0, by0), both = w > 0 && h > 0 ? w * h : 0;
                    if (both < .5f * Math.min((x1 - x0) * (y1 - y0), (bx1 - bx0) * (by1 - by0))) continue;
                }
                FloatBuffer f = x.getConfidenceMask();
                if (f == null) continue;
                f.rewind();
                for (int y = 0; y < x.getHeight(); y++) for (int q = 0; q < x.getWidth(); q++) {
                    float v = f.get();
                    int px = x.getStartX() + q, py = x.getStartY() + y;
                    if (px >= W || py >= H) continue;
                    if (box != null && (px < box[1] * W / 1000 - W * .04f || px > box[3] * W / 1000 + W * .04f || py < box[0] * H / 1000 - H * .04f || py > box[2] * H / 1000 + H * .04f)) continue;
                    int al = Math.round(Math.max(0, Math.min(1, (v - .35f) / .3f)) * 255);
                    if (al > a[py * W + px]) { a[py * W + px] = al; any = true; }
                }
            }
            if (!any) return null;
            for (int i = 0; i < a.length; i++) a[i] = a[i] << 24;
            Bitmap mask = Bitmap.createScaledBitmap(Bitmap.createBitmap(a, W, H, Bitmap.Config.ARGB_8888), src.getWidth(), src.getHeight(), true), o = src.copy(Bitmap.Config.ARGB_8888, true);
            o.setHasAlpha(true);
            Paint p = new Paint(); p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            new Canvas(o).drawBitmap(mask, 0, 0, p);
            return o;
        } catch (Throwable e) { return null; }
    }

    /** The box pulled in to the real edges of the thing, when the outline agrees with what was found. */
    static float[] tight(Bitmap src, float[] v) {
        if ((v[2] - v[0]) * (v[3] - v[1]) < 12000) return v; // small things: the close look is already exact
        Bitmap o = out(src, v);
        if (o == null) return v;
        Bitmap s = small(o); int W = s.getWidth(), H = s.getHeight(), x0 = W, y0 = H, x1 = -1, y1 = -1; int[] a = new int[W];
        for (int y = 0; y < H; y++) { s.getPixels(a, 0, W, 0, y, W, 1); for (int x = 0; x < W; x++) if ((a[x] >>> 24) > 140) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); } }
        if (x1 < 0) return v;
        float[] n = at(s, x0, y0, x1 + 1, y1 + 1);
        float w = Math.min(n[3], v[3]) - Math.max(n[1], v[1]), h = Math.min(n[2], v[2]) - Math.max(n[0], v[0]), both = Math.max(0, w) * Math.max(0, h), all = (n[2] - n[0]) * (n[3] - n[1]) + (v[2] - v[0]) * (v[3] - v[1]) - both;
        return both / all > .55f ? n : v;
    }

    static final String FACE = "(?iu)(the |his |her |my |all |every |a )*(faces?|heads?|פנים|הפנים|פרצוף|ראש)", PART = "(?iu).*(eyebrow|eye|nose|mouth|lips?|chin|jaw|forehead|גבה|עין|עיניים|אף|פה|שפתיים|סנטר|לסת|מצח).*";
    /** Boxes of faces and of their parts, 0-1000. null: not about a face, or no face found, and then the usual way looks for it. */
    static List<float[]> face(Bitmap src, String what) {
        String w = what.trim().toLowerCase(Locale.ROOT);
        boolean whole = w.matches(FACE), part = w.matches(PART);
        if (!whole && !part || w.matches(".*(of the|on the) (car|dog|cat|horse|house).*")) return null;
        try {
            Bitmap b = small(src);
            FaceDetector d = FaceDetection.getClient(new FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE).setContourMode(whole ? FaceDetectorOptions.CONTOUR_MODE_NONE : FaceDetectorOptions.CONTOUR_MODE_ALL).setMinFaceSize(.05f).build());
            List<Face> l = Tasks.await(d.process(InputImage.fromBitmap(b, 0)), 20, TimeUnit.SECONDS);
            d.close();
            List<float[]> o = new ArrayList<>();
            for (Face f : l) {
                if (whole) { Rect r = f.getBoundingBox(); o.add(at(b, r.left, r.top, r.right, r.bottom)); continue; }
                boolean left = w.matches(".*(left|שמאל).*"), right = w.matches(".*(right|ימין|ימני).*");
                if (w.matches(".*(eyebrow|גבה|גבות).*")) sides(b, o, box(b, f, FaceContour.LEFT_EYEBROW_TOP, FaceContour.LEFT_EYEBROW_BOTTOM), box(b, f, FaceContour.RIGHT_EYEBROW_TOP, FaceContour.RIGHT_EYEBROW_BOTTOM), left, right);
                else if (w.matches(".*(eye|עין|עיני).*")) sides(b, o, box(b, f, FaceContour.LEFT_EYE), box(b, f, FaceContour.RIGHT_EYE), left, right);
                else if (w.matches(".*(nose|אף).*")) add(o, box(b, f, FaceContour.NOSE_BRIDGE, FaceContour.NOSE_BOTTOM));
                else if (w.matches(".*(mouth|lip|פה|שפתי).*")) add(o, box(b, f, FaceContour.UPPER_LIP_TOP, FaceContour.LOWER_LIP_BOTTOM));
                else { // chin, jaw, forehead: from the outline of the face
                    float[] a = box(b, f, FaceContour.FACE);
                    if (a != null) add(o, w.matches(".*(forehead|מצח).*") ? new float[]{a[0], a[1] + (a[3] - a[1]) * .15f, a[0] + (a[2] - a[0]) * .28f, a[3] - (a[3] - a[1]) * .15f} : new float[]{a[2] - (a[2] - a[0]) * .16f, a[1] + (a[3] - a[1]) * .3f, a[2], a[3] - (a[3] - a[1]) * .3f});
                }
            }
            return o.isEmpty() ? null : o;
        } catch (Throwable e) { return null; }
    }
    /** The outlines of up to max faces, from right to left, in pixels of the picture. With outlines the detector gives only one face at a time, so every face is cut out and looked at by itself. */
    static List<Map<String, float[]>> points(Bitmap src, int max) throws Exception {
        List<Map<String, float[]>> o = new ArrayList<>();
        List<float[]> all = face(src, "face"); if (all == null) return o;
        all.sort((x, y) -> Float.compare((y[2] - y[0]) * (y[3] - y[1]), (x[2] - x[0]) * (x[3] - x[1])));
        List<float[]> l = new ArrayList<>(all.subList(0, Math.min(max, all.size()))); l.sort((x, y) -> Float.compare(y[1], x[1]));
        for (float[] v : l) {
            float w = src.getWidth() / 1000f, h = src.getHeight() / 1000f, mx = (v[3] - v[1]) * w * .4f, my = (v[2] - v[0]) * h * .4f;
            int x = (int) Math.max(0, v[1] * w - mx), y = (int) Math.max(0, v[0] * h - my), x2 = (int) Math.min(src.getWidth(), v[3] * w + mx), y2 = (int) Math.min(src.getHeight(), v[2] * h + my);
            if (x2 - x < 40 || y2 - y < 40) continue;
            Bitmap c = Bitmap.createBitmap(src, x, y, x2 - x, y2 - y); float z = 800f / Math.max(c.getWidth(), c.getHeight());
            Bitmap b = Bitmap.createScaledBitmap(c, Math.max(1, Math.round(c.getWidth() * z)), Math.max(1, Math.round(c.getHeight() * z)), true);
            FaceDetector d = FaceDetection.getClient(new FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE).setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL).setMinFaceSize(.3f).build());
            List<Face> f = Tasks.await(d.process(InputImage.fromBitmap(b, 0)), 20, TimeUnit.SECONDS); d.close();
            if (f.isEmpty()) continue; Face g = f.get(0); Map<String, float[]> m = new HashMap<>();
            Object[][] k = {{"oval", FaceContour.FACE}, {"eyeA", FaceContour.LEFT_EYE}, {"eyeB", FaceContour.RIGHT_EYE}, {"noseTop", FaceContour.NOSE_BRIDGE}, {"noseBottom", FaceContour.NOSE_BOTTOM}, {"lipTop", FaceContour.UPPER_LIP_TOP}, {"lipBottom", FaceContour.LOWER_LIP_BOTTOM}};
            for (Object[] e : k) { FaceContour q = g.getContour((Integer) e[1]); if (q == null || q.getPoints().isEmpty()) continue; float[] p = new float[q.getPoints().size() * 2]; int i = 0; for (PointF t : q.getPoints()) { p[i++] = x + t.x / z; p[i++] = y + t.y / z; } m.put((String) e[0], p); }
            m.put("turn", new float[]{g.getHeadEulerAngleY(), g.getHeadEulerAngleX()});
            if (m.containsKey("oval")) o.add(m);
        }
        return o;
    }
    private static float[] at(Bitmap b, float l, float t, float r, float bo) { float k = 1000f / b.getWidth(), q = 1000f / b.getHeight(); return new float[]{Math.max(0, t * q), Math.max(0, l * k), Math.min(1000, bo * q), Math.min(1000, r * k)}; }
    private static float[] box(Bitmap b, Face f, int... contours) {
        float l = 1e9f, t = 1e9f, r = -1, bo = -1;
        for (int c : contours) { FaceContour x = f.getContour(c); if (x != null) for (PointF p : x.getPoints()) { l = Math.min(l, p.x); t = Math.min(t, p.y); r = Math.max(r, p.x); bo = Math.max(bo, p.y); } }
        return r < 0 ? null : at(b, l, t, r, bo);
    }
    private static void add(List<float[]> o, float[] v) { if (v != null) o.add(v); }
    /** left and right as they are seen in the picture */
    private static void sides(Bitmap b, List<float[]> o, float[] a, float[] c, boolean left, boolean right) {
        if (a != null && c != null && a[1] > c[1]) { float[] t = a; a = c; c = t; }
        if (!right || left) add(o, a);
        if (!left || right) add(o, c);
    }

    interface Said { void text(String t); }
    /** Opens the scanner that belongs to the phone. The app itself never sees the camera, only what the code says. null when it was closed. */
    static void scan(android.app.Activity a, Said s) {
        com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(a, new com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()).startScan()
            .addOnSuccessListener(b -> s.text(b.getRawValue())).addOnCanceledListener(() -> s.text(null)).addOnFailureListener(e -> s.text("no scanner: " + e.getMessage()));
    }
    /** The code for the computer in a photograph or screenshot: the whole picture first, then large parts of it, for a code that is small in it. */
    static String link(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight(); java.util.regex.Pattern p = java.util.regex.Pattern.compile("qiu://link\\?n=[0-9a-f]{64}&k=[0-9a-f]{64}");
        try (BarcodeScanner s = BarcodeScanning.getClient(new BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())) {
            for (int cut : new int[]{1, 2, 3}) for (int y = 0; y < cut * 2 - 1; y++) for (int x = 0; x < cut * 2 - 1; x++) { int a = w / cut, b = h / cut; Bitmap t = cut == 1 ? src : Bitmap.createBitmap(src, x * a / 2, y * b / 2, a, b); int m = Math.max(t.getWidth(), t.getHeight()); if (m > 1600) t = Bitmap.createScaledBitmap(t, Math.max(1, t.getWidth() * 1600 / m), Math.max(1, t.getHeight() * 1600 / m), true); else if (m < 700) t = Bitmap.createScaledBitmap(t, t.getWidth() * 2, t.getHeight() * 2, true);
                for (Barcode c : Tasks.await(s.process(InputImage.fromBitmap(t, 0)), 12, TimeUnit.SECONDS)) if (c.getRawValue() != null) { java.util.regex.Matcher q = p.matcher(c.getRawValue()); if (q.find()) return q.group(); } }
        } catch (Throwable e) { android.util.Log.d("Qiu", "code in picture: " + e); }
        return "";
    }
    /** What the QR codes and barcodes in a picture say, or "". */
    static String codes(Bitmap src) {
        try {
            BarcodeScanner s = BarcodeScanning.getClient();
            List<Barcode> l = Tasks.await(s.process(InputImage.fromBitmap(small(src), 0)), 12, TimeUnit.SECONDS);
            s.close();
            StringBuilder b = new StringBuilder();
            for (Barcode x : l) if (x.getRawValue() != null) b.append(b.length() == 0 ? "" : "; ").append(Web.cut(x.getRawValue(), 500));
            return b.toString();
        } catch (Throwable e) { return ""; }
    }
}
