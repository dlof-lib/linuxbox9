package com.example.linuxbox;

import android.content.Context;

public final class Prefs {
    private Prefs() {}
    private static android.content.SharedPreferences p(Context c) { return c.getSharedPreferences("settings", 0); }
    public static String distro(Context c) { return p(c).getString("distro", "alpine"); }
    public static String desktop(Context c) { return p(c).getString("desktop", "openbox"); }
    public static String size(Context c) { return p(c).getString("size", "1024x720"); }
    public static void set(Context c, String k, String v) { p(c).edit().putString(k, v).commit(); }
}
