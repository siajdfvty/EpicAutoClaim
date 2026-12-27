package com.epicautoclaim.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/** 每日检查的定时调度（AlarmManager，无需额外依赖）。 */
public final class AlarmScheduler {

    private static final int REQ_CODE = 1001;

    private AlarmScheduler() {
    }

    private static PendingIntent pi(Context ctx) {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (android.os.Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(ctx, REQ_CODE,
                new Intent(ctx, DailyCheckReceiver.class), flags);
    }

    public static void schedule(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long first = System.currentTimeMillis() + 20 * 60 * 1000L;
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, first, AlarmManager.INTERVAL_DAY, pi(ctx));
    }

    public static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent p = pi(ctx);
        am.cancel(p);
        p.cancel();
    }
}