package com.xiao.guard;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

public class Root {
    public static class Result {
        public int code = -1;
        public String out = "";

        public boolean ok() { return code == 0; }
    }

    public static Result exec(String cmd) {
        Result r = new Result();
        Process p = null;
        try {
            p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            final Process fp = p;
            final ByteArrayOutputStream bos = new ByteArrayOutputStream();
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    try (InputStream in = fp.getInputStream()) {
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            if (bos.size() < 1024 * 1024) bos.write(buf, 0, n);
                        }
                    } catch (Exception ignored) {
                    }
                }
            });
            t.setDaemon(true);
            t.start();
            boolean done = p.waitFor(45, TimeUnit.SECONDS);
            if (!done) {
                p.destroyForcibly();
                r.code = -2;
            } else {
                r.code = p.exitValue();
            }
            t.join(2000);
            r.out = bos.toString("UTF-8");
        } catch (Exception e) {
            r.code = -3;
            r.out = String.valueOf(e.getMessage());
        } finally {
            if (p != null) p.destroy();
        }
        return r;
    }

    public static boolean available() {
        Result r = exec("id");
        return r.out != null && r.out.contains("uid=0");
    }
}
