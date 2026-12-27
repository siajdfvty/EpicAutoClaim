# Epic 自动领取（EpicAutoClaim）v2.0.1

安卓端 Epic 限免自动领取工具，支持 **官方周免、安卓手游限免、限时礼包/DLC（只收限时免费）、发行商限免、Epic 加码好礼**。

- 包名：`com.epicautoclaim.app`
- 安装包：`out/EpicAutoClaim-v2.0.1.apk`（约 158 KB，minSdk 24 / targetSdk 34，纯 Java，无第三方依赖、无 Gradle）
- 版本：versionCode 3 / versionName 2.0.1
- 权限：`INTERNET`、`ACCESS_NETWORK_STATE`、`POST_NOTIFICATIONS`、`RECEIVE_BOOT_COMPLETED`
- 界面语言：中文

> 本项目为独立实现：**没有读取、引用或混入任何个人旧项目的代码、资源、界面或数据**；
> 仅在公开信息层面参考了下列 GitHub 开源项目的接口用法与页面选择经验（见「来源与致谢」）。

## 应用界面

<table>
<tr>
<td align="center"><img src="screenshots/09_app_home.png" width="230"><br>首页</td>
<td align="center"><img src="screenshots/10_app_summary.png" width="230"><br>领取完成</td>
<td align="center"><img src="screenshots/11_app_claim_progress.png" width="230"><br>自动领取中</td>
</tr>
</table>

---

## 一、功能

| 能力 | 说明 |
| --- | --- |
| **安卓手游限免** | 新增「手游」分类，读取 Epic 移动端 discover 接口的 freeGame 货架（Android 平台，`country=US`），当前实测到 *Calico（Android）* |
| **限时礼包 / DLC** | 新增「礼包·DLC」分类，来自 0 元促销查询里 `offerType` 非本体的条目（DLC / ADD_ON / BUNDLE），当前实测到 *Train Sim World 7: Metrolink Holiday Train Pack（原价 ¥18）* |
| **Epic 加码好礼（Epic Extras）** | 归入「礼包·DLC」分类，标签【加码好礼】：`free-games` 页「EPIC 加码好礼」区块里的活动礼包，活动页 15 条全部收录（8 条国区可领：*Discord Nitro、糖豆人 舒心圣代、Idle Champions 雪日戴安娜、Metalstorm 2026 年假日特惠、Twilight Adventurer Pack、战舰世界 Epic 史密斯礼包、火之石 节日赠礼、史诗入门组合包*；7 条 `countriesBlacklist` 含 CN 的：*明日方舟终末地礼包、无限暖暖礼包、NTE 加码好礼组合包、RAVEN2、RF、Rocket League 圣诞季冰霜加速增益、2026 Epic Holiday Special Package*，列表里标「国区账号可能不可领」），截止时间取活动页头说明的结束日期（本次为 01-08 00:00） |
| **地区限制按账号实际结果判定** | 加码好礼不提前剔除「国区不可领」的条目：港区/美区账号也能看到并领取；领取时商品页 CTA 为「Unavailable / 不可用 / Buy Now / 立即购买」或结算页提示 `unavailable in your region` → 记「区域不可用」并自动跳过，同账号本次免费期内不再重复尝试 |
| **发行商限免** | 新增「发行商限免」分类：任意发行商把本体改成 0 元（-100%）的限时促销，当前实测 7 条（UNBEATABLE、Pinlody Midnight Gold、Courier of the Dead…） |
| **每行 领取 / 不领取 开关** | 每张卡片右下角有「✓ 领取 / ✕ 不领取」胶囊按钮：标为不领取的条目不入队、不提醒，但仍显示在列表里 |
| **本页全不领 / 全恢复** | 列表右上角可一键把当前分类整页设为不领取，或整页恢复 |
| **领取队列按当前筛选** | 「一键领取全部（N）」的 N = 全部分类里仍有效、不在不领取名单、本地无「已领/已在库/区域不可用」记录的条目数 |
| **结算页 0 元安全校验** | 自动下单前强制确认结算页总价为 0 元或出现「Add to library」免费按钮，否则中止并标记「价格异常」，绝不提交可能扣款的订单 |

同时支持：Epic 账号登录（WebView）、一键领取（点获取 → 处理弹窗/年龄门/EULA → 结算页下单 → 成功判定）、
手动接管（人机验证/登录/PIN）、每日自动检查新限免并通知、关于与免责声明。

### v2.0.1 修复（2026-12-27 模拟器登录实测暴露的两个问题）

| 问题 | 原因 | 修复 |
| --- | --- | --- |
| 点「一键领取全部」后卡在「打开：UNBEATABLE / 重试备用链接…」不动，进度不走 | Epic 会把 `/en-US/p/<slug>` 重定向成 `/p/<slug>?lang=en-US`；旧代码用「回包 URL 是否以条目 storeUrl 开头」判断当前页是否属于本条，重定向后永远对不上，而 25 秒超时判断又写在这个判断之后，于是无限等待 | 改为只比对 `/p/` 后面的 slug（忽略 `/en-US` 前缀、`?lang=` 等查询串，见 `slugOf()` / `sameItemUrl()`）；URL 对不上时也走 25 秒超时（重试备用链接 → 判失败），不再无限等 |
| 平台/地区不支持的商品页（整页显示 `This content is currently unavailable in your platform or region.`）要等两次 25 秒超时后被记为「失败·页面未找到领取按钮」 | 以前只认按钮文字里的 unavailable，不认识整页提示；结算页正则也只匹配 `unavailable in your region`，漏掉 `platform or region` | `PROBE_PAGE` 增加 `regionBlocked` 整页文案识别（含中英文），`handleGame` / `handleDialog` 遇到就立即记「区域不可用」并跳过（同账号本次免费期内不再重试）；`PROBE_CHECKOUT` 的 `unavailable` 正则同步放宽 |

## 二、界面上手

1. 打开 App，先显示「周免」分类（直连接口，无需验证即可看到）。
2. 顶部若出现黄色横幅 **「⚠ 需要先完成一次人机验证，才能获取…」**：点它 → 进入「完成一次人机验证」页 → 页面会直接加载出 Epic 商店的免费游戏页（通常 2~3 秒），无需再点任何东西，App 会在该页内自动查询手游/礼包/发行商数据然后自动返回主页。
3. 主页即出现四个分类：「周免 / 手游 / 礼包·DLC / 发行商限免」，每张卡片显示封面、类型、【原价】、截止时间、领取状态。
4. 不想自动领的条目，点卡片右下角「✓ 领取」→ 变成「✕ 不领取」（顶部一键领取数量同步减少）；再点切回。
5. 点 **「一键领取全部（N）」**：未登录会先去登录页；登录后按队列逐个自动领取，结束弹出汇总（领取 x · 已在库 x · 跳过 x · 失败 x）。
6. 点「刷新」会重新拉取周免，并提示点横幅更新其它三类（同一次运行内已通过验证，无需再次验证）。
7. 底部 **「每日自动检查新限免」** 开关：每天后台检查一次官方周免并发通知（标为不领取的不提醒）。

> 说明：手机会话每次冷启动第一次仍需点一下横幅完成验证（Cloudflare 的 Cookie 在 WebView 内可复用，但隐藏 WebView 的首次请求仍可能被拦，实测稳定做法就是点一次横幅）。

## 三、四类限免的数据来源

| 分类 | 数据来源（均为匿名只读公开接口） | 获取方式 | 判定规则 |
| --- | --- | --- | --- |
| 官方周免 | `store-site-backend-static-ipv4.ak.epicgames.com/freeGamesPromotions`（zh-CN / country=CN） | 纯 Java `HttpURLConnection` 直连（该接口无 Cloudflare 拦截，实测稳定） | `promotionalOffers` 里当前生效、`discountPercentage == 0` 的条目；神秘游戏未揭晓（slug 为 `[]`）不列出 |
| 安卓手游限免 | `egs-platform-service.store.epicgames.com/api/v2/public/discover/home?platform=android`（`country=US`） | 在商店同源页面内 `fetch`（见下） | 只取 `type == "freeGame"` 货架；`purchase` 按 `purchaseStateEffectiveDate` 排序，最后一个已生效状态为 `purchaseType == "Claim"` 才算限免；截止时间取 `discount.discountEndDate`，取不到则取下一个状态生效时间 |
| 限时礼包 / DLC 与发行商限免 | `store.epicgames.com/graphql` 的 `Catalog.searchStore`：`onSale: true` + `priceRange: "[0, 0]"`，`count 40`，`country=CN` | 同上（页面内 `fetch` POST） | 只保留「原价 > 0 且现价 == 0」；`offerType` 为 `BASE_GAME` → 发行商限免，`BUNDLE` → 限时礼包，其余（DLC / ADD_ON 等）→ 礼包·DLC；排除手游 slug（`*-android-xxxxxx` / `*-ios-xxxxxx`）避免与手游分类重复；促销窗口里 `discountPercentage == 0` 的 `endDate` 作截止时间；币种符号支持 ¥ / $ / HK$ / € / £ |
| Epic 加码好礼（Epic Extras，归入「礼包·DLC」） | `store.epicgames.com/zh-CN/sales-and-specials/epic-extras` 活动页 HTML 里内嵌的 `window.__REACT_QUERY_INITIAL_QUERIES__`（`Storefront.discoverLayout.modules[].offers[].offer`，共 15 个 offer，与 `free-games` 页的「EPIC 加码好礼」区块同源） | 页面内同源 `fetch` 取 HTML → 括号配平截出 JSON → 取全部 offer | 这些物品**原价 0、现价 0**（不是 -100% 促销、没有 `promotions` 窗口），所以按活动收录 + 活动截止时间限定：活动页 15 条**全部列出**；`countriesBlacklist` 含 `CN` 的 7 条只设 `regionHint=true`（列表 meta 显示「· 国区账号可能不可领」），不提前剔除；到底能不能领由领取时商品页/结算页返回决定；商品页 `https://store.epicgames.com/en-US/p/<offerMappings[0].pageSlug>`（非 ASCII slug 做百分号编码）；截止时间从活动页头说明「活动持续至北京时间 1 月 8 日凌晨 12 点」解析为北京时间当日 0 点（已过则算次年） |

> 「礼包·DLC」只收**限时免费**的礼包 / DLC / 附加内容，两类来源：
> 1) 0 元促销（原价 > 0、当前 -100% 到 0 元、带截止时间的礼包 / DLC）；
> 2) Epic 加码好礼（特卖期间免费送的外观礼包 / 游戏内礼包，原价 0 但只在活动期内可领，截止时间取活动结束日；活动页 15 条全列，国区黑名单的 7 条只标注「国区账号可能不可领」）。
>
> 商店里 `category=addons` 的「长期 0 元免费」附加内容（没有原价、没有截止时间、常年都能领，实测有 400~500 条）**不收录**。
>
> **地区限制怎么处理（和 GitHub 主流项目一致）**：不提前剔除任何地区受限的条目；加码好礼里 `countriesBlacklist` 含 CN 的条目标 `regionHint=true`（显示「· 国区账号可能不可领」）；是否真的能领由领取时看页面真实结果——
>
> 商品页 CTA 是 `Unavailable / 不可用 / Buy Now / 立即购买` 等 → 记「区域不可用」并跳过；
> 结算页出现 `unavailable in your region` → 同样记「区域不可用」；
> 记为「区域不可用」的条目在当前账号下不再进入「一键领取全部」队列（切换账号会清空领取记录，换区账号会重新尝试）。
>
> 不同账号看到的可领范围不同：列表对所有账号一视同仁，国区账号遇到黑名单条目会在领取时被自动跳过并记为「区域不可用」；港区/美区等账号能正常领取的就会走 0 元流程入库。

### 为什么手游 / 0 元促销要走 WebView 同源查询

实测在模拟器里，纯 Java `HttpURLConnection` 访问 `store.epicgames.com/graphql` 和 `egs-platform-service` 的 discover 接口都会被 Cloudflare 直接返回 **HTTP 403**（Java 的 TLS/HTTP 指纹被拦），
而 `ak.epicgames.com` 的周免接口直连正常。所以：

- 应用内放了一个 1dp 的隐藏 WebView（`WebFetcher`），打开 `store.epicgames.com/en-US/free-games`；
- 如果隐藏 WebView 直接过了验证（有 `egs-navigation` 导航栏），就在页面里注入 `Js.bridgeFetch`：页面同源 `fetch('/graphql')` + `fetch(discover/home)` + 活动页 HTML，把结果压短写进 `window.__eac_result`，原生轮询读回并解析；
- 如果隐藏 WebView 8 秒后仍停在 Cloudflare 挑战页，就在主页显示黄色横幅；
- 用户点横幅进入 `ClaimActivity(MODE_VERIFY)`：这个**可见的** WebView 实测能直接加载出真正的商店页（无需点验证码），页面就绪后立刻在同一页面内执行同一个 `Js.bridgeFetch`，结果通过 Intent 带回主页（`EXTRA_BRIDGE`）；若接口都还是 403 会重载页面重试一次。

## 四、自动领取流程（状态机）

```
BOOT      打开 store.epicgames.com/en-US/free-games
          ├─ 检测到 Cloudflare 挑战 → 提示手动验证，完成后自动继续
          ├─ 未登录 → Epic 登录页 → LOGIN → 登录成功后继续
          └─ 已登录 → 使用主页传入的领取队列（没有则退回只拉周免）
GAME      打开 /p/<slug>（DLC 用 offer 页 slug）；处理年龄门（自动填 01/01/1987）与 Continue
          └─ CTA 文本：In Library→已在库 / Requires Base Game→跳过（需本体）/ Get→点击
DIALOG    处理 Continue / Yes, buy now / EULA；
          ├─ 新版「快速购买」弹窗（This is free. Add it to your library to get started.）：弹窗本身是
          │   标题为 Checkout、src 含 /checkout?purchaseToken=… 的 iframe（≥200×200）→ 取其绝对地址作为顶层页面打开并进入 CHECKOUT
          ├─ 页面上能直接找到「Add to library」按钮 → 点击并等待结果
          ├─ 检测到真正的 hCaptcha 挑战框（可见）/ 年龄门 / Continue / Yes, buy now / EULA → 逐项处理或提示手动
          └─ 超过 55 秒仍未出结果 → 判失败（未进入结算页）
CHECKOUT  把结算 iframe 地址作为顶层页面打开（页面为 Payment by Epic Games 支付页）：
          ├─ 感谢文案 → 领取成功，已入库
          ├─ unavailable in your region → 区域不可用
          ├─ hCaptcha / 家长控制 PIN → 提示手动完成并等待（最长 6 分钟）
          ├─ 0 元安全校验（见下）
          ├─ 点击「Add to library」/「Place Order」，最多 3 次，间隔 ≥9 秒
          └─ 点过下单按钮 8 秒后，页面已没有下单按钮（跳到收据页 / 渲染成空白）→ 回商品页核对 CTA：
               变成 In Library → 「领取成功，已入库」；仍是 Get → 重试（最多 2 次）后判失败
```

**新版快速购买弹窗 / 收据页的实测注意点（2026-12-27 在真实账号上踩到并已修）：**

- 免费弹窗里的蓝色「Add to library」不是主文档的 DOM 按钮，而在 `title="Checkout"`、`src="/checkout?purchaseToken=…"` 的大 iframe 里（同一层还有 hCaptcha 的 0×0 checkbox iframe 与 300×150 的 challenge iframe）；`iframe.src` 才是绝对地址，`getAttribute('src')` 是相对路径（直接 loadUrl 会 `ERR_ACCESS_DENIED`）。
- 支付页里的 hCaptcha 挑战框是**预先渲染好、平时 `visibility:hidden; opacity:0`** 的，不能以「节点存在」判断正在验证；
- 点击「Add to library」后订单其实已经提交，Epic 的收据页在本 WebView 里会渲染成空白（`#purchase-app` 为空），读不到感谢文案，因此改为「点过下单按钮 → 回商品页看 CTA 是否变 In Library」来判定入库成功；
- 支付页返回的 `error:""`（空字符串）不代表出错，probe 结果里只有非空 error 才丢弃。

**0 元安全校验**：进入结算页后先读取页面上 `Total` 行的金额与按钮文本——
只有确认总价为 `0`（或出现「Add to library / 添加到库」这类免费入库按钮）才允许点击下单；
若总价读数非 0、或只出现「Place Order / Pay Now / Purchase / 去支付」等付费按钮而没有免费按钮，则立刻中止该条目并标记「价格异常（已中止）」。
官方周免（`isOfficialGiveaway`）在页面读不到总价文案时才允许放行。

## 五、已实测验证 / 尚无法验证的部分

**v2.0.1 新账号完整下单链路实测（2026-12-27 10:16~10:47，第一台 MuMu 模拟器 / Android 15 / 720×1280）：**

用 3 个当天新注册的临时账号（均为邮箱注册、初始无库存）依次登录并点「一键领取全部（25）」：

| 账号显示名 | 登录阶段 | 领取阶段（点一键领取→汇总弹窗） | 汇总结果 |
| --- | --- | --- | --- |
| ShinyEarwig2475 | 约 5 分 26 秒 | 约 6 分 18 秒 | 领取 8 · 已在库 2 · 跳过 15 |
| SandyKoala6723 | 约 4 分 03 秒 | 约 3 分 45 秒 | 领取 8 · 已在库 2 · 跳过 15 |
| PurpleDesert5969 | 约 3 分 21 秒 | 约 3 分 12 秒 | 领取 8 · 已在库 2 · 跳过 15 |

- 3 个账号均显示「登录成功」，验证码为 Epic 发到对应邮箱的 6 位登录安全码；新账号首次登录还需在页面手动确认 2FA 方式、跳过关联主机账号、接受 EULA。
- 每个账号实际走完「点获取 → 快速购买弹窗 → 结算 iframe → 0 元校验 → Add to library → 领取成功」并入库 **8 项**：UNBEATABLE、Pinlody Midnight Gold、Courier of the Dead（收据名「亡者信使」）、Wondering Heart、Bunnyhop、The Seven Enchantments、Together After Dark、Calico (Android)。
- 每个账号邮箱均收到 **8 封**「您的 Epic Games 收据」（`help@acct.epicgames.com`），逐封核对：原价 $15.38~$170.00 HKD，特卖折扣 -100%，**总计 $0.00 HKD**，与 App 汇总的「领取 8」完全一致。
- 已在库 2 项（周免 UNBEATABLE、加码好礼《糖豆人》舒心圣代）与跳过 15 项（需要本体 / 区域不可用）不产生新收据，符合预期。
- 第 1 次偏慢主要因为首次打开商店页等待约 1 分钟；后续两次有页面缓存，耗时更短。
- 备注：切换账号后主页摘要里的「上次：…」记录目前不会清空（全局 `last_run` 未按账号重置），新账号完成一次领取后会被新汇总覆盖，不影响实际领取与收据。

**v2.0.1 在 MuMu 模拟器（第一台，Android 15 / 720×1280）上用已登录账号 ConcernedArm7959（中国区）实测（2026-12-27 09:35~09:50，截图见 `screenshots/`）：**

- 主页列表：点验证横幅后 **共 25 项 · 周免 1 · 手游 1 · 礼包/DLC 16 · 发行商 7**
- 点「一键领取全部（25）」完整跑完，队列里 25 项全部处理（过程中实测到 v2.0.1 修掉的两个问题：不再卡在「打开：UNBEATABLE」，区域整页提示立刻判「区域不可用」）：
  - **已在库 10**：周免 UNBEATABLE、手游 Calico（Android）、发行商限免 7 条（UNBEATABLE / Pinlody Midnight Gold / Courier of the Dead 等）、加码好礼《糖豆人》舒心圣代 —— 商品页 CTA 显示 In Library，很快判定并切下一条
  - **需要本体 8**：Train Sim World 7 DLC + 加码好礼 7 条（Discord Nitro、火之石 节日赠礼、Idle Champions 雪日戴安娜、Twilight Adventurer Pack、史诗入门组合包、Metalstorm、战舰世界礼包）—— 商品页 CTA 为 Requires Base Game，直接跳过（已用调试构建在 WebView 里单独核对 Discord Nitro 商品页，CTA 确实是 Requires Base Game）
  - **区域不可用 7**：明日方舟终末地礼包、2026 Epic Holiday Special Package、无限暖暖礼包、NTE加码好礼组合包、RAVEN2 Winter Holiday Pack、RF Winter Holiday Pack、Rocket League 圣诞季冰霜加速增益 —— 商品页整页提示「This content is currently unavailable in your platform or region.」，立即记「区域不可用」并跳过
- 中间结果弹窗：「领取完成 · 领取 0 · 已在库 0 · 跳过 15」（第一批 15 条）；清掉「需要本体」的 8 条后再跑一次：约 25 秒跑完，「领取 0 · 已在库 0 · 跳过 8（全部需要本体）」；这两次没有实际下单是因为该账号所有能领的条目都已在库里
- 主页状态同步：UNBEATABLE 显示绿色「已在库」，一键领取全部数量 25 → 8（只剩需要本体的 8 条，以后拥有本体还能再试）

**同版本更早的冒烟实测（未登录，第一台模拟器）：** 四个分类「周免 1 / 手游 1 / 礼包·DLC 16 / 发行商限免 7」、共 25 项；单行「✓ 领取 ↔ ✕ 不领取」切换 25↔24 并提示已恢复；点「刷新」后横幅变「↻ 点这里更新…」，点横幅无需再次验证即可回到 25 项；关于弹窗显示 v2.0.1。

**更早（v2.0 完整版时期）在已登录真实账号上跑通过、本版领取流程沿用同一份代码：**

- 周免 UNBEATABLE：自动领取成功入库（新版快速购买弹窗 → 结算 iframe → 0 元校验 → Add to library → 回商品页 CTA 变 In Library）
- DLC（Train Sim World 7）：CTA 为 Requires Base Game，判「需本体」跳过
- 港区账号复测 UNBEATABLE 领取成功；结算页骨架屏超时已加重试

**本版未单独做的实测：**

- 每日自动检查通知：本版代码与 v2.0 相同，未在模拟器重新触发；「点获取 → 快速购买弹窗 → 结算 iframe → Add to library → 领取成功」这一条下单链路已由上面 3 个新账号实测覆盖

## 六、已知限制与说明

- **人机验证没有自研绕过，也未接任何第三方打码服务**：Cloudflare 与结算页 hCaptcha 由用户在页面里手动完成；本项目的取舍是「只验证一次，其余查询复用已验证页面」。
- **每日后台检查只覆盖官方周免**：手游 / 礼包·DLC / 发行商限免依赖 WebView 同源查询，只在打开 App（或手动点横幅）时刷新，不在后台跑。
- 每次冷启动首次仍需点一下黄色横幅（见「二、界面上手」）。
- 标为不领取的条目只影响自动领取队列与通知，不会从列表隐藏。
- 领取记录 / 不领取名单按账号分别保存，切换账号互不影响。
- 结算页校验以页面文案为准，Epic 改版可能导致校验过于保守而中止（保守不会多扣钱，只会漏领，可留意状态提示）。
- 第三方快捷登录（Google / Apple / Facebook / PSN / Xbox / Switch）在 WebView 中不可用，请用邮箱密码登录。
- 仅供学习与个人使用，与 Epic Games 无关联；使用脚本领取的风险（包括账号风控）由使用者自行承担。

## 七、来源与致谢（公开信息层面）

- **[vogler/free-games-claimer](https://github.com/vogler/free-games-claimer)**（AGPL-3.0）：Epic 网页领取流程、按钮文本与结算 iframe 选择经验
- **[spin311/epic-free-games-claim](https://github.com/spin311/epic-free-games-claim)**（GPL-3.0）：`epicMobileGiveaways`（discover/home 货架与 purchase 状态解析）、`epicStoreSearch`（GraphQL `onSale` + `priceRange "[0, 0]"` 查询 0 元促销）、`epicOrderTotal` / `epicPurchaseDone`（结算页总价读取与完成文案）的思路参考

许可证：**AGPL-3.0**（见 `LICENSE`）。

## 八、项目结构

```
EpicAutoClaim-v1/
├── AndroidManifest.xml           # versionCode 3 / versionName 2.0.1
├── build.ps1                     # aapt2 → javac → d8 → zipalign → apksigner（无 Gradle）
├── keystore.jks                  # 自签名密钥（别名/口令均 epicautoclaim，仅本 App 使用）
├── LICENSE                       # AGPL-3.0
├── README.md
├── assets/                       # 空占位（无内置历史数据）
├── screenshots/                  # 本版模拟器实测截图
├── tools/                        # 调试用 CDP / 页面探针脚本（不参与构建）
├── src/com/epicautoclaim/app/
│   ├── MainActivity.java         # 主页：四个分类 chip、一键领取、行内开关、本页全不领、验证横幅、摘要
│   ├── ClaimActivity.java        # 领取页 / 登录页 / 验证页（MODE_CLAIM / LOGIN / VERIFY），状态机、0 元校验、验证页回传
│   ├── WebFetcher.java           # 隐藏 1dp WebView：打开商店页、探测就绪、注入同源查询、读结果
│   ├── EpicApi.java              # 周免直连 + 0 元促销 / 手游 / 加码好礼解析（parseBridge / parseSalesBridge / parseMobileOffers / parseExtrasBridge）
│   ├── Js.java                   # 注入脚本：页面探针、点 CTA、年龄门、EULA、结算页读取与下单、bridgeFetch
│   ├── FreeGame.java             # 数据模型（source/kind/platform/offerType/原价/截止/regionHint/JSON 序列化）
│   ├── GameStore.java            # SharedPreferences：账号、领取结果、通知基线、按账号的「不领取」名单
│   ├── GameAdapter.java          # 限免列表适配器（类型/原价/截止/状态 + 领取开关）
│   ├── ImageLoader.java          # 封面加载（LruCache + 线程池）
│   ├── Notifier.java             # 新限免通知（带【类型】前缀）
│   ├── DailyCheckReceiver.java   # 每日检查（仅官方周免 + 通知）
│   ├── AlarmScheduler.java       # 每日定时调度
│   └── BootReceiver.java         # 开机恢复定时
├── res/                          # 布局、颜色、主题、图标（mipmap）
└── out/
    └── EpicAutoClaim-v2.0.1.apk  # 成品
```

## 九、重新构建

环境：JDK 17 + Android SDK（build-tools 35.0.0、platform android-34）。`build.ps1` 顶部路径按本机实际位置修改。

```powershell
pwsh -NoProfile -File .\build.ps1
# 输出 out/EpicAutoClaim-v2.0.1.apk（版本号见脚本顶部 $Ver）
```