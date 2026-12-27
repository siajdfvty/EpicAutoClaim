package com.epicautoclaim.app;

import org.json.JSONObject;

/**
 * 一条可领取的限免内容。所有来源统一成这一模型：
 *  source = weekly（官方周免）/ mobile（安卓·iOS 手游限免）/ sale（商店 0 元促销：发行商限免 / 礼包 / DLC）
 *         / extra（Epic 加码好礼：特卖期间免费送的外观礼包与游戏内礼包，归入「礼包·DLC」分类）
 *  kind   = 列表分组用的类型：weekly / mobile / bundle / dlc / sale / extra
 */
public class FreeGame {
    public String id = "";          // 全局唯一键，也用作领取结果的键
    public String namespace = "";
    public String title = "";
    public String description = "";
    public String slug = "";
    public String storeUrl = "";
    public String altUrl = "";
    public String coverUrl = "";
    public String originalPriceText = "";
    public long startMs = 0L;
    public long endMs = 0L;

    // v2 新增
    public String source = "weekly"; // weekly | mobile | sale | extra
    public String kind = "weekly";   // weekly | mobile | bundle | dlc | sale | extra
    public String platform = "pc";   // pc | android | ios
    public String offerType = "";    // BASE_GAME / BUNDLE / DLC / ADD_ON / EXTRA ...
    /** 加码好礼里 countriesBlacklist 含 CN 的条目：国区账号大概率领不了，仅作提示，是否真的不可领取以领取时的页面结果为准。 */
    public boolean regionHint = false;

    public String kindLabel() {
        if ("mobile".equals(kind)) return "手游";
        if ("bundle".equals(kind)) return "限时礼包";
        if ("dlc".equals(kind)) return "DLC";
        if ("sale".equals(kind)) return "发行商限免";
        if ("extra".equals(kind)) return "加码好礼";
        return "周免";
    }

    /** 是否官方免费通道（周免 / 手游）：结算页若读不到 0 元总价时仍允许沿用旧按钮文本流程。 */
    public boolean isOfficialGiveaway() {
        return "weekly".equals(source) || "mobile".equals(source);
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("namespace", namespace);
            o.put("title", title);
            o.put("description", description);
            o.put("slug", slug);
            o.put("storeUrl", storeUrl);
            o.put("altUrl", altUrl);
            o.put("coverUrl", coverUrl);
            o.put("originalPriceText", originalPriceText);
            o.put("startMs", startMs);
            o.put("endMs", endMs);
            o.put("source", source);
            o.put("kind", kind);
            o.put("platform", platform);
            o.put("offerType", offerType);
            o.put("regionHint", regionHint);
        } catch (Exception ignored) {
        }
        return o;
    }

    public static FreeGame fromJson(JSONObject o) {
        FreeGame g = new FreeGame();
        g.id = o.optString("id", "");
        g.namespace = o.optString("namespace", "");
        g.title = o.optString("title", "");
        g.description = o.optString("description", "");
        g.slug = o.optString("slug", "");
        g.storeUrl = o.optString("storeUrl", "");
        g.altUrl = o.optString("altUrl", "");
        g.coverUrl = o.optString("coverUrl", "");
        g.originalPriceText = o.optString("originalPriceText", "");
        g.startMs = o.optLong("startMs", 0L);
        g.endMs = o.optLong("endMs", 0L);
        g.source = o.optString("source", "weekly");
        g.kind = o.optString("kind", "weekly");
        g.platform = o.optString("platform", "pc");
        g.offerType = o.optString("offerType", "");
        g.regionHint = o.optBoolean("regionHint", false);
        return g;
    }
}