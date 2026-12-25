package com.xiao.guard;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public class Imap {
    public static class Mail {
        public String uid = "";
        public String from = "";
        public String subject = "";
        public String text = "";
    }

    private static final Pattern LITERAL = Pattern.compile("\\{(\\d+)\\}$");

    private final String user;
    private final String pass;
    private SSLSocket sock;
    private InputStream in;
    private OutputStream out;
    private int seq = 0;

    public Imap(String user, String pass) {
        this.user = user;
        this.pass = pass;
    }

    public void connect() throws IOException {
        SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
        sock = (SSLSocket) f.createSocket("imap.qq.com", 993);
        sock.setSoTimeout(25000);
        in = new BufferedInputStream(sock.getInputStream());
        out = sock.getOutputStream();
        String greet = readLine();
        if (greet == null || !greet.startsWith("* OK")) {
            throw new IOException("IMAP 握手失败: " + greet);
        }
        Resp r = cmd("LOGIN " + q(user) + " " + q(pass));
        if (!r.ok) throw new IOException("IMAP 登录失败: " + firstLine(r.text));
        r = cmd("SELECT \"INBOX\"");
        if (!r.ok) throw new IOException("打开收件箱失败: " + firstLine(r.text));
    }

    public void close() {
        try {
            if (sock != null) {
                cmd("LOGOUT");
                sock.close();
            }
        } catch (Exception ignored) {
        }
        sock = null;
    }

    public List<String> unseenUids() throws IOException {
        Resp r = cmd("UID SEARCH UNSEEN");
        if (!r.ok) throw new IOException("搜索未读失败: " + firstLine(r.text));
        List<String> uids = new ArrayList<String>();
        for (String line : r.text.split("\n")) {
            if (line.startsWith("* SEARCH")) {
                String rest = line.substring(8).trim();
                if (rest.isEmpty()) continue;
                for (String s : rest.split("\\s+")) {
                    if (s.matches("\\d+")) uids.add(s);
                }
            }
        }
        return uids;
    }

    public Mail fetch(String uid) throws IOException {
        Resp fr = cmd("UID FETCH " + uid + " (BODY.PEEK[])");
        if (!fr.ok || fr.literals.isEmpty()) return null;
        byte[] raw = fr.literals.get(0);
        Mime.Parsed m = Mime.parse(raw);
        Mail mail = new Mail();
        mail.uid = uid;
        mail.from = m.from;
        mail.subject = m.subject;
        mail.text = m.text;
        return mail;
    }

    public void markSeen(String uid) {
        try {
            cmd("UID STORE " + uid + " +FLAGS (\\Seen)");
        } catch (Exception ignored) {
        }
    }

    private static class Resp {
        boolean ok;
        String text = "";
        List<byte[]> literals = new ArrayList<byte[]>();
    }

    private Resp cmd(String command) throws IOException {
        seq++;
        String tag = "A" + seq;
        out.write((tag + " " + command + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
        Resp resp = new Resp();
        StringBuilder sb = new StringBuilder();
        while (true) {
            String line = readLine();
            if (line == null) throw new IOException("IMAP 连接断开");
            sb.append(line).append("\n");
            Matcher m = LITERAL.matcher(line);
            if (m.find()) {
                int n = Integer.parseInt(m.group(1));
                resp.literals.add(readFully(n));
                continue;
            }
            if (line.startsWith(tag + " ")) {
                resp.ok = line.startsWith(tag + " OK");
                break;
            }
        }
        resp.text = sb.toString();
        return resp;
    }

    private String readLine() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        boolean any = false;
        while ((c = in.read()) != -1) {
            any = true;
            if (c == '\n') break;
            if (c != '\r') b.write(c);
        }
        if (!any) return null;
        return new String(b.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    private byte[] readFully(int n) throws IOException {
        byte[] data = new byte[n];
        int off = 0;
        while (off < n) {
            int k = in.read(data, off, n - off);
            if (k < 0) throw new IOException("IMAP 数据不完整");
            off += k;
        }
        return data;
    }

    private static String q(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static String firstLine(String s) {
        if (s == null) return "";
        int i = s.indexOf('\n');
        return i < 0 ? s : s.substring(0, i);
    }
}
