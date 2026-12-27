package com.epicautoclaim.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机后恢复每日检查。 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (GameStore.isAutoCheckEnabled(context)) {
            AlarmScheduler.schedule(context);
        }
    }
}