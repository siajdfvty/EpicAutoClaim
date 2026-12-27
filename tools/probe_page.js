(function(){try{
var vis=function(el){try{var r=el.getBoundingClientRect();if(r.width<=0&&r.height<=0)return false;var s=getComputedStyle(el);return s.display!=='none'&&s.visibility!=='hidden'&&parseFloat(s.opacity||'1')>0.01;}catch(e){return true;}};
var txt=function(el){return el?String(el.innerText||el.textContent||'').replace(/\s+/g,' ').trim():'';};
var findBtn=function(re){var a=document.querySelectorAll('button,[role=button]');for(var i=0;i<a.length;i++){if(!vis(a[i]))continue;var t=txt(a[i]);if(t.length<=60&&re.test(t))return a[i];}return null;};
var nav=document.querySelector('egs-navigation');
var cta=document.querySelector('button[data-testid=purchase-cta-button]');
var ctaRaw=cta?txt(cta):null;
if(!cta){cta=findBtn(/^(get|in library|requires base game|coming soon|获取|立即获取|免费获取|已在库中?|需要基础游戏)$/i);}
var ifr=document.querySelector('#webPurchaseContainer iframe');
var body=document.body?String(document.body.innerText||''):'';
var agree=document.querySelector('input#agree');
var head=(document.title||'')+' '+body.slice(0,400);
var challenge=/just a moment|verify you are human|performing security verification|checking your browser|attention required|请验证您是真人|请完成安全检查|再进行一步操作|安全验证|人机验证/i.test(head);
var btns=[];
var a=document.querySelectorAll('button,[role=button]');for(var i=0;i<a.length;i++){ if(vis(a[i])) btns.push(txt(a[i]).slice(0,30)); }
return JSON.stringify({
 url:String(location.href),
 title:document.title,
 hasNav:!!nav,
 loggedIn:nav?String(nav.getAttribute('isloggedin')||''):'',
 displayName:nav?String(nav.getAttribute('displayname')||''):'',
 ctaRaw:ctaRaw,
 cta:cta?txt(cta).toLowerCase():null,
 ctaVisible:cta?vis(cta):false,
 iframeSrc:ifr?String(ifr.getAttribute('src')||ifr.src||''):null,
 hasContinue:!!findBtn(/^(continue|继续)$/i),
 hasYesBuyNow:!!findBtn(/^(yes, buy now|是的，立即购买)$/i),
 hasEula:!!agree||(/end user license agreement/i.test(body)&&!!findBtn(/^(accept|同意|接受)$/i)),
 challenge:challenge,
 h1:(document.querySelector('h1')||{}).innerText||'',
 btns:btns.slice(0,25),
 bodyHead:body.slice(0,300)
});
}catch(e){return JSON.stringify({error:String(e)});}})()