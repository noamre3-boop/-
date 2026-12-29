package com.noam.qwen4;

import java.util.*;
import java.util.regex.*;

/** Changes one part of a text, also when the model did not copy the spaces exactly. */
public final class Patch {
    public static String edit(String was, String find, String now) throws Exception {
        if (find.isEmpty()) throw new Exception("find is missing: the exact part to replace");
        int i = was.indexOf(find);
        if (i >= 0) { if (was.indexOf(find, i + 1) >= 0) throw new Exception("this part appears more than once. Give one more line around it."); return was.substring(0, i) + now + was.substring(i + find.length()); }
        String[] w = was.split("\n", -1), f = find.trim().split("\n"); int at = -1, n = 0;
        for (int k = 0; k + f.length <= w.length; k++) { boolean same = true; for (int q = 0; q < f.length && same; q++) same = w[k + q].replaceAll("\\s+", "").equals(f[q].replaceAll("\\s+", "")); if (same) { at = k; n++; } }
        if (n == 1) { StringBuilder b = new StringBuilder(); for (int k = 0; k < w.length; k++) { if (k == at) b.append(now).append(k + f.length < w.length ? "\n" : ""); if (k < at || k >= at + f.length) b.append(w[k]).append(k < w.length - 1 ? "\n" : ""); } return b.toString(); }
        Set<String> want = new HashSet<>(Arrays.asList(f[0].split("\\W+"))); int best = 0, line = 0;
        for (int k = 0; k < w.length; k++) { int s = 0; for (String x : w[k].split("\\W+")) if (x.length() > 1 && want.contains(x)) s++; if (s > best) { best = s; line = k; } }
        StringBuilder near = new StringBuilder(); for (int k = Math.max(0, line - 2); k < Math.min(w.length, line + 6); k++) near.append(w[k]).append('\n');
        throw new Exception("find is not in the file exactly as written. The closest lines are:\n" + near + "Copy the part from here, or write the whole file.");
    }

    // ---- whole pieces of code: a function that arrives takes the place of the one with its name ----
    /** The index after the bracket that closes the one at i. Texts, comments and templates are skipped. */
    static int close(String s, int i) {
        int depth = 0; char before = 0;
        while (i < s.length()) {
            char c = s.charAt(i); int j = skip(s, i, before); if (j > i) { before = 'x'; i = j; continue; }
            if (c == '{' || c == '(' || c == '[') depth++; else if (c == '}' || c == ')' || c == ']') { if (--depth <= 0) return i + 1; }
            if (!Character.isWhitespace(c)) before = c; i++;
        }
        return s.length();
    }
    /** When a text, a comment, a template or a pattern starts here: where it ends. Otherwise i. */
    private static int skip(String s, int i, char before) {
        char c = s.charAt(i), d = i + 1 < s.length() ? s.charAt(i + 1) : 0;
        if (c == '/' && d == '/') { int e = s.indexOf('\n', i); return e < 0 ? s.length() : e; }
        if (c == '/' && d == '*') { int e = s.indexOf("*/", i + 2); return e < 0 ? s.length() : e + 2; }
        if (c == '"' || c == '\'') { int k = i + 1; while (k < s.length() && s.charAt(k) != c && s.charAt(k) != '\n') k += s.charAt(k) == '\\' ? 2 : 1; return Math.min(s.length(), k + 1); }
        if (c == '`') { int k = i + 1; while (k < s.length() && s.charAt(k) != '`') { if (s.charAt(k) == '\\') k += 2; else if (s.startsWith("${", k)) k = close(s, k + 1); else k++; } return Math.min(s.length(), k + 1); }
        if (c == '/' && (before == 0 || "(,=:[!&|?{};+".indexOf(before) >= 0)) { int k = i + 1; boolean in = false; while (k < s.length() && s.charAt(k) != '\n') { char x = s.charAt(k); if (x == '\\') { k += 2; continue; } if (x == '[') in = true; if (x == ']') in = false; if (x == '/' && !in) return k + 1; k++; } }
        return i;
    }
    /** The index after the statement that starts at i. */
    static int end(String s, int i) {
        boolean block = Pattern.compile("^(async\\s+)?(function|class|if|for|while|switch|try|do)\\b").matcher(s.substring(i, Math.min(s.length(), i + 40))).find(); char before = 0;
        while (i < s.length()) {
            char c = s.charAt(i); int j = skip(s, i, before); if (j > i) { if (c != '/' || j - i > 2 && s.charAt(i + 1) != '/' && s.charAt(i + 1) != '*') before = 'x'; i = j; continue; }
            if (c == '{' || c == '(' || c == '[') { i = close(s, i); before = '}'; if (block && c == '{') { Matcher m = Pattern.compile("^\\s*(else|catch|finally|while)\\b").matcher(s.substring(i, Math.min(s.length(), i + 40))); if (!m.find()) return i; } continue; }
            if (c == ';') return i + 1; if (c == '}' || c == ')') return i;
            if (c == '\n' && !block && before != 0 && ",=+-*/&|?:<(".indexOf(before) < 0) { int k = i; while (k < s.length() && Character.isWhitespace(s.charAt(k))) k++; if (k >= s.length() || ".+-*/&|?:,=".indexOf(s.charAt(k)) < 0 || s.startsWith("//", k) || s.startsWith("/*", k)) return i; }
            if (!Character.isWhitespace(c)) before = c; i++;
        }
        return s.length();
    }
    static List<String> items(String js) {
        List<String> l = new ArrayList<>(); int i = 0;
        while (i < js.length()) { char c = js.charAt(i); if (Character.isWhitespace(c) || c == ';') { i++; continue; } if (js.startsWith("//", i) || js.startsWith("/*", i)) { i = skip(js, i, 'x'); continue; } int e = Math.max(i + 1, end(js, i)); l.add(js.substring(i, e)); i = e; }
        return l;
    }
    private static final Pattern NAME = Pattern.compile("^(?:async\\s+)?(?:function\\s*\\*?|class|const|let|var)\\s+([A-Za-z_$][\\w$]*)"), HEARS = Pattern.compile("^([\\w$.()'\"#-]+)\\.addEventListener\\(\\s*(['\"`]\\w+['\"`])"), GIVES = Pattern.compile("^([\\w$.]+\\.on\\w+)\\s*=(?!=)");
    static int[] place(String s, String item) {
        Matcher n = NAME.matcher(item), h = HEARS.matcher(item), g = GIVES.matcher(item); Pattern p;
        if (n.find()) p = Pattern.compile("(?<![\\w$.])(?:async\\s+)?(?:function\\s*\\*?|class|const|let|var)\\s+" + Pattern.quote(n.group(1)) + "(?![\\w$])");
        else if (h.find()) p = Pattern.compile("(?<![\\w$.])" + Pattern.quote(h.group(1)) + "\\.addEventListener\\(\\s*['\"`]" + h.group(2).substring(1, h.group(2).length() - 1) + "['\"`]");
        else if (g.find()) p = Pattern.compile("(?<![\\w$.])" + Pattern.quote(g.group(1)) + "\\s*=(?!=)"); else return null;
        Matcher m = p.matcher(s); return m.find() ? new int[]{m.start(), end(s, m.start())} : null;
    }
    /** Puts the pieces a helper wrote into the page: ```js functions and variables, ```css, ```html. Every change is added to hunks as [before, after]. */
    public static String merge(String page, String reply, List<String[]> hunks) {
        Matcher b = Pattern.compile("```(\\w*)[^\\n]*\\n([\\s\\S]*?)(?:```|$)").matcher(reply);
        while (b.find()) {
            String kind = b.group(1).toLowerCase(), t = Specs.straight(b.group(2)).trim(); if (t.isEmpty()) continue;
            if (t.matches("(?is)^(<!doctype|<html)[\\s\\S]*")) { if (t.length() > page.length() * 6 / 10 && t.toLowerCase().contains("</html>")) { hunks.add(new String[]{Web.cut(page, 3000), t}); page = t; } continue; }
            if (kind.equals("html") || t.startsWith("<")) {
                Matcher in = Pattern.compile("(?is)<style[^>]*>(.*?)</style>").matcher(t); StringBuffer o = new StringBuffer(); while (in.find()) { page = css(page, in.group(1), hunks); in.appendReplacement(o, ""); } in.appendTail(o); t = o.toString();
                in = Pattern.compile("(?is)<script(?![^>]*src)[^>]*>(.*?)</script>").matcher(t); o = new StringBuffer(); String js = ""; while (in.find()) { js += in.group(1) + "\n"; in.appendReplacement(o, ""); } in.appendTail(o); t = o.toString().replaceAll("(?is)<script[^>]*src[^>]*></script>|</?body[^>]*>", "").trim();
                boolean known = false; Matcher id = Pattern.compile("\\bid=[\"']([^\"']+)").matcher(t); while (id.find()) known |= Pattern.compile("\\bid=[\"']" + Pattern.quote(id.group(1)) + "[\"']").matcher(page).find();
                if (!t.isEmpty() && !known) { Matcher body = Pattern.compile("(?i)<body[^>]*>").matcher(page); int at = body.find() ? body.end() : Math.max(0, page.lastIndexOf("<script")); page = page.substring(0, at) + "\n" + t + page.substring(at); hunks.add(new String[]{"", t}); }
                if (!js.isEmpty()) page = js(page, js, hunks); continue;
            }
            page = kind.equals("css") ? css(page, t, hunks) : js(page, t, hunks);
        }
        return page;
    }
    private static String css(String page, String t, List<String[]> hunks) { t = t.trim(); if (t.isEmpty() || page.contains(t)) return page; hunks.add(new String[]{"", t}); int i = page.indexOf("</style>"); if (i >= 0) return page.substring(0, i) + "\n" + t + "\n" + page.substring(i); i = page.toLowerCase().indexOf("</head>"); return i < 0 ? "<style>\n" + t + "\n</style>" + page : page.substring(0, i) + "<style>\n" + t + "\n</style>" + page.substring(i); }
    private static String js(String page, String t, List<String[]> hunks) {
        int a = -1, z = -1; Matcher m = Pattern.compile("(?i)<script(?![^>]*\\bsrc)[^>]*>").matcher(page); while (m.find()) { int e = page.indexOf("</script>", m.end()); if (e < 0) e = page.length(); if (e - m.end() > z - a) { a = m.end(); z = e; } }
        if (a < 0) { int e = page.toLowerCase().lastIndexOf("</body>"); if (e < 0) e = page.length(); hunks.add(new String[]{"", t}); return page.substring(0, e) + "<script>\n" + t + "\n</script>" + page.substring(e); }
        String s = page.substring(a, z); StringBuilder top = new StringBuilder(), low = new StringBuilder();
        for (String x : items(t)) {
            if (Pattern.compile("(?i)(//|/\\*)\\s*(\\.\\.\\.|…|rest of|existing|same as|unchanged|previous code|your code)").matcher(x).find()) continue; // a piece with holes would erase what is there
            int[] p = place(s, x);
            if (p != null) { String was = s.substring(p[0], p[1]); if (!was.trim().equals(x.trim())) { hunks.add(new String[]{was, x}); s = s.substring(0, p[0]) + x + s.substring(p[1]); } }
            else if (NAME.matcher(x).find()) { top.append(x).append('\n'); hunks.add(new String[]{"", x}); }
            else if (!s.replaceAll("\\s+", "").contains(x.replaceAll("\\s+", ""))) { low.append(x).append('\n'); hunks.add(new String[]{"", x}); }
        }
        // a script that is all one wrapper: the new pieces go inside it
        int from = 0, to = s.length(); List<String> all = items(s); String big = all.size() == 1 ? all.get(0) : ""; if (!big.isEmpty() && big.trim().matches("(?s)^(\\(\\s*(async\\s*)?(function|\\()|window\\.|document\\.|addEventListener).*")) { int f = s.indexOf(big), o = s.indexOf('{', f); if (o > 0) { from = o + 1; to = close(s, o) - 1; } }
        if (low.length() > 0 && to >= from) { s = s.substring(0, to) + "\n" + low + s.substring(to); }
        if (top.length() > 0) { Matcher f = Pattern.compile("(?m)^\\s*(async\\s+)?function\\s").matcher(s); int at = f.find(from) ? f.start() : to; s = s.substring(0, at) + "\n" + top + s.substring(at); }
        return page.substring(0, a) + s + page.substring(z);
    }
}
