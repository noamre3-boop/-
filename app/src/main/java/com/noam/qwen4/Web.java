package com.noam.qwen4;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.GZIPInputStream;

/** Web search and page reading without an API key. */
public class Web {
    static final String UA = "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36";

    public static String readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while (b.size() < max && (n = in.read(buf)) > 0) b.write(buf, 0, Math.min(n, max - b.size()));
        return b.toString("UTF-8");
    }

    static void guard(URL u) throws IOException {
        String p = u.getProtocol();
        if (!p.equals("http") && !p.equals("https")) throw new IOException("only http/https");
        for (InetAddress a : InetAddress.getAllByName(u.getHost()))
            if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress())
                throw new IOException("local network addresses are blocked");
    }

    static String[] get(String url, String form) throws IOException {
        URL u = new URL(url);
        for (int hop = 0; hop < 6; hop++) {
            guard(u);
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", u.getHost().endsWith("wikipedia.org") ? "Qiu/1.0 (https://github.com/noamre3-boop/-)" : UA); // Wikipedia asks apps to say who they are
            c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.5");
            c.setRequestProperty("Accept-Language", "he,en;q=0.8");
            c.setRequestProperty("Accept-Encoding", "gzip");
            if (form != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                c.getOutputStream().write(form.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                u = new URL(u, c.getHeaderField("Location"));
                form = null;
                c.disconnect();
                continue;
            }
            if (code >= 400) { c.disconnect(); throw new IOException("HTTP " + code); }
            InputStream in = c.getInputStream();
            if ("gzip".equalsIgnoreCase(c.getContentEncoding())) in = new GZIPInputStream(in);
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while (b.size() < 3_000_000 && (n = in.read(buf)) > 0) b.write(buf, 0, n);
            c.disconnect();
            String type = String.valueOf(c.getContentType());
            Matcher m = Pattern.compile("charset=\"?([\\w-]+)", Pattern.CASE_INSENSITIVE).matcher(type);
            String cs = m.find() ? m.group(1) : null;
            if (cs == null) {
                Matcher h = Pattern.compile("<meta[^>]+charset=[\"']?([\\w-]+)", Pattern.CASE_INSENSITIVE)
                    .matcher(new String(b.toByteArray(), 0, Math.min(b.size(), 3000), StandardCharsets.ISO_8859_1));
                cs = h.find() ? h.group(1) : "UTF-8";
            }
            Charset set;
            try { set = Charset.forName(cs); } catch (Exception e) { set = StandardCharsets.UTF_8; }
            return new String[]{u.toString(), type, new String(b.toByteArray(), set)};
        }
        throw new IOException("too many redirects");
    }

    /** [{title,url,snippet}] */
    public static JSONArray search(String q) throws Exception {
        Exception last = null;
        JSONArray r;
        try { r = ddg(q); if (r.length() > 0) return r; } catch (Exception e) { last = e; }
        try { r = bing(q); if (r.length() > 0) return r; } catch (Exception e) { last = e; }
        try { r = mojeek(q); if (r.length() > 0) return r; } catch (Exception e) { last = e; }
        try { r = exa(q); if (r.length() > 0) return r; } catch (Exception e) { last = e; }
        if (last != null) throw last;
        return new JSONArray();
    }

    static JSONArray ddg(String q) throws Exception {
        String h = get("https://html.duckduckgo.com/html/", "q=" + enc(q) + "&kl=")[2];
        JSONArray out = new JSONArray();
        Matcher m = Pattern.compile("<a[^>]+class=\"result__a\"[^>]+href=\"([^\"]+)\"[^>]*>(.*?)</a>", Pattern.DOTALL).matcher(h);
        while (m.find() && out.length() < 7) {
            String url = unescape(m.group(1));
            if (url.contains("uddg=")) url = URLDecoder.decode(url.replaceAll("^.*?uddg=([^&]+).*$", "$1"), "UTF-8");
            if (url.contains("duckduckgo.com/y.js")) continue; // ads
            String rest = h.substring(m.end(), Math.min(h.length(), m.end() + 4000));
            int next = rest.indexOf("result__a\"");
            if (next > 0) rest = rest.substring(0, next);
            Matcher s = Pattern.compile("class=\"result__snippet\"[^>]*>(.*?)</a>", Pattern.DOTALL).matcher(rest);
            out.put(new JSONObject().put("title", strip(m.group(2))).put("url", url).put("snippet", s.find() ? cut(strip(s.group(1)), 260) : ""));
        }
        return out;
    }

    static JSONArray mojeek(String q) throws Exception {
        String h = get("https://www.mojeek.com/search?q=" + enc(q), null)[2];
        JSONArray out = new JSONArray();
        Matcher m = Pattern.compile("<h2><a[^>]+href=\"(https?://[^\"]+)\"[^>]*>(.*?)</a></h2>(.*?)</li>", Pattern.DOTALL).matcher(h);
        while (m.find() && out.length() < 7) {
            Matcher p = Pattern.compile("<p class=\"s\">(.*?)</p>", Pattern.DOTALL).matcher(m.group(3));
            out.put(new JSONObject().put("title", strip(m.group(2))).put("url", unescape(m.group(1))).put("snippet", p.find() ? cut(strip(p.group(1)), 260) : ""));
        }
        return out;
    }

    static JSONArray bing(String q) throws Exception {
        String h = get("https://www.bing.com/search?q=" + enc(q), null)[2];
        JSONArray out = new JSONArray();
        Matcher m = Pattern.compile("<li class=\"b_algo\".*?<h2[^>]*>\\s*<a[^>]+href=\"([^\"]+)\"[^>]*>(.*?)</a>(.*?)</li>", Pattern.DOTALL).matcher(h);
        while (m.find() && out.length() < 7) {
            String url = unescape(m.group(1));
            Matcher k = Pattern.compile("[?&]u=a1([^&]+)").matcher(url);
            if (url.contains("/aclk?")) continue; // ads
            if (url.contains("bing.com/ck/") && k.find())
                try { url = new String(Base64.getUrlDecoder().decode(k.group(1)), StandardCharsets.UTF_8); } catch (Exception ignored) {}
            Matcher p = Pattern.compile("<p[^>]*>(.*?)</p>", Pattern.DOTALL).matcher(m.group(3));
            out.put(new JSONObject().put("title", strip(m.group(2))).put("url", url).put("snippet", p.find() ? cut(strip(p.group(1)), 260) : ""));
        }
        return out;
    }

    /** Exa's open search service, when the usual engines refuse to answer. */
    static JSONArray exa(String q) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://mcp.exa.ai/mcp").openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(10000); c.setReadTimeout(25000);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "application/json, text/event-stream");
        c.getOutputStream().write(new JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", "tools/call").put("params", new JSONObject().put("name", "web_search_exa")
            .put("arguments", new JSONObject().put("query", q).put("numResults", 6))).toString().getBytes(StandardCharsets.UTF_8));
        if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
        String b = readAll(c.getInputStream(), 2_000_000);
        c.disconnect();
        int d = b.indexOf("data:");
        JSONObject res = new JSONObject(d >= 0 && !b.trim().startsWith("{") ? b.substring(d + 5) : b).getJSONObject("result");
        String t = res.getJSONArray("content").getJSONObject(0).optString("text");
        JSONArray out = new JSONArray();
        for (String part : t.split("(?m)^(?=Title: )")) {
            Matcher ti = Pattern.compile("(?m)^Title: (.*)$").matcher(part), u = Pattern.compile("(?m)^URL: (\\S+)").matcher(part);
            if (!ti.find() || !u.find()) continue;
            String body = part.substring(Math.max(ti.end(), u.end())).replaceAll("(?m)^(Published( Date)?|Author|Highlights|Text|Summary|Content):", " ").replaceAll("\\s+", " ").trim();
            out.put(new JSONObject().put("title", ti.group(1).trim()).put("url", u.group(1)).put("snippet", cut(body, 420)));
            if (out.length() >= 6) break;
        }
        return out;
    }

    /** {url,title,text} */
    /** Told about every page that is opened, so the user can see where it goes. */
    public static volatile java.util.function.Consumer<String> onVisit;
    static void visit(String url) { java.util.function.Consumer<String> v = onVisit; if (v != null) try { v.accept(url); } catch (Exception ignored) {} }
    public static JSONObject read(String url) throws Exception {
        if (!url.matches("(?i)^https?://.*")) url = "https://" + url;
        visit(url);
        String[] r = get(url, null);
        String b = r[2];
        if (!r[1].contains("html") && !b.trim().toLowerCase().startsWith("<!doctype") && !b.trim().startsWith("<html")) {
            if (r[1].contains("pdf") || r[1].contains("image/") || r[1].contains("octet")) throw new IOException("not a text page: " + r[1]);
            return new JSONObject().put("url", r[0]).put("title", "").put("text", b);
        }
        Matcher t = Pattern.compile("<title[^>]*>(.*?)</title>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(b);
        return new JSONObject().put("url", r[0]).put("title", t.find() ? strip(t.group(1)) : "").put("text", text(b));
    }

    static String text(String h) {
        h = h.replaceAll("(?is)<(script|style|noscript|svg|head|nav|footer|iframe|template|form|aside)\\b.*?</\\1>", " ");
        h = h.replaceAll("(?s)<!--.*?-->", " ");
        Matcher main = Pattern.compile("(?is)<(article|main)\\b[^>]*>(.*)</\\1>").matcher(h);
        if (main.find() && strip(main.group(2)).length() > 600) h = main.group(2);
        h = h.replaceAll("(?i)<h[1-6][^>]*>", "\n\n# ").replaceAll("(?i)<li[^>]*>", "\n- ")
             .replaceAll("(?i)<(br|/p|/div|/tr|/h[1-6]|/section|/ul|/ol|/table)[^>]*>", "\n").replaceAll("(?i)</t[dh]>", " | ");
        h = unescape(h.replaceAll("<[^>]+>", " "));
        return h.replaceAll("[ \\t\\x0B\\f\\r\\u00a0]+", " ").replaceAll(" ?\\n ?", "\n").replaceAll("\\n{3,}", "\n\n").trim();
    }

    static String strip(String h) { return unescape(h.replaceAll("<[^>]+>", "")).replaceAll("\\s+", " ").trim(); }

    static String unescape(String s) {
        if (s.indexOf('&') < 0) return s;
        Matcher m = Pattern.compile("&(#x?[0-9a-fA-F]+|\\w+);").matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String e = m.group(1), r = m.group();
            try {
                if (e.startsWith("#x") || e.startsWith("#X")) r = new String(Character.toChars(Integer.parseInt(e.substring(2), 16)));
                else if (e.startsWith("#")) r = new String(Character.toChars(Integer.parseInt(e.substring(1))));
                else switch (e) {
                    case "amp": r = "&"; break; case "lt": r = "<"; break; case "gt": r = ">"; break;
                    case "quot": r = "\""; break; case "apos": r = "'"; break; case "nbsp": r = " "; break;
                    case "ndash": case "mdash": r = "-"; break; case "hellip": r = "..."; break;
                    case "rlm": case "lrm": r = ""; break;
                }
            } catch (Exception ignored) {}
            m.appendReplacement(b, Matcher.quoteReplacement(r));
        }
        return m.appendTail(b).toString();
    }

    static String enc(String s) throws UnsupportedEncodingException { return URLEncoder.encode(s, "UTF-8"); }
    static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n) + "…"; }
}
