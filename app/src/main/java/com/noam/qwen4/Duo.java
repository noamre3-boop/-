package com.noam.qwen4;

import org.json.*;
import java.io.File;
import java.util.*;

/** Two different models on one hard question. A phone has memory for one at a time, so they take turns: the second one answers first,
 *  and then the chosen model, with its own instructions waiting on the disk, sees that answer, checks it against its own and decides. */
final class Duo {
    /** Another model that is on the phone, or null. The one from the other family comes first: two of a kind make the same mistakes. */
    private static String key = "-"; private static JSONObject found;
    static synchronized JSONObject other() {
        String k = Core.tier() + Core.pref("localPath", "") + Core.list("mine") + Core.models.dir.lastModified();
        if (!k.equals(key)) { found = look(); key = k; }
        return found;
    }
    private static JSONObject look() {
        try {
            String tier = Core.tier(), path = Core.pref("localPath", ""), mine = Core.models.title2(tier); JSONObject best = null; int score = -1;
            JSONArray l = new JSONArray(Core.list("mine").toString());
            for (String t : new String[]{"G4", "G5", "S4", "G2", "S2"}) if (Core.models.ready(t)) l.put(new JSONObject().put("tier", t).put("name", Models.title(t)));
            for (int i = 0; i < l.length(); i++) {
                JSONObject m = l.getJSONObject(i); String n = m.optString("name").toLowerCase(Locale.ROOT);
                if (m.optString("tier").equals(tier) || !path.isEmpty() && tier.equals("local") && m.optString("path").equals(path)) continue;
                if (m.has("path")) { Library.Meta x = Library.read(new File(m.optString("path"))); if (x == null || Library.second(x.arch)) continue; }
                int s = (n.contains("gemma") != mine.contains("gemma") ? 10 : 0) + (n.contains("9b") ? 4 : n.contains("4b") ? 3 : n.contains("2b") ? 1 : 2);
                if (s > score) { score = s; best = m; }
            }
            return best;
        } catch (Exception e) { return null; }
    }
    static String ask(String question) {
        JSONObject o = other();
        if (o == null) return "";
        String[] keys = {"tier", "localPath", "localEyes", "localName"}; String[] was = new String[4];
        for (int i = 0; i < 4; i++) was[i] = Core.pref(keys[i], "");
        String name = o.optString("name"), said = "";
        try {
            Core.status = "שואל גם את " + Web.cut(name, 22); Core.changed();
            Core.engine.kill();
            if (o.has("tier")) Core.setPref("tier", o.optString("tier"));
            else { Core.setPref("localPath", o.optString("path")); Core.setPref("localEyes", o.optString("eyes").isEmpty() ? "/none" : o.optString("eyes")); Core.setPref("localName", name); Core.setPref("tier", "local"); }
            Core.engine.ensure();
            Core.llm.arm();
            Llm.Out a = Core.llm.chat(new JSONArray().put(new JSONObject().put("role", "system").put("content", "Solve the question carefully. Then answer in the language of the question: the result first, then the reason in a few short lines."))
                .put(new JSONObject().put("role", "user").put("content", question)), null, true, 1200, false, 2400, 0.3, null);
            said = a.text.trim();
        } catch (Exception e) { said = ""; }
        finally {
            android.content.SharedPreferences.Editor e = Core.prefs.edit();
            for (int i = 0; i < 4; i++) if (was[i].isEmpty()) e.remove(keys[i]); else e.putString(keys[i], was[i]);
            e.commit();
            Core.engine.kill();
        }
        return said.isEmpty() ? "" : "\n\n(Another model, " + name + ", answered this: \"" + Web.cut(said, 1800) + "\". Solve it yourself first. If the two answers differ, find which one is wrong and why, and give the user only the right one.)";
    }
}
