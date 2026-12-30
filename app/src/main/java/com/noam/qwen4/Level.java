package com.noam.qwen4;

/**
 * How much work goes into an answer. As in the large assistants, a level changes everything that costs time: how long the model may think,
 * how many steps it takes, how much it reads, how carefully it looks at pictures and how it checks itself.
 */
public enum Level {
    //    think first, think between steps, steps, reads, checks, answers to compare
    LOW(0, 0, 20, 2800, 0, 1), /** chosen by itself: a hard question at the fast level thinks once */ SMART(900, 200, 30, 4000, 1, 1), MEDIUM(700, 150, 45, 6000, 1, 1), HIGH(2500, 700, 60, 6000, 2, 1), MAX(5000, 1500, 90, 9000, 3, 2), /** thinks the longest, and then goes over its own work in rounds until nothing is left to mend */ ULTRA(8000, 2500, 140, 12000, 4, 3), /** the model thinks as much as it wants at the effort it was built with */ OWN(4000, 4000, 400, 12000, 0, 1);
    public final int first, next, steps, reads, checks, votes;
    Level(int f, int n, int s, int r, int c, int v) { first = f; next = n; steps = s; reads = r; checks = c; votes = v; }
    public boolean thinks() { return first > 0; }
    /** How much to think is decided from the question itself. Nobody has to choose. */
    public static String fit(String t, boolean picture) {
        if (t.matches("(?isu).*(אולטרה|הכי (חזק|לעומק) שאפשר|\\bultra\\b).*")) return "ultra";
        if (t.matches("(?isu).*(תחשוב (טוב|לעומק|חזק)|קח את הזמן|think hard|לעומק).*")) return "max";
        // without thinking it is quicker and invents more; a short thought is kept for what has to be exact: mending, and questions with one right answer
        return !Gamer.fresh(t) && (Agent.hard(t) || Agent.parts(t) > 2 || t.length() > 280 || t.matches("(?isu).*(תתקן|לתקן|תיקון|באג|שגיאה|לא עובד|\\bfix\\b|\\bbug\\b|\\berror\\b).*")) ? "smart" : "low";
    }
    public static Level of(String s) {
        switch (s == null ? "" : s) { case "low": case "auto": return LOW; case "smart": return SMART; case "high": case "duo": return HIGH; case "max": return MAX; case "ultra": return ULTRA; default: return MEDIUM; }
    }
}
