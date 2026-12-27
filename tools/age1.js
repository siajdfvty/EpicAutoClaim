(function(){try{
var gate=document.querySelector('[data-testid=content-gate]');
var cb=gate.querySelector('[role=combobox]');
try{cb.focus();}catch(e){}
function fire(type, Ctor, extra){
  try{ var ev=new Ctor(type, Object.assign({bubbles:true,cancelable:true,view:window,button:0,pointerId:1,isPrimary:true,pointerType:'mouse',clientX:10,clientY:10}, extra||{})); cb.dispatchEvent(ev); return type+':ok'; }catch(e){ return type+':err:'+e; }
}
var log=[];
log.push(fire('pointerdown', PointerEvent));
log.push(fire('mousedown', MouseEvent));
log.push(fire('pointerup', PointerEvent));
log.push(fire('mouseup', MouseEvent));
log.push(fire('click', MouseEvent));
return JSON.stringify({log:log, expanded:cb.getAttribute('aria-expanded')});
}catch(e){return JSON.stringify({error:String(e)});}})()