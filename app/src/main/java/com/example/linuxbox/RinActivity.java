package com.example.linuxbox;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.json.JSONObject;

/** تطبيق Rin المدمج: محرر وتشغيل عبر RinWeb، يعمل على كل المعماريات ودون إنترنت */
public class RinActivity extends Activity {
    private WebView web;
    private EditText code;
    private boolean ready;
    private String pending;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_rin);
        code = findViewById(R.id.code);
        web = findViewById(R.id.web);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                ready = true;
                if (pending != null) v.evaluateJavascript(pending, null);
                pending = null;
            }
        });
        String path = getIntent().getStringExtra("file");
        if (path != null) {
            try {
                code.setText(new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8));
            } catch (java.io.IOException e) {
                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            }
        } else code.setText("print \"Rin works: \" + (1 + 1);\n");
        findViewById(R.id.run).setOnClickListener(v -> run(path));
    }

    private void run(String path) {
        String src = code.getText().toString();
        String name = path == null ? "" : path.toLowerCase(java.util.Locale.ROOT);
        if (!name.endsWith(".pia") && !name.endsWith(".indsin")
                && !src.matches("(?s).*<(Rin|Column|Row|Card|Wrap|warp)\\b.*")) {
            runNative(path, src);
            return;
        }
        runWeb(name, src);
    }

    /** يشغّل مفسّر rin الأصلي داخل التوزيعة، ويرجع إلى RinWeb إن لم يتوفر */
    private void runNative(String path, String src) {
        android.view.View button = findViewById(R.id.run);
        button.setEnabled(false);
        show("جارٍ التشغيل…");
        new Thread(() -> {
            String result = null;
            File temp = null;
            try {
                Rootfs fs = new Rootfs(this);
                fs.prepare(s -> {});
                if (fs.rinBinary().exists()) {
                    String root = fs.dir.getPath();
                    File parent = path == null ? null : new File(path).getParentFile();
                    if (parent == null || !parent.getPath().startsWith(root)) parent = new File(fs.dir, "root");
                    temp = File.createTempFile("run", ".rin", parent);
                    Files.write(temp.toPath(), src.getBytes(StandardCharsets.UTF_8));
                    File log = new File(getFilesDir(), "rin.log");
                    String inside = parent.getPath().substring(root.length());
                    Process p = fs.process(log, "/bin/sh", "-c", "cd " + Desktop.quote(inside)
                            + " && timeout 30 /usr/local/bin/rin " + Desktop.quote(temp.getName()) + " </dev/null");
                    int code = p.waitFor();
                    result = new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8)
                            + "\n[exit " + code + "]";
                }
            } catch (Exception e) {
                result = "Error: " + e.getMessage();
            } finally {
                if (temp != null) temp.delete();
            }
            String text = result;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                button.setEnabled(true);
                if (text == null) runWeb("", src);
                else show(text);
            });
        }).start();
    }

    private void show(String s) {
        pending = null;
        web.loadDataWithBaseURL(null, "<pre dir=ltr style='white-space:pre-wrap'>"
                + android.text.TextUtils.htmlEncode(s) + "</pre>", "text/html", "UTF-8", null);
    }

    private void runWeb(String name, String src) {
        String kind = name.endsWith(".pia") ? "piano"
                : name.endsWith(".indsin") || src.matches("(?s).*<(Rin|Column|Row|Card|Wrap|warp)\\b.*") ? "indsin" : "rin";
        pending = "rinRun(" + JSONObject.quote(kind) + "," + JSONObject.quote(src) + ");";
        ready = false;
        web.loadUrl("file:///android_asset/rinweb/run.html");
    }

    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }
}
