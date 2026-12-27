package com.epicautoclaim.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.List;

/** 新限免通知。 */
public final class Notifier {

    private static final String CHANNEL_ID = "free_games";
    private static final int NOTIFY_ID = 2001;

    private Notifier() {
    }

    public static void notifyNewGames(Context ctx, List<FreeGame> fresh) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "新限免提醒",
                    NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("检测到 Epic 新的免费游戏时提醒");
            nm.createNotificationChannel(ch);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fresh.size(); i++) {
            if (i > 0) sb.append("、");
            sb.append("【").append(fresh.get(i).kindLabel()).append("】").append(fresh.get(i).title);
        }
        String title = fresh.size() == 1
                ? "Epic 新" + fresh.get(0).kindLabel() + "：" + fresh.get(0).title
                : "Epic 有 " + fresh.size() + " 项新限免";

        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, open, flags);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(ctx, CHANNEL_ID);
        } else {
            b = new Notification.Builder(ctx);
        }
        b.setSmallIcon(R.drawable.ic_stat_gift)
                .setContentTitle(title)
                .setContentText(sb.toString())
                .setStyle(new Notification.BigTextStyle().bigText(sb.toString()))
                .setContentIntent(pi)
                .setAutoCancel(true);
        try {
            nm.notify(NOTIFY_ID, b.build());
        } catch (Exception ignored) {
        }
    }
}