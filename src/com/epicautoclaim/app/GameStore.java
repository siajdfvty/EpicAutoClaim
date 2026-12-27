package com.epicautoclaim.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 本地持久化：账号显示名、领取结果、通知基线、开关、每账号的「不领取」名单等。 */
public final class GameStore {

    public static final String CLAIMED = "claimed";
    public static final String EXISTED = "existed";
    public static final String SKIP_BASE = "skip_base";
    public static final String SKIP_REGION = "skip_region";
    public static final String SKIP = "skip";
    public static final String FAILED = "failed";
    /** 结算页读到非 0 金额，已中止下单（安全保护）。 */
    public static final String ABORT_PRICE = "abort_price";

    private static final String PREF = "epic_autoclaim";
    private static final String K_ACCOUNT = "account";
    private static final String K_RESULTS = "results";
    private static final String K_NOTIFIED = "notified";
    private static final String K_NOTIFIED_VER = "notified_ver";
    public static final int NOTIFIED_VER = 2;
    private static final String K_AUTO = "auto_check";
    private static final String K_LAST_CHECK = "last_check";
    private static final String K_LAST_RUN = "last_run";
    /** 「不领取」名单：JSON 对象 { 账号名或 "_anon": [id, ...] }，按账号隔离。 */
    private static final String K_OPTOUT = "optout_v2";
    private static final String K_LAST_SYNC = "last_sync";

    private GameStore() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------ 账号

    public static String getAccount(Context c) {
        return sp(c).getString(K_ACCOUNT, "");
    }

    public static void setAccount(Context c, String name) {
        sp(c).edit().putString(K_ACCOUNT, name == null ? "" : name).apply();
    }

    // ------------------------------------------------------------ 领取结果

    public static JSONObject getResults(Context c) {
        try {
            return new JSONObject(sp(c).getString(K_RESULTS, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    public static void putResult(Context c, String id, String title, String slug, String status, String msg) {
        if (id == null || id.isEmpty()) return;
        try {
            JSONObject all = getResults(c);
            JSONObject r = new JSONObject();
            r.put("title", title == null ? "" : title);
            r.put("slug", slug == null ? "" : slug);
            r.put("status", status == null ? "" : status);
            r.put("msg", msg == null ? "" : msg);
            r.put("time", System.currentTimeMillis());
            all.put(id, r);
            sp(c).edit().putString(K_RESULTS, all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static void clearResults(Context c) {
        sp(c).edit().remove(K_RESULTS).apply();
    }

    // ------------------------------------------------------------ 通知基线

    public static Set<String> getNotifiedIds(Context c) {
        Set<String> out = new HashSet<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString(K_NOTIFIED, "[]"));
            for (int i = 0; i < a.length(); i++) {
                String s = a.optString(i, "");
                if (!s.isEmpty()) out.add(s);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static int getNotifiedVer(Context c) {
        return sp(c).getInt(K_NOTIFIED_VER, 0);
    }

    public static void setNotifiedVer(Context c, int v) {
        sp(c).edit().putInt(K_NOTIFIED_VER, v).apply();
    }

    public static void addNotifiedIds(Context c, Set<String> ids) {
        Set<String> all = getNotifiedIds(c);
        all.addAll(ids);
        JSONArray a = new JSONArray();
        for (String s : all) if (s != null && !s.isEmpty()) a.put(s);
        sp(c).edit().putString(K_NOTIFIED, a.toString()).apply();
    }

    public static void replaceNotifiedIds(Context c, Set<String> ids) {
        JSONArray a = new JSONArray();
        for (String s : ids) if (s != null && !s.isEmpty()) a.put(s);
        sp(c).edit().putString(K_NOTIFIED, a.toString()).apply();
    }

    // ------------------------------------------------------------ 开关 / 时间

    public static boolean isAutoCheckEnabled(Context c) {
        return sp(c).getBoolean(K_AUTO, false);
    }

    public static void setAutoCheckEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean(K_AUTO, v).apply();
    }

    public static long getLastCheck(Context c) {
        return sp(c).getLong(K_LAST_CHECK, 0L);
    }

    public static void setLastCheck(Context c, long t) {
        sp(c).edit().putLong(K_LAST_CHECK, t).apply();
    }

    public static String getLastRun(Context c) {
        return sp(c).getString(K_LAST_RUN, "");
    }

    public static void setLastRun(Context c, String s) {
        sp(c).edit().putString(K_LAST_RUN, s == null ? "" : s).apply();
    }

    // ------------------------------------------------------------ 领取 / 不领取（按账号隔离）

    private static String accountKey(Context c) {
        String acc = getAccount(c);
        if (acc == null || acc.trim().isEmpty()) return "_anon";
        return acc.trim();
    }

    private static JSONObject optoutAll(Context c) {
        try {
            return new JSONObject(sp(c).getString(K_OPTOUT, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** 当前账号的「不领取」集合。 */
    public static Set<String> getOptOuts(Context c) {
        Set<String> out = new HashSet<>();
        JSONArray a = optoutAll(c).optJSONArray(accountKey(c));
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                String s = a.optString(i, "");
                if (!s.isEmpty()) out.add(s);
            }
        }
        return out;
    }

    public static boolean isOptOut(Context c, String id) {
        return id != null && !id.isEmpty() && getOptOuts(c).contains(id);
    }

    public static void setOptOut(Context c, String id, boolean optOut) {
        if (id == null || id.isEmpty()) return;
        try {
            JSONObject all = optoutAll(c);
            Set<String> set = getOptOuts(c);
            if (optOut) set.add(id);
            else set.remove(id);
            JSONArray a = new JSONArray();
            for (String s : set) a.put(s);
            all.put(accountKey(c), a);
            sp(c).edit().putString(K_OPTOUT, all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static void setOptOutAll(Context c, List<FreeGame> list, boolean optOut) {
        try {
            JSONObject all = optoutAll(c);
            Set<String> set = getOptOuts(c);
            for (FreeGame g : list) {
                if (g == null || g.id == null || g.id.isEmpty()) continue;
                if (optOut) set.add(g.id);
                else set.remove(g.id);
            }
            JSONArray a = new JSONArray();
            for (String s : set) a.put(s);
            all.put(accountKey(c), a);
            sp(c).edit().putString(K_OPTOUT, all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------ 状态文案

    public static String label(String status) {
        if (CLAIMED.equals(status)) return "已领取";
        if (EXISTED.equals(status)) return "已在库";
        if (SKIP_BASE.equals(status)) return "需要本体";
        if (SKIP_REGION.equals(status)) return "区域不可用";
        if (SKIP.equals(status)) return "暂不可领";
        if (FAILED.equals(status)) return "领取失败";
        if (ABORT_PRICE.equals(status)) return "金额非0·已中止";
        return "待领取";
    }

    /** 状态对应的前景色（ARGB）。 */
    public static int color(String status) {
        if (CLAIMED.equals(status) || EXISTED.equals(status)) return 0xFF22C55E;
        if (FAILED.equals(status)) return 0xFFEF4444;
        if (ABORT_PRICE.equals(status) || SKIP_BASE.equals(status) || SKIP_REGION.equals(status) || SKIP.equals(status)) return 0xFFF59E0B;
        return 0xFF60A5FA;
    }

    /** 本地是否已有该 slug 的成功领取记录。 */
    public static boolean isSlugClaimed(Context c, String slug) {
        if (slug == null || slug.isEmpty()) return false;
        JSONObject all = getResults(c);
        java.util.Iterator<String> it = all.keys();
        while (it.hasNext()) {
            JSONObject r = all.optJSONObject(it.next());
            if (r == null) continue;
            String s = r.optString("status", "");
            if (slug.equals(r.optString("slug", "")) && (CLAIMED.equals(s) || EXISTED.equals(s))) return true;
        }
        return false;
    }
}