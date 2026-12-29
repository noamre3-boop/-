package org.json;
import java.util.*;
public class JSONObject {
    public static final Object NULL = new Object() { @Override public String toString() { return "null"; } @Override public boolean equals(Object o) { return o == null || o == this; } @Override public int hashCode() { return 0; } };
    final LinkedHashMap<String, Object> m = new LinkedHashMap<>();
    public JSONObject() {}
    public JSONObject(Map<?, ?> c) { for (Map.Entry<?, ?> e : c.entrySet()) m.put(String.valueOf(e.getKey()), wrap(e.getValue())); }
    public JSONObject(String s) { Object o = new Reader0(s).all(); if (!(o instanceof JSONObject)) throw new JSONException("not an object: " + Reader0.cut(s)); m.putAll(((JSONObject) o).m); }
    public static Object wrap(Object o) { return o == null ? NULL : o instanceof Map ? new JSONObject((Map<?, ?>) o) : o instanceof Collection ? new JSONArray((Collection<?>) o) : o; }
    public JSONObject put(String k, Object v) { if (k == null) throw new JSONException("a name is missing"); if (v == null) m.remove(k); else m.put(k, v); return this; }
    public JSONObject put(String k, int v) { m.put(k, v); return this; } public JSONObject put(String k, long v) { m.put(k, v); return this; } public JSONObject put(String k, boolean v) { m.put(k, v); return this; }
    public JSONObject put(String k, double v) { if (Double.isNaN(v) || Double.isInfinite(v)) throw new JSONException("not a number: " + k); m.put(k, v); return this; }
    public Object remove(String k) { return m.remove(k); } public boolean has(String k) { return m.containsKey(k); } public boolean isNull(String k) { Object o = m.get(k); return o == null || o == NULL; }
    public int length() { return m.size(); } public Iterator<String> keys() { return m.keySet().iterator(); } public Set<String> keySet() { return m.keySet(); } public JSONArray names() { return m.isEmpty() ? null : new JSONArray(m.keySet()); }
    public Object opt(String k) { return m.get(k); } public Object get(String k) { Object o = m.get(k); if (o == null) throw new JSONException("No value for " + k); return o; }
    public JSONObject optJSONObject(String k) { Object o = m.get(k); return o instanceof JSONObject ? (JSONObject) o : null; } public JSONArray optJSONArray(String k) { Object o = m.get(k); return o instanceof JSONArray ? (JSONArray) o : null; }
    public JSONObject getJSONObject(String k) { Object o = get(k); if (o instanceof JSONObject) return (JSONObject) o; throw new JSONException(k + " is not an object"); } public JSONArray getJSONArray(String k) { Object o = get(k); if (o instanceof JSONArray) return (JSONArray) o; throw new JSONException(k + " is not an array"); }
    public String getString(String k) { return String.valueOf(get(k)); } public String optString(String k) { return optString(k, ""); } public String optString(String k, String d) { Object o = m.get(k); return o == null ? d : String.valueOf(o); }
    public int getInt(String k) { return (int) num(get(k), k); } public int optInt(String k) { return optInt(k, 0); } public int optInt(String k, int d) { Double v = may(m.get(k)); return v == null ? d : v.intValue(); }
    public long getLong(String k) { return whole(get(k), k); } public long optLong(String k) { return optLong(k, 0); } public long optLong(String k, long d) { return may(m.get(k)) == null ? d : whole(m.get(k), k); }
    public double getDouble(String k) { return num(get(k), k); } public double optDouble(String k) { return optDouble(k, Double.NaN); } public double optDouble(String k, double d) { Double v = may(m.get(k)); return v == null ? d : v; }
    public boolean getBoolean(String k) { Boolean b = bool(get(k)); if (b == null) throw new JSONException(k + " is not true or false"); return b; } public boolean optBoolean(String k) { return optBoolean(k, false); } public boolean optBoolean(String k, boolean d) { Boolean b = bool(m.get(k)); return b == null ? d : b; }
    static Boolean bool(Object o) { return o instanceof Boolean ? (Boolean) o : o instanceof String && ((String) o).equalsIgnoreCase("true") ? Boolean.TRUE : o instanceof String && ((String) o).equalsIgnoreCase("false") ? Boolean.FALSE : null; }
    static Double may(Object o) { if (o instanceof Number) return ((Number) o).doubleValue(); if (o instanceof String) try { return Double.valueOf(((String) o).trim()); } catch (NumberFormatException ignored) {} return null; }
    static double num(Object o, String k) { Double v = may(o); if (v == null) throw new JSONException(k + " is not a number"); return v; }
    static long whole(Object o, String k) { return o instanceof Long || o instanceof Integer ? ((Number) o).longValue() : (long) num(o, k); }
    public static String quote(String s) { StringBuilder b = new StringBuilder(); str(b, s == null ? "" : s); return b.toString(); }
    private static void str(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); switch (c) { case '"': case '\\': b.append('\\').append(c); break; case '\n': b.append("\\n"); break; case '\r': b.append("\\r"); break; case '\t': b.append("\\t"); break; case '\b': b.append("\\b"); break; case '\f': b.append("\\f"); break; case '/': if (i > 0 && s.charAt(i - 1) == '<') b.append('\\'); b.append(c); break; default: if (c < 32 || c == 0x2028 || c == 0x2029) b.append(String.format("\\u%04x", (int) c)); else b.append(c); } }
        b.append('"');
    }
    static void write(StringBuilder b, Object o) {
        if (o == null || o == NULL) b.append("null");
        else if (o instanceof JSONObject) { b.append('{'); boolean f = true; for (Map.Entry<String, Object> e : ((JSONObject) o).m.entrySet()) { if (!f) b.append(','); f = false; str(b, e.getKey()); b.append(':'); write(b, e.getValue()); } b.append('}'); }
        else if (o instanceof JSONArray) { b.append('['); boolean f = true; for (Object v : ((JSONArray) o).l) { if (!f) b.append(','); f = false; write(b, v); } b.append(']'); }
        else if (o instanceof Double || o instanceof Float) { double d = ((Number) o).doubleValue(); if (d == Math.rint(d) && Math.abs(d) < 1e15) b.append((long) d); else b.append(d); }
        else if (o instanceof Number || o instanceof Boolean) b.append(o);
        else if (o instanceof Map || o instanceof Collection) write(b, wrap(o));
        else str(b, String.valueOf(o));
    }
    @Override public String toString() { StringBuilder b = new StringBuilder(); write(b, this); return b.toString(); } public String toString(int n) { return toString(); }
    @Override public boolean equals(Object o) { return o instanceof JSONObject && ((JSONObject) o).m.equals(m); } @Override public int hashCode() { return m.hashCode(); }
}
