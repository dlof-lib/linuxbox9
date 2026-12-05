package com.example.linuxbox;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.SecureRandom;

/** سطح المكتب: عملية proot واحدة تشغّل Xvnc وتنفذ الأوامر من طابور */
public final class Desktop {
    private static Process process;
    private Desktop() {}

    public static synchronized String password(Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences("vnc", 0);
        String s = p.getString("pw", null);
        if (s == null) {
            String abc = "abcdefghijkmnpqrstuvwxyz23456789";
            SecureRandom r = new SecureRandom();
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 8; i++) b.append(abc.charAt(r.nextInt(abc.length())));
            s = b.toString();
            p.edit().putString("pw", s).apply();
        }
        return s;
    }

    public static synchronized void start(Context c) throws Exception {
        Rootfs fs = new Rootfs(c);
        fs.prepare(x -> {});
        if (process != null && process.isAlive()) return;
        File bin = new File(fs.dir, "usr/local/bin");
        bin.mkdirs();
        try (InputStream in = c.getAssets().open("lb-desktop.sh")) {
            Files.copy(in, new File(bin, "lb-desktop").toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        File secret = new File(fs.dir, "root/.lb-pass");
        Files.write(secret.toPath(), password(c).getBytes(StandardCharsets.UTF_8));
        process = fs.process(log(c), "/bin/sh", "/usr/local/bin/lb-desktop", Prefs.desktop(c), Prefs.size(c));
        c.startForegroundService(new android.content.Intent(c, KeepAlive.class));
    }

    public static synchronized void stop(Context c) {
        c.stopService(new android.content.Intent(c, KeepAlive.class));
        if (process != null) {
            process.destroy();
            try { process.waitFor(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            process = null;
        }
    }

    public static File log(Context c) { return new File(c.getFilesDir(), "desktop.log"); }

    /** يضيف أمراً إلى الطابور ليظهر على سطح المكتب */
    public static void run(Context c, String command) throws Exception {
        File q = new File(new Rootfs(c).dir, "root/.lb-queue");
        q.mkdirs();
        File t = File.createTempFile("job", ".tmp", q);
        Files.write(t.toPath(), (command + "\n").getBytes(StandardCharsets.UTF_8));
        if (!t.renameTo(new File(q, t.getName().replace(".tmp", ".job"))))
            throw new IOException("queue failed");
        start(c);
    }

    public static String quote(String s) { return "'" + s.replace("'", "'\\''") + "'"; }
}
