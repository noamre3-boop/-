import com.noam.qwen4.*;
import java.util.*;
import java.nio.file.*;
/** Two drawn faces with known lengths: are they measured right, and how does the sheet look? */
public class SizesShow {
    static float[] ell(float cx, float cy, float rx, float ry, int n, double t, float ox, float oy) { float[] p = new float[n * 2]; for (int i = 0; i < n; i++) { double a = Math.PI * 2 * i / n - Math.PI / 2; double x = cx + rx * Math.cos(a) - ox, y = cy + ry * Math.sin(a) - oy; p[i * 2] = (float) (ox + x * Math.cos(t) - y * Math.sin(t)); p[i * 2 + 1] = (float) (oy + x * Math.sin(t) + y * Math.cos(t)); } return p; }
    static String poly(float[] p, String st) { StringBuilder b = new StringBuilder("<polygon points='"); for (int i = 0; i < p.length; i += 2) b.append(p[i]).append(',').append(p[i + 1]).append(' '); return b + "' " + st + "/>"; }
    static StringBuilder art = new StringBuilder();
    static Sizes.Shape one(String label, float w, float h, float eye, float gap, float nose, float mouth, double tilt, String skin) {
        float cx = 400, cy = 500; Map<String, float[]> m = new HashMap<>();
        m.put("oval", ell(cx, cy, w / 2, h / 2, 36, tilt, cx, cy)); float ey = cy - h * .08f;
        m.put("eyeA", ell(cx - gap / 2 - eye / 2, ey, eye / 2, eye * .22f, 16, tilt, cx, cy)); m.put("eyeB", ell(cx + gap / 2 + eye / 2, ey, eye / 2, eye * .22f, 16, tilt, cx, cy));
        m.put("noseTop", ell(cx, ey + 10, 2, 10, 4, tilt, cx, cy)); m.put("noseBottom", ell(cx, cy + h * .14f, nose / 2, 8, 8, tilt, cx, cy));
        m.put("lipTop", ell(cx, cy + h * .27f, mouth / 2, 14, 12, tilt, cx, cy)); m.put("lipBottom", ell(cx, cy + h * .285f, mouth / 2 * .9f, 16, 12, tilt, cx, cy));
        String g = "<svg xmlns='http://www.w3.org/2000/svg' width='800' height='1000'><rect width='800' height='1000' fill='#9db7c9'/>" + poly(m.get("oval"), "fill='" + skin + "'") + poly(m.get("eyeA"), "fill='#fff' stroke='#333' stroke-width='3'") + poly(m.get("eyeB"), "fill='#fff' stroke='#333' stroke-width='3'") + poly(m.get("noseBottom"), "fill='#c98f72'") + poly(m.get("lipTop"), "fill='#b4524f'") + poly(m.get("lipBottom"), "fill='#c96a66'") + "</svg>";
        Sizes.Shape s = new Sizes.Shape(); s.label = label; s.w = 800; s.h = 1000; s.lines.addAll(Sizes.face(m)); s.crop = new float[]{400 - w * .82f, 500 - h * .75f, 400 + w * .82f, 500 + h * .7f}; arts.add(g);
        for (Sizes.Line l : s.lines) System.out.printf("%s %.0f, ", l.key, l.len()); System.out.println(); return s;
    }
    static List<String> arts = new ArrayList<>();
    static void sheet(List<Sizes.Shape> s, String out) throws Exception {
        List<float[]> r = Sizes.places(s); float H = r.get(s.size())[3]; StringBuilder b = new StringBuilder("<body style='margin:0;background:#fff;width:1400px;height:" + H + "px;position:relative'>");
        for (int i = 0; i < s.size(); i++) { float[] c = s.get(i).crop, d = r.get(i); float k = d[2] / (c[2] - c[0]); b.append("<div style='position:absolute;overflow:hidden;left:" + d[0] + "px;top:" + d[1] + "px;width:" + d[2] + "px;height:" + d[3] + "px'><div style='position:absolute;transform-origin:0 0;transform:scale(" + k + ") translate(" + -c[0] + "px," + -c[1] + "px)'>" + arts.get(i) + "</div></div>"); }
        Files.writeString(Path.of(out), "<meta charset=utf-8>" + b + "<div style='position:absolute;inset:0'>" + Sizes.svg(s) + "</div>"); System.out.println(Sizes.words(s));
    }
    public static void main(String[] a) throws Exception {
        Sizes.Shape x = one("תמונה א", 380, 520, 78, 92, 84, 150, 0, "#e8b99a"), y = one("תמונה ב", 400, 500, 70, 110, 100, 170, .16, "#d9a47e");
        sheet(Arrays.asList(x, y), a[0] + "/two.html"); x.label = ""; sheet(Collections.singletonList(x), a[0] + "/one.html");
    }
}
