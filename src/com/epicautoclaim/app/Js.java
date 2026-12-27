package com.epicautoclaim.app;

/**
 * 注入 WebView 的脚本。
 * 选择器与流程移植自开源项目 vogler/free-games-claimer 的 epic-games.js（AGPL-3.0），
 * 并按 2026-12 的 Epic 商店页面结构做了适配（按钮文本回退、React-Aria 年龄门下拉框等）。
 */
final class Js {

    private Js() {
    }

    /** 模拟真实指针点击（pointerdown → mousedown → pointerup → mouseup → click），兼容 React / React-Aria 组件。 */
    private static final String FIRE =
            "var fire=function(el){try{el.focus&&el.focus();}catch(e){}"
                    + "var T=[['pointerdown',PointerEvent],['mousedown',MouseEvent],['pointerup',PointerEvent],['mouseup',MouseEvent],['click',MouseEvent]];"
                    + "for(var i=0;i<T.length;i++){try{el.dispatchEvent(new T[i][1](T[i][0],{bubbles:true,cancelable:true,view:window,button:0,pointerId:1,isPrimary:true,pointerType:'mouse',clientX:10,clientY:10}));}catch(e){}}};";

    /** 「Add to library / 添加到库」免费入库按钮的文本正则（商品页内嵌免费结算弹窗与结算页共用）。 */
    static final String RE_FREE_JS = "/^(add to library|添加到库|添加到您的库|新增至收藏庫|新增至資料庫)$/i";

    /** 领取成功的页面文案（结算页 / 商品页内嵌免费弹窗共用）。 */
    static final String RE_THANKS_JS = "/thanks for your order|it['’]s all yours|has been added to your library|added to your library|感谢您的订单|感谢您的购买|已添加到您的库/i";

    /** 观察商店/游戏/登录页面：导航登录态、购买按钮文字、弹窗、年龄门、结算 iframe 等。 */
    static final String PROBE_PAGE = "(function(){try{"
            + "var vis=function(el){try{var r=el.getBoundingClientRect();if(r.width<=0&&r.height<=0)return false;var s=getComputedStyle(el);return s.display!=='none'&&s.visibility!=='hidden'&&parseFloat(s.opacity||'1')>0.01;}catch(e){return true;}};"
            + "var txt=function(el){return el?String(el.innerText||el.textContent||'').replace(/\\s+/g,' ').trim():'';};"
            + "var findBtn=function(re){var a=document.querySelectorAll('button,[role=button]');for(var i=0;i<a.length;i++){if(!vis(a[i]))continue;var t=txt(a[i]);if(t.length<=60&&re.test(t))return a[i];}return null;};"
            + "var nav=document.querySelector('egs-navigation');"
            + "var cta=document.querySelector('button[data-testid=purchase-cta-button]');"
            + "if(!cta){cta=findBtn(/^(get|in library|requires base game|coming soon|unavailable|not available|buy now|purchase|获取|立即获取|免费获取|已在库中?|需要基础游戏|不可用|暂不可用|不可领取|立即购买|购买)$/i);}"
            + "var ifr=document.querySelector('#webPurchaseContainer iframe');"
            // v2.1：新版「快速购买」弹窗：结算页放在标题为 Checkout、src 含 /checkout?purchaseToken= 的大尺寸 iframe 里
            + "if(!ifr){var fl=document.querySelectorAll('iframe');for(var fi=0;fi<fl.length;fi++){var fEl=fl[fi];var fSrc=String(fEl.src||'');var fR=fEl.getBoundingClientRect();var fTt=String(fEl.title||'');if((fR.width>=200&&fR.height>=200)&&(fSrc.indexOf('/checkout')>=0||fTt==='Checkout')){ifr=fEl;break;}}}"
            + "var body=document.body?String(document.body.innerText||''):'';"
            + "var agree=document.querySelector('input#agree');"
            + "var RE_FREE=" + RE_FREE_JS + ";"
            + "var addLib=null;var rb=document.querySelectorAll('button,[role=button]');"
            + "for(var bi=0;bi<rb.length;bi++){if(!vis(rb[bi]))continue;var bt=txt(rb[bi]);if(bt.length<=40&&RE_FREE.test(bt)){addLib=rb[bi];break;}}"
            + "var body=document.body?String(document.body.innerText||''):'';"
            + "var thanks=(" + RE_THANKS_JS + ").test(body);"
            + "var head=(document.title||'')+' '+body.slice(0,400);"
            + "var challenge=/just a moment|verify you are human|performing security verification|checking your browser|attention required|请验证您是真人|请完成安全检查|再进行一步操作|安全验证|人机验证/i.test(head);"
            // 平台/地区不支持：商品页整页提示（如 This content is currently unavailable in your platform or region.）→ 直接跳过
            + "var regionBlocked=/currently unavailable in your platform or region|unavailable in your (platform or )?region|not available in your (platform or )?region|not available in your country|此内容.*不可用|(地区|区域|平台)不可用/i.test(body);"
            + "var hasAgeGate=false;"
            + "var agEl=document.querySelector('[data-testid=content-gate]');"
            + "if(agEl){var cbs=agEl.querySelectorAll('[role=combobox]');if(cbs.length>=3){for(var ci=0;ci<cbs.length;ci++){var ct=(cbs[ci].innerText||'').trim();if(ct===''||ct==='MM'||ct==='DD'||ct==='YYYY'){hasAgeGate=true;break;}}}}"
            + "return JSON.stringify({"
            + "url:String(location.href),"
            + "hasNav:!!nav,"
            + "loggedIn:nav?String(nav.getAttribute('isloggedin')||''):'',"
            + "displayName:nav?String(nav.getAttribute('displayname')||''):'',"
            + "cta:cta?txt(cta).toLowerCase():null,"
            + "ctaVisible:cta?vis(cta):false,"
            + "iframeSrc:ifr?String(ifr.src||ifr.getAttribute('src')||''):null,"
            + "hasContinue:!!findBtn(/^(continue|继续)$/i),"
            + "hasYesBuyNow:!!findBtn(/^(yes, buy now|是的，立即购买)$/i),"
            + "hasEula:!!agree||(/end user license agreement/i.test(body)&&!!findBtn(/^(accept|同意|接受)$/i)),"
            + "hasAgeGate:hasAgeGate,"
            + "regionBlocked:regionBlocked,"
            + "hasAddLib:!!addLib,"
            + "thanks:thanks,"
            + "challenge:challenge"
            + "});"
            + "}catch(e){return JSON.stringify({error:String(e)});}})()";

    /** 年龄门（Enter your date of birth）：每次调用推进一步——打开下拉 / 选中 01、01、1987。 */
    static final String AGE_STEP = "(function(){try{"
            + FIRE
            + "var gate=document.querySelector('[data-testid=content-gate]');"
            + "if(!gate)return 'nogate';"
            + "var combos=gate.querySelectorAll('[role=combobox]');"
            + "if(combos.length<3)return 'nocombos';"
            + "var targets=['01','01','1987'];"
            + "var labels=['Month','Day','Year'];"
            + "var list=document.querySelector('[role=listbox]');"
            + "if(list){"
            + "var openIdx=-1;for(var k=0;k<combos.length;k++){if(combos[k].getAttribute('aria-expanded')==='true'){openIdx=k;break;}}"
            + "var want=targets[openIdx>=0?openIdx:0];"
            + "var opts=document.querySelectorAll('[role=option]');"
            + "for(var j=0;j<opts.length;j++){var ot=(opts[j].innerText||'').trim();if(ot===want||ot.indexOf(want)===0){fire(opts[j]);return 'picked:'+ot;}}"
            + "if(opts.length>0){fire(opts[0]);return 'pickFirst';}"
            + "return 'noopt:'+want;"
            + "}"
            + "var idx=-1;for(var i=0;i<combos.length;i++){var t=(combos[i].innerText||'').trim();if(t===''||t==='MM'||t==='DD'||t==='YYYY'){idx=i;break;}}"
            + "if(idx<0)return 'filled';"
            + "fire(combos[idx]);"
            + "return 'open:'+labels[idx];"
            + "}catch(e){return 'err:'+e;}})()";

    /** 点击「获取」按钮（商品页购买 CTA）。 */
    static final String CLICK_CTA = "(function(){try{"
            + FIRE
            + "var el=document.querySelector('button[data-testid=purchase-cta-button]');"
            + "if(!el){var a=document.querySelectorAll('button,[role=button]');for(var i=0;i<a.length;i++){var r=a[i].getBoundingClientRect();if(r.width<=0&&r.height<=0)continue;var t=String(a[i].innerText||'').replace(/\\s+/g,' ').trim();if(/^(get|获取|立即获取|免费获取)$/i.test(t)){el=a[i];break;}}}"
            + "if(!el)return 'nocta';"
            + "try{el.scrollIntoView({block:'center'});}catch(e){}"
            + "fire(el);"
            + "return 'ok';"
            + "}catch(e){return 'err:'+e;}})()";

    /** 同意 EULA：勾选 #agree 并点击 Accept。 */
    static final String ACCEPT_EULA = "(function(){try{"
            + FIRE
            + "var c=document.querySelector('input#agree');"
            + "if(c&&!c.checked){c.click();}"
            + "var a=document.querySelectorAll('button,[role=button]');"
            + "for(var i=0;i<a.length;i++){var el=a[i];var r=el.getBoundingClientRect();if(r.width<=0&&r.height<=0)continue;var t=String(el.innerText||'').replace(/\\s+/g,' ').trim();if(/^(accept|同意|接受)$/i.test(t)){fire(el);return 'ok';}}"
            + "return c?'checked':'none';"
            + "}catch(e){return 'err';}})()";

    /**
     * 观察结算页（把购买 iframe 的地址直接作为顶层页面打开后使用）。
     * v2 起额外读取订单「Total」行，并区分三类下单按钮：
     *   freeBtn  = 「Add to library / 添加到库」——Epic 服务器把订单算成 0 元时才会出现的免费下单按钮
     *   place    = 「Place Order / 下订单」——旧版结算页的通用下单按钮
     *   paidBtn  = 「Pay Now / Purchase / 立即支付」——需要付款的订单按钮
     * total 取值："free"（0 元或 Free）/ "paid"（读到非 0 金额）/ ""（读不到）。
     * 0 元总价行解析思路参考 spin311/epic-free-games-claim 的 epicOrderTotal（GPL-3.0）。
     */
    static final String PROBE_CHECKOUT = "(function(){try{"
            + "var vis=function(el){try{var r=el.getBoundingClientRect();return r.width>0||r.height>0;}catch(e){return true;}};"
            + "var txt=function(el){return el?String(el.innerText||el.textContent||'').replace(/\\s+/g,' ').trim():'';};"
            + "var RE_FREE=/^(add to library|添加到库|添加到您的库|新增至收藏庫|新增至資料庫)$/i;"
            + "var RE_PLACE=/^(place order|place your order|complete order|下订单|提交订单|确认订单)$/i;"
            + "var RE_PAID=/^(pay now|pay [^a-z]{0,12}[0-9][^a-z]{0,12}|purchase|complete purchase|confirm purchase|立即支付|去支付|支付)$/i;"
            + "var a=document.querySelectorAll('button,[role=button]');"
            + "var place=null,accept=null,freeBtn=null,paidBtn=null;"
            + "for(var i=0;i<a.length;i++){var t=txt(a[i]);if(!t||t.length>40||!vis(a[i]))continue;"
            + "if(RE_FREE.test(t))freeBtn=a[i];"
            + "else if(RE_PLACE.test(t))place=a[i];"
            + "else if(RE_PAID.test(t))paidBtn=a[i];"
            + "else if(/^(i accept|我接受)$/i.test(t))accept=a[i];}"
            + "var orderBtn=freeBtn||place;"
            + "var body=document.body?String(document.body.innerText||''):'';"
            + "var loading=orderBtn?/payment-loading/.test(String(orderBtn.className||'')):false;"
            + "var disabled=orderBtn?!!(orderBtn.disabled||orderBtn.getAttribute('aria-disabled')==='true'):false;"
            + "var totalVal='';"
            + "try{"
            + "var readTotal=function(s){"
            + "if(/^free$/i.test(s))return 'free';"
            + "if(/^\\d+([.,' ]\\d+)*$/.test(s))return /^0+$/.test(s.replace(/\\D/g,''))?'free':'paid';"
            + "var amounts=s.match(/\\d+(?:[.,' ]\\d+)*/g)||[];"
            + "if(amounts.length===1&&(/[¥$€£]/.test(s)||/[.,]\\d{2}$/.test(s)||/^[A-Z]{3}[\\s]/.test(s)||/[\\s][A-Z]{3}$/.test(s))){return /^0+$/.test(amounts[0].replace(/\\D/g,''))?'free':'paid';}"
            + "return '';};"
            + "var all=document.body?document.body.querySelectorAll('*'):[];"
            + "for(var k=0;k<all.length&&!totalVal;k++){"
            + "var el=all[k];if(el.children.length>0)continue;"
            + "var tag=el.tagName;if(tag==='SCRIPT'||tag==='STYLE'||tag==='TEMPLATE'||tag==='NOSCRIPT')continue;"
            + "var lt=(el.textContent||'').replace(/\\s+/g,' ').trim();"
            + "if(!/^(total|order total|total:|order total:|总计|合计|订单总额|订单总计|總計)$/i.test(lt))continue;"
            + "var row=el.parentElement;"
            + "for(var d=0;row&&d<3;d++,row=row.parentElement){"
            + "var rt=(row.textContent||'').replace(/\\s+/g,' ').trim();"
            + "var ix=rt.lastIndexOf(lt);"
            + "var rest=(ix>=0?(rt.slice(0,ix)+rt.slice(ix+lt.length)):rt).replace(/\\s+/g,' ').trim();"
            + "if(!rest&&row.children.length<=1)continue;"
            + "totalVal=readTotal(rest);break;}"
            + "}"
            + "}catch(e){}"
            // v2.1 修正：hCaptcha 的挑战框是预先渲染好、平时 visibility:hidden / opacity:0 的，
            // 只看「节点存在」会误判为「正在等人机验证」而卡住整个流程；必须确认它真的显示出来了。
            + "var captcha=document.querySelector('#h_captcha_challenge_checkout_free_prod iframe');"
            + "var captchaVis=false;"
            + "if(captcha){var cw=captcha.closest('.h_captcha_challenge')||captcha.closest('div')||captcha;var ccs=getComputedStyle(cw);var cfr=captcha.getBoundingClientRect();captchaVis=cfr.width>4&&cfr.height>4&&ccs.visibility!=='hidden'&&ccs.display!=='none'&&parseFloat(ccs.opacity||'1')>0.05;}"
            + "var pin=document.querySelector('.payment-pin-code');"
            + "var errEl=document.querySelector('.payment__errors');"
            + "return JSON.stringify({"
            + "url:String(location.href),"
            + "thanks:/thanks for your order|it['’]s all yours|has been added to your library|感谢您的订单|感谢您的购买|已添加到您的库/i.test(body),"
            + "unavailable:/unavailable in your (platform or )?region|not available in your (platform or )?region|not available in your country|currently unavailable in your platform or region/i.test(body),"
            + "captchaFailed:/failed to challenge captcha/i.test(body),"
            + "hasCaptcha:captchaVis,"
            + "hasPin:!!pin,"
            + "freeBtn:!!freeBtn,"
            + "paidBtn:!!paidBtn,"
            + "total:totalVal,"
            + "placeOrder:!!place,"
            + "placeLoading:loading,"
            + "placeDisabled:disabled,"
            + "iAccept:!!accept,"
            + "error:errEl?txt(errEl).slice(0,160):'',"
            + "challenge:/just a moment|verify you are human|performing security verification|checking your browser|请验证您是真人|请完成安全检查/i.test((document.title||'')+' '+body.slice(0,300))"
            + "});"
            + "}catch(e){return JSON.stringify({error:String(e)});}})()";

    /** 点击结算页的免费下单按钮（「Add to library / 添加到库」优先，其次「Place Order / 下订单」）；按钮在 loading 或禁用时不点。 */
    static final String CLICK_PLACE_ORDER = "(function(){try{"
            + FIRE
            + "var RE_FREE=/^(add to library|添加到库|添加到您的库|新增至收藏庫|新增至資料庫)$/i;"
            + "var RE_PLACE=/^(place order|place your order|complete order|下订单|提交订单|确认订单)$/i;"
            + "var a=document.querySelectorAll('button,[role=button]');"
            + "for(var i=0;i<a.length;i++){var el=a[i];var r=el.getBoundingClientRect();if(r.width<=0&&r.height<=0)continue;var t=String(el.innerText||'').replace(/\\s+/g,' ').trim();"
            + "if(RE_FREE.test(t)||RE_PLACE.test(t)){"
            + "if(/payment-loading/.test(String(el.className||'')))return 'loading';"
            + "if(el.disabled||el.getAttribute('aria-disabled')==='true')return 'disabled';"
            + "fire(el);return 'ok';}}"
            + "return 'none';"
            + "}catch(e){return 'err';}})()";

    /** 按文本正则点击第一个可见按钮。regexJs 形如 "/^(i accept|我接受)$/i"。 */
    static String clickByRegex(String regexJs) {
        return "(function(){try{"
                + FIRE
                + "var a=document.querySelectorAll('button,[role=button]');"
                + "for(var i=0;i<a.length;i++){var el=a[i];var r=el.getBoundingClientRect();if(r.width<=0&&r.height<=0)continue;"
                + "var t=String(el.innerText||'').replace(/\\s+/g,' ').trim();"
                + "if(t.length<=40&&(" + regexJs + ").test(t)){fire(el);return 'ok';}}"
                + "return 'none';"
                + "}catch(e){return 'err';}})()";
    }

    /**
     * 观察隐藏抓取 WebView 里的商店页：是否已过 Cloudflare、页面是否就绪（有导航栏 egs-navigation）。
     */
    static final String PROBE_STORE_SHELL = "(function(){try{"
            + "var b=document.body?String(document.body.innerText||''):'';"
            + "var t=document.title||'';"
            + "var head=t+' '+b.slice(0,300);"
            + "var challenge=/just a moment|verify you are human|performing security verification|checking your browser|attention required|请验证您是真人|请完成安全检查|安全验证|人机验证/i.test(head);"
            + "var ready=!!document.querySelector('egs-navigation')||(b.length>800&&/free games|免费游戏/i.test(head));"
            + "return JSON.stringify({url:String(location.href),challenge:challenge,ready:ready});"
            + "}catch(e){return JSON.stringify({error:String(e)});}})()";

    /**
     * 在已就绪的 store.epicgames.com 同源页面里并发查询三路数据：
     *   1) 「0 元促销（GraphQL: onSale + 价格 [0,0]）」——原价 > 0 的限时 -100%（发行商限免 / 限时礼包 / 限时 0 元 DLC）
     *   2) 「手游限免（discover/home）」
     *   3) 「Epic 加码好礼（Epic Extras）」——特卖期间免费送的外观礼包/游戏内礼包，取 epic-extras 活动页 HTML 里嵌的 offers
     * 注意：不再查询 category=addons 的「长期 0 元礼包/DLC」——那不是限时免费，会把几百条永久免费附加内容混进「礼包·DLC」。
     * 把结果压短后写入 window.__eac_result（字符串），由原生每 800ms 轮询读取。
     * salesBodyJs 是 GraphQL 请求体（JSON 字符串的 JS 字面量，例如 JSONObject.quote(...) 的产物）。
     */
    static String bridgeFetch(String salesBodyJs) {
        return ""
                + "(function(){try{\n"
                + "window.__eac_result='';window.__eac_dbg='start';\n"
                + "(async function(){\n"
                + "var out={sales:null,salesErr:'',mobile:null,mobileErr:'',extras:null,extrasErr:'',extrasEnd:''};\n"
                + "try{\n"
                + "var sb=JSON.parse(" + salesBodyJs + ");\n"
                + "var cmpEl=function(e){\n"
                + "var tp=(e.price&&e.price.totalPrice)||{};\n"
                + "var fmt=(tp.fmtPrice&&tp.fmtPrice.originalPrice)||'';\n"
                + "var lo=(e.price&&e.price.lineOffers&&e.price.lineOffers[0])||{};\n"
                + "var rules=lo.appliedRules||[];\n"
                + "var po=[];\n"
                + "var pg=(e.promotions&&e.promotions.promotionalOffers)||[];\n"
                + "for(var i1=0;i1<pg.length;i1++){\n"
                + "var ofs=(pg[i1]&&pg[i1].promotionalOffers)||[];\n"
                + "for(var i2=0;i2<ofs.length;i2++){\n"
                + "var x=ofs[i2]||{};var ds=x.discountSetting||{};\n"
                + "var pct=(typeof ds.discountPercentage==='number')?ds.discountPercentage:-1;\n"
                + "po.push([x.startDate||'',x.endDate||'',pct]);\n"
                + "}\n}\n"
                + "var om=[];var oms=e.offerMappings||[];\n"
                + "for(var i3=0;i3<oms.length;i3++){var m1=oms[i3]||{};om.push({pageSlug:m1.pageSlug||'',pageType:m1.pageType||''});}\n"
                + "var cm=[];var cms=((e.catalogNs||{}).mappings)||[];\n"
                + "for(var i4=0;i4<cms.length;i4++){var m2=cms[i4]||{};cm.push({pageSlug:m2.pageSlug||'',pageType:m2.pageType||''});}\n"
                + "var ki=[];var kis=e.keyImages||[];\n"
                + "for(var i5=0;i5<kis.length;i5++){var k1=kis[i5]||{};ki.push({type:k1.type||'',url:k1.url||''});}\n"
                + "return {t:e.title||'',d:e.description||'',o:e.offerType||'',ps:e.productSlug||'',om:om,cm:cm,ki:ki,dp:(tp.discountPrice===undefined||tp.discountPrice===null)?null:tp.discountPrice,op:tp.originalPrice||0,cur:tp.currencyCode||'',fmt:fmt,re:(rules[0]&&rules[0].endDate)||'',po:po};\n"
                + "};\n"
                + "var ckOf=function(e){var om=e.offerMappings||[];for(var a=0;a<om.length;a++){if(om[a]&&om[a].pageSlug)return 'm:'+om[a].pageSlug;}var cm=((e.catalogNs||{}).mappings)||[];for(var b=0;b<cm.length;b++){if(cm[b]&&cm[b].pageSlug)return 'c:'+cm[b].pageSlug;}if(e.productSlug)return 'p:'+e.productSlug;return 'u:'+(e.urlSlug||e.title||'');};\n"
                + "var gq=async function(country){\n"
                + "try{\n"
                + "var bb=JSON.parse(JSON.stringify(sb));bb.variables.country=country;\n"
                + "var rr=await fetch('https://store.epicgames.com/graphql',{method:'POST',credentials:'include',headers:{'Content-Type':'application/json'},body:JSON.stringify(bb)});\n"
                + "if(rr.status!==200)return {err:'HTTP '+rr.status};\n"
                + "var j=await rr.json();\n"
                + "var ss=j&&j.data&&j.data.Catalog&&j.data.Catalog.searchStore;\n"
                + "if(!ss||!ss.elements)return {err:'返回格式异常'};\n"
                + "return {els:ss.elements};\n"
                + "}catch(e){return {err:String(e)};}\n"
                + "};\n"
                // 只按请求体里的国家口径（国区 CN）查一次
                + "var gr=await gq(sb.variables.country||'CN');\n"
                + "if(gr.els){\n"
                + "var seenS={};var merged=[];\n"
                + "var addR=function(arr){if(!arr)return;for(var z=0;z<arr.length;z++){var e=arr[z];var k=ckOf(e);if(seenS[k])continue;seenS[k]=1;merged.push(cmpEl(e));}};\n"
                + "addR(gr.els);\n"
                + "out.sales=merged;\n"
                + "}else{out.salesErr=gr.err||'获取失败';}\n"
                + "}catch(e){out.salesErr=String(e);}\n"
                + "window.__eac_dbg='sales done';\n"
                + "try{\n"
                + "var mget=async function(country){\n"
                + "try{\n"
                + "var r2=await fetch('https://egs-platform-service.store.epicgames.com/api/v2/public/discover/home?count=10&country='+country+'&locale=en&platform=android&start=0&store=EGS',{credentials:'omit'});\n"
                + "if(r2.status!==200)return {err:'HTTP '+r2.status};\n"
                + "var j2=await r2.json();\n"
                + "var arr=[];\n"
                + "var mods=(j2&&j2.data)||[];\n"
                + "for(var a=0;a<mods.length;a++){\n"
                + "var md0=mods[a]||{};\n"
                + "if(md0.type!=='freeGame'||!md0.offers){continue;}\n"
                + "for(var b=0;b<md0.offers.length;b++){\n"
                + "var o=md0.offers[b]||{};\n"
                + "if(!o.content){continue;}\n"
                + "var c=o.content;\n"
                + "var mapping=c.mapping||{};\n"
                + "var media=c.media||{};\n"
                + "var wide=media.card16x9||{};\n"
                + "var icon=media.appIcon||{};\n"
                + "var ps=[];var cp=c.purchase||[];\n"
                + "for(var d=0;d<cp.length;d++){\n"
                + "var p=cp[d]||{};var disc=p.discount||{};\n"
                + "ps.push({purchaseType:p.purchaseType||'',purchaseStateEffectiveDate:p.purchaseStateEffectiveDate||'',discount:{discountEndDate:disc.discountEndDate||''}});\n"
                + "}\n"
                + "arr.push({content:{title:c.title||'',mapping:{slug:mapping.slug||''},media:{card16x9:{imageSrc:wide.imageSrc||''},appIcon:{imageSrc:icon.imageSrc||''}},purchase:ps}});\n"
                + "}\n"
                + "}\n"
                + "return {list:arr};\n"
                + "}catch(e){return {err:String(e)};}\n"
                + "};\n"
                // 手游限免：只查 US 口径（与 v2.0 一致）
                + "var mr=await mget('US');\n"
                + "if(mr.list){\n"
                + "var seenM={};var mout=[];\n"
                + "var addM=function(arr){if(!arr)return;for(var z=0;z<arr.length;z++){var it=arr[z];var sl=((it.content||{}).mapping||{}).slug||('t:'+((it.content||{}).title||''));if(seenM[sl])continue;seenM[sl]=1;mout.push(it);}};\n"
                + "addM(mr.list);\n"
                + "out.mobile=mout;\n"
                + "}else{out.mobileErr=mr.err||'获取失败';}\n"
                + "}catch(e){out.mobileErr=String(e);}\n"
                + "window.__eac_dbg='mobile done';\n"
                // 3) Epic 加码好礼（Epic Extras）：假日/特卖期间免费送的外观礼包与游戏内礼包，商店页自身不提供 JSON 接口，
                //    数据嵌在页面 HTML 的 window.__REACT_QUERY_INITIAL_QUERIES__ 里，这里做括号配平截出 JSON 再取 offers。
                + "try{\n"
                + "var r3=await fetch('/zh-CN/sales-and-specials/epic-extras?lang=zh-CN',{credentials:'include'});\n"
                + "if(r3.status===200){\n"
                + "var ht=await r3.text();\n"
                + "var exk='window.__REACT_QUERY_INITIAL_QUERIES__ = ';\n"
                + "var exi=ht.indexOf(exk);\n"
                + "if(exi<0){out.extrasErr='页面数据缺失';}else{\n"
                + "var exs=exi+exk.length;var exd=0;var exin=false;var exesc=false;var exe=-1;\n"
                + "for(var ep=exs;ep<ht.length;ep++){var ech=ht.charAt(ep);\n"
                + "if(exin){if(exesc){exesc=false;}else if(ech==='\\\\'){exesc=true;}else if(ech==='\"'){exin=false;}continue;}\n"
                + "if(ech==='\"'){exin=true;continue;}\n"
                + "if(ech==='{'||ech==='['){exd++;}else if(ech==='}'||ech===']'){exd--;if(exd===0){exe=ep+1;break;}}\n"
                + "}\n"
                + "if(exe<0){out.extrasErr='数据截断';}else{\n"
                + "var exj=JSON.parse(ht.slice(exs,exe));\n"
                + "var exl=[];var exend='';var exqs=exj.queries||[];\n"
                + "for(var qi=0;qi<exqs.length;qi++){\n"
                + "var qd=exqs[qi]&&exqs[qi].state&&exqs[qi].state.data;\n"
                + "if(!qd||!qd.Storefront)continue;\n"
                + "var qdl=qd.Storefront.discoverLayout;if(!qdl)continue;\n"
                + "var qms=qdl.modules||[];\n"
                + "for(var mi=0;mi<qms.length;mi++){\n"
                + "var qm=qms[mi]||{};\n"
                + "if(qm.type==='PageHeader'&&!exend&&qm.description){exend=String(qm.description);}\n"
                + "var qos=qm.offers||[];\n"
                + "for(var oi=0;oi<qos.length;oi++){\n"
                + "var eo=(qos[oi]&&qos[oi].offer)||qos[oi];if(!eo||!eo.title)continue;\n"
                + "var eom=eo.offerMappings||[];var eos='';\n"
                + "for(var ea=0;ea<eom.length;ea++){if(eom[ea]&&eom[ea].pageSlug){eos=eom[ea].pageSlug;break;}}\n"
                + "var ecm=((eo.catalogNs||{}).mappings)||[];var ecs='';\n"
                + "for(var eb=0;eb<ecm.length;eb++){if(ecm[eb]&&ecm[eb].pageSlug){ecs=ecm[eb].pageSlug;break;}}\n"
                + "var eki=[];var ekis=eo.keyImages||[];\n"
                + "for(var ec=0;ec<ekis.length;ec++){var ek=ekis[ec]||{};eki.push({type:ek.type||'',url:ek.url||''});}\n"
                + "var ecb=[];var ecbs=eo.countriesBlacklist||[];\n"
                + "for(var ed=0;ed<ecbs.length;ed++){ecb.push(String(ecbs[ed]));}\n"
                + "exl.push({t:eo.title||'',d:eo.description||'',slug:eos||eo.urlSlug||'',cm:ecs,ki:eki,cb:ecb});\n"
                + "}\n}\n}\n"
                + "out.extras=exl;out.extrasEnd=exend;\n"
                + "}\n"
                + "}\n"
                + "}else{out.extrasErr='HTTP '+r3.status;}\n"
                + "}catch(e){out.extrasErr=String(e);}\n"
                + "window.__eac_dbg='extras done';\n"
                + "window.__eac_dbg='done';\n"
                + "window.__eac_result=JSON.stringify(out);\n"
                + "})().catch(function(err){window.__eac_dbg='async:'+err;window.__eac_result=JSON.stringify({sales:null,salesErr:'脚本异常 '+err,mobile:null,mobileErr:'脚本异常 '+err,extras:null,extrasErr:'脚本异常 '+err});});\n"
                + "return 'started';\n"
                + "}catch(e){window.__eac_dbg='outer:'+e;return 'err:'+e;}})()\n";
    }
}
