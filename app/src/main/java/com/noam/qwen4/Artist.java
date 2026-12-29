package com.noam.qwen4;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Makes a new picture from words with a small picture model that runs on the phone. Nothing leaves the phone. */
final class Artist {
    static final long SIZE = 683_000_000L;
    static File bin() { return new File(Core.c.getApplicationInfo().nativeLibraryDir, "libsd.so"); }
    static boolean ready() { return bin().isFile() && Core.models.file(Models.SDX).isFile(); }
    static volatile Process proc; static volatile String last = ""; static volatile int lastW = 512, lastH = 512;

    private static final Pattern NO = Pattern.compile("(?iu)(\\b(nude|naked|nsfw|porn\\w*|sex\\w*|erotic\\w*|topless|lingerie|underwear|bikini|breasts?|genital\\w*|fetish|hentai|undress\\w*|gore|beheading|suicide|self.?harm)\\b|עירום|ערומ|עירומ|פורנו|סקס|מיני(ת|ים|ות)?(?![א-ת])|חזה חשוף|הלבשה תחתונה|ביקיני|התאבד|לחתוך את עצמ)");
    static void allowed(String s) throws Exception { if (NO.matcher(s).find()) throw new Exception("this kind of picture is not made here (sexual content, self-harm or gore). Say so in one short sentence. Do not try other words."); }

    /** Asks once, then brings the picture model. */
    static void need() throws Exception {
        if (!bin().isFile()) throw new Exception("the picture maker is not part of this version of the app. Draw it yourself: picture, action draw, with a full svg, or code with canvas(1000,1000,'white').");
        if (ready()) return;
        if (Core.models.running || fetching) throw new Exception("another download is running. Tell the user that pictures will work when it ends.");
        boolean cell = Core.metered();
        if (!Core.confirm("להוריד את מודל התמונות? 683 מגה, פעם אחת." + (cell ? " שים לב: אתה על רשת סלולרית." : ""))) throw new Exception("the user did not want to download the picture model now. Draw it yourself now with picture, action draw, and a full svg, and say that real pictures can be turned on in הגדרות > מודל.");
        fetch();
    }
    static volatile boolean fetching; static volatile String trouble = "";
    static void fetch() throws Exception {
        fetching = true; trouble = "";
        Models m = Core.models;
        Thread t = new Thread(() -> { while (fetching) { Core.status = "מוריד את מודל התמונות, " + percent() + "%"; Core.changed(); android.os.SystemClock.sleep(900); } });
        t.start();
        try { m.stop = false; m.fetch(Models.SDX, "IMG"); }
        catch (Exception e) { trouble = String.valueOf(e.getMessage()); throw new Exception("the picture model did not finish downloading: " + e.getMessage() + ". It goes on from the same place next time."); }
        finally { fetching = false; Core.status = Core.busy ? "חושב" : ""; Core.changed(); }
    }
    static int percent() { return (int) Math.min(99, Core.models.done.get() * 100 / SIZE); }

    static Agent.Result run(String prompt, String shape, boolean again) throws Exception {
        if (again && last.isEmpty()) again = false;
        prompt = prompt.trim();
        if (again && !last.isEmpty()) prompt = last;
        if (prompt.length() < 3) throw new Exception("prompt is missing: one English sentence that describes the picture.");
        allowed(prompt + " " + Research.question);
        if (Pattern.compile("[\\u05d0-\\u05ea]").matcher(prompt).find()) throw new Exception("the picture model only understands English. Send the same description in English.");
        int w = shape.matches("tall|portrait") ? 512 : shape.matches("wide|landscape") ? 768 : 512, h = shape.matches("tall|portrait") ? 768 : 512;
        if (again) { w = lastW; h = lastH; }
        need();
        return Picture.save(make(prompt, w, h));
    }
    /** One picture, not shown yet. */
    static Bitmap make(String prompt, int w, int h) throws Exception {
        allowed(prompt + " " + Research.question);
        if (!ready()) throw new Exception("the picture model is not on the phone yet");
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        Core.c.getSystemService(ActivityManager.class).getMemoryInfo(mi);
        boolean tight = mi.availMem < 2_400_000_000L;
        if (tight) Core.engine.kill(); // both models at once do not fit: the talking one comes back right after
        File out = new File(Core.c.getCacheDir(), "paint.png");
        out.delete();
        try {
            ProcessBuilder b = new ProcessBuilder(bin().getPath(), "-m", Core.models.file(Models.SDX).getPath(), "--cfg-scale", "1", "--steps", "1", "-t", String.valueOf(Engine.threads(0)), "-W", "" + w, "-H", "" + h,
                "-s", String.valueOf(new Random().nextInt(1 << 30)), "-p", prompt, "-o", out.getPath()).directory(Core.c.getCacheDir()).redirectErrorStream(true);
            Process p = proc = b.start();
            StringBuilder log = new StringBuilder();
            Thread t = new Thread(() -> { try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) { String l; while ((l = r.readLine()) != null) { if (log.length() > 4000) log.delete(0, 2000); log.append(l).append('\n'); } } catch (IOException ignored) {} });
            t.setDaemon(true); t.start();
            long end = System.currentTimeMillis() + 180000;
            while (!p.waitFor(200, TimeUnit.MILLISECONDS)) { if (Core.stopping) { p.destroyForcibly(); throw new InterruptedException("stopped"); } if (System.currentTimeMillis() > end) { p.destroyForcibly(); throw new Exception("the picture took too long and was stopped."); } }
            Bitmap g = out.isFile() ? BitmapFactory.decodeFile(out.getPath()) : null;
            if (g == null) throw new Exception("the picture maker stopped: " + Web.cut(log.substring(Math.max(0, log.length() - 300)).replace('\n', ' '), 300));
            last = prompt; lastW = w; lastH = h;
            Bitmap big = Bitmap.createScaledBitmap(g, w * 2, h * 2, true); // the model draws small; doubled it looks right on a phone screen
            return Picture.sharp(big, .35f);
        } finally { proc = null; out.delete(); if (tight && !Core.stopping) { Core.engine.ensure(); Core.engine.prime(Level.of(Core.pref("level", "low")).thinks(), false); } }
    }
}
