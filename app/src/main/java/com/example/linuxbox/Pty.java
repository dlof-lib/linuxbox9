package com.example.linuxbox;

public final class Pty {
    static { System.loadLibrary("pty"); }
    private Pty() {}
    /** returns {fd, pid} */
    public static native int[] start(String cmd, String[] argv, String[] env);
    public static native int read(int fd, byte[] buf);
    public static native int write(int fd, byte[] data);
    public static native void close(int fd, int pid);
}
