package com.epicautoclaim.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JsResult;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 自动领取页：内嵌 WebView 打开 Epic 商店，由原生状态机 + 注入脚本完成
 * 「打开商品页 → 点击获取 → 处理确认弹窗 → 结算页下订单 → 等待 Thanks for your order」。
 * 流程与选择器移植自 vogler/free-games-claimer（AGPL-3.0）。
 */
public class ClaimActivity extends Activity {

    public static final String EXTRA_MODE = "mode";
    public static final int MODE_CLAIM = 1;
    public static final int MODE_LOGIN = 2;
    /** 只做一次页面人机验证：通过后返回，主页接着用共享 Cookie 去查询手游/0 元促销。 */
    public static final int MODE_VERIFY = 3;
    public static final String EXTRA_ACCOUNT = "account";
    /** 主页筛选好的待领取队列（FreeGame JSON 数组）：来源可为周免/手游/礼包·DLC/发行商限免，已剔除「不领取」与已领项。 */
    public static final String EXTRA_QUEUE = "queue";
    /** 待领取队列的落盘文件名（files 目录下）。队列可能上百条，不走 Intent extra，避免 Binder 事务过大闪退。 */
    public static final String QUEUE_FILE = "claim_queue.json";
    /** MODE_VERIFY 返回结果：在已通过验证的商店页里同源查询到的手游/0 元促销精简 JSON。 */
    public static final String EXTRA_BRIDGE = "bridge";

    private static final String UA_DESKTOP =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/131.0.0.0 Safari/537.36";

    private static final String PHASE_BOOT = "BOOT";
    private static final String PHASE_LOGIN = "LOGIN";
    private static final String PHASE_QUEUE = "QUEUE";
    private static final String PHASE_GAME = "GAME";
    private static final String PHASE_DIALOG = "DIALOG";
    private static final String PHASE_CHECKOUT = "CHECKOUT";
    /** MODE_VERIFY：页面就绪后等待同源查询结果（window.__eac_result）。 */
    private static final String PHASE_BRIDGE = "BRIDGE";

    private static final long POLL_MS = 650;

    private WebView web;
    private TextView tvTitle, tvStatus, tvProgress, btnStop;
    private ProgressBar pb;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private int mode = MODE_CLAIM;
    private List<FreeGame> queue = new ArrayList<>();
    private List<FreeGame> pendingQueue = new ArrayList<>();
    private int qIndex = 0;
    private int urlAttempt = 0;
    private String phase = PHASE_BOOT;
    private long phaseStart = 0L;
    private long lastOrderClick = 0L;
    private int orderClicks = 0;
    private int dialogActions = 0;
    private long userWaitStart = 0L;
    private boolean finished = false;
    private boolean started = false;
    private int bridgeRetries = 0;
    private long lastAddLibClick = 0;
    // v2.1：点击「Add to library」提交订单后，Epic 的收据页在本 WebView 里会渲染成空白（#purchase-app 为空），
    // 读不到感谢文案。因此点过下单按钮后，改为回到商品页核对 CTA 是否变成「In Library」来判定领取成功。
    private boolean verifyOrder = false;
    private int verifyTries = 0;
    // 结算页骨架屏超时后的整条重试次数（每个条目最多重试 1 次，nextGame 时清零）
    private int checkoutRetries = 0;
    private String accountName = "";

    private final Map<String, String> outcomeStatus = new LinkedHashMap<>();
    private final Map<String, String> outcomeMsg = new LinkedHashMap<>();

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (finished || !started) return;
            handler.postDelayed(this, POLL_MS);
            final String js;
            if (PHASE_CHECKOUT.equals(phase)) js = Js.PROBE_CHECKOUT;
            else if (PHASE_BRIDGE.equals(phase)) js = "(window.__eac_result||'')";
            else js = Js.PROBE_PAGE;
            final String phaseAtRequest = phase;
            try {
                web.evaluateJavascript(js, new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String value) {
                        if (finished || !phaseAtRequest.equals(phase)) return; // 丢弃切换阶段前发出的旧请求回包
                        handleProbe(value);
                    }
                });
            } catch (Exception ignored) {
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mode = getIntent().getIntExtra(EXTRA_MODE, MODE_CLAIM);
        String qj = getIntent().getStringExtra(EXTRA_QUEUE);
        if (qj == null || qj.isEmpty()) qj = readQueueFile();
        parseQueue(qj);
        setContentView(R.layout.activity_claim);

        web = findViewById(R.id.web);
        tvTitle = findViewById(R.id.tvClaimTitle);
        tvStatus = findViewById(R.id.tvClaimStatus);
        tvProgress = findViewById(R.id.tvProgress);
        btnStop = findViewById(R.id.btnStop);
        pb = findViewById(R.id.pb);

        btnStop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopAndFinish("已停止");
            }
        });

        if (mode == MODE_LOGIN) {
            tvTitle.setText("登录 Epic 账号");
            tvProgress.setVisibility(View.GONE);
        } else if (mode == MODE_VERIFY) {
            tvTitle.setText("完成一次人机验证");
            tvProgress.setVisibility(View.GONE);
        }

        setupWeb();

        started = true;
        phase = PHASE_BOOT;
        phaseStart = System.currentTimeMillis();
        setStatus("正在打开 Epic 商店…");
        web.loadUrl(EpicApi.FREE_GAMES_PAGE);
        handler.postDelayed(poll, 1500);
    }

    private void setupWeb() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUserAgentString(UA_DESKTOP);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        // 预置 Cookie：跳过 Cookie 横幅与年龄门（与上游 vogler/free-games-claimer 一致）
        cm.setCookie("https://store.epicgames.com",
                "OptanonAlertBoxClosed=2020-01-01T00:00:00.000Z; path=/; domain=.epicgames.com; Secure; SameSite=Lax");
        cm.setCookie("https://store.epicgames.com",
                "HasAcceptedAgeGates=USK:9007199254740991,general:18,EPIC SUGGESTED RATING:18; path=/; domain=store.epicgames.com; Secure");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (!finished) restartPoll(400);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                result.confirm();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                result.confirm();
                return true;
            }
        });
    }

    private void restartPoll(long delay) {
        handler.removeCallbacks(poll);
        handler.postDelayed(poll, delay);
    }

    private void stopPoll() {
        handler.removeCallbacks(poll);
        handler.removeCallbacksAndMessages(null);
    }

    private void setStatus(String s) {
        tvStatus.setText(s);
    }

    private void updateProgress() {
        if (mode == MODE_LOGIN) return;
        int done = Math.min(qIndex, queue.size());
        tvProgress.setText(done + "/" + queue.size());
    }

    private void handleProbe(String raw) {
        if (PHASE_BRIDGE.equals(phase)) {
            handleBridgeValue(raw);
            return;
        }
        String json = unwrap(raw);
        if (json == null || json.isEmpty()) return;
        try {
            JSONObject o = new JSONObject(json);
            // v2.1 修正：PROBE_CHECKOUT 会返回 error:""（页面报错文案为空）——之前只要「有 error 字段」就丢弃，
            // 导致结算页每次回包都被吞掉、整个领取卡死在「进入结算页…」。改成只有非空错误才丢弃。
            if (o.has("error") && !o.optString("error", "").isEmpty()) return;
            long now = System.currentTimeMillis();
            if (PHASE_BOOT.equals(phase)) handleBoot(o, now);
            else if (PHASE_LOGIN.equals(phase)) handleLogin(o, now);
            else if (PHASE_GAME.equals(phase)) handleGame(o, now);
            else if (PHASE_DIALOG.equals(phase)) handleDialog(o, now);
            else if (PHASE_CHECKOUT.equals(phase)) handleCheckout(o, now);
        } catch (Exception ignored) {
        }
    }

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

    private void evalJs(String js) {
        try {
            web.evaluateJavascript(js, null);
        } catch (Exception ignored) {
        }
    }

    private String readAccount(JSONObject o) {
        String name = o.optString("displayName", "");
        if (name.isEmpty() || "null".equals(name)) name = "Epic 用户";
        return name;
    }

    // ---------------------------------------------------------------- phases

    private void handleBoot(JSONObject o, long now) {
        if (mode == MODE_VERIFY) {
            if (o.optBoolean("challenge")) {
                setStatus("请在页面勾选人机验证，通过后自动返回");
                phaseStart = now;
                return;
            }
            if (o.optBoolean("hasNav")) {
                startBridge();
                return;
            }
            long dt = now - phaseStart;
            if (dt > 30000 && urlAttempt == 0) {
                urlAttempt = 1;
                phaseStart = now;
                setStatus("页面加载较慢，重试中…");
                web.loadUrl(EpicApi.FREE_GAMES_PAGE);
            } else if (dt > 90000) {
                failRun("页面未能加载完成，请检查网络后重试");
            } else {
                setStatus("正在打开 Epic 商店页面…");
            }
            return;
        }
        String li = o.optString("loggedIn", "");
        if ("true".equals(li)) {
            accountName = readAccount(o);
            GameStore.setAccount(this, accountName);
            if (mode == MODE_LOGIN) {
                finishOk("登录成功：" + accountName);
                return;
            }
            beginQueue();
            return;
        }
        if ("false".equals(li)) {
            phase = PHASE_LOGIN;
            phaseStart = now;
            setStatus("请登录 Epic 账号");
            web.loadUrl(EpicApi.LOGIN_URL);
            return;
        }
        if (o.optBoolean("challenge")) {
            setStatus("请在页面完成人机验证…");
            phaseStart = now;
            return;
        }
        long dt = now - phaseStart;
        if (dt > 30000) {
            if (urlAttempt == 0) {
                urlAttempt = 1;
                phaseStart = now;
                setStatus("页面加载较慢，重试中…");
                web.loadUrl(EpicApi.FREE_GAMES_PAGE);
            } else if (dt > 60000) {
                failRun("无法打开 Epic 商店页面（网络不可用或被拦截）");
            }
        }
    }

    private void handleLogin(JSONObject o, long now) {
        if ("true".equals(o.optString("loggedIn", ""))) {
            accountName = readAccount(o);
            GameStore.setAccount(this, accountName);
            if (mode == MODE_LOGIN) {
                finishOk("登录成功：" + accountName);
                return;
            }
            beginQueue();
            return;
        }
        if (o.optBoolean("challenge")) {
            setStatus("请在页面完成人机验证…");
            phaseStart = now;
        } else {
            setStatus("请在页面登录 Epic 账号，登录后自动继续");
        }
    }

    /** 从私有目录读取主页写入的待领取队列；读完即删除，避免旧队列串到下一次。 */
    private String readQueueFile() {
        java.io.File f = new java.io.File(getFilesDir(), QUEUE_FILE);
        if (!f.exists()) return null;
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            } finally {
                in.close();
            }
            f.delete();
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    private void parseQueue(String json) {
        pendingQueue = new ArrayList<>();
        if (json == null || json.isEmpty()) return;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                FreeGame g = FreeGame.fromJson(o);
                if (g.id != null && !g.id.isEmpty() && g.storeUrl != null && !g.storeUrl.isEmpty()) pendingQueue.add(g);
            }
        } catch (Exception ignored) {
            pendingQueue.clear();
        }
    }

    /** MODE_VERIFY：商店页已就绪，就地执行同源查询（手游限免 + 0 元促销），结果随 Intent 带回主页。 */
    private void startBridge() {
        phase = PHASE_BRIDGE;
        phaseStart = System.currentTimeMillis();
        setStatus("验证通过，正在获取手游 / 礼包·DLC / 发行商限免…");
        evalJs(Js.bridgeFetch(EpicApi.salesBodyLiteral()));
        restartPoll(900);
    }

    private void handleBridgeValue(String raw) {
        String json = unwrap(raw);
        long now = System.currentTimeMillis();
        if (json != null && json.startsWith("{") && !json.contains("\"salesErr\"") && !json.contains("\"mobileErr\"")) {
            return; // 不是同源查询结果（例如页面状态探测的回包），忽略，继续等
        }
        if (json == null || !json.startsWith("{")) {
            // 免费附加内容要翻 10 多页（约 500 条），给足 60 秒
            if (now - phaseStart > 60000) {
                failRun("查询超时，请检查网络后重试");
            }
            return;
        }
        finished = true;
        stopPoll();
        try {
            JSONObject o = new JSONObject(json);
            boolean salesForbidden = o.optJSONArray("sales") == null && o.optString("salesErr", "").contains("403");
            boolean mobileForbidden = o.optJSONArray("mobile") == null && o.optString("mobileErr", "").contains("403");
            if (salesForbidden && mobileForbidden && bridgeRetries < 1) {
                bridgeRetries++;
                finished = false;
                phase = PHASE_BOOT;
                urlAttempt = 0;
                phaseStart = now;
                setStatus("验证尚未生效，请重新加载页面…");
                web.loadUrl(EpicApi.FREE_GAMES_PAGE);
                restartPoll(1500);
                return;
            }
        } catch (Exception ignored) {
        }
        Intent data = new Intent();
        data.putExtra(EXTRA_BRIDGE, json);
        setResult(RESULT_OK, data);
        finish();
    }

    /** 账号登录成功后进入领取队列：优先用主页传进来的队列；没有传入时退回只拉官方周免。 */
    private void beginQueue() {
        if (PHASE_QUEUE.equals(phase)) return; // 防止轮询期间重复触发
        phase = PHASE_QUEUE;
        handler.removeCallbacks(poll);
        if (!pendingQueue.isEmpty()) {
            queue = new ArrayList<>(pendingQueue);
            qIndex = 0;
            outcomeStatus.clear();
            outcomeMsg.clear();
            updateProgress();
            setStatus("准备领取 " + queue.size() + " 项…");
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    startGame();
                }
            }, 300);
            return;
        }
        setStatus("正在获取本期免费游戏列表…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<FreeGame> list = null;
                String err = null;
                try {
                    list = EpicApi.fetchWeekly();
                } catch (Exception e) {
                    err = e.getMessage();
                }
                final List<FreeGame> fl = list;
                final String fe = err;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (finished) return;
                        if (fl == null) {
                            failRun("获取免费游戏列表失败：" + fe);
                            return;
                        }
                        queue = fl;
                        qIndex = 0;
                        outcomeStatus.clear();
                        outcomeMsg.clear();
                        updateProgress();
                        if (queue.isEmpty()) {
                            finishRun();
                            return;
                        }
                        handler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                startGame();
                            }
                        }, 300);
                    }
                });
            }
        }).start();
    }

    private void startGame() {
        if (finished) return;
        if (qIndex >= queue.size()) {
            finishRun();
            return;
        }
        FreeGame g = queue.get(qIndex);
        urlAttempt = 0;
        orderClicks = 0;
        lastOrderClick = 0;
        dialogActions = 0;
        lastAddLibClick = 0;
        userWaitStart = 0;
        verifyOrder = false;
        verifyTries = 0;
        phase = PHASE_GAME;
        phaseStart = System.currentTimeMillis();
        tvTitle.setText("自动领取 (" + (qIndex + 1) + "/" + queue.size() + ")");
        updateProgress();
        setStatus("打开：" + g.title);
        web.loadUrl(g.storeUrl);
        restartPoll(700);
    }

    private void handleGame(JSONObject o, long now) {
        FreeGame g = queue.get(qIndex);
        String url = o.optString("url", "");
        if (url.contains("epicgames.com/id/login") || url.contains("/id/login")) {
            phase = PHASE_LOGIN;
            phaseStart = now;
            setStatus("登录已失效，请重新登录");
            web.loadUrl(EpicApi.LOGIN_URL);
            return;
        }
        // v2.1 修复「换页竞态」：刚 loadUrl 切到下一条时，轮询可能在旧页面还没被替换前执行，
        // 会把上一条页面的 CTA（例如 In Library / Requires Base Game）误算到这一条头上（连续多条被错标「已在库」）。
        // 回包里的 URL 必须属于当前条目的页面，否则直接丢弃，等新页面加载完再判断。
        // 2026-12-27 修复：Epic 会把 /en-US/p/<slug> 重定向成 /p/<slug>?lang=en-US（地区前缀被去掉），
        // 以前用 startsWith 比对整条 URL 会永远对不上 → 卡在「打开：xxx」不动。改为只比对 /p/ 后面的 slug，
        // 且长时间对不上也走超时（重试备用链接 → 判失败），不会再无限等待。
        boolean onThisItem = sameItemUrl(url, g.storeUrl, g.altUrl);
        if (!onThisItem) {
            if (now - phaseStart > 25000) failGameTimeout(g);
            return;
        }
        if (o.optBoolean("challenge")) {
            setStatus("请在页面完成人机验证…");
            phaseStart = now;
            return;
        }
        if (o.optBoolean("regionBlocked")) {
            // 商品页整页提示「This content is currently unavailable in your platform or region.」→ 平台/地区不支持，直接跳过
            record(g, GameStore.SKIP_REGION, "当前账号所在地区/平台不可领（商品页提示不可用），已自动跳过");
            nextGame();
            return;
        }
        if (o.optBoolean("hasAgeGate")) {
            evalJs(Js.AGE_STEP);
            setStatus("填写年龄确认…");
            phaseStart = now;
            return;
        }
        if (o.optBoolean("hasContinue")) {
            evalJs(Js.clickByRegex("/^(continue|继续)$/i"));
            setStatus("处理内容提示…");
            phaseStart = now;
            return;
        }
        String cta = o.isNull("cta") ? null : o.optString("cta", null);
        boolean visible = o.optBoolean("ctaVisible", false);
        if (cta != null && visible) {
            String t = cta.toLowerCase(Locale.ROOT);
            if (t.contains("in library") || t.contains("已在库")) {
                if (verifyOrder) {
                    record(g, GameStore.CLAIMED, "领取成功，已入库");
                } else {
                    record(g, GameStore.EXISTED, "游戏已在库中");
                }
                nextGame();
                return;
            }
            if (t.contains("requires base game") || t.contains("需要基础")) {
                record(g, GameStore.SKIP_BASE, "需要先拥有基础游戏");
                nextGame();
                return;
            }
            if (t.contains("unavailable") || t.contains("not available") || t.contains("不可用") || t.contains("不可领") || t.contains("地区")) {
                // 区域限制：页面明确提示当前账号所在地区不可领 → 记「区域不可用」，同账号本次免费期内不再重试
                record(g, GameStore.SKIP_REGION, "当前账号所在地区不可领（商品页显示「" + cta + "」），已自动跳过");
                nextGame();
                return;
            }
            if (t.contains("coming soon") || t.contains("即将")) {
                record(g, GameStore.SKIP, "当前暂不可领取（" + cta + "）");
                nextGame();
                return;
            }
            if (t.contains("buy now") || t.contains("purchase") || t.contains("pre-order")
                    || t.contains("立即购买") || t.contains("购买") || t.contains("预购")) {
                // 商品页给的是付费按钮：该地区不提供这个免费礼包（或活动已结束），不能点，直接跳过
                record(g, g.regionHint ? GameStore.SKIP_REGION : GameStore.SKIP,
                        g.regionHint
                                ? "当前账号所在地区不可领（商品页显示「" + cta + "」），已自动跳过"
                                : "商品页显示「" + cta + "」（促销可能已结束），已跳过");
                nextGame();
                return;
            }
            if (verifyOrder) {
                // 下单后回商品页核对：还没变成「已在库」
                if (verifyTries >= 2) {
                    record(g, GameStore.FAILED, "已提交订单但库中未出现该游戏，请稍后手动核对");
                    nextGame();
                    return;
                }
                verifyOrder = false; // 允许再走一遍领取流程
            }
            setStatus("点击「" + cta + "」");
            evalJs(Js.CLICK_CTA);
            phase = PHASE_DIALOG;
            phaseStart = now;
            dialogActions = 0;
            return;
        }
        if (now - phaseStart > 25000) failGameTimeout(g);
    }

    private void failGameTimeout(FreeGame g) {
        long now = System.currentTimeMillis();
        if (urlAttempt == 0 && g.altUrl != null && !g.altUrl.isEmpty() && !g.altUrl.equals(g.storeUrl)) {
            urlAttempt = 1;
            phaseStart = now;
            setStatus("重试备用链接…");
            web.loadUrl(g.altUrl);
            restartPoll(700);
        } else {
            record(g, GameStore.FAILED, "页面未找到领取按钮（链接可能无效或商品已下架）");
            nextGame();
        }
    }

    /** 取商店商品链接里的 slug（忽略地区前缀 /en-US、查询串、锚点），用于判断当前页面是否属于该条目。 */
    private static String slugOf(String u) {
        if (u == null) return "";
        String s = u;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int h = s.indexOf('#');
        if (h >= 0) s = s.substring(0, h);
        int i = s.indexOf("/p/");
        if (i < 0) return "";
        s = s.substring(i + 3);
        int slash = s.indexOf('/');
        if (slash >= 0) s = s.substring(0, slash);
        try {
            s = android.net.Uri.decode(s);
        } catch (Exception ignored) {
        }
        return s.toLowerCase(Locale.ROOT);
    }

    private static boolean sameItemUrl(String url, String expUrl, String altUrl) {
        String a = slugOf(url);
        if (a.isEmpty()) return false;
        if (a.equals(slugOf(expUrl))) return true;
        return altUrl != null && !altUrl.isEmpty() && a.equals(slugOf(altUrl));
    }

    private void handleDialog(JSONObject o, long now) {
        FreeGame g = queue.get(qIndex);
        if (o.optBoolean("thanks")) {
            record(g, GameStore.CLAIMED, "领取成功，已入库");
            nextGame();
            return;
        }
        String iframe = o.isNull("iframeSrc") ? "" : o.optString("iframeSrc", "");
        if (iframe != null && iframe.length() > 0 && !iframe.startsWith("about:")
                && !iframe.startsWith("javascript") && !iframe.startsWith("blob:")) {
            if (iframe.startsWith("/")) iframe = "https://store.epicgames.com" + iframe;
            setStatus("进入结算页…");
            phase = PHASE_CHECKOUT;
            phaseStart = now;
            orderClicks = 0;
            lastOrderClick = 0;
            userWaitStart = 0;
            web.loadUrl(iframe);
            restartPoll(700);
            return;
        }
        if (o.optBoolean("challenge")) {
            setStatus("请在页面完成人机验证…");
            phaseStart = now;
            return;
        }
        if (o.optBoolean("regionBlocked")) {
            record(g, GameStore.SKIP_REGION, "当前账号所在地区/平台不可领（商品页提示不可用），已自动跳过");
            nextGame();
            return;
        }
        if (o.optBoolean("hasAgeGate")) {
            evalJs(Js.AGE_STEP);
            setStatus("填写年龄确认…");
            bumpDialog(now);
            return;
        }
        if (o.optBoolean("hasContinue")) {
            evalJs(Js.clickByRegex("/^(continue|继续)$/i"));
            setStatus("确认内容提示…");
            bumpDialog(now);
            return;
        }
        if (o.optBoolean("hasYesBuyNow")) {
            evalJs(Js.clickByRegex("/^(yes, buy now|是的，立即购买)$/i"));
            setStatus("确认版本提示…");
            bumpDialog(now);
            return;
        }
        // v2.1：新版 Epic 在商品页里直接弹出「This is free. Add it to your library to get started.」免费结算弹窗，
// 按钮是「Add to library」，没有独立的结算 iframe。只有该按钮出现时才点（它是 0 元入库按钮）。
        if (o.optBoolean("hasAddLib") && now - lastAddLibClick > 5000) {
            lastAddLibClick = now;
            evalJs(Js.clickByRegex(Js.RE_FREE_JS));
            setStatus("点击「Add to library」，等待结果…");
            bumpDialog(now);
            return;
        }
        if (o.optBoolean("hasEula")) {
            evalJs(Js.ACCEPT_EULA);
            setStatus("同意用户协议…");
            bumpDialog(now);
            return;
        }
        String cta = o.isNull("cta") ? null : o.optString("cta", null);
        if (cta != null && (cta.contains("in library") || cta.contains("已在库"))) {
            record(g, GameStore.EXISTED, "游戏已在库中");
            nextGame();
            return;
        }
        if (now - phaseStart > 55000) {
            record(g, GameStore.FAILED, "未进入结算页（确认弹窗未能完成）");
            nextGame();
        }
    }

    private void bumpDialog(long now) {
        dialogActions++;
        if (dialogActions <= 20) phaseStart = now;
    }

    private void handleCheckout(JSONObject o, long now) {
        FreeGame g = queue.get(qIndex);
        if (o.optBoolean("thanks")) {
            record(g, GameStore.CLAIMED, "领取成功，已入库");
            nextGame();
            return;
        }
        if (o.optBoolean("unavailable")) {
            record(g, GameStore.SKIP_REGION, "当前账号所在地区不可领（结算页提示 unavailable in your region），已自动跳过");
            nextGame();
            return;
        }
        if (o.optBoolean("captchaFailed")) {
            record(g, GameStore.FAILED, "人机验证失败，请稍后重试");
            nextGame();
            return;
        }
        if (o.optBoolean("challenge")) {
            setStatus("请在页面完成人机验证…");
            phaseStart = now;
            return;
        }
        boolean waitUser = false;
        if (o.optBoolean("hasPin")) {
            setStatus("请在页面输入家长控制 PIN");
            waitUser = true;
        }
        if (o.optBoolean("hasCaptcha")) {
            setStatus("请在页面完成人机验证，完成后自动继续");
            waitUser = true;
        }
        if (o.optBoolean("iAccept")) {
            evalJs(Js.clickByRegex("/^(i accept|我接受)$/i"));
            setStatus("同意条款…");
        }
        if (waitUser) {
            if (userWaitStart == 0) userWaitStart = now;
            if (now - userWaitStart > 6 * 60 * 1000) {
                record(g, GameStore.FAILED, "等待手动验证超时");
                nextGame();
            }
            return;
        }
        userWaitStart = 0;

        // ---- 0 元安全校验（v2）----
        // freeBtn：「Add to library / 添加到库」——只有 Epic 把订单算成 0 元才会出现的免费下单按钮
        // place ：「Place Order / 下订单」——旧版结算页的通用下单按钮
        // paidBtn：「Pay Now / Purchase / 立即支付」——付费订单按钮
        // total ：「free」/「paid」/「」（订单 Total 行读数）
        boolean freeBtn = o.optBoolean("freeBtn");
        boolean paidBtn = o.optBoolean("paidBtn");
        boolean place = o.optBoolean("placeOrder");
        String total = o.optString("total", "");

        // v2.1：点过下单按钮后，若页面已没有下单按钮（跳到了收据页 / 渲染成空白），回商品页核对是否已入库
        if (orderClicks > 0 && now - lastOrderClick > 8000 && !freeBtn && !place && !paidBtn) {
            verifyOrder = true;
            verifyTries++;
            urlAttempt = 1; // 核对时不再走备用链接重试
            phase = PHASE_GAME;
            phaseStart = now;
            setStatus("已提交订单，核对入库状态…");
            web.loadUrl(g.storeUrl);
            restartPoll(800);
            return;
        }
        if ("paid".equals(total)) {
            record(g, GameStore.ABORT_PRICE, "结算页显示需要付款（总价非 0 元），已中止下单");
            nextGame();
            return;
        }
        if (paidBtn && !freeBtn) {
            record(g, GameStore.ABORT_PRICE, "结算页是付费下单按钮，已中止下单");
            nextGame();
            return;
        }
        boolean zeroConfirmed = "free".equals(total) || freeBtn;
        boolean canClick;
        if (freeBtn) {
            canClick = true;
        } else if (place) {
            // 旧版「Place Order」按钮：总价已读到 0 元，或读不到总价但属于官方限免（周免/手游）时才沿用旧流程
            canClick = zeroConfirmed || (total.isEmpty() && g.isOfficialGiveaway());
        } else {
            canClick = false;
        }

        boolean loading = o.optBoolean("placeLoading");
        boolean disabled = o.optBoolean("placeDisabled");
        if (canClick && !loading && !disabled && orderClicks < 3 && now - lastOrderClick > 9000) {
            orderClicks++;
            lastOrderClick = now;
            setStatus(freeBtn ? "点击「Add to library」，等待结果…" : "点击「下订单」，等待结果…");
            evalJs(Js.CLICK_PLACE_ORDER);
            phaseStart = now;
            return;
        }
        if (now - phaseStart > 90000) {
            String err = o.optString("error", "");
            // v2.1：有时结算页一直停在骨架屏（加载占位），一个按钮都读不到——第一次超时先整条重试一遍（会拿新的 purchaseToken），
            // 只是页面慢的话重试基本就能过去；重试后仍超时才记为失败。
            if (orderClicks == 0 && !freeBtn && !place && !paidBtn && checkoutRetries < 1) {
                checkoutRetries++;
                setStatus("结算页加载超时，重试领取…");
                startGame();
                return;
            }
            if (!canClick && (place || freeBtn)) {
                record(g, GameStore.FAILED, "结算页无法确认 0 元总价，为安全起见未下单");
            } else {
                record(g, GameStore.FAILED, "结算超时" + (err.isEmpty() ? "" : "：" + err));
            }
            nextGame();
        }
    }

    // ---------------------------------------------------------------- results

    private void record(FreeGame g, String status, String msg) {
        outcomeStatus.put(g.id, status);
        outcomeMsg.put(g.id, msg);
        GameStore.putResult(this, g.id, g.title, g.slug, status, msg);
        setStatus(g.title + "：" + GameStore.label(status));
    }

    private void nextGame() {
        qIndex++;
        checkoutRetries = 0;
        updateProgress();
        handler.removeCallbacks(poll);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                startGame();
            }
        }, 900);
    }

    private void finishRun() {
        if (finished) return;
        finished = true;
        stopPoll();
        int claimed = 0, existed = 0, failed = 0, skipped = 0;
        StringBuilder sb = new StringBuilder();
        for (FreeGame g : queue) {
            String st = outcomeStatus.get(g.id);
            if (st == null) continue;
            if (GameStore.CLAIMED.equals(st)) claimed++;
            else if (GameStore.EXISTED.equals(st)) existed++;
            else if (GameStore.FAILED.equals(st)) failed++;
            else skipped++;
            sb.append("· ").append(g.title).append("：").append(GameStore.label(st));
            String m = outcomeMsg.get(g.id);
            if (m != null && !m.isEmpty() && !GameStore.CLAIMED.equals(st) && !GameStore.EXISTED.equals(st)) {
                sb.append("（").append(m).append("）");
            }
            sb.append("\n");
        }
        String summary = "领取 " + claimed + " · 已在库 " + existed
                + (skipped > 0 ? " · 跳过 " + skipped : "")
                + (failed > 0 ? " · 失败 " + failed : "");
        String time = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(new Date());
        GameStore.setLastRun(this, time + " " + summary);
        if (claimed == 0 && existed == 0 && failed == 0 && skipped == 0) {
            // 队列为空
            showResultDialog("提示", "当前没有可领取的免费游戏。");
            return;
        }
        showResultDialog("领取完成", summary + "\n\n" + sb.toString().trim());
    }

    private void finishOk(String msg) {
        if (finished) return;
        finished = true;
        stopPoll();
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        setResult(RESULT_OK);
        finish();
    }

    private void failRun(String reason) {
        if (finished) return;
        finished = true;
        stopPoll();
        showResultDialog("未能完成", reason);
    }

    private void stopAndFinish(String reason) {
        if (finished) return;
        finished = true;
        stopPoll();
        GameStore.setLastRun(this, reason + " · " + new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(new Date()));
        Toast.makeText(this, reason, Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }

    private void showResultDialog(String title, String msg) {
        if (isFinishing()) return;
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setCancelable(false)
                .setPositiveButton("好的", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        setResult(RESULT_OK);
                        finish();
                    }
                })
                .show();
    }

    @Override
    public void onBackPressed() {
        stopAndFinish("已停止");
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        finished = true;
        stopPoll();
        try {
            web.stopLoading();
            web.destroy();
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }
}