package com.noam.qwen4;

import org.json.JSONObject;
import java.util.regex.Pattern;

/** Decides which actions wait for the user's approval. Enforced in code, whatever the model says. */
public class Policy {
    public static final int OK = 0, ASK = 1, ALWAYS_ASK = 2;

    // money, deletion, account and permission steps: asked in every mode
    static final Pattern HARD = Pattern.compile("(?iu)(\\bpay\\b|\\bbuy\\b|purchase|place (your )?order|checkout|\\btransfer\\b|send money|subscribe|\\bdelete\\b|\\bremove\\b|\\berase\\b|factory reset|uninstall|\\bwithdraw\\b|"
        + "שלם|תשלום|לתשלום|קנה|קנו|קנייה|רכוש|רכישה|הזמן עכשיו|בצע הזמנה|ביצוע הזמנה|העבר כסף|העברה|העברת|מחק|מחיקה|הסר|הסרה|איפוס|הסר התקנה|משיכה|מנוי)");
    // steps that reach other people or cannot be taken back
    static final Pattern SOFT = Pattern.compile("(?iu)(\\bsend\\b|\\bsubmit\\b|\\bpost\\b|\\bpublish\\b|\\bshare\\b|\\bconfirm\\b|\\bcall\\b|\\breply\\b|\\bbook\\b|\\baccept\\b|\\bagree\\b|\\ballow\\b|\\binstall\\b|"
        + "שלח|שליחה|שליחת|פרסם|פרסום|שתף|אשר|אישור|מאשר|התקשר|חייג|הגב|הזמן|מסכים|אפשר גישה|התקן)");

    public static int level(String tool, JSONObject a, String targetLabel) {
        String label = targetLabel == null ? "" : targetLabel;
        switch (tool) {
            case "send_message": case "call": return ASK;
            case "notification": return "reply".equals(a.optString("action")) ? ASK : OK;
            case "email": return "send".equals(a.optString("action")) ? ASK : OK;
            case "calendar": return "delete".equals(a.optString("action")) ? ALWAYS_ASK : OK;
            case "file": return "write".equals(a.optString("action")) && label.equals("exists") ? ASK : OK;
            case "connector": case "service": { // deleting and paying is asked in every mode, also inside online services
                if (label.equals("readonly")) return OK;
                String s = "_" + label.replaceAll("([a-z])([A-Z])", "$1_$2").toUpperCase().replaceAll("[^A-Z]+", "_") + "_";
                return s.matches(".*_(DELET|REMOV|TRASH|ERAS|DESTROY|CLEAR|PAY_|PAYMENT|PAYOUT|PURCHAS|BUY|CHARG|REFUND|TRANSFER|CANCEL|CHECKOUT|SUBSCRI).*") ? ALWAYS_ASK : ASK;
            }
            case "skill": return "save".equals(a.optString("action")) ? ASK : OK; // it changes how later tasks are done
            case "browse":
                if ("type".equals(a.optString("action"))) return label.startsWith("message") ? ASK : OK;
                if (!"click".equals(a.optString("action"))) return OK;
                // same words, same rule as on the screen
            case "tap": case "long_press": case "tap_at":
                if (HARD.matcher(label).find()) return ALWAYS_ASK;
                return SOFT.matcher(label).find() ? ASK : OK;
            case "type_text": return a.optBoolean("submit") && label.startsWith("message") ? ASK : OK;
            case "press": return "enter".equals(a.optString("key")) && label.startsWith("message") ? ASK : OK;
            default: return OK;
        }
    }

    public static boolean needsApproval(int level, boolean autoMode) { return level == ALWAYS_ASK || (level == ASK && !autoMode); }
}
