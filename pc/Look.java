package com.noam.qwen4;

import java.util.*;
import java.util.regex.*;

/** Looks at one place in a page instead of reading all of it. */
final class Look {
    private static final Pattern FN = Pattern.compile("(?m)^[ \\t]*(?:async\\s+)?(?:function\\s*\\*?\\s*([\\w$]+)\\s*\\(|class\\s+([\\w$]+)|(?:const|let|var)\\s+([\\w$]+)\\s*=\\s*(?:async\\s*)?(?:function\\b|\\([^()\\n]*\\)\\s*=>|[\\w$]+\\s*=>))");
    /** name, first index, index after the end */
    record Part(String name, int from, int to) {}
    static List<Part> parts(String h) { List<Part> l = new ArrayList<>(); Matcher m = FN.matcher(h); while (m.find()) { String n = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3); int s = m.start(); while (s < h.length() && Character.isWhitespace(h.charAt(s))) s++; l.add(new Part(n, s, Math.min(h.length(), Math.max(s + 1, Patch.end(h, s))))); } return l; }
    static int line(String h, int at) { int n = 1; for (int i = 0; i < at; i++) if (h.charAt(i) == '\n') n++; return n; }
    static String map(String h) {
        StringBuilder b = new StringBuilder("The page has " + line(h, h.length()) + " lines. Its functions, with their lines:\n"); for (Part p : parts(h)) b.append(p.name).append(' ').append(line(h, p.from)).append('-').append(line(h, p.to)).append(", ");
        Set<String> ids = new LinkedHashSet<>(); Matcher m = Pattern.compile("\\bid=[\"']([\\w-]+)").matcher(h); while (m.find()) ids.add(m.group(1)); if (!ids.isEmpty()) b.append("\nElements: ").append(String.join(", ", ids));
        Set<String> g = new LinkedHashSet<>(); m = Pattern.compile("(?m)^(?:let|var|const)\\s+([^;\\n]{1,160})").matcher(h); while (m.find() && g.size() < 40) g.add(m.group(1).trim()); if (!g.isEmpty()) b.append("\nTop variables: ").append(String.join("; ", g));
        return Web.cut(b.toString(), 7000) + "\nTo see code: file, action read, the same path, query = names of functions or any words, with commas. Read only what you need.";
    }
    /** The functions with these names whole. For any other word: the lines around it. */
    static String at(String h, String ask) {
        StringBuilder b = new StringBuilder(); List<Part> all = parts(h); Set<Integer> seen = new HashSet<>(); String[] lines = h.split("\n", -1);
        for (String w : ask.split("\\s*[,|]\\s*")) { w = w.trim().replaceAll("\\(.*$", ""); if (w.isEmpty()) continue; boolean hit = false;
            for (Part p : all) if (p.name.equals(w) && seen.add(p.from)) { b.append("// line ").append(line(h, p.from)).append('\n').append(h, p.from, p.to).append("\n\n"); hit = true; }
            if (hit) continue; int n = 0; for (int i = 0; i < lines.length && n < 6; i++) if (lines[i].toLowerCase().contains(w.toLowerCase())) { b.append("// lines ").append(Math.max(1, i - 1)).append('-').append(Math.min(lines.length, i + 4)).append(" (").append(w).append(")\n"); for (int k = Math.max(0, i - 2); k < Math.min(lines.length, i + 4); k++) b.append(Web.cut(lines[k], 300)).append('\n'); n++; i += 4; } if (n == 0) b.append("Nothing in the page matches ").append(w).append(".\n"); }
        return Web.cut(b.toString(), 30000);
    }
    /** The function a line belongs to: the smallest one around it. */
    static String owner(String h, int n) { int i = 0; for (int k = 1; k < n && i >= 0; k++) { i = h.indexOf('\n', i) + 1; if (i == 0) return ""; } Part best = null; for (Part p : parts(h)) if (p.from <= i + 1 && p.to > i && (best == null || p.to - p.from < best.to - best.from)) best = p; return best == null ? "" : best.name; }
    /** What a helper needs for these mistakes: the functions they happened in, and those that use the names in them. */
    static String around(String h, String errors) {
        Set<String> want = new LinkedHashSet<>(); Matcher m = Pattern.compile("line (\\d+)").matcher(errors); while (m.find()) { String o = owner(h, Integer.parseInt(m.group(1))); if (!o.isEmpty()) want.add(o); }
        m = Pattern.compile("([\\w$.]+) is not (?:defined|a function)|'([\\w$]+)'").matcher(errors); while (m.find()) { String w = (m.group(1) != null ? m.group(1) : m.group(2)).replaceAll("^.*\\.", ""); if (w.length() < 2) continue; int n = 0; for (Part p : parts(h)) if (n < 3 && Pattern.compile("(?<![\\w$])" + Pattern.quote(w) + "(?![\\w$])").matcher(h.substring(p.from, p.to)).find()) { want.add(p.name); n++; } }
        return want.isEmpty() ? "" : at(h, String.join(",", want));
    }
}
