package com.example.linuxbox;

import android.content.Context;
import android.os.Build;
import android.system.Os;
import java.io.*;
import java.net.URL;
import java.security.MessageDigest;
import java.util.function.Consumer;

/** تنزيل وتجهيز نظام Alpine Linux */
public class Rootfs {
    private static final String VERSION = "3.20.3";
    private final Context ctx;
    public final File dir, tmp, libs;
    public final boolean ubuntu;

    public Rootfs(Context c) {
        ctx = c;
        ubuntu = "ubuntu".equals(Prefs.distro(c));
        dir = new File(c.getFilesDir(), ubuntu ? "ubuntu" : "alpine");
        tmp = new File(c.getFilesDir(), "tmp");
        libs = new File(c.getFilesDir(), "libs");
    }

    private static String arch() {
        String abi = Build.SUPPORTED_ABIS[0];
        if (abi.startsWith("arm64")) return "aarch64";
        if (abi.startsWith("armeabi")) return "armv7";
        return "x86_64";
    }

    public void prepare(Consumer<String> log) throws Exception {
        synchronized (Rootfs.class) {
            prepareLocked(log);
            installRin();
        }
    }

    public File rinBinary() { return new File(dir, "usr/local/bin/rin"); }

    /** ينسخ مفسّر Rin الأصلي (إن بُني لهذه المعمارية) مرة لكل إصدار من التطبيق */
    private void installRin() throws Exception {
        long version = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).lastUpdateTime;
        File mark = new File(dir, ".rin-" + version);
        if (mark.exists() && rinBinary().exists()) return;
        try (InputStream in = ctx.getAssets().open("rin/" + arch() + "/rin")) {
            rinBinary().getParentFile().mkdirs();
            java.nio.file.Files.copy(in, rinBinary().toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (FileNotFoundException notBundled) {
            return;
        }
        if (!rinBinary().setExecutable(true, false)) throw new IOException("chmod rin failed");
        mark.createNewFile();
    }

    private void prepareLocked(Consumer<String> log) throws Exception {
        tmp.mkdirs();
        libs.mkdirs();
        // proot يطلب الاسم libtalloc.so.2 بينما أندرويد يفك فقط ملفات *.so
        File link = new File(libs, "libtalloc.so.2");
        link.delete();
        Os.symlink(ctx.getApplicationInfo().nativeLibraryDir + "/libtalloc.so", link.getPath());

        File done = new File(dir, ".installed");
        if (done.exists()) return;

        String name, base;
        if (ubuntu) {
            String a = arch().equals("aarch64") ? "arm64" : arch().equals("armv7") ? "armhf" : "amd64";
            name = "ubuntu-base-24.04.5-base-" + a + ".tar.gz";
            base = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/";
        } else {
            name = "alpine-minirootfs-" + VERSION + "-" + arch() + ".tar.gz";
            base = "https://dl-cdn.alpinelinux.org/alpine/v3.20/releases/" + arch() + "/";
        }
        File tar = new File(tmp, name);
        log.accept("Downloading " + name + " ...\n");
        download(base + name, tar);

        log.accept("Verifying SHA-256 ...\n");
        File sum = new File(tmp, name + ".sha256");
        download(base + (ubuntu ? "SHA256SUMS" : name + ".sha256"), sum);
        String expected;
        try (BufferedReader r = new BufferedReader(new FileReader(sum))) {
            String found = null;
            for (String l; (l = r.readLine()) != null; ) {
                String[] p = l.trim().split("\\s+");
                if (p.length == 2 && p[1].replace("*", "").equals(name)) found = p[0];
            }
            if (found == null) throw new IOException("no checksum for " + name);
            expected = found;
        }
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(tar)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) md.update(b, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte x : md.digest()) hex.append(String.format("%02x", x & 0xff));
        if (!hex.toString().equals(expected)) throw new IOException("checksum mismatch");

        log.accept("Extracting ...\n");
        dir.mkdirs();
        // فك الضغط عبر proot لتحويل الروابط الصلبة التي يمنعها أندرويد
        String nat = ctx.getApplicationInfo().nativeLibraryDir;
        ProcessBuilder pb = new ProcessBuilder(nat + "/libproot.so", "--link2symlink", "-0",
                "/system/bin/tar", "-xzf", tar.getPath(), "-C", dir.getPath()).redirectErrorStream(true);
        for (String e : environment()) {
            int q = e.indexOf('=');
            pb.environment().put(e.substring(0, q), e.substring(q + 1));
        }
        Process p = pb.start();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            for (String l; (l = r.readLine()) != null; ) log.accept(l + "\n");
        }
        if (p.waitFor() != 0) throw new IOException("tar failed");

        File resolv = new File(dir, "etc/resolv.conf");
        resolv.delete();
        try (FileWriter w = new FileWriter(resolv)) {
            w.write("nameserver 1.1.1.1\nnameserver 8.8.8.8\n");
        }
        if (ubuntu) {
            File conf = new File(dir, "etc/apt/apt.conf.d/99linuxbox");
            conf.getParentFile().mkdirs();
            try (FileWriter w = new FileWriter(conf)) { w.write("APT::Sandbox::User \"root\";\n"); }
        }
        tar.delete();
        sum.delete();
        done.createNewFile();
    }

    private static void download(String url, File out) throws IOException {
        java.net.URLConnection c = new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        try (InputStream in = c.getInputStream(); OutputStream os = new FileOutputStream(out)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) os.write(b, 0, n);
        }
    }

    private String[] command(String... tail) throws IOException {
        String nat = ctx.getApplicationInfo().nativeLibraryDir;
        String proot = nat + "/libproot.so";
        if (!new File(proot).exists())
            throw new IOException("libproot.so missing: run scripts/fetch-proot.sh before building");
        java.util.List<String> a = new java.util.ArrayList<>(java.util.Arrays.asList(
            proot, "--link2symlink", "--kill-on-exit", "-0", "-r", dir.getPath(),
            "-b", "/dev", "-b", "/proc", "-b", "/sys", "-w", "/root",
            "/usr/bin/env", "-i", "HOME=/root", "TERM=dumb", "LANG=C.UTF-8",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"));
        a.addAll(java.util.Arrays.asList(tail));
        return a.toArray(new String[0]);
    }

    private String[] environment() {
        String nat = ctx.getApplicationInfo().nativeLibraryDir;
        return new String[]{"PROOT_LOADER=" + nat + "/libloader.so", "PROOT_TMP_DIR=" + tmp.getPath(),
            "LD_LIBRARY_PATH=" + libs.getPath() + ":" + nat};
    }

    public Process process(File log, String... tail) throws IOException {
        ProcessBuilder b = new ProcessBuilder(command(tail)).redirectErrorStream(true).redirectOutput(log);
        for (String e : environment()) {
            int i = e.indexOf('=');
            b.environment().put(e.substring(0, i), e.substring(i + 1));
        }
        return b.start();
    }

    public int[] launch() throws IOException {
        String[] argv = command("/bin/sh", "-l");
        int[] r = Pty.start(argv[0], argv, environment());
        if (r == null) throw new IOException("failed to open PTY");
        return r;
    }
}
