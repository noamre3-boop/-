package com.noam.qwen4;

import java.util.*;

/** How Qiu sets itself up for the machine it runs on, with the reason for every choice. No Android and no Windows here: whoever knows the machine gives the numbers, -1 for what is not known. */
public final class Device {
    public static final class Plan {
        public int ctx; /** Keep the conversation in memory at half its size. */ public boolean packed, /** the file that guesses ahead */ helper = true, eyesOnCard = true; public String layers = "99";
        public final List<String> why = new ArrayList<>();
        public String say() { return String.join(", ", why); }
    }
    /** A phone: the memory decides how much of a conversation is held at once. */
    public static Plan phone(long ramMb) {
        Plan p = new Plan(); p.ctx = ramMb >= 14500 ? 49152 : ramMb >= 10500 ? 32768 : ramMb >= 7000 ? 16384 : 8192; p.packed = p.ctx > 16384; p.helper = ramMb >= 10500;
        p.why.add(Math.round(ramMb / 1024.0) + " ג׳יגה זיכרון"); p.why.add("הקשר פעיל של " + p.ctx / 1024 + " אלף טוקנים"); if (p.packed) p.why.add("הזיכרון של השיחה דחוס לחצי"); return p;
    }
    /** A computer: first the memory of the graphics card, then of the machine. free is what other programs left. */
    public static Plan pc(String card, long vramMb, long freeMb, long ramMb) {
        Plan p = new Plan(); long f = freeMb > 0 ? freeMb : vramMb - 900; if (!card.isEmpty()) p.why.add(card);
        if (vramMb <= 0) { p.ctx = ramMb >= 15000 ? 32768 : 16384; p.packed = true; p.layers = ""; p.helper = false; p.why.add("בלי כרטיס מתאים, רץ על המעבד"); }
        else if (f >= 14000) { p.ctx = 131072; p.packed = false; }
        else if (f >= 9500) { p.ctx = 98304; p.packed = true; }
        else if (f >= 6300) { p.ctx = 65536; p.packed = true; }
        else if (f >= 5300) { p.ctx = 32768; p.packed = true; }
        else if (f >= 4300) { p.ctx = 24576; p.packed = true; p.helper = false; p.eyesOnCard = false; p.why.add("הכרטיס תפוס בתוכנות אחרות, אז בלי ניחוש קדימה"); }
        else { p.ctx = 16384; p.packed = true; p.helper = false; p.eyesOnCard = false; p.layers = ""; p.why.add("חלק מהמודל על המעבד"); }
        if (vramMb > 0) p.why.add(String.format(Locale.US, "%.1f מתוך %.0f ג׳יגה פנויים בכרטיס", f / 1024.0, vramMb / 1024.0)); p.why.add("הקשר פעיל של " + p.ctx / 1024 + " אלף טוקנים"); if (p.helper) p.why.add("ניחוש קדימה פועל"); return p;
    }
    /** What the state of the machine right now allows, when the user left the choice to Qiu. thermal is Android's scale, 0 to 6. */
    public static String effort(String want, int battery, boolean charging, boolean saver, int thermal, String[] why) {
        boolean hot = thermal >= 3, low = battery >= 0 && battery < 15 && !charging || saver; if (!hot && !low) return want;
        why[0] = hot ? "הטלפון חם, אז חושב פחות" : "הסוללה חלשה, אז חושב פחות"; return want.matches("max|high|duo") ? "medium" : want.equals("medium") ? "smart" : "low";
    }
}
