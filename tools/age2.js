(function(){try{
var out={};
var lists=document.querySelectorAll('[role=listbox]');
out.listCount=lists.length;
var opts=[];
var o=document.querySelectorAll('[role=option]');
for(var i=0;i<o.length && i<20;i++){ opts.push(String(o[i].getAttribute('data-key')||'')+'|'+(o[i].innerText||'').trim().slice(0,12)+'|'+String(o[i].id||'')); }
out.options=opts;
out.optCount=o.length;
var cb=document.querySelectorAll('[data-testid=content-gate] [role=combobox]');
var carr=[];
for(var j=0;j<cb.length;j++){ carr.push({aria:cb[j].getAttribute('aria-label'), exp:cb[j].getAttribute('aria-expanded'), txt:(cb[j].innerText||'').trim().slice(0,10)}); }
out.combos=carr;
return JSON.stringify(out);
}catch(e){return JSON.stringify({error:String(e)});}})()