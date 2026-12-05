package com.example.linuxbox;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.system.Os;
import java.io.*;
import java.util.*;

/** قراءة ملفات .desktop: الاسم والأيقونة وأمر التشغيل */
public class LinuxApp {
    public String name, exec, icon;
    public boolean terminal;

    public static List<LinuxApp> scan(File root) {
        List<LinuxApp> out = new ArrayList<>();
        for (String d : new String[]{"usr/share/applications", "usr/local/share/applications", "root/.local/share/applications"}) {
            File[] files = new File(root, d).listFiles((f, n) -> n.endsWith(".desktop"));
            if (files == null) continue;
            for (File f : files) {
                LinuxApp a = parse(resolve(root, f));
                if (a != null) out.add(a);
            }
        }
        out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    private static LinuxApp parse(File f) {
        Map<String, String> m = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            boolean main = false;
            for (String l; (l = r.readLine()) != null; ) {
                if (l.startsWith("[")) main = l.trim().equals("[Desktop Entry]");
                else if (main && l.indexOf('=') > 0)
                    m.put(l.substring(0, l.indexOf('=')).trim(), l.substring(l.indexOf('=') + 1).trim());
            }
        } catch (IOException e) { return null; }
        if ("true".equals(m.get("NoDisplay")) || !m.containsKey("Name") || !m.containsKey("Exec")) return null;
        LinuxApp a = new LinuxApp();
        a.name = m.containsKey("Name[ar]") ? m.get("Name[ar]") : m.get("Name");
        a.exec = m.get("Exec").replaceAll("%[a-zA-Z]", "").trim();
        a.icon = m.get("Icon");
        a.terminal = "true".equals(m.get("Terminal"));
        return a;
    }

    /** الروابط الرمزية المطلقة تُفسَّر داخل جذر لينكس */
    static File resolve(File root, File f) {
        try {
            for (int i = 0; i < 8; i++) {
                String t = Os.readlink(f.getPath());
                f = t.startsWith("/") ? new File(root, t) : new File(f.getParentFile(), t);
            }
        } catch (Exception notALink) { }
        return f;
    }

    /** يدعم PNG فقط؛ أيقونات SVG تُعرض كأيقونة افتراضية */
    public Bitmap loadIcon(File root) {
        if (icon == null) return null;
        List<String> paths = new ArrayList<>();
        if (icon.startsWith("/")) paths.add(icon.substring(1));
        for (String size : new String[]{"128x128", "96x96", "64x64", "48x48", "256x256", "32x32"})
            for (String theme : new String[]{"hicolor", "Adwaita"})
                paths.add("usr/share/icons/" + theme + "/" + size + "/apps/" + icon + ".png");
        paths.add("usr/share/pixmaps/" + icon + ".png");
        paths.add("usr/share/pixmaps/" + icon);
        for (String p : paths) {
            File f = resolve(root, new File(root, p));
            if (f.isFile()) {
                Bitmap b = BitmapFactory.decodeFile(f.getPath());
                if (b != null) return b;
            }
        }
        return null;
    }
}
