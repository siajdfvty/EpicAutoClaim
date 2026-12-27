package com.epicautoclaim.app;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * 隐藏 WebView 抓取器：Epic 的 GraphQL（0 元促销）与 discover/home（手游限免）会拦截纯 Java HTTP 请求（403），
 * 但允许来自 store.epicgames.com 页面自身的同源 fetch（CORS 明确放行该来源）。所以这里挂一个 1dp 的隐藏 WebView：
 *   1) 先打开商店页（若遇到 Cloudflare 人机验证则回调 onNeedVerify，等用户去可见页面点一次验证后共享的 cf_clearance Cookie 生效）；
 *   2) 页面就绪后执行 Js.bridgeFetch：同源 POST /graphql + GET discover/home，把结果压短写入 window.__eac_result；
 *   3) 轮询读出结果交给 EpicApi.parseBridge 解析。
 */
public class WebFetcher {

    public interface Listener {
        /** 需要在可见页面完成一次人机验证（Cloudflare）。 */
        void onNeedVerify();

        /** 进度文案（显示在主页汇总行）。 */
        void onProgress(String text);

        /** 抓取结束：games 为手游 + 0 元促销（礼包/DLC/发行商）条目，errors 为各来源失败说明。 */
        void onResult(List<FreeGame> games, List<String> errors);
    }

    private static final String UA_DESKTOP =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/131.0.0.0 Safari/537.36";
    private static final String STORE_SHELL_URL = EpicApi.FREE_GAMES_PAGE + "?lang=en-US";
    private static final long POLL_MS = 800;

    private final Handler h = new Handler(Looper.getMainLooper());
    private WebView web;
    private FrameLayout slot;
    private Listener listener;
    private boolean destroyed = false;
    /** 0 空闲；1 等商店页就绪；2 等同源查询结果 */
    private int step = 0;
    private long stepStart = 0L;
    /** 首次看到 Cloudflare 验证页的时刻：自动验证一般几秒内会放行，持续不过才提示用户手动验证。 */
    private long challengeSince = 0L;
    private static final long CHALLENGE_GRACE_MS = 8000;
    private String bridgeScript = "";

    public void attach(Activity act, FrameLayout slot, Listener l) {
        this.listener = l;
        this.slot = slot;
        if (web != null || act == null || slot == null) return;
        try {
            web = new WebView(act);
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setDatabaseEnabled(true);
            s.setUserAgentString(UA_DESKTOP);
            s.setUseWideViewPort(true);
            s.setLoadWithOverviewMode(true);
            s.setSupportZoom(false);
            s.setSupportMultipleWindows(false);
            s.setJavaScriptCanOpenWindowsAutomatically(false);
            s.setCacheMode(WebSettings.LOAD_DEFAULT);
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            cm.setAcceptThirdPartyCookies(web, true);
            web.setWebViewClient(new WebViewClient());
            web.setAlpha(0f);
            slot.addView(web, new FrameLayout.LayoutParams(1, 1));
        } catch (Exception e) {
            web = null;
        }
    }

    public boolean isAttached() {
        return web != null && !destroyed;
    }

    /** 开始（或重新开始）抓取。 */
    public void fetch() {
        if (destroyed || web == null) return;
        step = 1;
        stepStart = System.currentTimeMillis();
        challengeSince = 0L;
        h.removeCallbacks(poll);
        if (listener != null) listener.onProgress("正在获取手游 / 礼包·DLC / 发行商限免…");
        try {
            web.loadUrl(STORE_SHELL_URL);
        } catch (Exception e) {
            finishErr("抓取页面不可用");
            return;
        }
        h.postDelayed(poll, 1400);
    }

    public void destroy() {
        destroyed = true;
        step = 0;
        h.removeCallbacks(poll);
        try {
            if (web != null) {
                if (slot != null) slot.removeView(web);
                web.stopLoading();
                web.destroy();
            }
        } catch (Exception ignored) {
        }
        web = null;
    }

    // ---------------------------------------------------------------- internals

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (destroyed || step == 0 || web == null) return;
            h.postDelayed(this, POLL_MS);
            try {
                if (step == 1) {
                    web.evaluateJavascript(Js.PROBE_STORE_SHELL, new ValueCallback<String>() {
                        @Override
                        public void onReceiveValue(String v) {
                            if (destroyed || step != 1) return;
                            handleShell(v);
                        }
                    });
                } else if (step == 2) {
                    web.evaluateJavascript("(window.__eac_result||'')", new ValueCallback<String>() {
                        @Override
                        public void onReceiveValue(String v) {
                            if (destroyed || step != 2) return;
                            handleBridgeValue(v);
                        }
                    });
                }
            } catch (Exception ignored) {
            }
        }
    };

    private void handleShell(String raw) {
        String json = unwrap(unwrap(raw));
        if (json == null || json.isEmpty()) {
            if (System.currentTimeMillis() - stepStart > 45000) finishErr("商店页面加载超时");
            return;
        }
        try {
            JSONObject o = new JSONObject(json);
            if (o.has("error")) return;
            if (o.optBoolean("challenge")) {
                long now = System.currentTimeMillis();
                if (challengeSince == 0L) challengeSince = now;
                if (now - challengeSince > CHALLENGE_GRACE_MS) {
                    step = 0;
                    h.removeCallbacks(poll);
                    if (listener != null) listener.onNeedVerify();
                }
                return;
            }
            challengeSince = 0L;
            if (o.optBoolean("ready")) {
                step = 2;
                stepStart = System.currentTimeMillis();
                startBridgeFetch();
                return;
            }
        } catch (Exception ignored) {
        }
        if (System.currentTimeMillis() - stepStart > 45000) finishErr("商店页面加载超时");
    }

    private void startBridgeFetch() {
        try {
            bridgeScript = Js.bridgeFetch(EpicApi.salesBodyLiteral());
            web.evaluateJavascript(bridgeScript, new ValueCallback<String>() {
                @Override
                public void onReceiveValue(String v) {
                    String r = unwrap(v);
                    if (r != null && r.startsWith("err:")) finishErr("注入查询脚本失败：" + r);
                }
            });
        } catch (Exception e) {
            finishErr("构造查询失败");
        }
    }

    private void handleBridgeValue(String raw) {
        String json = unwrap(raw);
        if (json == null || json.isEmpty()) {
            // 两路同源查询（0 元促销 + 手游限免）通常几秒内完成，给 45 秒上限
            if (System.currentTimeMillis() - stepStart > 45000) finishErr("查询超时（页面可能仍在验证）");
            return;
        }
        step = 0;
        h.removeCallbacks(poll);
        try {
            JSONObject o = new JSONObject(json);
            boolean salesForbidden = o.optJSONArray("sales") == null && o.optString("salesErr", "").contains("403");
            boolean mobileForbidden = o.optJSONArray("mobile") == null && o.optString("mobileErr", "").contains("403");
            if (salesForbidden && mobileForbidden) {
                // 商店页虽已显示，但接口仍被 Cloudflare 拦：等同于需要用户完成一次验证
                if (listener != null) listener.onNeedVerify();
                return;
            }
        } catch (Exception ignored) {
        }
        EpicApi.Result res = new EpicApi.Result();
        EpicApi.parseBridge(json, res);
        if (listener != null) listener.onResult(res.games, res.errors);
    }

    private void finishErr(String msg) {
        step = 0;
        h.removeCallbacks(poll);
        if (listener != null) {
            java.util.List<String> errs = new java.util.ArrayList<>();
            errs.add(msg);
            listener.onResult(null, errs);
        }
    }

    /** evaluateJavascript 回传值解包：字符串结果会被 JSON 编码一层（带引号）。 */
    private static String unwrap(String v) {
        if (v == null || v.equals("null")) return null;
        try {
            if (v.startsWith("\"")) {
                return new JSONArray("[" + v + "]").getString(0);
            }
            return v;
        } catch (Exception e) {
            return null;
        }
    }
}