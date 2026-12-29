package com.noam.qwen4;
public class Dump { public static void main(String[] a) throws Exception { Specs.lite = true; System.out.println(new org.json.JSONObject().put("system", Specs.system() + "\n<cwd>phone</cwd>\nPhone: samsung SM-S942B, language he, time zone Asia/Jerusalem\n").put("tools", Specs.tools(false))); } }
