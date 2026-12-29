package com.noam.qwen4;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.HashSet;
import java.util.Set;

/** Small durable task-state operations shared by the Android host and plain Java tests. */
public final class TaskJournal {
    private TaskJournal() {}

    public static void update(JSONObject chat, String status, String phase, int step, long now) throws JSONException {
        if (chat == null) return;
        JSONObject task = chat.optJSONObject("task");
        if (task == null) return;
        task.put("status", status).put("phase", phase).put("updatedAt", now);
        if (step >= 0) task.put("step", step);
    }

    /** Mark a persisted live task interrupted and restore any tool result missing at process death. */
    public static boolean interrupt(JSONObject chat, long now) throws JSONException {
        JSONObject task = chat == null ? null : chat.optJSONObject("task");
        if (task == null || !"running".equals(task.optString("status"))) return false;
        task.put("status", "interrupted").put("phase", "interrupted").put("updatedAt", now);
        repair(chat.getJSONArray("msgs"));
        return true;
    }

    /** Complete the last assistant tool batch so the saved conversation is valid for the next model turn. */
    public static void repair(JSONArray messages) throws JSONException {
        for (int i = messages.length() - 1; i >= 0; i--) {
            JSONObject assistant = messages.getJSONObject(i);
            if (!"assistant".equals(assistant.optString("role"))) continue;
            JSONArray calls = assistant.optJSONArray("tool_calls");
            if (calls == null) continue;
            Set<String> results = new HashSet<>();
            for (int j = i + 1; j < messages.length(); j++) {
                JSONObject message = messages.optJSONObject(j);
                if (message != null && "tool".equals(message.optString("role"))) results.add(message.optString("tool_call_id"));
            }
            for (int k = 0; k < calls.length(); k++) {
                String id = calls.getJSONObject(k).optString("id");
                if (!results.contains(id)) messages.put(new JSONObject().put("role", "tool").put("tool_call_id", id)
                    .put("content", "The app stopped while this tool was running. Its action may or may not have completed. Verify the current state before trying it again."));
            }
            return;
        }
    }
}
