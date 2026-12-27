(function(){try{
var out={url:location.href, cookie:String(document.cookie).slice(0,600)};
var g=document.querySelector('[data-testid=content-gate]');
out.gateTag=g?g.tagName:'';
out.gateHtml=g?g.outerHTML.slice(0,3500):'';
var sels=document.querySelectorAll('select');
out.selectCount=sels.length;
var sarr=[];
for(var i=0;i<sels.length;i++){ sarr.push({id:sels[i].id,name:sels[i].name,cls:sels[i].className,opts:sels[i].options.length}); }
out.selects=sarr;
var cb=document.querySelectorAll('[data-testid=combobox-button]');
var carr=[];
for(var j=0;j<cb.length;j++){ carr.push({txt:(cb[j].innerText||'').slice(0,20), id:cb[j].id, aria:cb[j].getAttribute('aria-label'), exp:cb[j].getAttribute('aria-expanded')}); }
out.combos=carr;
return JSON.stringify(out);
}catch(e){return JSON.stringify({error:String(e)});}})()