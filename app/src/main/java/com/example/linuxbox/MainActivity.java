package com.example.linuxbox;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;

public class MainActivity extends Activity {
    private static final int PICK = 1;
    private Rootfs fs;
    private GridView grid;
    private TextView status;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_home);
        fs = new Rootfs(this);
        grid = findViewById(R.id.grid);
        status = findViewById(R.id.status);
        findViewById(R.id.desktop).setOnClickListener(v -> openDesktop(null));
        findViewById(R.id.terminal).setOnClickListener(v -> startActivity(new Intent(this, TerminalActivity.class)));
        findViewById(R.id.store).setOnClickListener(v -> store());
        findViewById(R.id.settings).setOnClickListener(v -> settings());
        findViewById(R.id.files).setOnClickListener(v -> files());
        findViewById(R.id.importFile).setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(i, PICK);
        });
        background(() -> fs.prepare(s -> runOnUiThread(() -> status.setText(s.trim()))), this::refresh);
    }

    @Override protected void onResume() { super.onResume(); refresh(); }

    private interface Job { void run() throws Exception; }

    private void background(Job job, Runnable done) {
        new Thread(() -> {
            try {
                job.run();
                runOnUiThread(done);
            } catch (Exception e) {
                runOnUiThread(() -> status.setText("خطأ: " + e.getMessage()));
            }
        }).start();
    }

    private void refresh() {
        List<LinuxApp> apps = new ArrayList<>();
        List<android.graphics.Bitmap> icons = new ArrayList<>();
        background(() -> {
            LinuxApp rin = new LinuxApp();
            rin.name = "Rin";
            apps.add(rin);
            icons.add(null);
            apps.addAll(LinuxApp.scan(fs.dir));
            for (LinuxApp a : apps.subList(1, apps.size())) icons.add(a.loadIcon(fs.dir));
        }, () -> {
            status.setText("التطبيقات: " + apps.size());
            grid.setAdapter(new BaseAdapter() {
                public int getCount() { return apps.size(); }
                public Object getItem(int i) { return apps.get(i); }
                public long getItemId(int i) { return i; }
                public View getView(int i, View v, ViewGroup p) {
                    if (v == null) v = getLayoutInflater().inflate(R.layout.item_app, p, false);
                    ImageView img = v.findViewById(R.id.icon);
                    if (icons.get(i) != null) img.setImageBitmap(icons.get(i));
                    else img.setImageResource(R.drawable.ic_notify);
                    ((TextView) v.findViewById(R.id.name)).setText(apps.get(i).name);
                    return v;
                }
            });
            grid.setOnItemClickListener((p, v, i, id) -> {
                LinuxApp a = apps.get(i);
                if (a.exec == null) {
                    startActivity(new Intent(this, RinActivity.class));
                    return;
                }
                openDesktop(a.terminal ? "xterm -hold -e sh -c " + Desktop.quote(a.exec) : a.exec);
            });
        });
    }

    private void openDesktop(String command) {
        startActivity(new Intent(this, DesktopActivity.class).putExtra("command", command));
    }

    private void inTerminal(String script) {
        openDesktop("xterm -geometry 90x28 -hold -e sh -c " + Desktop.quote(script));
    }

    private void settings() {
        String[] labels = {"التوزيعة: Alpine (خفيفة)", "التوزيعة: Ubuntu 24.04", "الواجهة: Openbox (خفيفة)",
                "الواجهة: XFCE (كاملة)", "الدقة: 800x600", "الدقة: 1024x720", "الدقة: 1280x720",
                "تحديث النظام", "إيقاف سطح المكتب"};
        String[][] values = {{"distro", "alpine"}, {"distro", "ubuntu"}, {"desktop", "openbox"},
                {"desktop", "xfce"}, {"size", "800x600"}, {"size", "1024x720"}, {"size", "1280x720"}};
        String title = Prefs.distro(this) + " / " + Prefs.desktop(this) + " / " + Prefs.size(this);
        new AlertDialog.Builder(this).setTitle(title).setItems(labels, (d, i) -> {
            if (i == 7) {
                inTerminal(fs.ubuntu ? "apt-get update && apt-get upgrade -y" : "apk update && apk upgrade");
                return;
            }
            Desktop.stop(this);
            if (i < values.length) {
                Prefs.set(this, values[i][0], values[i][1]);
                if (values[i][0].equals("distro")) {
                    TerminalActivity.reset();
                    recreate();
                }
            }
        }).show();
    }

    private void store() {
        String[][] items = fs.ubuntu ? new String[][]{
            {"متصفح Epiphany", "epiphany-browser"}, {"مدير ملفات PCManFM", "pcmanfm"},
            {"محرر نصوص Mousepad", "mousepad"}, {"GIMP (صور)", "gimp"}, {"Geany (برمجة)", "geany"},
            {"VLC", "vlc"}, {"htop", "htop"}, {"Python 3", "python3"}, {"أدوات C/C++", "build-essential"},
            {"Java 17", "openjdk-17-jdk"}, {"Git", "git"}
        } : new String[][]{
            {"Firefox (متصفح)", "firefox-esr"}, {"مدير ملفات PCManFM", "pcmanfm"},
            {"محرر نصوص Mousepad", "mousepad"}, {"GIMP (صور)", "gimp"}, {"Geany (برمجة)", "geany"},
            {"htop", "htop"}, {"Python 3", "python3"}, {"أدوات C/C++", "build-base"},
            {"Java 17", "openjdk17"}, {"Git", "git"}
        };
        String[] names = new String[items.length];
        for (int i = 0; i < items.length; i++) names[i] = items[i][0];
        EditText custom = new EditText(this);
        custom.setHint("أو اكتب اسم حزمة");
        new AlertDialog.Builder(this).setTitle("المتجر").setView(custom)
            .setPositiveButton("تثبيت المكتوب", (d, w) -> {
                String n = custom.getText().toString().trim();
                if (n.matches("[a-z0-9][a-z0-9+._-]*")) install(n);
                else Toast.makeText(this, "اسم غير صالح", Toast.LENGTH_SHORT).show();
            })
            .setNeutralButton("القائمة", (d, w) -> new AlertDialog.Builder(this)
                    .setItems(names, (x, i) -> install(items[i][1])).show())
            .show();
    }

    private void install(String pkg) { inTerminal(installCommand(pkg) + " && echo DONE"); }

    private String installCommand(String pkg) {
        return fs.ubuntu ? "apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y " + pkg
                : "apk update && apk add " + pkg;
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req != PICK || res != RESULT_OK || data == null) return;
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null)
            for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
        else uris.add(data.getData());
        status.setText("جارٍ الاستيراد…");
        background(() -> {
            fs.prepare(s -> {});
            File dir = new File(fs.dir, "root/imports");
            dir.mkdirs();
            for (Uri u : uris) {
                String name = "file";
                try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                    if (c != null && c.moveToFirst() && c.getString(0) != null) name = c.getString(0);
                }
                name = new File(name).getName();
                if (name.equals(".") || name.equals("..") || name.isEmpty()) name = "file";
                File out = new File(dir, name);
                for (int n = 1; out.exists(); n++) out = new File(dir, n + "_" + name);
                try (InputStream in = getContentResolver().openInputStream(u)) { Files.copy(in, out.toPath()); }
            }
        }, this::files);
    }

    private void files() {
        java.nio.file.Path base = new File(fs.dir, "root/imports").toPath();
        List<String> found = new ArrayList<>();
        try (java.util.stream.Stream<java.nio.file.Path> s = Files.walk(base, 8)) {
            s.filter(Files::isRegularFile).limit(500).forEach(p -> found.add(base.relativize(p).toString()));
        } catch (IOException ignored) { }
        String[] list = found.toArray(new String[0]);
        if (list.length == 0) {
            Toast.makeText(this, "لا توجد ملفات مستوردة", Toast.LENGTH_SHORT).show();
            return;
        }
        Arrays.sort(list);
        new AlertDialog.Builder(this).setTitle("الملفات: /root/imports").setItems(list, (d, i) ->
            new AlertDialog.Builder(this).setTitle(list[i])
                .setMessage("شغّل فقط الملفات التي تثق بمصدرها.")
                .setPositiveButton("تشغيل / تثبيت", (x, w) -> runFile(list[i]))
                .setNegativeButton("حذف", (x, w) -> new File(fs.dir, "root/imports/" + list[i]).delete())
                .setNeutralButton("إلغاء", null).show()
        ).show();
    }

    private void runFile(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".rin") || lower.endsWith(".indsin") || lower.endsWith(".pia")) {
            startActivity(new Intent(this, RinActivity.class)
                    .putExtra("file", new File(fs.dir, "root/imports/" + name).getPath()));
            return;
        }
        String f = Desktop.quote("/root/imports/" + name);
        String n = name.toLowerCase(Locale.ROOT);
        String s;
        if (n.endsWith(".sh")) s = "sh " + f;
        else if (n.endsWith(".py")) s = "command -v python3 || { " + installCommand("python3") + "; }; python3 " + f;
        else if (n.endsWith(".apk") && !fs.ubuntu) s = "apk add --allow-untrusted " + f;
        else if (n.endsWith(".apk")) s = "echo 'APK files are not supported on Ubuntu'";
        else if (n.endsWith(".jar")) s = "command -v java || { " + installCommand(fs.ubuntu ? "openjdk-17-jre" : "openjdk17") + "; }; java -jar " + f;
        else if (n.endsWith(".zip")) s = "mkdir -p " + f + ".d && unzip " + f + " -d " + f + ".d";
        else if (n.contains(".tar")) s = "mkdir -p " + f + ".d && tar -xf " + f + " -C " + f + ".d";
        else if (n.endsWith(".cpp")) s = "command -v g++ || { " + installCommand(fs.ubuntu ? "build-essential" : "build-base") + "; }; g++ " + f + " -o /tmp/app && /tmp/app";
        else if (n.endsWith(".deb")) s = fs.ubuntu ? installCommand(f) : "echo 'Switch to Ubuntu to install deb files'";
        else s = "chmod +x " + f + " && " + f;
        inTerminal("cd /root/imports; " + s);
    }
}
