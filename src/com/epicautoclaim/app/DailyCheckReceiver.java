package com.epicautoclaim.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 每日定时检查：拉取全部来源（周免 / 手游 / 0 元促销），
 * 发现没通知过的新限免就发通知；被标为「不领取」的或已经结束的不提醒。
 */
public class DailyCheckReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final PendingResult pr = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    // 后台只查官方周免（接口无 Cloudflare 拦截，可直接 HTTP）；
                    // 手游 / 礼包·DLC / 发行商限免需要 WebView 同源查询，在打开应用时刷新。
                    List<FreeGame> weekly = EpicApi.fetchWeekly();
                    long now = System.currentTimeMillis();
                    if (weekly == null || weekly.isEmpty()) {
                        // 没拿到数据（接口异常或空窗期）：不更新基线，下个周期重试
                        return;
                    }
                    if (GameStore.getNotifiedVer(app) < GameStore.NOTIFIED_VER) {
                        // 升级到 v2 后的第一次检查：把当前全部条目记为基线，不补发旧通知
                        Set<String> ids = new HashSet<>();
                        for (FreeGame g : weekly) {
                            if (g.id != null && !g.id.isEmpty()) ids.add(g.id);
                        }
                        GameStore.replaceNotifiedIds(app, ids);
                        GameStore.setNotifiedVer(app, GameStore.NOTIFIED_VER);
                    } else {
                        Set<String> notified = GameStore.getNotifiedIds(app);
                        Set<String> optouts = GameStore.getOptOuts(app);
                        List<FreeGame> fresh = new ArrayList<>();
                        Set<String> add = new HashSet<>();
                        for (FreeGame g : weekly) {
                            if (g.id == null || g.id.isEmpty()) continue;
                            if (g.endMs > 0 && g.endMs < now) continue;
                            if (optouts.contains(g.id)) continue;
                            if (!notified.contains(g.id)) {
                                fresh.add(g);
                                add.add(g.id);
                            }
                        }
                        if (!fresh.isEmpty()) {
                            Notifier.notifyNewGames(app, fresh);
                            GameStore.addNotifiedIds(app, add);
                        }
                    }
                    GameStore.setLastCheck(app, now);
                } catch (Exception ignored) {
                } finally {
                    pr.finish();
                }
            }
        }).start();
    }
}