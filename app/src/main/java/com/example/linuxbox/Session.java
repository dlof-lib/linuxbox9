package com.example.linuxbox;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/** جلسة واحدة تبقى حية ما دامت عملية التطبيق حية */
public class Session {
    private static final Pattern ANSI = Pattern.compile(
        "\u001B\\[[0-?]*[ -/]*[@-~]|\u001B\\][^\u0007]*\u0007|\u001B[()][A-Z0-9]|\u001B[=>]");
    private static final int MAX = 40000;

    private final StringBuilder screen = new StringBuilder();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private volatile int fd = -1;
    private volatile int pid;
    private volatile boolean stopped;

    public void stop() {
        stopped = true;
        listener = null;
        if (fd >= 0) android.os.Process.sendSignal(pid, 9);
    }
    private Runnable listener;

    public void setListener(Runnable r) { listener = r; }
    public synchronized String text() { return screen.toString(); }

    public void start(Context app) {
        new Thread(() -> {
            try {
                Rootfs fs = new Rootfs(app);
                fs.prepare(this::append);
                int[] p = fs.launch();
                pid = p[1];
                fd = p[0];
                if (stopped) android.os.Process.sendSignal(pid, 9);
                Reader in = new InputStreamReader(new InputStream() {
                    @Override public int read() { throw new UnsupportedOperationException(); }
                    @Override public int read(byte[] b, int off, int len) {
                        byte[] t = new byte[len];
                        int n = Pty.read(p[0], t);
                        if (n <= 0) return -1;
                        System.arraycopy(t, 0, b, off, n);
                        return n;
                    }
                }, StandardCharsets.UTF_8);
                char[] c = new char[4096];
                for (int n; (n = in.read(c)) != -1; ) append(new String(c, 0, n));
                fd = -1;
                writer.submit(() -> Pty.close(p[0], p[1]));
                append("\n[session ended]\n");
            } catch (Exception e) {
                append("\nError: " + e.getMessage() + "\n");
            }
        }).start();
    }

    public void send(String s) {
        writer.submit(() -> {
            if (fd >= 0) Pty.write(fd, s.getBytes(StandardCharsets.UTF_8));
        });
    }

    private synchronized void append(String s) {
        s = ANSI.matcher(s).replaceAll("").replace("\r\n", "\n");
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\b') {
                if (screen.length() > 0) screen.setLength(screen.length() - 1);
            } else if (ch == '\r') {
                screen.setLength(screen.lastIndexOf("\n") + 1);
            } else if (ch != 7) {
                screen.append(ch);
            }
        }
        if (screen.length() > MAX) screen.delete(0, screen.length() - MAX);
        ui.post(() -> { if (listener != null) listener.run(); });
    }
}
