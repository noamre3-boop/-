package com.noam.qwen4;

import java.util.*;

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
}
