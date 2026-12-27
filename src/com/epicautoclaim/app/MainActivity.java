package com.epicautoclaim.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.AdapterView;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 主页：账号状态、分类标签（周免 / 手游 / 礼包·DLC / 发行商限免）、
 * 一键领取（跳过「不领取」与已领项）、每行的「领取 / 不领取」开关、每日自动检查开关。
 * 数据来源：周免走直连 HTTP；手游与 0 元促销由隐藏 WebView 同源查询（见 WebFetcher）。
 */
public class MainActivity extends Activity {

    private static final int REQ_CLAIM = 1001;
    private static final int REQ_NOTIF = 1002;
    private static final int REQ_VERIFY = 1003;

    private static final String VERIFY_TEXT_DEFAULT =
            "⚠ 需要先完成一次人机验证，才能获取「手游 / 礼包·DLC / 发行商限免」列表。点这里去验证 ›";
    private static final String VERIFY_TEXT_UPDATE =
            "↻ 点这里更新「手游 / 礼包·DLC / 发行商限免」列表（在已验证的商店页里查询）›";

    private final List<FreeGame> weeklyGames = new ArrayList<>();
    private final List<FreeGame> extraGames = new ArrayList<>();
    private final List<FreeGame> allGames = new ArrayList<>();
    private final List<FreeGame> shown = new ArrayList<>();
    private String weeklyErr = "";
    private final List<String> extraErrors = new ArrayList<>();
    private String extraProgress = "";

    private GameAdapter adapter;
    private WebFetcher fetcher;
    private TextView tvAccount, btnLogin, btnClaim, btnRefresh, tvSummary, tvEmpty, btnAbout, tvTogglePage, tvVerify;
    private TextView chipWeekly, chipMobile, chipDlc, chipSale;
    private Switch swAutoCheck;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private boolean loading = false;
    /** 是否已经通过「验证页同源查询」成功拿到过手游/礼包/发行商数据；为 true 时刷新不再走隐藏 WebView。 */
    private boolean bridgeOk = false;
    private boolean suppressSwitch = false;
    private boolean pendingEnableAuto = false;
    private String tab = "weekly"; // weekly | mobile | dlc | sale
    private String errorHint = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        ListView list = findViewById(R.id.list);
        tvAccount = findViewById(R.id.tvAccount);
        btnLogin = findViewById(R.id.btnLogin);
        btnClaim = findViewById(R.id.btnClaim);
        btnRefresh = findViewById(R.id.btnRefresh);
        tvSummary = findViewById(R.id.tvSummary);
        tvEmpty = findViewById(R.id.tvEmpty);
        tvTogglePage = findViewById(R.id.tvTogglePage);
        tvVerify = findViewById(R.id.tvVerify);
        swAutoCheck = findViewById(R.id.swAutoCheck);
        btnAbout = findViewById(R.id.btnAbout);
        chipWeekly = findViewById(R.id.chipWeekly);
        chipMobile = findViewById(R.id.chipMobile);
        chipDlc = findViewById(R.id.chipDlc);
        chipSale = findViewById(R.id.chipSale);

        adapter = new GameAdapter(this, shown);
        adapter.setOnToggleListener(new GameAdapter.OnToggleListener() {
            @Override
            public void onToggle(FreeGame g) {
                onRowToggle(g);
            }
        });
        list.setAdapter(adapter);
        list.setEmptyView(tvEmpty);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < shown.size()) {
                    openStore(shown.get(position));
                }
            }
        });

        btnRefresh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadGames(true);
            }
        });
        btnClaim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startClaim();
            }
        });
        btnLogin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onAccountClick();
            }
        });
        btnAbout.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAbout();
            }
        });
        tvTogglePage.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onTogglePage();
            }
        });
        tvVerify.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openVerify();
            }
        });

        View.OnClickListener chipClick = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (v == chipMobile) tab = "mobile";
                else if (v == chipDlc) tab = "dlc";
                else if (v == chipSale) tab = "sale";
                else tab = "weekly";
                applyTab();
            }
        };
        chipWeekly.setOnClickListener(chipClick);
        chipMobile.setOnClickListener(chipClick);
        chipDlc.setOnClickListener(chipClick);
        chipSale.setOnClickListener(chipClick);

        suppressSwitch = true;
        swAutoCheck.setChecked(GameStore.isAutoCheckEnabled(this));
        suppressSwitch = false;
        swAutoCheck.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                if (suppressSwitch) return;
                onAutoCheckToggled(isChecked);
            }
        });

        // 隐藏抓取 WebView（1dp），负责同源查询手游与 0 元促销
        fetcher = new WebFetcher();
        fetcher.attach(this, (FrameLayout) findViewById(R.id.webSlot), new WebFetcher.Listener() {
            @Override
            public void onNeedVerify() {
                extraProgress = "";
                tvVerify.setText(VERIFY_TEXT_DEFAULT);
                tvVerify.setVisibility(View.VISIBLE);
                updateSummary();
            }

            @Override
            public void onProgress(String text) {
                extraProgress = text == null ? "" : text;
                updateSummary();
            }

            @Override
            public void onResult(List<FreeGame> games, List<String> errors) {
                extraProgress = "";
                tvVerify.setVisibility(View.GONE);
                if (games != null) {
                    extraGames.clear();
                    extraGames.addAll(games);
                }
                extraErrors.clear();
                if (errors != null) extraErrors.addAll(errors);
                rebuildAll();
                applyTab();
                refreshState();
            }
        });

        refreshAccountUi();
        applyTab();
        loadGames(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshAccountUi();
        refreshState();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
        if (fetcher != null) fetcher.destroy();
    }

    // ------------------------------------------------------------ data

    private void rebuildAll() {
        allGames.clear();
        allGames.addAll(weeklyGames);
        allGames.addAll(extraGames);
    }

    private void loadGames(final boolean manual) {
        if (loading) return;
        loading = true;
        errorHint = "";
        weeklyErr = "";
        extraErrors.clear();
        extraProgress = "";
        tvVerify.setVisibility(View.GONE);
        tvEmpty.setText("正在获取限免内容…");
        tvSummary.setText("正在获取限免内容…");
        btnClaim.setText("一键领取全部");
        io.execute(new Runnable() {
            @Override
            public void run() {
                List<FreeGame> list = null;
                String err = null;
                try {
                    list = EpicApi.fetchWeekly();
                } catch (Exception e) {
                    err = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                final List<FreeGame> fl = list;
                final String fe = err;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        loading = false;
                        weeklyGames.clear();
                        if (fl != null) {
                            weeklyGames.addAll(fl);
                            weeklyErr = "";
                        } else {
                            weeklyErr = fe;
                            errorHint = "获取失败：" + fe;
                        }
                        rebuildAll();
                        applyTab();
                        refreshState();
                        if (manual) {
                            Toast.makeText(MainActivity.this,
                                    fl != null ? (bridgeOk ? "官方周免已刷新，点横幅更新其它分类" : "官方周免已刷新，正在更新其它分类…") : "官方周免刷新失败",
                                    Toast.LENGTH_SHORT).show();
                        }
                        // 手游 / 礼包·DLC / 发行商限免：优先复用已验证页面；否则先试隐藏 WebView 同源查询
                        if (bridgeOk) {
                            extraErrors.clear();
                            extraProgress = "";
                            tvVerify.setText(VERIFY_TEXT_UPDATE);
                            tvVerify.setVisibility(View.VISIBLE);
                            updateSummary();
                        } else if (fetcher != null && fetcher.isAttached()) {
                            fetcher.fetch();
                        } else {
                            extraErrors.add("抓取页面不可用，手游/礼包·DLC/发行商限免无法获取");
                            updateSummary();
                        }
                    }
                });
            }
        });
    }

    private boolean inTab(FreeGame g, String t) {
        if ("mobile".equals(t)) return "mobile".equals(g.kind);
        if ("dlc".equals(t)) return "bundle".equals(g.kind) || "dlc".equals(g.kind) || "extra".equals(g.kind);
        if ("sale".equals(t)) return "sale".equals(g.kind);
        return "weekly".equals(g.kind);
    }

    private int countTab(String t) {
        int n = 0;
        for (FreeGame g : allGames) if (inTab(g, t)) n++;
        return n;
    }

    private void applyTab() {
        shown.clear();
        for (FreeGame g : allGames) {
            if (inTab(g, tab)) shown.add(g);
        }
        styleChip(chipWeekly, "周免", countTab("weekly"), "weekly".equals(tab));
        styleChip(chipMobile, "手游", countTab("mobile"), "mobile".equals(tab));
        styleChip(chipDlc, "礼包·DLC", countTab("dlc"), "dlc".equals(tab));
        styleChip(chipSale, "发行商限免", countTab("sale"), "sale".equals(tab));

        if (loading) {
            tvEmpty.setText("正在获取限免内容…");
        } else if (allGames.isEmpty()) {
            tvEmpty.setText(errorHint.isEmpty() ? "当前没有可领取的限免内容" : errorHint + "\n点「刷新」重试");
        } else if (shown.isEmpty()) {
            tvEmpty.setText("「" + tabName(tab) + "」分类暂时没有内容\n其它分类或稍后再看看");
        }
        adapter.notifyDataSetChanged();
        updateSummary();
        updateTogglePageButton();
        updateClaimButton();
    }

    private String tabName(String t) {
        if ("mobile".equals(t)) return "手游";
        if ("dlc".equals(t)) return "礼包·DLC";
        if ("sale".equals(t)) return "发行商限免";
        return "周免";
    }

    private void styleChip(TextView tv, String name, int count, boolean on) {
        tv.setText(count > 0 ? name + " " + count : name);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(60f);
        if (on) {
            d.setColor(0xFF2563EB);
            d.setStroke(2, 0xFF3B82F6);
            tv.setTextColor(Color.WHITE);
        } else {
            d.setColor(Color.TRANSPARENT);
            d.setStroke(2, 0xFF2A3444);
            tv.setTextColor(0xFF93A0B4);
        }
        tv.setBackground(d);
        int pl = dp(13), pt = dp(6);
        tv.setPadding(pl, pt, pl, pt);
        android.view.ViewGroup.MarginLayoutParams lp = (android.view.ViewGroup.MarginLayoutParams) tv.getLayoutParams();
        lp.rightMargin = dp(8);
        tv.setLayoutParams(lp);
    }

    private void refreshState() {
        adapter.setState(GameStore.getResults(this), GameStore.getOptOuts(this));
        updateSummary();
        updateClaimButton();
        updateTogglePageButton();
    }

    /** 可以进入自动领取队列的条目：仍在有效期内、没被标「不领取」、本地没有已领/已在库记录、
     *  也没有被当前账号判过「区域不可用」的记录（与 spin311 的做法一致：区域不可领的本次免费期内不再重复试）。 */
    private List<FreeGame> eligible() {
        long now = System.currentTimeMillis();
        org.json.JSONObject results = GameStore.getResults(this);
        Set<String> opt = GameStore.getOptOuts(this);
        List<FreeGame> out = new ArrayList<>();
        for (FreeGame g : allGames) {
            if (g.endMs > 0 && g.endMs < now) continue;
            if (opt.contains(g.id)) continue;
            org.json.JSONObject r = results.optJSONObject(g.id);
            if (r != null) {
                String st = r.optString("status", "");
                if (GameStore.CLAIMED.equals(st) || GameStore.EXISTED.equals(st)) continue;
                if (GameStore.SKIP_REGION.equals(st)) continue;
            }
            out.add(g);
        }
        return out;
    }

    private void updateClaimButton() {
        if (loading) return;
        int n = eligible().size();
        btnClaim.setText(n > 0 ? "一键领取全部（" + n + "）" : "一键领取全部");
    }

    private void updateTogglePageButton() {
        if (shown.isEmpty()) {
            tvTogglePage.setVisibility(View.GONE);
            return;
        }
        tvTogglePage.setVisibility(View.VISIBLE);
        Set<String> opt = GameStore.getOptOuts(this);
        boolean allOut = true;
        for (FreeGame g : shown) {
            if (!opt.contains(g.id)) {
                allOut = false;
                break;
            }
        }
        tvTogglePage.setText(allOut ? "本页全恢复" : "本页全不领");
    }

    private void updateSummary() {
        if (loading) {
            tvSummary.setText("正在获取限免内容…");
            return;
        }
        List<String> errs = new ArrayList<>();
        if (!weeklyErr.isEmpty()) errs.add("官方周免：" + weeklyErr);
        errs.addAll(extraErrors);
        StringBuilder s = new StringBuilder();
        if (!allGames.isEmpty()) {
            s.append("共 ").append(allGames.size()).append(" 项 · 周免 ").append(countTab("weekly"))
                    .append(" · 手游 ").append(countTab("mobile"))
                    .append(" · 礼包/DLC ").append(countTab("dlc"))
                    .append(" · 发行商 ").append(countTab("sale"));
        } else if (errs.isEmpty() && extraProgress.isEmpty()) {
            s.append("当前没有可领取的限免内容");
        }
        if (!extraProgress.isEmpty()) {
            if (s.length() > 0) s.append(" · ");
            s.append(extraProgress);
        }
        if (!errs.isEmpty()) {
            if (s.length() > 0) s.append(" · ");
            s.append("部分来源失败：").append(android.text.TextUtils.join("；", errs));
        }
        String last = GameStore.getLastRun(this);
        if (last != null && !last.isEmpty()) {
            if (s.length() > 0) s.append(" · ");
            s.append("上次：").append(last);
        }
        tvSummary.setText(s.toString());
    }

    // ------------------------------------------------------------ toggle

    private void onRowToggle(FreeGame g) {
        boolean cur = GameStore.isOptOut(this, g.id);
        GameStore.setOptOut(this, g.id, !cur);
        refreshState();
        Toast.makeText(this, cur ? "已恢复领取：" + g.title : "已设为不领取：" + g.title, Toast.LENGTH_SHORT).show();
    }

    private void onTogglePage() {
        if (shown.isEmpty()) return;
        Set<String> opt = GameStore.getOptOuts(this);
        boolean allOut = true;
        for (FreeGame g : shown) {
            if (!opt.contains(g.id)) {
                allOut = false;
                break;
            }
        }
        GameStore.setOptOutAll(this, shown, !allOut);
        refreshState();
        Toast.makeText(this, !allOut
                        ? "本页 " + shown.size() + " 项已设为不领取（不自动领、不提醒）"
                        : "本页 " + shown.size() + " 项已恢复领取",
                Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------ account

    private void refreshAccountUi() {
        String acc = GameStore.getAccount(this);
        if (acc == null || acc.isEmpty()) {
            tvAccount.setText("未登录 · 登录后即可自动领取");
            btnLogin.setText("登录 Epic 账号");
        } else {
            tvAccount.setText("已登录：" + acc);
            btnLogin.setText("切换账号");
        }
    }

    private void onAccountClick() {
        String acc = GameStore.getAccount(this);
        if (acc == null || acc.isEmpty()) {
            Intent i = new Intent(this, ClaimActivity.class);
            i.putExtra(ClaimActivity.EXTRA_MODE, ClaimActivity.MODE_LOGIN);
            startActivityForResult(i, REQ_CLAIM);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("账号：" + acc)
                .setMessage("切换账号会清除应用内的 Epic 登录状态和本地的领取记录（「不领取」名单按账号分别保存，不会丢），然后需要重新登录。")
                .setPositiveButton("切换账号", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        logout();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void logout() {
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            cm.removeAllCookies(null);
            cm.flush();
        } catch (Exception ignored) {
        }
        GameStore.setAccount(this, "");
        GameStore.clearResults(this);
        refreshAccountUi();
        refreshState();
        Toast.makeText(this, "已退出登录", Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------ verify

    /** 解析同源查询回传的精简 JSON（手游 + 0 元促销），更新列表。 */
    private void applyBridge(String bridgeJson) {
        extraProgress = "";
        tvVerify.setVisibility(View.GONE);
        EpicApi.Result res = new EpicApi.Result();
        EpicApi.parseBridge(bridgeJson, res);
        if (res.games.size() > 0 || res.errors.isEmpty()) {
            extraGames.clear();
            extraGames.addAll(res.games);
        }
        extraErrors.clear();
        extraErrors.addAll(res.errors);
        if (res.errors.isEmpty()) {
            bridgeOk = true;
        } else {
            // 同源查询这次没成功（例如仍被拦截/网络异常）：保留旧列表，并恢复成可再次验证的横幅
            bridgeOk = false;
            tvVerify.setText(VERIFY_TEXT_DEFAULT);
            tvVerify.setVisibility(View.VISIBLE);
        }
        rebuildAll();
        applyTab();
        refreshState();
        if (res.errors.isEmpty()) {
            Toast.makeText(this, "已更新：手游 " + countTab("mobile") + " · 礼包/DLC " + countTab("dlc")
                    + " · 发行商限免 " + countTab("sale"), Toast.LENGTH_SHORT).show();
        }
    }

    private void openVerify() {
        Intent i = new Intent(this, ClaimActivity.class);
        i.putExtra(ClaimActivity.EXTRA_MODE, ClaimActivity.MODE_VERIFY);
        startActivityForResult(i, REQ_VERIFY);
    }

    // ------------------------------------------------------------ claim

    private void startClaim() {
        if (loading) {
            Toast.makeText(this, "列表加载中，请稍候", Toast.LENGTH_SHORT).show();
            return;
        }
        if (allGames.isEmpty()) {
            Toast.makeText(this, "当前没有可领取的限免内容，请先点「刷新」", Toast.LENGTH_SHORT).show();
            return;
        }
        List<FreeGame> q = eligible();
        if (q.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("没有可领取项")
                    .setMessage("当前列表里的项目都已经领取过，或者被你标成了「不领取」。\n\n想重新领取被标为「不领取」的游戏，点对应卡片右下角的「✕ 不领取」切回「✓ 领取」即可。")
                    .setPositiveButton("知道了", null)
                    .show();
            return;
        }
        JSONArray arr = new JSONArray();
        for (FreeGame g : q) arr.put(g.toJson());
        // 队列可能上百条（0 元礼包/DLC），直接塞进 Intent 会超过 Binder 1MB 上限触发
        // TransactionTooLargeException 闪退，这里改为落盘到私有目录，只让 ClaimActivity 读文件。
        try {
            java.io.File f = new java.io.File(getFilesDir(), ClaimActivity.QUEUE_FILE);
            java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
            try {
                fo.write(arr.toString().getBytes("UTF-8"));
            } finally {
                fo.close();
            }
        } catch (Exception e) {
            Toast.makeText(this, "写入领取队列失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(this, ClaimActivity.class);
        i.putExtra(ClaimActivity.EXTRA_MODE, ClaimActivity.MODE_CLAIM);
        startActivityForResult(i, REQ_CLAIM);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VERIFY) {
            if (resultCode == RESULT_OK && data != null && data.getStringExtra(ClaimActivity.EXTRA_BRIDGE) != null) {
                // 验证页在已通过的商店页里直接完成了同源查询，结果随 Intent 带回
                applyBridge(data.getStringExtra(ClaimActivity.EXTRA_BRIDGE));
            } else if (resultCode == RESULT_OK && fetcher != null && fetcher.isAttached()) {
                fetcher.fetch();
            }
            return;
        }
        if (requestCode == REQ_CLAIM) {
            refreshAccountUi();
            refreshState();
            loadGames(false);
        }
    }

    private void openStore(FreeGame g) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(g.storeUrl)));
        } catch (Exception e) {
            Toast.makeText(this, "没有可用的浏览器", Toast.LENGTH_SHORT).show();
        }
    }

    // ------------------------------------------------------------ auto check

    private void onAutoCheckToggled(boolean on) {
        if (!on) {
            GameStore.setAutoCheckEnabled(this, false);
            AlarmScheduler.cancel(this);
            Toast.makeText(this, "已关闭每日自动检查", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            suppressSwitch = true;
            swAutoCheck.setChecked(false);
            suppressSwitch = false;
            pendingEnableAuto = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            return;
        }
        enableAutoCheck();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIF) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted && pendingEnableAuto) {
                suppressSwitch = true;
                swAutoCheck.setChecked(true);
                suppressSwitch = false;
                enableAutoCheck();
            } else {
                Toast.makeText(this, "未授予通知权限，无法开启提醒", Toast.LENGTH_SHORT).show();
            }
            pendingEnableAuto = false;
        }
    }

    private void enableAutoCheck() {
        GameStore.setAutoCheckEnabled(this, true);
        // 把当前列表记为已通知，只有之后出现的新限免才提醒
        Set<String> ids = new HashSet<>();
        for (FreeGame g : allGames) {
            if (g.id != null && !g.id.isEmpty()) ids.add(g.id);
        }
        GameStore.addNotifiedIds(this, ids);
        GameStore.setNotifiedVer(this, GameStore.NOTIFIED_VER);
        AlarmScheduler.schedule(this);
        Toast.makeText(this, "已开启：每天后台检查官方周免，有新内容时通知（标为「不领取」的不提醒）", Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------ about

    private void showAbout() {
        String msg = "Epic 自动领取 v2.0.1\n\n"
                + "· 汇总四类限免：官方周免、安卓手游限免、限时礼包/DLC（0 元促销 + Epic 加码好礼）、发行商 -100% 限免。\n"
                + "· 自动领取：打开商品页 → 点击获取 → 处理确认弹窗 → 结算页确认 0 元后下单 → 等待成功提示。\n"
                + "· 每行可切换「✓ 领取 / ✕ 不领取」（按账号分别保存）：不领取的不会自动领、也不提醒。\n"
                + "· 登录、Cloudflare 人机验证、家长控制 PIN 需在应用内页面手动完成，完成后会自动继续。\n"
                + "· 数据接口与流程参考了以下开源项目：vogler/free-games-claimer（AGPL-3.0，领取流程选择器）、spin311/epic-free-games-claim（GPL-3.0，手游/0 元促销接口用法与 0 元订单校验思路）。本项目按 AGPL-3.0 开源，源码随项目附带。\n"
                + "· 本应用与 Epic Games 无任何关联，仅代替你在商店网页上完成与手动领取相同的操作，使用风险自负。";
        new AlertDialog.Builder(this)
                .setTitle("关于")
                .setMessage(msg)
                .setPositiveButton("关闭", null)
                .show();
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}