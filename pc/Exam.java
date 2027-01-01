package com.noam.qwen4;

import java.io.*;
import java.util.*;
import org.json.*;

/** The same exam every time, for both models: four pages that are really played, twelve questions with one right answer, and the speed. Programs give the marks. What is learned elsewhere never uses these tasks. */
final class Exam {
    private static final String[] PAGES = {
        "a 2D snake game on a canvas: arrow keys, apples, growing snake, score, best score, game over and restart",
        "a 3D game with THREE: a cyclist rides on a coast road with palms and sea, A and D steer around obstacles, distance and score on the screen",
        "a 2D brick breaker on a canvas: paddle with the mouse, three rows kinds, falling bonuses, lives, levels",
        "a 3D scene with THREE: a player walks with W A S D on an island with a lighthouse at night, its beam turns, lanterns light the path"};
    private static final String[][] ASK = {
        {"כמה זה 17 כפול 23?", "391"}, {"לדנה יש 3 אחים. לכל אח יש בדיוק 2 אחיות. כמה אחיות יש לדנה?", "1|אחת|אחות אחת"}, {"מחר יום חמישי. איזה יום היה אתמול?", "(יום )?שלישי"}, {"What does this JavaScript give: [1,2,3].map(x=>x*2).filter(x=>x>2).reduce((a,b)=>a+b,0)", "10"},
        {"What does this Python print: print(len(set(\"banana\")))", "3"}, {"רכבת יוצאת בשעה 14:45 ונוסעת שעה ו-50 דקות. באיזו שעה היא מגיעה?", "16:35"}, {"מחיר של 240 שקלים ירד ב-15 אחוז. מה המחיר עכשיו, בשקלים?", "204( שקלים| ש\"ח| ₪)?"}, {"מה צורת הרבים של המילה שולחן?", "שולחנות"},
        {"How many times is the letter r in the word strawberry?", "3|three"}, {"סדר מהקטן לגדול, עם פסיקים: 0.5, 0.45, 0.405", "0\\.405, ?0\\.45, ?0\\.5"}, {"כל הבלופים הם בלאפים. האם מזה נובע בהכרח שכל הבלאפים הם בלופים? כן או לא?", "לא"}, {"מה עיר הבירה של אוסטרליה?", "קנברה|Canberra"}};
    private static File file() { return new File(Pc.data, "exams.json"); }
    static synchronized String past() { try { return file().isFile() ? Pc.slurp(file()) : "[]"; } catch (Exception e) { return "[]"; } }
    static boolean right(String answer, String want) { String a = answer.trim().replaceAll("[*`\"'.!?״׳]+$|^[*`\"'״׳]+", "").trim(); if (a.contains("\n")) a = a.substring(a.lastIndexOf('\n') + 1).trim(); return a.matches("(?i)(" + want + ")"); }
    private static void stage(String t) { Pc.emit("stage", new JSONObject().put("t", t)); }
    private static JSONObject sit(boolean small) throws Exception {
        Own.force = small; Own.tight = true; synchronized (Own.class) { Own.kill(); } Pc.engine = "OFF"; Pc.changed(); String name = System.getProperty("qiu.engine") != null ? "בדיקה" : Own.title(); int ok = 0; List<String> bad = new ArrayList<>(); double pages = 0, tps = 0; int timed = 0; JSONArray each = new JSONArray();
        for (int i = 0; i < ASK.length; i++) { stage(name + ", שאלה " + (i + 1) + " מתוך " + ASK.length); String a = Learn.ask("Answer with the answer alone: no explanation, no sentence.", ASK[i][0], 500, 700, 0); if (right(a, ASK[i][1])) ok++; else bad.add(ASK[i][0] + " ענה: " + Web.cut(a.trim().replaceAll("\\s+", " "), 60)); }
        for (int i = 0; i < PAGES.length; i++) { stage(name + ", בונה משחק " + (i + 1) + " מתוך " + PAGES.length); double v = Learn.build(PAGES[i], Specs.learned, false); pages += v; each.put(Math.round(v)); if (Learn.tps > 0) { tps += Learn.tps; timed++; } }
        pages /= PAGES.length; if (timed > 0) tps /= timed; double total = pages * .6 + ok * 100.0 / ASK.length * .3 + Math.min(100, tps) * .1;
        JSONObject r = new JSONObject().put("model", name).put("ts", System.currentTimeMillis()).put("total", Math.round(total)).put("pages", Math.round(pages)).put("each", each).put("right", ok).put("of", ASK.length).put("tps", Math.round(tps * 10) / 10.0).put("jar", new File(System.getProperty("java.class.path", "")).getName().replaceAll("\\D+", ""));
        synchronized (Exam.class) { JSONArray l = new JSONArray(past()); l.put(r); while (l.length() > 60) l.remove(0); Pc.spit(file(), l.toString()); }
        List<String> good = List.of("בניית משחקים: " + Math.round(pages) + " מתוך 100", "שאלות: " + ok + " נכונות מתוך " + ASK.length, "מהירות בכתיבת קוד: " + Math.round(tps) + " טוקנים בשנייה"); Learn.told(name + ": ציון " + Math.round(total) + " מתוך 100", good, bad); return r;
    }
    static void run() {
        Learn.on = true; Learn.halt = false; String t = ""; List<JSONObject> l = new ArrayList<>();
        try { if (System.getProperty("qiu.engine") == null && Own.hasQuick()) l.add(sit(true)); l.add(sit(false)); } catch (InterruptedIOException e) { t = "המבחן נעצר באמצע. "; } catch (Exception e) { Pc.log("exam " + e); t = "המבחן לא נגמר: " + e.getMessage() + ". "; }
        finally { Learn.on = false; Own.force = null; Own.tight = false; synchronized (Own.class) { Own.kill(); } Pc.engine = "OFF"; new File(Pc.home, "_trial.html").delete(); for (JSONObject r : l) t += r.getString("model") + " קיבל " + r.getInt("total") + ". "; Pc.view(new JSONObject().put("k", "answer").put("text", t.trim())); Pc.emit("answer", new JSONObject().put("text", t.trim())); }
    }
}
