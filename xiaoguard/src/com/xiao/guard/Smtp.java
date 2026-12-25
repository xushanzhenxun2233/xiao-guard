package com.xiao.guard;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Base64;
import java.util.Date;
import java.util.Locale;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public class Smtp {
    public static void send(String user, String pass, String to, String subject, String body) throws IOException {
        SSLSocket sock = (SSLSocket) SSLSocketFactory.getDefault().createSocket("smtp.qq.com", 465);
        sock.setSoTimeout(25000);
        BufferedReader br = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.ISO_8859_1));
        BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(sock.getOutputStream(), StandardCharsets.ISO_8859_1));
        try {
            expect(br, 220);
            send(bw, "EHLO xiaoguard");
            expect(br, 250);
            send(bw, "AUTH LOGIN");
            expect(br, 334);
            send(bw, b64(user));
            expect(br, 334);
            send(bw, b64(pass));
            expect(br, 235);
            send(bw, "MAIL FROM:<" + user + ">");
            expect(br, 250);
            send(bw, "RCPT TO:<" + to + ">");
            expect(br, 250);
            send(bw, "DATA");
            expect(br, 354);
            bw.write(buildMessage(user, to, subject, body));
            bw.write("\r\n.\r\n");
            bw.flush();
            expect(br, 250);
            send(bw, "QUIT");
        } finally {
            try {
                sock.close();
            } catch (Exception ignored) {
            }
        }
    }

    public static void sendAttachment(String user, String pass, String to, String subject,
                                      String body, byte[] data, String filename) throws IOException {
        sendAttachment(user, pass, to, subject, body, data, filename, "image/png");
    }

    public static void sendAttachment(String user, String pass, String to, String subject,
                                      String body, byte[] data, String filename, String mime) throws IOException {
        if (data == null || data.length == 0) throw new IOException("附件为空");
        SSLSocket sock = (SSLSocket) SSLSocketFactory.getDefault().createSocket("smtp.qq.com", 465);
        sock.setSoTimeout(120000);
        BufferedReader br = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.ISO_8859_1));
        BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(sock.getOutputStream(), StandardCharsets.ISO_8859_1));
        try {
            expect(br, 220);
            send(bw, "EHLO xiaoguard");
            expect(br, 250);
            send(bw, "AUTH LOGIN");
            expect(br, 334);
            send(bw, b64(user));
            expect(br, 334);
            send(bw, b64(pass));
            expect(br, 235);
            send(bw, "MAIL FROM:<" + user + ">");
            expect(br, 250);
            send(bw, "RCPT TO:<" + to + ">");
            expect(br, 250);
            send(bw, "DATA");
            expect(br, 354);
            bw.write(buildAttachmentMessage(user, to, subject, body, data, filename, mime));
            bw.write("\r\n.\r\n");
            bw.flush();
            expect(br, 250);
            send(bw, "QUIT");
        } finally {
            try {
                sock.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static String buildAttachmentMessage(String from, String to, String subject, String body,
                                                 byte[] data, String filename, String mime) {
        String date = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).format(new Date());
        String b64body = mimeB64(body.getBytes(StandardCharsets.UTF_8));
        String b64file = mimeB64(data);
        String encodedName = "=?UTF-8?B?" + b64(filename) + "?=";
        String boundary = "----=_XiaoGuardBoundary_12345";
        return "From: =?UTF-8?B?" + b64("魈守护") + "?= <" + from + ">\r\n" +
                "To: <" + to + ">\r\n" +
                "Subject: =?UTF-8?B?" + b64(subject) + "?=\r\n" +
                "Date: " + date + "\r\n" +
                "MIME-Version: 1.0\r\n" +
                "Content-Type: multipart/mixed; boundary=\"" + boundary + "\"\r\n" +
                "\r\n" +
                "--" + boundary + "\r\n" +
                "Content-Type: text/plain; charset=UTF-8\r\n" +
                "Content-Transfer-Encoding: base64\r\n" +
                "\r\n" + b64body + "\r\n" +
                "--" + boundary + "\r\n" +
                "Content-Type: " + mime + "; name=\"" + encodedName + "\"\r\n" +
                "Content-Transfer-Encoding: base64\r\n" +
                "Content-Disposition: attachment; filename=\"" + encodedName + "\"\r\n" +
                "\r\n" + b64file + "\r\n" +
                "--" + boundary + "--";
    }

    private static String mimeB64(byte[] raw) {
        return Base64.getMimeEncoder(76, "\r\n".getBytes(StandardCharsets.ISO_8859_1))
                .encodeToString(raw);
    }

    private static String buildMessage(String from, String to, String subject, String body) {
        String date = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).format(new Date());
        String b64body = Base64.getMimeEncoder(76, "\r\n".getBytes(StandardCharsets.ISO_8859_1))
                .encodeToString(body.getBytes(StandardCharsets.UTF_8));
        return "From: =?UTF-8?B?" + b64("魈守护") + "?= <" + from + ">\r\n" +
                "To: <" + to + ">\r\n" +
                "Subject: =?UTF-8?B?" + b64(subject) + "?=\r\n" +
                "Date: " + date + "\r\n" +
                "MIME-Version: 1.0\r\n" +
                "Content-Type: text/plain; charset=UTF-8\r\n" +
                "Content-Transfer-Encoding: base64\r\n" +
                "\r\n" + b64body;
    }

    private static void send(BufferedWriter bw, String s) throws IOException {
        bw.write(s);
        bw.write("\r\n");
        bw.flush();
    }

    private static String b64(String s) {
        return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static void expect(BufferedReader br, int code) throws IOException {
        while (true) {
            String line = br.readLine();
            if (line == null) throw new IOException("SMTP 连接断开");
            if (line.length() >= 3) {
                int c;
                try {
                    c = Integer.parseInt(line.substring(0, 3));
                } catch (Exception e) {
                    continue;
                }
                boolean last = line.length() == 3 || line.charAt(3) != '-';
                if (last) {
                    if (c != code) throw new IOException("SMTP 错误(" + code + "): " + line);
                    return;
                }
            }
        }
    }
}
