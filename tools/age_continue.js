(function(){try{
function fire(el){
  var types=[['pointerdown',PointerEvent],['mousedown',MouseEvent],['pointerup',PointerEvent],['mouseup',MouseEvent],['click',MouseEvent]];
  for(var i=0;i<types.length;i++){
    try{ el.dispatchEvent(new types[i][1](types[i][0],{bubbles:true,cancelable:true,view:window,button:0,pointerId:1,isPrimary:true,pointerType:'mouse',clientX:10,clientY:10})); }catch(e){}
  }
}
var gate=document.querySelector('[data-testid=content-gate]');
if(!gate) return 'nogate';
var b=gate.querySelectorAll('button,[role=button]');
for(var i=0;i<b.length;i++){ var t=(b[i].innerText||'').trim(); if(/^continue$/i.test(t)){ fire(b[i]); return 'clicked'; } }
return 'nobtn:'+gate.innerText.slice(0,80);
}catch(e){return 'err:'+e;}})()