package com.epicautoclaim.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Epic 公开数据接口（全部为匿名只读查询，不含任何账号凭据）：
 *  1) 官方周免  freeGamesPromotions（商店「免费游戏」页自身的数据源，zh-CN/CN 口径）——接口无 Cloudflare 拦截，可直接 HTTP 拉取。
 *  2) 手游限免  egs-platform-service discover/home 的 freeGame 货架（country=US）。
 *  3) 0 元促销  store.epicgames.com/graphql 的 searchStore(onSale + 价格区间 [0,0], country=CN)：发行商 -100% 限免、限时礼包、DLC。
 *  4) Epic 加码好礼  epic-extras 活动页 HTML 内嵌的 offers：特卖期间免费送的外观/游戏内礼包（原价 0，按活动截止日期限时）。
 * 2)~4) 会被 Epic 的 Cloudflare 拦截纯 Java HTTP 请求（返回 403），所以由应用内 WebView 以商店同源页面身份去 fetch
 * （见 WebFetcher / Js.BRIDGE_FETCH），本类只负责解析 WebView 回传的精简结果。
 * 接口用法参考了公开项目 spin311/epic-free-games-claim（GPL-3.0）的 epicGames / epicMobileGiveaways / epicStoreSearch 模块，
 * 并针对 2026-12 的线上返回做了实测与精简。
 */
public final class EpicApi {

    public static final String FREE_GAMES_API =
            "https://store-site-backend-static-ipv4.ak.epicgames.com/freeGamesPromotions"
                    + "?locale=zh-CN&country=CN&allowCountries=CN";

    public static final String MOBILE_DISCOVER_API =
            "https://egs-platform-service.store.epicgames.com/api/v2/public/discover/home"
                    + "?count=10&country=US&locale=en&start=0&store=EGS&platform=";

    public static final String GRAPHQL_URL = "https://store.epicgames.com/graphql";

    /** 0 元促销查询：onSale + 价格区间 [0,0]；国区 CNY 计价，只有国区也免费的才会出现在结果里。 */
    public static final String SALES_QUERY = "query searchStoreQuery($count: Int, $start: Int, $country: String!) {"
            + " Catalog { searchStore(onSale: true, priceRange: \"[0, 0]\", count: $count, start: $start,"
            + " sortBy: \"currentPrice\", sortDir: \"ASC\", country: $country) { elements {"
            + " title description offerType productSlug countriesBlacklist categories { path }"
            + " offerMappings { pageSlug pageType }"
            + " catalogNs { mappings(pageType: \"productHome\") { pageSlug pageType } }"
            + " keyImages { type url }"
            + " price(country: $country) { totalPrice { discountPrice originalPrice currencyCode fmtPrice { originalPrice } } lineOffers { appliedRules { endDate } } }"
            + " promotions { promotionalOffers { promotionalOffers { startDate endDate discountSetting { discountPercentage } } } }"
            + " } paging { count total } } } }";

    public static final String SALES_COUNTRY = "CN";

    public static final String STORE_BASE = "https://store.epicgames.com/en-US";
    public static final String FREE_GAMES_PAGE = STORE_BASE + "/free-games";
    public static final String LOGIN_URL = "https://www.epicgames.com/id/login?lang=en-US&noHostRedirect=true"
            + "&redirectUrl=https%3A%2F%2Fstore.epicgames.com%2Fen-US%2Ffree-games";

    private static final String UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/131.0.0.0 Safari/537.36";

    private EpicApi() {
    }

    /** 汇总结果：成功的条目 + 各来源的失败说明（某个来源挂了不影响其它来源）。 */
    public static class Result {
        public final List<FreeGame> games = new ArrayList<>();
        public final List<String> errors = new ArrayList<>();
    }

    /** GraphQL 请求体（JSON 字符串）的 JS 字面量，供 Js.bridgeFetch 内嵌使用。 */
    public static String salesBodyLiteral() {
        try {
            JSONObject vars = new JSONObject();
            vars.put("count", 40);
            vars.put("start", 0);
            vars.put("country", SALES_COUNTRY);
            JSONObject body = new JSONObject();
            body.put("query", SALES_QUERY);
            body.put("variables", vars);
            return JSONObject.quote(body.toString());
        } catch (Exception e) {
            return "\"{}\"";
        }
    }

    // ------------------------------------------------------------------ HTTP（仅官方周免使用）

    private static String httpGet(String url) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(15000);
        con.setReadTimeout(20000);
        con.setRequestProperty("User-Agent", UA);
        con.setRequestProperty("Accept", "application/json");
        int code = con.getResponseCode();
        if (code != 200) {
            con.disconnect();
            throw new IOException("HTTP " + code);
        }
        try (InputStream in = con.getInputStream()) {
            return readAll(in);
        } finally {
            con.disconnect();
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ 1) 官方周免

    /** 官方周免：国区(CN)口径。 */
    public static List<FreeGame> fetchWeekly() throws Exception {
        return parseWeekly(httpGet(FREE_GAMES_API));
    }

    static List<FreeGame> parseWeekly(String body) throws Exception {
        List<FreeGame> out = new ArrayList<>();
        JSONObject root = new JSONObject(body);
        JSONArray arr = root.getJSONObject("data").getJSONObject("Catalog")
                .getJSONObject("searchStore").getJSONArray("elements");
        long now = System.currentTimeMillis();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject el = arr.optJSONObject(i);
            if (el == null) continue;
            JSONObject promo = el.optJSONObject("promotions");
            if (promo == null) continue;
            JSONArray groups = promo.optJSONArray("promotionalOffers");
            if (groups == null || groups.length() == 0) continue;

            long start = 0, end = 0;
            boolean freeNow = false;
            for (int g = 0; g < groups.length() && !freeNow; g++) {
                JSONObject grp = groups.optJSONObject(g);
                if (grp == null) continue;
                JSONArray offers = grp.optJSONArray("promotionalOffers");
                if (offers == null) continue;
                for (int k = 0; k < offers.length(); k++) {
                    JSONObject of = offers.optJSONObject(k);
                    if (of == null) continue;
                    JSONObject ds = of.optJSONObject("discountSetting");
                    if (ds == null || ds.optInt("discountPercentage", -1) != 0) continue;
                    long s = parseIso(of.optString("startDate", ""));
                    long e = parseIso(of.optString("endDate", ""));
                    if (s != 0 && e != 0 && s <= now && now <= e) {
                        freeNow = true;
                        start = s;
                        end = e;
                        break;
                    }
                }
            }
            if (!freeNow) continue;

            String offerType = el.optString("offerType", "");
            boolean addon = isAddonType(offerType);

            // 页面 slug：DLC/附加内容优先 offerMappings 的 offer 页；其余优先 productHome 映射，其次 productSlug、urlSlug
            String pageSlug = "";
            JSONObject catalogNs = el.optJSONObject("catalogNs");
            JSONArray cnMaps = catalogNs == null ? null : catalogNs.optJSONArray("mappings");
            JSONArray offMaps = el.optJSONArray("offerMappings");
            if (addon) pageSlug = firstPageSlug(offMaps, null);
            if (pageSlug.isEmpty()) pageSlug = firstPageSlug(cnMaps, "productHome");
            if (pageSlug.isEmpty()) pageSlug = firstPageSlug(offMaps, "productHome");
            if (pageSlug.isEmpty() && addon) pageSlug = firstPageSlug(offMaps, null);
            String productSlug = firstSegment(clean(el.optString("productSlug", "")));
            String urlSlug = clean(el.optString("urlSlug", ""));
            String slug = !pageSlug.isEmpty() ? pageSlug : (!productSlug.isEmpty() ? productSlug : urlSlug);
            if (slug.isEmpty()) continue; // 神秘游戏尚未揭晓（slug 为 "[]"）时不列

            FreeGame g = new FreeGame();
            g.source = "weekly";
            g.kind = "weekly";
            g.platform = "pc";
            g.offerType = offerType;
            g.id = "weekly:" + slug;
            g.namespace = el.optString("namespace", "");
            g.title = el.optString("title", "");
            String desc = el.optString("description", "");
            if (desc.equals(g.title)) desc = "";
            g.description = desc;
            g.startMs = start;
            g.endMs = end;
            g.slug = slug;

            String u1 = STORE_BASE + "/p/" + slug;
            String altSlug = "";
            if (!productSlug.isEmpty() && !productSlug.equals(slug)) altSlug = productSlug;
            else if (!urlSlug.isEmpty() && !urlSlug.equals(slug)) altSlug = urlSlug;
            g.storeUrl = u1;
            g.altUrl = altSlug.isEmpty() ? u1 : STORE_BASE + "/p/" + altSlug;

            g.coverUrl = pickCover(el.optJSONArray("keyImages"));
            g.originalPriceText = priceTextFrom(el.optJSONObject("price"));
            out.add(g);
        }
        return out;
    }

    // ------------------------------------------------------------------ 2)+3) WebView 同源回传结果解析

    /**
     * 解析 WebView（Js.BRIDGE_FETCH）回传的精简 JSON：
     * { sales: [...], salesErr: "...", mobile: [...], mobileErr: "..." }
     * 只收「限时免费」：0 元促销（原价 > 0、现价 0）与手游限免；商店里长期 0 元的免费礼包/DLC 不再收录
     * （它们不是限时免费，之前会把几百条永久免费附加内容混进「礼包·DLC」分类）。
     */
    static void parseBridge(String bridgeJson, Result out) {
        long now = System.currentTimeMillis();
        try {
            JSONObject root = new JSONObject(bridgeJson);
            JSONArray sales = root.optJSONArray("sales");
            if (sales != null) {
                out.games.addAll(parseSalesBridge(sales, now));
            } else {
                String e = root.optString("salesErr", "");
                out.errors.add("0 元促销（礼包/DLC/发行商）：" + (e.isEmpty() ? "获取失败" : e));
            }
            JSONArray mobile = root.optJSONArray("mobile");
            if (mobile != null) {
                out.games.addAll(parseMobileOffers(mobile, "android", now));
            } else {
                String e = root.optString("mobileErr", "");
                out.errors.add("手游限免：" + (e.isEmpty() ? "获取失败" : e));
            }
            JSONArray extras = root.optJSONArray("extras");
            if (extras != null) {
                List<FreeGame> ex = parseExtrasBridge(extras, root.optString("extrasEnd", ""), now);
                // 与 0 元促销去重（同一个页面 slug 只保留一条）
                java.util.Set<String> have = new java.util.HashSet<>();
                for (FreeGame g : out.games) have.add(g.slug);
                for (FreeGame g : ex) if (!have.contains(g.slug)) out.games.add(g);
            } else {
                String e = root.optString("extrasErr", "");
                out.errors.add("加码好礼：" + (e.isEmpty() ? "获取失败" : e));
            }
        } catch (Exception e) {
            out.errors.add("0 元促销/手游解析失败：" + e.getMessage());
        }
    }

    /**
     * Epic 加码好礼（Epic Extras，特卖期间免费送的外观礼包/游戏内礼包）。
     * 数据来自活动页 HTML 里嵌的 React Query 数据（见 Js.bridgeFetch 第 3 路）：
     *   t 标题 / d 描述 / slug offerMappings 的 pageSlug（即 /p/ 商品页）/ cm productHome slug / ki keyImages / cb countriesBlacklist
     * 这些物品原价和现价都是 0（不是 -100% 促销），所以不靠价格过滤，而是靠「活动页收录 + 活动截止日期」限定。
     * 地区处理（与 vogler/free-games-claimer、spin311/epic-free-games-claim 的做法一致）：
     *   不按 countriesBlacklist 提前剔除——活动页 15 条全部列出；黑名单含 CN 的只打 regionHint 标记
     *   （列表里显示「国区账号可能不可领」），到底能不能领由领取时商品页/结算页的真实结果决定
     *   （返回不可用就记「区域不可用」并跳过，同账号不再重复试）。这样港区/美区账号也能看到并领取本可领的礼包。
     * 截止时间取活动页头说明里的活动结束日期（如「活动持续至北京时间 1 月 8 日凌晨 12 点」→ 北京时间当日 0 点）。
     */
    static List<FreeGame> parseExtrasBridge(JSONArray els, String endHint, long now) {
        List<FreeGame> out = new ArrayList<>();
        if (els == null) return out;
        long end = extrasEndMs(endHint, now);
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < els.length(); i++) {
            JSONObject el = els.optJSONObject(i);
            if (el == null) continue;
            JSONArray cb = el.optJSONArray("cb");
            boolean blockedCN = false;
            if (cb != null) {
                for (int k = 0; k < cb.length(); k++) {
                    if ("CN".equalsIgnoreCase(cb.optString(k, ""))) {
                        blockedCN = true;
                        break;
                    }
                }
            }

            String title = el.optString("t", "").trim();
            String slug = clean(el.optString("slug", ""));
            if (slug.isEmpty()) slug = clean(el.optString("cm", ""));
            if (title.isEmpty() || slug.isEmpty()) continue;
            if (!seen.add(slug)) continue;

            FreeGame g = new FreeGame();
            g.source = "extra";
            g.kind = "extra";
            g.platform = "pc";
            g.offerType = "EXTRA";
            g.regionHint = blockedCN;
            g.id = "extra:" + slug;
            g.slug = slug;
            g.title = title;
            String desc = el.optString("d", "");
            if (desc.equals(title)) desc = "";
            g.description = desc;
            g.startMs = now;
            g.endMs = end;
            // offerMappings 的 pageSlug 可能含非 ASCII 字符（如战舰世界的「—」），拼 URL 前做百分号编码
            g.storeUrl = STORE_BASE + "/p/" + android.net.Uri.encode(slug);
            String cm = clean(el.optString("cm", ""));
            g.altUrl = (cm.isEmpty() || cm.equals(slug)) ? g.storeUrl
                    : STORE_BASE + "/p/" + android.net.Uri.encode(cm);
            g.coverUrl = pickCover(el.optJSONArray("ki"));
            g.originalPriceText = "";
            out.add(g);
        }
        return out;
    }

    /** 从活动页头说明里提取「X 月 Y 日」并换算成北京时间当日 0 点；已过则算下一年。解析不出返回 0。 */
    static long extrasEndMs(String hint, long now) {
        try {
            if (hint == null) return 0L;
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*日").matcher(hint);
            if (!m.find()) return 0L;
            int mo = Integer.parseInt(m.group(1));
            int da = Integer.parseInt(m.group(2));
            if (mo < 1 || mo > 12 || da < 1 || da > 31) return 0L;
            TimeZone cst = TimeZone.getTimeZone("Asia/Shanghai");
            java.util.Calendar c = java.util.Calendar.getInstance(cst);
            c.setTimeInMillis(now);
            int yr = c.get(java.util.Calendar.YEAR);
            c.clear();
            c.set(yr, mo - 1, da, 0, 0, 0);
            long t = c.getTimeInMillis();
            if (t <= now) {
                c.clear();
                c.set(yr + 1, mo - 1, da, 0, 0, 0);
                t = c.getTimeInMillis();
            }
            return t;
        } catch (Exception e) {
            return 0L;
        }
    }

    /** 手游货架报价（content 结构与 Epic discover 返回保持一致，见 Js.BRIDGE_FETCH）。 */
    static List<FreeGame> parseMobileOffers(JSONArray offers, String platform, long now) {
        List<FreeGame> out = new ArrayList<>();
        if (offers == null) return out;
        String pName = "android".equals(platform) ? "Android" : "iOS";
        for (int k = 0; k < offers.length(); k++) {
            JSONObject off = offers.optJSONObject(k);
            JSONObject c = off == null ? null : off.optJSONObject("content");
            if (c == null) continue;
            JSONObject mapping = c.optJSONObject("mapping");
            String slug = mapping == null ? "" : mapping.optString("slug", "").trim();
            String title = c.optString("title", "").trim();
            if (slug.isEmpty() || title.isEmpty()) continue;

            // purchase 状态按生效时间排序：当前生效的是「最后一个已开始的」；下一状态用于推算截止时间
            JSONArray purchases = c.optJSONArray("purchase");
            if (purchases == null || purchases.length() == 0) continue;
            List<JSONObject> ordered = new ArrayList<>();
            for (int p = 0; p < purchases.length(); p++) {
                JSONObject po = purchases.optJSONObject(p);
                if (po != null) ordered.add(po);
            }
            java.util.Collections.sort(ordered, new java.util.Comparator<JSONObject>() {
                @Override
                public int compare(JSONObject a, JSONObject b) {
                    long ta = parseIso(a.optString("purchaseStateEffectiveDate", ""));
                    long tb = parseIso(b.optString("purchaseStateEffectiveDate", ""));
                    return ta < tb ? -1 : (ta > tb ? 1 : 0);
                }
            });
            int started = 0;
            for (JSONObject po : ordered) {
                if (parseIso(po.optString("purchaseStateEffectiveDate", "")) <= now) started++;
            }
            int idx = Math.max(started - 1, 0);
            JSONObject cur = ordered.get(idx);
            if (!"Claim".equals(cur.optString("purchaseType", ""))) continue;
            JSONObject next = idx + 1 < ordered.size() ? ordered.get(idx + 1) : null;

            long end = 0;
            JSONObject disc = cur.optJSONObject("discount");
            if (disc != null) end = parseIso(disc.optString("discountEndDate", ""));
            if (end == 0 && next != null) end = parseIso(next.optString("purchaseStateEffectiveDate", ""));
            long start = parseIso(cur.optString("purchaseStateEffectiveDate", ""));

            FreeGame g = new FreeGame();
            g.source = "mobile";
            g.kind = "mobile";
            g.platform = platform;
            g.offerType = "MOBILE";
            g.id = "mobile:" + slug;
            g.slug = slug;
            g.title = title + "（" + pName + "）";
            g.description = "Epic 手游限时免费（" + pName + "），领取后永久入库";
            g.startMs = start;
            g.endMs = end;
            g.storeUrl = STORE_BASE + "/p/" + slug;
            g.altUrl = g.storeUrl;
            String img = "";
            JSONObject media = c.optJSONObject("media");
            if (media != null) {
                JSONObject wide = media.optJSONObject("card16x9");
                if (wide != null) img = wide.optString("imageSrc", "");
                if (img.isEmpty()) {
                    JSONObject ic = media.optJSONObject("appIcon");
                    if (ic != null) img = ic.optString("imageSrc", "");
                }
            }
            g.coverUrl = img;
            out.add(g);
        }
        return out;
    }

    /**
     * WebView 回传的 0 元促销条目（字段被压短，见 Js.BRIDGE_FETCH）：
     * t 标题 / d 描述 / o offerType / ps productSlug / om offerMappings / cm catalogNs.mappings
     * ki keyImages / dp discountPrice / op originalPrice / cur 币种 / fmt 原价文本 / re 规则截止 / po 促销窗口 [[start,end,pct]...]
     */
    static List<FreeGame> parseSalesBridge(JSONArray els, long now) {
        List<FreeGame> out = new ArrayList<>();
        for (int i = 0; i < els.length(); i++) {
            JSONObject el = els.optJSONObject(i);
            if (el == null) continue;
            // 只保留「原价 > 0、现在 0 元」的真限免；免费游玩（原价 0）与付费折扣都会被排除
            long orig = el.optLong("op", 0);
            long disc = el.optLong("dp", -1);
            if (orig <= 0 || disc != 0) continue;

            String offerType = el.optString("o", "");
            JSONArray offMaps = el.optJSONArray("om");
            JSONArray cnMaps = el.optJSONArray("cm");
            String slug = saleSlug(offerType, el.optString("ps", ""), offMaps, cnMaps);
            if (slug.isEmpty() || isMobileSlug(slug)) continue;

            long start = 0, end = 0;
            JSONArray po = el.optJSONArray("po");
            if (po != null) {
                for (int k = 0; k < po.length(); k++) {
                    JSONArray win = po.optJSONArray(k);
                    if (win == null || win.length() < 3) continue;
                    int pct = win.optInt(2, -1);
                    if (pct != 0) continue;
                    long s = parseIso(win.optString(0, ""));
                    long e = parseIso(win.optString(1, ""));
                    if (e > now) {
                        start = s;
                        end = e;
                        break;
                    }
                }
            }
            if (end == 0) end = parseIso(el.optString("re", ""));

            FreeGame g = new FreeGame();
            g.source = "sale";
            g.offerType = offerType;
            g.platform = "pc";
            if ("BASE_GAME".equals(offerType)) g.kind = "sale";
            else if ("BUNDLE".equals(offerType)) g.kind = "bundle";
            else g.kind = "dlc";
            g.id = "sale:" + slug;
            g.slug = slug;
            g.title = el.optString("t", "");
            String desc = el.optString("d", "");
            if (desc.equals(g.title)) desc = "";
            g.description = desc;
            g.startMs = start;
            g.endMs = end;
            g.storeUrl = STORE_BASE + "/p/" + slug;
            g.altUrl = g.storeUrl;
            g.coverUrl = pickCover(el.optJSONArray("ki"));
            g.originalPriceText = priceTextFrom(el.optString("fmt", ""), el.optString("cur", ""), orig);
            out.add(g);
        }
        return out;
    }

    /** 0 元促销的页面 slug：DLC/附加内容用 offer 页；本体/礼包用 productHome 页。 */
    private static String saleSlug(String offerType, String productSlug, JSONArray offMaps, JSONArray cnMaps) {
        if (isAddonType(offerType)) {
            String s = firstPageSlug(offMaps, null);
            if (!s.isEmpty()) return s;
        }
        String s = firstPageSlug(cnMaps, "productHome");
        if (!s.isEmpty()) return s;
        s = firstPageSlug(offMaps, "productHome");
        if (!s.isEmpty()) return s;
        s = firstSegment(clean(productSlug));
        if (!s.isEmpty()) return s;
        return firstPageSlug(offMaps, null);
    }

    private static boolean isAddonType(String offerType) {
        if (offerType == null) return false;
        String t = offerType.toUpperCase(Locale.ROOT);
        return t.contains("DLC") || t.contains("ADD_ON") || t.contains("ADDON")
                || t.contains("CONSUMABLE") || t.contains("VIRTUAL") || t.contains("SUB");
    }

    private static boolean isMobileSlug(String slug) {
        return slug != null && slug.matches("(?i).*-(android|ios)-[0-9a-f]{6}$");
    }

    private static String firstPageSlug(JSONArray maps, String pageType) {
        if (maps == null) return "";
        for (int i = 0; i < maps.length(); i++) {
            JSONObject m = maps.optJSONObject(i);
            if (m == null) continue;
            if (pageType != null && !pageType.equals(m.optString("pageType", ""))) continue;
            String s = clean(m.optString("pageSlug", ""));
            if (!s.isEmpty()) return s;
        }
        return "";
    }

    private static String firstSegment(String s) {
        if (s == null) return "";
        int i = s.indexOf('/');
        return i > 0 ? s.substring(0, i) : s;
    }

    private static String pickCover(JSONArray imgs) {
        String tall = "", thumb = "", wide = "";
        if (imgs == null) return "";
        for (int j = 0; j < imgs.length(); j++) {
            JSONObject im = imgs.optJSONObject(j);
            if (im == null) continue;
            String type = im.optString("type", "");
            String url = im.optString("url", "");
            if (url.isEmpty()) continue;
            if ("OfferImageTall".equals(type) && tall.isEmpty()) tall = url;
            else if ("Thumbnail".equals(type) && thumb.isEmpty()) thumb = url;
            else if (("OfferImageWide".equals(type) || "DieselStoreFrontWide".equals(type)) && wide.isEmpty()) wide = url;
        }
        return !tall.isEmpty() ? tall : (!thumb.isEmpty() ? thumb : wide);
    }

    private static String priceTextFrom(JSONObject price) {
        try {
            if (price == null) return "";
            JSONObject total = price.optJSONObject("totalPrice");
            if (total == null) return "";
            long original = total.optLong("originalPrice", 0);
            if (original <= 0) return "";
            String cur = total.optString("currencyCode", "");
            JSONObject fp = total.optJSONObject("fmtPrice");
            String fmt = fp == null ? "" : fp.optString("originalPrice", "");
            return priceTextFrom(fmt, cur, original);
        } catch (Exception e) {
            return "";
        }
    }

    private static String priceTextFrom(String fmt, String cur, long originalCents) {
        if (originalCents <= 0) return "";
        if (fmt != null && !fmt.isEmpty()) return symbolOf(cur) + fmt;
        return symbolOf(cur) + money(originalCents);
    }

    private static String money(long cents) {
        if (cents % 100 == 0) return String.valueOf(cents / 100);
        return String.format(Locale.US, "%.2f", cents / 100.0);
    }

    private static String clean(String s) {
        if (s == null) return "";
        s = s.trim();
        if (s.equals("[]") || s.equals("null") || s.equals("/home")) return "";
        return s;
    }

    private static String symbolOf(String cur) {
        if ("CNY".equals(cur) || cur == null || cur.isEmpty()) return "¥";
        if ("USD".equals(cur)) return "$";
        if ("HKD".equals(cur)) return "HK$";
        if ("EUR".equals(cur)) return "€";
        if ("GBP".equals(cur)) return "£";
        return cur + " ";
    }

    static long parseIso(String s) {
        if (s == null || s.isEmpty()) return 0L;
        try {
            int dot = s.indexOf('.');
            if (dot > 0) {
                String tail = s.substring(dot);
                s = s.substring(0, dot) + (tail.endsWith("Z") ? "Z" : "");
            }
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = f.parse(s);
            return d == null ? 0L : d.getTime();
        } catch (Exception e) {
            return 0L;
        }
    }
}