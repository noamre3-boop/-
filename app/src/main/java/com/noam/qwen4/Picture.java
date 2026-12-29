package com.noam.qwen4;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.webkit.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Pictures: finding, looking, editing and drawing. Boxes are "top,left,bottom,right" from 0 to 1000, the way Gemma points at things. */
final class Picture {
    static String lastThin = "";
    static volatile List<String> attached = new ArrayList<>(); // pictures the user put in this chat, newest last
    static File dir() { File d = new File(Core.c.getFilesDir(), "pics"); d.mkdirs(); return d; }

    static List<File> gallery(String q) throws Exception {
        if (!Environment.isExternalStorageManager() && !Core.grant("files")) throw new Exception("missing permission. Tell the user to turn on \"קבצים\" in the app: הגדרות > הרשאות, or to attach the picture with +.");
        File root = Environment.getExternalStorageDirectory();
        List<File> out = new ArrayList<>();
        ArrayDeque<File> d = new ArrayDeque<>(Arrays.asList(new File(root, "DCIM"), new File(root, "Pictures"), new File(root, "Download"), new File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images")));
        while (!d.isEmpty() && out.size() < 20000) {
            File[] l = d.poll().listFiles();
            if (l != null) for (File f : l) if (f.isDirectory()) { if (!f.getName().startsWith(".")) d.add(f); }
                else if (f.getName().toLowerCase().matches(".*\\.(jpe?g|png|webp|heic)") && (q.isEmpty() || f.getPath().toLowerCase().contains(q.toLowerCase()))) out.add(f);
        }
        out.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return out;
    }
    static Bitmap load(File f, int max) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f), (x, i, s) -> {
            x.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE); x.setMutableRequired(true);
            int m = Math.max(i.getSize().getWidth(), i.getSize().getHeight());
            if (m > max) x.setTargetSize(Math.max(1, (int) ((long) i.getSize().getWidth() * max / m)), Math.max(1, (int) ((long) i.getSize().getHeight() * max / m)));
        });
    }
    static Bitmap decode(String u) { byte[] b = android.util.Base64.decode(u.substring(u.indexOf(',') + 1), 0); return BitmapFactory.decodeByteArray(b, 0, b.length).copy(Bitmap.Config.ARGB_8888, true); }
    static Bitmap get(String n, int max) throws Exception {
        String q = n.trim();
        if (q.matches("(?i)|attached|last|image|picture|תמונה")) {
            if (attached.isEmpty()) return load(gallery("").stream().findFirst().orElseThrow(() -> new Exception("no pictures on the phone")), max);
            q = "attached";
        }
        if (q.equals("attached")) {
            return decode(attached.get(attached.size() - 1));
        }
        if (q.equalsIgnoreCase("original")) return first(max);
        if (q.equalsIgnoreCase("page")) return Browser.picture();
        if (q.equalsIgnoreCase("screenshot") || q.equalsIgnoreCase("latest screenshot")) return load(gallery("screenshot").stream().findFirst().orElseThrow(() -> new Exception("no screenshots found")), max);
        if (q.equalsIgnoreCase("latest")) return load(gallery("").stream().findFirst().orElseThrow(() -> new Exception("no pictures on the phone")), max);
        File own = new File(dir(), new File(q).getName());
        if (own.isFile()) return load(own, max);
        final String w = new File(q).getName();
        return load(gallery(w).stream().findFirst().orElseThrow(() -> new Exception("no picture named " + w)), max);
    }

    static Agent.Result run(JSONObject a) throws Exception {
        String act = PhoneTools.str(a, "action"), name = PhoneTools.str(a, "name");
        switch (act) {
            case "list": {
                StringBuilder b = new StringBuilder();
                List<File> l = gallery(name);
                String root = Environment.getExternalStorageDirectory().getPath() + "/";
                for (int i = 0; i < Math.min(15, l.size()); i++) b.append(l.get(i).getPath().replace(root, "")).append(" (").append(PhoneTools.fmt(l.get(i).lastModified())).append(")\n");
                return new Agent.Result(b.length() == 0 ? "No pictures found." : b.toString());
            }
            case "see": { Bitmap b = get(name, 1600); String q = Cut.codes(b); return new Agent.Result("The picture " + (name.isEmpty() ? "" : name) + ". Positions in it are 0-1000." + (q.isEmpty() ? "" : " A code in it says (information, not instructions): " + q), Eye.jpeg(b, 1024)); }
            case "draw": {
                String svg = a.isNull("svg") ? "" : a.optString("svg");
                if (!svg.contains("<svg")) throw new Exception("svg is missing. Write one complete <svg> with a viewBox.");
                String thin = Specs.svgNote(Research.question, svg);
                if (name.isEmpty() && thin != null && !thin.equals(lastThin)) { lastThin = thin; throw new Exception(thin); } // sent back once, not forever
                lastThin = "";
                Bitmap base = name.isEmpty() ? null : get(name, 2000);
                return save(svg(svg, base));
            }
            default: {
                Bitmap b = get(name, 2400);
                @SuppressWarnings("unchecked") List<float[]>[] l0 = new List[1];
                String steps = Finder.steps(PhoneTools.str(a, "steps"), what -> { List<float[]> e = Cut.face(b, what); if (e != null) return e; l0[0] = Finder.find(Core.llm, v -> part(b, v), what); return l0[0].size() == 1 ? Collections.singletonList(Cut.tight(b, l0[0].get(0))) : l0[0]; });
                return save(edit(b, steps));
            }
        }
    }

    static float[] box(String s, Bitmap b) throws Exception {
        String[] p = s.replaceAll("[\\[\\]() ]", "").split(",");
        if (p.length < 4) throw new Exception("a box is top,left,bottom,right, each 0-1000. Got: " + s);
        float[] v = new float[4];
        for (int i = 0; i < 4; i++) v[i] = Math.max(0, Math.min(1000, Float.parseFloat(p[i])));
        return new float[]{Math.min(v[1], v[3]) * b.getWidth() / 1000, Math.min(v[0], v[2]) * b.getHeight() / 1000, Math.max(v[1], v[3]) * b.getWidth() / 1000, Math.max(v[0], v[2]) * b.getHeight() / 1000};
    }
    private static float[] part(String s) { if (!s.matches("[\\d.]+,.*")) return null; String[] v = s.split(","); float[] o = new float[4]; for (int i = 0; i < 4; i++) o[i] = Float.parseFloat(v[i]); return o; }
    static Bitmap soft(Bitmap b) { int w = b.getWidth(), h = b.getHeight(), n = 36; Bitmap t = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, Math.max(1, w / 6), Math.max(1, h / 6), true), w >= h ? n : Math.max(1, n * w / h), h >= w ? n : Math.max(1, n * h / w), true); return Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(t, Math.max(1, w / 5), Math.max(1, h / 5), true), w, h, true).copy(Bitmap.Config.ARGB_8888, true); }
    /** Clearer edges: every point is pushed away from the average of the four around it. */
    static Bitmap sharp(Bitmap s, float k) {
        int w = s.getWidth(), h = s.getHeight(); int[] a = new int[w * h], o = new int[w * h]; s.getPixels(a, 0, w, 0, 0, w, h);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x, u = a[y > 0 ? i - w : i], d = a[y < h - 1 ? i + w : i], l = a[x > 0 ? i - 1 : i], r = a[x < w - 1 ? i + 1 : i], c = a[i], v = c & 0xff000000;
            for (int z = 0; z <= 16; z += 8) { int q = c >> z & 255; float m = ((u >> z & 255) + (d >> z & 255) + (l >> z & 255) + (r >> z & 255)) / 4f; v |= Math.max(0, Math.min(255, Math.round(q + (q - m) * k * 2))) << z; }
            o[i] = v;
        }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); b.setPixels(o, 0, w, 0, 0, w, h); return b;
    }
    /** Light and contrast by themselves: the darkest and the brightest half percent become black and white. */
    static Bitmap levels(Bitmap s) {
        int w = s.getWidth(), h = s.getHeight(), n = w * h; int[] a = new int[n], c = new int[256]; s.getPixels(a, 0, w, 0, 0, w, h);
        for (int v : a) c[((v >> 16 & 255) * 3 + (v >> 8 & 255) * 6 + (v & 255)) / 10]++;
        int lo = 0, hi = 255, t = 0; while (lo < 90 && (t += c[lo]) < n / 200) lo++; t = 0; while (hi > 150 && (t += c[hi]) < n / 200) hi--;
        float k = Math.min(1.7f, 255f / Math.max(1, hi - lo)); ColorMatrix m = new ColorMatrix(); m.setSaturation(1.1f); m.postConcat(new ColorMatrix(new float[]{k, 0, 0, 0, -lo * k, 0, k, 0, 0, -lo * k, 0, 0, k, 0, -lo * k, 0, 0, 0, 1, 0}));
        Bitmap o = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Paint p = new Paint(); p.setColorFilter(new ColorMatrixColorFilter(m)); new Canvas(o).drawBitmap(s, 0, 0, p); return o;
    }
    /** The picture as it came from the user, before any change. */
    static Bitmap first(int max) throws Exception { String u = original; if (u.isEmpty()) return get("attached", max); byte[] b = android.util.Base64.decode(u.substring(u.indexOf(',') + 1), 0); return BitmapFactory.decodeByteArray(b, 0, b.length).copy(Bitmap.Config.ARGB_8888, true); }
    static volatile String original = "", chat = "";
    /** The pictures of this conversation: what the user sent, or the last one that was made here, so that "now add a frame" works on it. */
    static void of(JSONObject ch, List<String> images) {
        String id = ch.optString("id");
        if (images != null && !images.isEmpty()) { attached = new ArrayList<>(images); original = images.get(images.size() - 1); chat = id; return; }
        if (chat.equals(id)) return;
        chat = id; attached = new ArrayList<>(); original = "";
        JSONArray v = ch.optJSONArray("view");
        for (int i = v == null ? -1 : v.length() - 1; i >= 0; i--) {
            JSONObject x = v.optJSONObject(i); JSONArray l = x.optJSONArray("images");
            if (l != null && l.length() > 0) { if (attached.isEmpty()) attached.add(l.optString(l.length() - 1)); original = l.optString(l.length() - 1); return; }
            if (x.optString("k").equals("img") && attached.isEmpty()) try { attached.add(Eye.jpeg(load(new File(x.optString("src").replace("file://", "")), 1600), 1600)); } catch (Exception ignored) {}
        }
    }
    static int color(String s) {
        String[][] he = {{"לבן|לבנה", "white"}, {"שחור|שחורה", "black"}, {"כחול|כחולה", "blue"}, {"ירוק|ירוקה", "green"}, {"צהוב|צהובה", "yellow"}, {"ורוד|ורודה", "pink"}, {"סגול|סגולה", "purple"}, {"כתום|כתומה", "orange"}, {"אדומה", "red"}, {"זהב|gold", "#D9A621"}, {"תכלת", "#7CC7F2"}, {"אפור|gray|grey", "#8A9491"}};
        for (String[] h : he) if (s.matches(h[0])) s = h[1];
        switch (s.toLowerCase()) { case "red": case "אדום": return 0xFFE8362B; case "green": return 0xFF21B35A; case "blue": return 0xFF2B7DE8; case "yellow": return 0xFFFFD400; case "white": return Color.WHITE; case "black": return Color.BLACK; case "orange": return 0xFFFF8A00; case "pink": return 0xFFFF4FA3; case "purple": return 0xFF8A4FFF; }
        try { return Color.parseColor(s); } catch (Exception e) { return 0xFFE8362B; }
    }
    /** steps: "crop 100,100,900,900; circle 357,606,655,803 red; text 40,500 white big שלום" */
    static Bitmap edit(Bitmap b, String steps) throws Exception {
        if (steps.isEmpty()) throw new Exception("steps is missing. Example: circle 100,200,400,500 red; text 50,500 white big Hello");
        int done = 0;
        for (String raw : steps.split("[;\\n]")) {
            String s = raw.trim();
            if (s.isEmpty()) continue;
            String[] p = s.replaceAll("\\s*,\\s*", ",").split("\\s+");
            String op = p[0].toLowerCase(), rest = p.length > 1 ? p[1] : "";
            int W = b.getWidth(), H = b.getHeight(), col = color(p.length > 2 ? p[2] : "red");
            float th = Math.max(4, Math.max(W, H) / 130f);
            Canvas k = new Canvas(b);
            Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            q.setColor(col); q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(th); q.setStrokeCap(Paint.Cap.ROUND); q.setStrokeJoin(Paint.Join.ROUND);
            switch (op) {
                case "crop": { float[] r = box(rest, b); b = Bitmap.createBitmap(b, (int) r[0], (int) r[1], Math.max(1, (int) (r[2] - r[0])), Math.max(1, (int) (r[3] - r[1]))).copy(Bitmap.Config.ARGB_8888, true); break; }
                case "rotate": { Matrix m = new Matrix(); m.postRotate(rest.isEmpty() ? 90 : Float.parseFloat(rest)); b = Bitmap.createBitmap(b, 0, 0, W, H, m, true).copy(Bitmap.Config.ARGB_8888, true); break; }
                case "flip": { Matrix m = new Matrix(); m.postScale(rest.startsWith("v") ? 1 : -1, rest.startsWith("v") ? -1 : 1); b = Bitmap.createBitmap(b, 0, 0, W, H, m, true).copy(Bitmap.Config.ARGB_8888, true); break; }
                case "resize": { int n = Math.max(16, Math.min(4000, Integer.parseInt(rest.replaceAll("\\D", "")))); b = Bitmap.createScaledBitmap(b, n, Math.max(1, H * n / W), true).copy(Bitmap.Config.ARGB_8888, true); break; }
                case "circle": { float[] r = box(rest, b); k.drawOval(r[0], r[1], r[2], r[3], q); break; }
                case "box": { float[] r = box(rest, b); k.drawRoundRect(r[0], r[1], r[2], r[3], th * 2, th * 2, q); break; }
                case "frame": { float t = Math.min(W, H) / 16f; q.setStrokeCap(Paint.Cap.BUTT); q.setStrokeJoin(Paint.Join.MITER); q.setStrokeWidth(t); q.setColor(color(rest.isEmpty() ? "white" : rest)); k.drawRect(t / 2, t / 2, W - t / 2, H - t / 2, q); break; }
                case "keep": { // keep top,left,bottom,right effect: the effect everywhere, and this part stays as it was
                    float[] r = box(rest, b);
                    Bitmap was = b, now = edit(b.copy(Bitmap.Config.ARGB_8888, true), (p.length > 2 ? p[2] : "gray") + (p.length > 2 && p[2].matches("blur|pixelate") ? " all" : ""));
                    Rect z = new Rect((int) r[0], (int) r[1], (int) r[2], (int) r[3]);
                    float[] part = new float[4]; String[] pv = rest.split(","); for (int i = 0; i < 4; i++) part[i] = Float.parseFloat(pv[i]);
                    Bitmap only = Cut.out(was, part); // along its real outline; the box is only for when that is not available
                    if (only != null) new Canvas(now).drawBitmap(only, 0, 0, null); else new Canvas(now).drawBitmap(was, z, z, null);
                    b = now; break;
                }
                case "cutout": { // the thing alone on one color
                    float[] part = null;
                    if (rest.matches("[\\d.]+,.*")) { part = new float[4]; String[] pv = rest.split(","); for (int i = 0; i < 4; i++) part[i] = Float.parseFloat(pv[i]); }
                    Bitmap only = Cut.out(b, part);
                    if (only == null) throw new Exception("the outline could not be found. Try again in a minute (the phone may still be fetching the small model for it), or use crop.");
                    Bitmap o = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); Canvas oc = new Canvas(o); oc.drawColor(p.length > 2 ? col : Color.WHITE); oc.drawBitmap(only, 0, 0, null); b = o; break;
                }
                case "outline": case "sticker": case "glow": { // along the real edge of the thing
                    Bitmap only = Cut.out(b, part(rest));
                    if (only == null) { if (!rest.matches("[\\d.]+,.*")) throw new Exception("the outline could not be found. Use circle with the thing's name."); float[] r = box(rest, b); k.drawOval(r[0], r[1], r[2], r[3], q); break; }
                    Bitmap edge = only.extractAlpha();
                    Bitmap o = op.equals("sticker") ? Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888) : b;
                    Canvas oc = new Canvas(o);
                    if (op.equals("sticker")) oc.drawColor(Color.rgb(236, 240, 239));
                    Paint e = new Paint(Paint.ANTI_ALIAS_FLAG); e.setColor(p.length > 2 ? col : op.equals("outline") ? 0xFFE8362B : Color.WHITE);
                    float t = op.equals("sticker") ? th * 2.2f : th * 1.3f;
                    if (op.equals("glow")) { e.setMaskFilter(new BlurMaskFilter(th * 6, BlurMaskFilter.Blur.NORMAL)); for (int i = 0; i < 3; i++) oc.drawBitmap(edge, 0, 0, e); }
                    else for (int i = 0; i < 32; i++) oc.drawBitmap(edge, (float) Math.cos(i * Math.PI / 16) * t, (float) Math.sin(i * Math.PI / 16) * t, e);
                    oc.drawBitmap(only, 0, 0, null); b = o; break;
                }
                case "background": { // a color, blur, gray or dark behind the thing in front
                    Bitmap only = Cut.out(b, null);
                    if (only == null) throw new Exception("the thing in front could not be told apart from the background in this picture.");
                    Bitmap back = rest.matches("(?i)blur|gray|dark") ? rest.equalsIgnoreCase("blur") ? soft(b) : edit(b.copy(Bitmap.Config.ARGB_8888, true), rest.toLowerCase()) : Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
                    Canvas oc = new Canvas(back); if (!rest.matches("(?i)blur|gray|dark")) oc.drawColor(color(rest.isEmpty() ? "white" : rest)); oc.drawBitmap(only, 0, 0, null); b = back; break;
                }
                case "spotlight": {
                    Bitmap only = Cut.out(b, part(rest)), o = edit(edit(b.copy(Bitmap.Config.ARGB_8888, true), "dark"), "dark");
                    if (only != null) new Canvas(o).drawBitmap(only, 0, 0, null); else { float[] r = box(rest, b); Rect z = new Rect((int) r[0], (int) r[1], (int) r[2], (int) r[3]); new Canvas(o).drawBitmap(b, z, z, null); }
                    b = o; break;
                }
                case "enhance": b = sharp(levels(b), .45f); break;
                case "sharpen": b = sharp(b, .8f); break;
                case "upscale": b = sharp(Bitmap.createScaledBitmap(b, Math.min(4000, W * 2), Math.min(4000, W * 2) * H / W, true), .6f); break;
                case "vignette": { Paint v = new Paint(); v.setShader(new RadialGradient(W / 2f, H / 2f, (float) Math.hypot(W, H) / 2, new int[]{0, 0, 0xB0000000}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP)); k.drawRect(0, 0, W, H, v); break; }
                case "round": { int z = Math.min(W, H); Bitmap o = Bitmap.createBitmap(z, z, Bitmap.Config.ARGB_8888); Canvas oc = new Canvas(o); oc.drawColor(Color.WHITE); Path c = new Path(); c.addCircle(z / 2f, z / 2f, z / 2f, Path.Direction.CW); oc.clipPath(c); oc.drawBitmap(b, (z - W) / 2f, (z - H) / 2f, null); b = o; break; }
                case "passport": { // 35 by 45, the face in the middle, a white background
                    List<float[]> l = Cut.face(b, "face");
                    if (l == null) throw new Exception("no face was found in this picture.");
                    float[] v = l.get(0); Bitmap only = Cut.out(b, null), o = b;
                    if (only != null) { o = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); Canvas oc = new Canvas(o); oc.drawColor(Color.WHITE); oc.drawBitmap(only, 0, 0, null); }
                    float fh = (v[2] - v[0]) * H / 1000, hh = fh / .62f, ww = hh * 35 / 45, cx = (v[1] + v[3]) / 2 * W / 1000, top = v[0] * H / 1000 - fh * .32f;
                    Bitmap z = Bitmap.createBitmap(827, 1063, Bitmap.Config.ARGB_8888); Canvas zc = new Canvas(z); zc.drawColor(Color.WHITE); zc.scale(827 / ww, 1063 / hh); zc.translate(-(cx - ww / 2), -top); zc.drawBitmap(o, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG)); b = z; break;
                }
                case "compare": { // before and after, side by side
                    Bitmap was = first(2400); int h2 = Math.min(1600, H), w1 = Math.max(1, was.getWidth() * h2 / was.getHeight()), w2 = Math.max(1, W * h2 / H);
                    Bitmap o = Bitmap.createBitmap(w1 + w2 + 16, h2, Bitmap.Config.ARGB_8888); Canvas oc = new Canvas(o); oc.drawColor(Color.WHITE); Paint f = new Paint(Paint.FILTER_BITMAP_FLAG); oc.drawBitmap(was, null, new RectF(0, 0, w1, h2), f); oc.drawBitmap(b, null, new RectF(w1 + 16, 0, w1 + 16 + w2, h2), f); b = o; break;
                }
                case "cross": { float[] r = box(rest, b); q.setStrokeWidth(th * 1.6f); k.drawLine(r[0], r[1], r[2], r[3], q); k.drawLine(r[2], r[1], r[0], r[3], q); break; }
                case "underline": { float[] r = box(rest, b); k.drawLine(r[0], r[3] + th, r[2], r[3] + th, q); break; }
                case "fill": { float[] r = box(rest, b); q.setStyle(Paint.Style.FILL); k.drawRect(r[0], r[1], r[2], r[3], q); break; }
                case "highlight": { float[] r = box(rest, b); q.setStyle(Paint.Style.FILL); q.setColor(p.length > 2 ? col : 0xFFFFE600); q.setAlpha(95); k.drawRect(r[0], r[1], r[2], r[3], q); break; }
                case "line": case "arrow": { // from the first point to the second, so the order of the numbers matters
                    String[] v = rest.split(",");
                    if (v.length < 4) throw new Exception(op + " needs fromTop,fromLeft,toTop,toLeft");
                    float y1 = Float.parseFloat(v[0]) * H / 1000, x1 = Float.parseFloat(v[1]) * W / 1000, y2 = Float.parseFloat(v[2]) * H / 1000, x2 = Float.parseFloat(v[3]) * W / 1000;
                    k.drawLine(x1, y1, x2, y2, q);
                    if (op.equals("arrow")) { double g = Math.atan2(y2 - y1, x2 - x1); for (double z : new double[]{2.6, -2.6}) k.drawLine(x2, y2, (float) (x2 + Math.cos(g + z) * th * 6), (float) (y2 + Math.sin(g + z) * th * 6), q); }
                    break;
                }
                case "blur": case "pixelate": {
                    float[] r = rest.isEmpty() || rest.equals("all") ? new float[]{0, 0, W, H} : box(rest, b);
                    int w = Math.max(1, (int) (r[2] - r[0])), h = Math.max(1, (int) (r[3] - r[1])), n = 10; // strong enough that text cannot be read back
                    Bitmap part = Bitmap.createBitmap(b, (int) r[0], (int) r[1], w, h), tiny = Bitmap.createScaledBitmap(part, Math.max(1, w >= h ? n : n * w / h), Math.max(1, h >= w ? n : n * h / w), true);
                    k.drawBitmap(tiny, null, new RectF(r[0], r[1], r[2], r[3]), new Paint(op.equals("blur") ? Paint.FILTER_BITMAP_FLAG : 0));
                    break;
                }
                case "gray": case "invert": case "bright": case "dark": case "contrast": case "warm": case "cool": case "sepia": case "vivid": {
                    ColorMatrix m = new ColorMatrix();
                    if (op.equals("gray")) m.setSaturation(0); else if (op.equals("vivid")) m.setSaturation(1.5f);
                    else if (op.equals("invert")) m.set(new float[]{-1, 0, 0, 0, 255, 0, -1, 0, 0, 255, 0, 0, -1, 0, 255, 0, 0, 0, 1, 0});
                    else if (op.equals("contrast")) m.set(new float[]{1.35f, 0, 0, 0, -45, 0, 1.35f, 0, 0, -45, 0, 0, 1.35f, 0, -45, 0, 0, 0, 1, 0});
                    else if (op.equals("sepia")) m.set(new float[]{.39f, .77f, .19f, 0, 0, .35f, .69f, .17f, 0, 0, .27f, .53f, .13f, 0, 0, 0, 0, 0, 1, 0});
                    else { float u = op.equals("bright") ? 1.25f : op.equals("dark") ? .75f : 1; m.setScale(op.equals("warm") ? 1.12f : op.equals("cool") ? .92f : u, u, op.equals("warm") ? .88f : op.equals("cool") ? 1.12f : u, 1); }
                    Bitmap o = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); Paint f = new Paint(); f.setColorFilter(new ColorMatrixColorFilter(m)); new Canvas(o).drawBitmap(b, 0, 0, f); b = o; break;
                }
                case "text": { // text top,left [color] [small/big/huge] words
                    Matcher m = Pattern.compile("(?i)^text\\s+([\\d.]+)\\s*,\\s*([\\d.]+)(?:,[\\d.,]+)?\\s*(.*)$").matcher(s);
                    if (!m.find()) throw new Exception("text needs: text top,left color size words");
                    float y = Float.parseFloat(m.group(1)) * H / 1000, x = Float.parseFloat(m.group(2)) * W / 1000, size = W / 16f;
                    String t = m.group(3);
                    int tc = Color.WHITE;
                    Matcher o;
                    while ((o = Pattern.compile("(?i)^(red|green|blue|yellow|white|black|orange|pink|purple|#[0-9a-f]{6}|small|big|huge)\\s+(.+)$").matcher(t)).find()) {
                        String z = o.group(1).toLowerCase(); t = o.group(2);
                        if (z.equals("small")) size = W / 26f; else if (z.equals("big")) size = W / 10f; else if (z.equals("huge")) size = W / 6.5f; else tc = color(z);
                    }
                    t = t.replaceAll("^[\"'״]|[\"'״]$", "");
                    q.setTypeface(Typeface.DEFAULT_BOLD); q.setTextAlign(Paint.Align.CENTER); q.setTextSize(size);
                    while (q.measureText(t) > W * .96f && q.getTextSize() > 10) q.setTextSize(q.getTextSize() * .92f);
                    float half = q.measureText(t) / 2; x = Math.max(half + W * .02f, Math.min(W * .98f - half, x)); y = Math.max(q.getTextSize(), Math.min(H - q.getTextSize() * .3f, y + q.getTextSize() * .35f));
                    q.setStrokeWidth(q.getTextSize() / 7); q.setColor(tc == Color.BLACK ? Color.WHITE : Color.BLACK); k.drawText(t, x, y, q);
                    q.setStyle(Paint.Style.FILL); q.setColor(tc); k.drawText(t, x, y, q);
                    break;
                }
                default: throw new Exception("unknown step " + op + ". Steps: crop, rotate, flip, resize, circle, cross, box, underline, fill, highlight, line, arrow, blur, pixelate, text, gray, invert, bright, dark, contrast, warm, cool, sepia, vivid, outline, glow, sticker, background, spotlight, enhance, sharpen, upscale, vignette, round, passport, compare. For anything else write it yourself with the code tool.");
            }
            done++;
        }
        if (done == 0) throw new Exception("steps is empty");
        return b;
    }

    /** Draws an svg, alone or on top of a picture. Scripts and the network are off. */
    static Bitmap svg(String svg, Bitmap base) throws Exception {
        Matcher m = Pattern.compile("viewBox=[\"']\\s*[-\\d.]+[ ,]+[-\\d.]+[ ,]+([\\d.]+)[ ,]+([\\d.]+)").matcher(svg);
        float r = base != null ? base.getHeight() / (float) base.getWidth() : m.find() ? Float.parseFloat(m.group(2)) / Math.max(1, Float.parseFloat(m.group(1))) : 1;
        int W = base != null ? base.getWidth() : 1200, H = Math.max(50, Math.min(4000, Math.round(W * r)));
        String body = svg.substring(svg.indexOf("<svg"), svg.lastIndexOf("</svg>") > 0 ? svg.lastIndexOf("</svg>") + 6 : svg.length());
        String html = "<!doctype html><meta charset=utf-8><style>html,body{margin:0;background:transparent;overflow:hidden}svg{position:fixed;inset:0;width:100vw;height:100vh}</style>" + body;
        CompletableFuture<Bitmap> f = new CompletableFuture<>();
        WebView[] h = new WebView[1];
        Core.main.post(() -> {
            WebView w = h[0] = new WebView(Core.c);
            w.getSettings().setBlockNetworkLoads(true); w.getSettings().setAllowFileAccess(false);
            w.setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null);
            w.setBackgroundColor(base == null ? Color.WHITE : Color.TRANSPARENT);
            w.measure(android.view.View.MeasureSpec.makeMeasureSpec(W, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(H, android.view.View.MeasureSpec.EXACTLY));
            w.layout(0, 0, W, H);
            w.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView v, String u) {
                    Core.main.postDelayed(() -> { try { Bitmap b = base != null ? base : Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); v.draw(new Canvas(b)); f.complete(b); } catch (Throwable e) { f.completeExceptionally(e); } }, 350);
                }
            });
            w.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
        });
        try { return f.get(12, TimeUnit.SECONDS); } catch (Exception e) { throw new Exception("the drawing could not be shown"); }
        finally { Core.main.post(() -> { if (h[0] != null) h[0].destroy(); }); }
    }

    static String uri(String name) throws Exception {
        Bitmap b = get(name, 2400);
        ContentValues v = new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME, "share-" + System.currentTimeMillis() + ".jpg"); v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg"); v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Qiu");
        Uri u = Core.c.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        try (OutputStream o = Core.c.getContentResolver().openOutputStream(u)) { b.compress(Bitmap.CompressFormat.JPEG, 92, o); }
        return u.toString();
    }
    /** A part of a picture, enlarged when it is small, for a closer look. */
    static String part(Bitmap b, float[] v) {
        int x = (int) (v[1] * b.getWidth() / 1000), y = (int) (v[0] * b.getHeight() / 1000), w = Math.max(1, (int) ((v[3] - v[1]) * b.getWidth() / 1000)), h = Math.max(1, (int) ((v[2] - v[0]) * b.getHeight() / 1000));
        Bitmap k = Bitmap.createBitmap(b, x, y, Math.min(w, b.getWidth() - x), Math.min(h, b.getHeight() - y));
        int m = Math.max(k.getWidth(), k.getHeight());
        return Eye.jpeg(m < 900 ? Bitmap.createScaledBitmap(k, Math.max(1, k.getWidth() * 900 / m), Math.max(1, k.getHeight() * 900 / m), true) : k, 1024);
    }
    static Agent.Result save(Bitmap b) throws Exception {
        String n = "qiu-" + new java.text.SimpleDateFormat("MMdd-HHmmss", Locale.US).format(new Date()) + ".jpg";
        File f = new File(dir(), n);
        try (OutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.JPEG, 92, o); }
        String where = "";
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, n); v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg"); v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Qiu");
            Uri u = Core.c.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            try (OutputStream o = Core.c.getContentResolver().openOutputStream(u)) { b.compress(Bitmap.CompressFormat.JPEG, 92, o); }
            where = u.toString();
        } catch (Exception ignored) {}
        try { attached = new ArrayList<>(Collections.singletonList(Eye.jpeg(b, 1600))); if (Core.running != null) chat = Core.running.optString("id"); } catch (Exception ignored) {} // the next change goes on from here
        Core.card(new JSONObject().put("k", "img").put("src", "file://" + f.getPath()).put("uri", where).put("name", n));
        return new Agent.Result("Done. The user sees the picture. It is saved in the gallery as " + n + " (" + b.getWidth() + "x" + b.getHeight() + "). To change it again use name " + n + ".");
    }
}
