package org.json;
import java.util.*;
/** The part of org.json that Android has and a computer does not, with the same behavior. */
public class JSONArray implements Iterable<Object> {
    final ArrayList<Object> l = new ArrayList<>();
    public JSONArray() {}
    public JSONArray(Collection<?> c) { if (c != null) for (Object o : c) l.add(JSONObject.wrap(o)); }
    public JSONArray(String s) { Object o = new Reader0(s).all(); if (!(o instanceof JSONArray)) throw new JSONException("not an array: " + Reader0.cut(s)); l.addAll(((JSONArray) o).l); }
    public int length() { return l.size(); }
    public JSONArray put(Object v) { l.add(v == null ? JSONObject.NULL : v); return this; }
    public JSONArray put(int v) { l.add(v); return this; } public JSONArray put(long v) { l.add(v); return this; } public JSONArray put(double v) { l.add(v); return this; } public JSONArray put(boolean v) { l.add(v); return this; }
    public JSONArray put(int i, Object v) { while (l.size() <= i) l.add(JSONObject.NULL); l.set(i, v == null ? JSONObject.NULL : v); return this; }
    public Object remove(int i) { return i < 0 || i >= l.size() ? null : l.remove(i); }
    public Object opt(int i) { return i < 0 || i >= l.size() ? null : l.get(i); }
    public Object get(int i) { Object o = opt(i); if (o == null) throw new JSONException("no item " + i + " of " + l.size()); return o; }
    public boolean isNull(int i) { Object o = opt(i); return o == null || o == JSONObject.NULL; }
    public JSONObject optJSONObject(int i) { Object o = opt(i); return o instanceof JSONObject ? (JSONObject) o : null; }
    public JSONArray optJSONArray(int i) { Object o = opt(i); return o instanceof JSONArray ? (JSONArray) o : null; }
    public JSONObject getJSONObject(int i) { JSONObject o = optJSONObject(i); if (o == null) throw new JSONException("item " + i + " is not an object"); return o; }
    public JSONArray getJSONArray(int i) { JSONArray o = optJSONArray(i); if (o == null) throw new JSONException("item " + i + " is not an array"); return o; }
    public String getString(int i) { return String.valueOf(get(i)); }
    public String optString(int i) { return optString(i, ""); } public String optString(int i, String d) { Object o = opt(i); return o == null ? d : String.valueOf(o); }
    public int getInt(int i) { return (int) JSONObject.num(get(i), "item " + i); } public int optInt(int i) { return optInt(i, 0); } public int optInt(int i, int d) { Double v = JSONObject.may(opt(i)); return v == null ? d : v.intValue(); }
    public long getLong(int i) { return JSONObject.whole(get(i), "item " + i); } public long optLong(int i) { Double v = JSONObject.may(opt(i)); return v == null ? 0 : JSONObject.whole(opt(i), ""); }
    public double getDouble(int i) { return JSONObject.num(get(i), "item " + i); } public double optDouble(int i) { return optDouble(i, Double.NaN); } public double optDouble(int i, double d) { Double v = JSONObject.may(opt(i)); return v == null ? d : v; }
    public boolean getBoolean(int i) { Boolean b = JSONObject.bool(get(i)); if (b == null) throw new JSONException("item " + i + " is not true or false"); return b; } public boolean optBoolean(int i) { Boolean b = JSONObject.bool(opt(i)); return b != null && b; }
    public Iterator<Object> iterator() { return l.iterator(); }
    public String join(String s) { StringBuilder b = new StringBuilder(); for (int i = 0; i < l.size(); i++) { if (i > 0) b.append(s); JSONObject.write(b, l.get(i)); } return b.toString(); }
    @Override public String toString() { StringBuilder b = new StringBuilder(); JSONObject.write(b, this); return b.toString(); } public String toString(int n) { return toString(); }
    @Override public boolean equals(Object o) { return o instanceof JSONArray && ((JSONArray) o).l.equals(l); } @Override public int hashCode() { return l.hashCode(); }
}
