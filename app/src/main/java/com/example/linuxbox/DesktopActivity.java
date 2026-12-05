package com.example.linuxbox;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.net.Socket;
import java.nio.file.Files;

public class DesktopActivity extends Activity {
    private WebView web;
    private volatile boolean closed;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient());
        setContentView(web);
        message("جارٍ تشغيل سطح المكتب… أول مرة تستغرق عدة دقائق.");
        String command = b == null ? getIntent().getStringExtra("command") : null;
        new Thread(() -> {
            try {
                if (command != null) Desktop.run(this, command);
                else Desktop.start(this);
                for (int i = 0; i < 600 && !closed; i++) {
                    try (Socket s = new Socket("127.0.0.1", 6080)) {
                        runOnUiThread(() -> { if (!closed) web.loadUrl("http://127.0.0.1:6080/vnc.html?autoconnect=1&resize=scale&password=" + Desktop.password(this)); });
                        return;
                    } catch (java.io.IOException notReady) { Thread.sleep(1000); }
                }
                String log = new String(Files.readAllBytes(Desktop.log(this).toPath()), "UTF-8");
                runOnUiThread(() -> message("تعذر التشغيل:\n" + log));
            } catch (Exception e) {
                runOnUiThread(() -> message("خطأ: " + e.getMessage()));
            }
        }).start();
    }

    private void message(String s) {
        if (!closed) web.loadDataWithBaseURL(null, "<html dir=rtl><body><pre style='white-space:pre-wrap'>"
                + android.text.TextUtils.htmlEncode(s) + "</pre></body></html>", "text/html", "UTF-8", null);
    }

    @Override protected void onDestroy() { closed = true; web.destroy(); super.onDestroy(); }
}
