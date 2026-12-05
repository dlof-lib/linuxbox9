package com.example.linuxbox;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.*;

public class TerminalActivity extends Activity {
    private static Session session;

    static void reset() {
        if (session != null) session.stop();
        session = null;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        TextView out = findViewById(R.id.output);
        ScrollView scroll = findViewById(R.id.scroll);
        EditText input = findViewById(R.id.input);

        boolean fresh = session == null;
        if (fresh) session = new Session();
        Runnable refresh = () -> {
            out.setText(session.text());
            scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        };
        session.setListener(refresh);
        if (fresh) session.start(getApplicationContext());
        refresh.run();

        Runnable submit = () -> {
            session.send(input.getText() + "\n");
            input.setText("");
        };
        findViewById(R.id.send).setOnClickListener(v -> submit.run());
        input.setOnEditorActionListener((v, a, e) -> { submit.run(); return true; });
        findViewById(R.id.ctrlC).setOnClickListener(v -> session.send("\u0003"));
        findViewById(R.id.ctrlD).setOnClickListener(v -> session.send("\u0004"));
        findViewById(R.id.tab).setOnClickListener(v -> {
            session.send(input.getText() + "\t");
            input.setText("");
        });
        findViewById(R.id.up).setOnClickListener(v -> session.send("\u001B[A"));
    }

    @Override protected void onDestroy() {
        if (session != null) session.setListener(null);
        super.onDestroy();
    }
}
