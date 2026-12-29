package com.noam.qwen4;

import org.json.*;
import java.util.regex.*;

/** Knows when somebody asks for a new game. What game it is, the model finds out by itself. */
public final class Gamer {
    static final Pattern NEW = Pattern.compile("(?iu)^\\s*(?:קיו[, ]+)?(?:אני רוצה ש|בבקשה |עכשיו )?(?:תבנה|בנה|תיצור|צור|תכין|הכן|תעשה|build|make|create)(?: לי| לנו| me)?(?= )");
    private static final Pattern GAME = Pattern.compile("(?iu)(?:משחק(?:ון)?|game|פורטנייט|fortnite|מיינקראפט|minecraft|פוקימון|pokemon|רובלוקס|roblox|מריו|mario|gta)(?![\\p{L}])");
    /** Is a new game asked for, and not a change in the one that is open? */
    static boolean fresh(String u) { return NEW.matcher(u).find() && GAME.matcher(u).find(); }
    /** The call that starts the building, or null. */
    static JSONObject of(String u) throws JSONException { return u.length() > 2500 || !fresh(u) ? null : new JSONObject().put("idea", u.trim()); }
}
