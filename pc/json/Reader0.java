package org.json;
/** Reads JSON text. */
final class Reader0 {
    private final String s; private int i;
    Reader0(String s) { if (s == null) throw new JSONException("nothing to read"); this.s = s.startsWith("\ufeff") ? s.substring(1) : s; }
    static String cut(String s) { return s.length() > 60 ? s.substring(0, 60) : s; }
    private JSONException bad(String w) { return new JSONException(w + " at character " + i + " of " + cut(s)); }
    private void skip() { while (i < s.length() && s.charAt(i) <= ' ') i++; }
    private char next() { skip(); if (i >= s.length()) throw bad("End of input"); return s.charAt(i); }
    Object all() { return value(0); }
    private Object value(int deep) {
        if (deep > 200) throw bad("too deep"); char c = next();
        if (c == '{') { i++; JSONObject o = new JSONObject(); if (next() == '}') { i++; return o; } while (true) { if (next() != '"') throw bad("Expected a name"); String k = str(); if (next() != ':') throw bad("Expected ':'"); i++; o.m.put(k, value(deep + 1)); c = next(); i++; if (c == '}') return o; if (c != ',') throw bad("Expected ',' or '}'"); } }
        if (c == '[') { i++; JSONArray a = new JSONArray(); if (next() == ']') { i++; return a; } while (true) { a.l.add(value(deep + 1)); c = next(); i++; if (c == ']') return a; if (c != ',') throw bad("Expected ',' or ']'"); } }
        if (c == '"') return str();
        int b = i; while (i < s.length() && ",]}: \n\r\t".indexOf(s.charAt(i)) < 0) i++; String w = s.substring(b, i);
        if (w.equals("null")) return JSONObject.NULL; if (w.equals("true")) return true; if (w.equals("false")) return false;
        try { if (w.matches("-?\\d{1,9}")) return Integer.valueOf(w); if (w.matches("-?\\d{1,18}")) return Long.valueOf(w); if (w.matches("-?\\d.*")) return Double.valueOf(w); } catch (NumberFormatException ignored) {}
        i = b; throw bad("Unexpected " + cut(w));
    }
    private String str() {
        StringBuilder b = new StringBuilder(); i++;
        while (true) { if (i >= s.length()) throw bad("Unterminated string"); char c = s.charAt(i++); if (c == '"') return b.toString(); if (c != '\\') { b.append(c); continue; }
            if (i >= s.length()) throw bad("Unterminated escape"); c = s.charAt(i++);
            switch (c) { case 'n': b.append('\n'); break; case 't': b.append('\t'); break; case 'r': b.append('\r'); break; case 'b': b.append('\b'); break; case 'f': b.append('\f'); break; case 'u': if (i + 4 > s.length()) throw bad("Unterminated escape"); try { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); } catch (NumberFormatException e) { throw bad("Invalid escape"); } i += 4; break; default: b.append(c); } }
    }
}
