package com.noam.qwen4;

/**
 * How much work goes into an answer. As in the large assistants, a level changes everything that costs time: how long the model may think,
 * how many steps it takes, how much it reads, how carefully it looks at pictures and how it checks itself.
 */
public enum Level {
    //    think first, think between steps, steps, reads, checks, answers to compare
    LOW(0, 0, 20, 2800, 0, 1), /** a hard question at the fast level: it thinks, once */ SMART(900, 200, 30, 4000, 1, 1), MEDIUM(0, 0, 45, 6000, 1, 1), HIGH(1200, 500, 60, 6000, 2, 1), MAX(2400, 900, 90, 9000, 3, 3);
    public final int first, next, steps, reads, checks, votes;
    Level(int f, int n, int s, int r, int c, int v) { first = f; next = n; steps = s; reads = r; checks = c; votes = v; }
    public boolean thinks() { return first > 0; }
    public static Level of(String s) {
        switch (s == null ? "" : s) { case "low": return LOW; case "smart": return SMART; case "high": case "duo": return HIGH; case "max": return MAX; default: return MEDIUM; }
    }
}
