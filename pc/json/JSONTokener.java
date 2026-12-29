package org.json;
public class JSONTokener { private final String s; public JSONTokener(String s) { this.s = s; } public Object nextValue() { return new Reader0(s).all(); } }
