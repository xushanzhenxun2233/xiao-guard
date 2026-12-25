package com.xiao.guard;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Mime {
    public static class Parsed {
        public String from = "";
        public String subject = "";
        public String text = "";
    }

    private static final Pattern ENCODED_WORD = Pattern.compile("=\\?([^?\\s]+)\\?([bBqQ])\\?([^?\\s]*)\\?=");

    public static Parsed parse(byte[] raw) {
        Parsed p = new Parsed();
        try {
            String s = new String(raw, StandardCharsets.ISO_8859_1);
            Map<String, String> h = headers(s);
            p.from = decodeHeader(h.get("from"));
            p.subject = decodeHeader(h.get("subject"));
            p.text = extractText(h, bodyBytes(s)).trim();
        } catch (Exception e) {
            p.text = "";
        }
        return p;
    }

    private static int headerEnd(String s) {
        int i = s.indexOf("\r\n\r\n");
        if (i >= 0) return i;
        i = s.indexOf("\n\n");
        return i;
    }

    private static String bodyString(String s) {
        int i = headerEnd(s);
        if (i < 0) return "";
        if (s.startsWith("\r\n\r\n", i)) return s.substring(i + 4);
        return s.substring(i + 2);
    }

    private static Map<String, String> headers(String s) {
        Map<String, String> map = new LinkedHashMap<String, String>();
        int i = headerEnd(s);
        String hs = i < 0 ? s : s.substring(0, i);
        hs = hs.replace("\r\n", "\n");
        String[] lines = hs.split("\n");
        String cur = null;
        StringBuilder val = new StringBuilder();
        for (String line : lines) {
            if (line.startsWith(" ") || line.startsWith("\t")) {
                if (cur != null) val.append(line.trim());
            } else {
                if (cur != null) map.put(cur, val.toString());
                int c = line.indexOf(':');
                if (c > 0) {
                    cur = line.substring(0, c).trim().toLowerCase(Locale.US);
                    val.setLength(0);
                    val.append(line.substring(c + 1).trim());
                } else {
                    cur = null;
                }
            }
        }
        if (cur != null) map.put(cur, val.toString());
        return map;
    }

    private static byte[] bodyBytes(String s) {
        return bodyString(s).getBytes(StandardCharsets.ISO_8859_1);
    }

    private static String extractText(Map<String, String> h, byte[] body) {
        String ct = h.get("content-type");
        if (ct == null) ct = "text/plain; charset=utf-8";
        String mime = ct.split(";")[0].trim().toLowerCase(Locale.US);
        String boundary = param(ct, "boundary");
        String charset = param(ct, "charset");
        String cte = h.get("content-transfer-encoding");
        cte = cte == null ? "" : cte.trim().toLowerCase(Locale.US);

        if (mime.startsWith("multipart/") && boundary != null) {
            String bs = new String(body, StandardCharsets.ISO_8859_1);
            String[] parts = bs.split("--" + Pattern.quote(boundary));
            String plain = "";
            String html = "";
            for (int i = 1; i < parts.length; i++) {
                String part = parts[i];
                if (part.startsWith("--")) break;
                if (part.startsWith("\r\n")) part = part.substring(2);
                else if (part.startsWith("\n")) part = part.substring(1);
                Map<String, String> ph = headers(part);
                String pm = ph.get("content-type");
                String pmime = pm == null ? "text/plain" : pm.split(";")[0].trim().toLowerCase(Locale.US);
                String pt = extractText(ph, bodyBytes(part));
                if (pmime.equals("text/plain") && !pt.trim().isEmpty()) plain = pt;
                else if (pmime.equals("text/html") && html.isEmpty()) html = pt;
            }
            if (!plain.trim().isEmpty()) return plain;
            return stripHtml(html);
        }

        byte[] data = body;
        if (cte.equals("base64")) {
            try {
                String b = new String(body, StandardCharsets.ISO_8859_1).replaceAll("\\s", "");
                data = Base64.getDecoder().decode(b);
            } catch (Exception e) {
                data = body;
            }
        } else if (cte.equals("quoted-printable")) {
            data = qp(body);
        }
        if (!mime.startsWith("text/")) return "";
        String text = decodeCharset(data, charset);
        if (mime.equals("text/html")) text = stripHtml(text);
        return text;
    }

    private static String decodeCharset(byte[] data, String charset) {
        if (charset != null) {
            String cs = charset.trim().replace("\"", "");
            try {
                return new String(data, Charset.forName(cs));
            } catch (Exception ignored) {
            }
        }
        return new String(data, StandardCharsets.UTF_8);
    }

    private static byte[] qp(byte[] in) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int i = 0;
        int n = in.length;
        while (i < n) {
            int c = in[i] & 0xff;
            if (c == '=') {
                if (i + 1 < n && in[i + 1] == '\n') { i += 2; continue; }
                if (i + 2 < n && in[i + 1] == '\r' && in[i + 2] == '\n') { i += 3; continue; }
                if (i + 2 < n) {
                    int hi = hex(in[i + 1]);
                    int lo = hex(in[i + 2]);
                    if (hi >= 0 && lo >= 0) {
                        out.write((hi << 4) | lo);
                        i += 3;
                        continue;
                    }
                }
                out.write(c);
                i++;
            } else {
                out.write(c);
                i++;
            }
        }
        return out.toByteArray();
    }

    private static int hex(int c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'A' && c <= 'F') return c - 'A' + 10;
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        return -1;
    }

    private static String decodeHeader(String s) {
        if (s == null) return "";
        Matcher m = ENCODED_WORD.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String cs = m.group(1);
            String enc = m.group(2).toUpperCase(Locale.US);
            String txt = m.group(3);
            String out;
            try {
                byte[] data;
                if (enc.equals("B")) {
                    data = Base64.getDecoder().decode(txt);
                } else {
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    for (int i = 0; i < txt.length(); i++) {
                        char c = txt.charAt(i);
                        if (c == '_') {
                            b.write(' ');
                        } else if (c == '=' && i + 2 < txt.length()) {
                            int hi = hex(txt.charAt(i + 1));
                            int lo = hex(txt.charAt(i + 2));
                            if (hi >= 0 && lo >= 0) {
                                b.write((hi << 4) | lo);
                                i += 2;
                            } else {
                                b.write((byte) c);
                            }
                        } else {
                            b.write((byte) c);
                        }
                    }
                    data = b.toByteArray();
                }
                out = decodeCharset(data, cs);
            } catch (Exception e) {
                out = m.group(0);
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(out));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String stripHtml(String s) {
        if (s == null) return "";
        String t = s.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", " ");
        t = t.replaceAll("(?s)<[^>]+>", " ");
        t = t.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'");
        return t.replaceAll("[ \\t]+", " ").replaceAll("\\n\\s*\\n+", "\n").trim();
    }

    private static String param(String header, String name) {
        if (header == null) return null;
        String[] seg = header.split(";");
        for (int i = 1; i < seg.length; i++) {
            String s = seg[i].trim();
            int e = s.indexOf('=');
            if (e > 0 && s.substring(0, e).trim().equalsIgnoreCase(name)) {
                String v = s.substring(e + 1).trim();
                if (v.startsWith("\"") && v.endsWith("\"") && v.length() >= 2) {
                    v = v.substring(1, v.length() - 1);
                }
                return v;
            }
        }
        return null;
    }
}
