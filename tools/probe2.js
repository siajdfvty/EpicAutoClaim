(function(){try{
var vis=function(el){try{var r=el.getBoundingClientRect();return r.width>0||r.height>0;}catch(e){return true;}};
var txt=function(el){return el?String(el.innerText||el.textContent||'').replace(/\s+/g,' ').trim():'';};
var out={url:location.href};
var all=document.querySelectorAll('button,[role=button]');
var btns=[];
for(var i=0;i<all.length;i++){ if(vis(all[i])){ btns.push(txt(all[i]).slice(0,50)); } }
out.btnCount=btns.length;
out.btns=btns;
var tid=[];
var t=document.querySelectorAll('[data-testid]');
for(var j=0;j<t.length;j++){ var k=String(t[j].getAttribute('data-testid')); if(k.length<60) tid.push(k); }
out.testids=tid.slice(0,60);
var body=document.body?String(document.body.innerText||''):'';
out.hasMature=/mature content|18\+|age gate|date of birth/i.test(body);
out.matureIdx=body.search(/mature content/i);
out.matureCtx=out.matureIdx>=0?body.slice(Math.max(0,out.matureIdx-80), out.matureIdx+240):'';
out.bodyLen=body.length;
out.bodyTail=body.slice(-500);
return JSON.stringify(out);
}catch(e){return JSON.stringify({error:String(e)});}})()