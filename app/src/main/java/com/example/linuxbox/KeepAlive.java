package com.example.linuxbox;

import android.app.*;
import android.content.Intent;
import android.os.IBinder;

/** خدمة أمامية تقلل احتمال إيقاف أندرويد لسطح المكتب */
public class KeepAlive extends Service {
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("desk", "LinuxBox", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        startForeground(1, new Notification.Builder(this, "desk")
                .setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setContentTitle("LinuxBox يعمل").setContentIntent(open).build());
        return START_NOT_STICKY;
    }
}
