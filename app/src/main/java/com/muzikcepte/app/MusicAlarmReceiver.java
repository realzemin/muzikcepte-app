package com.muzikcepte.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.core.app.NotificationCompat;

public class MusicAlarmReceiver extends BroadcastReceiver {
    private static final String ALARM_CHANNEL_ID = "muzikcepte_alarm_channel";
    private static final int ALARM_NOTIF_ID = 202;

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            SharedPreferences prefs = context.getSharedPreferences("MuzikCeptePrefs", Context.MODE_PRIVATE);
            String mode = prefs.getString("alarm_mode", "radio");
            int radioIdx = prefs.getInt("alarm_radio_idx", 0);
            String label = prefs.getString("alarm_label", "MüzikCepte Alarm");
            String radioUrl = prefs.getString("alarm_radio_url", "");
            String radioName = prefs.getString("alarm_radio_name", "Canlı Radyo");
            prefs.edit().putBoolean("alarm_enabled", false).apply();

            // Immediately start native radio audio if radio URL was saved so alarm sounds even on lockscreen
            if ("radio".equals(mode) && radioUrl != null && !radioUrl.isEmpty()) {
                try {
                    Intent svcIntent = new Intent(context, MusicPlaybackService.class);
                    svcIntent.setAction(MusicPlaybackService.ACTION_PLAY_RADIO);
                    svcIntent.putExtra("radio_url", radioUrl);
                    svcIntent.putExtra(MusicPlaybackService.EXTRA_TITLE, "⏰ " + radioName);
                    svcIntent.putExtra(MusicPlaybackService.EXTRA_ARTIST, "Günaydın! MüzikCepte Alarm");
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(svcIntent);
                    } else {
                        context.startService(svcIntent);
                    }
                } catch (Throwable ignored) {}
            }

            // Prepare MainActivity launch intent
            Intent openIntent = new Intent(context, MainActivity.class);
            openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            openIntent.putExtra("extra_alarm_trigger", true);
            openIntent.putExtra("extra_alarm_mode", mode);
            openIntent.putExtra("extra_alarm_radio_idx", radioIdx);
            openIntent.putExtra("extra_alarm_label", label);

            PendingIntent fullPi = PendingIntent.getActivity(
                    context,
                    202,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0)
            );

            // High-importance alarm notification
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    NotificationChannel ch = new NotificationChannel(
                            ALARM_CHANNEL_ID,
                            "Müzikle Uyanma Alarmı",
                            NotificationManager.IMPORTANCE_HIGH
                    );
                    ch.setDescription("MüzikCepte uyanma alarmı bildirimleri");
                    nm.createNotificationChannel(ch);
                }
                NotificationCompat.Builder nb = new NotificationCompat.Builder(context, ALARM_CHANNEL_ID)
                        .setSmallIcon(R.mipmap.ic_launcher)
                        .setContentTitle("⏰ Günaydın! " + label)
                        .setContentText("Müzikle uyanma alarmınız çalıyor. Durdurmak için dokunun.")
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setCategory(NotificationCompat.CATEGORY_ALARM)
                        .setAutoCancel(true)
                        .setContentIntent(fullPi)
                        .setFullScreenIntent(fullPi, true);
                nm.notify(ALARM_NOTIF_ID, nb.build());
            }

            try {
                context.startActivity(openIntent);
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
    }
}
