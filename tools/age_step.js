(function(){try{
function fire(el){
  try{el.focus&&el.focus();}catch(e){}
  var types=[['pointerdown',PointerEvent],['mousedown',MouseEvent],['pointerup',PointerEvent],['mouseup',MouseEvent],['click',MouseEvent]];
  for(var i=0;i<types.length;i++){
    try{ el.dispatchEvent(new types[i][1](types[i][0],{bubbles:true,cancelable:true,view:window,button:0,pointerId:1,isPrimary:true,pointerType:'mouse',clientX:10,clientY:10})); }catch(e){}
  }
}
var gate=document.querySelector('[data-testid=content-gate]');
if(!gate) return 'nogate';
var combos=gate.querySelectorAll('[role=combobox]');
if(combos.length<3) return 'nocombos';
var targets=['01','01','1987'];
var labels=['Month','Day','Year'];
var list=document.querySelector('[role=listbox]');
if(list){
  var openIdx=-1;
  for(var k=0;k<combos.length;k++){ if(combos[k].getAttribute('aria-expanded')==='true'){ openIdx=k; break; } }
  var want=targets[openIdx>=0?openIdx:0];
  var opts=document.querySelectorAll('[role=option]');
  for(var j=0;j<opts.length;j++){
    var ot=(opts[j].innerText||'').trim();
    if(ot===want||ot.indexOf(want)===0||ot.indexOf(want+' ')===0){ fire(opts[j]); return 'picked:'+ot; }
  }
  // 回退：选第一个选项
  if(opts.length>0){ fire(opts[0]); return 'pickFirst:'+((opts[0].innerText||'').trim()); }
  return 'noopt:'+want;
}
var idx=-1;
for(var i=0;i<combos.length;i++){
  var t=(combos[i].innerText||'').trim();
  if(t===''||t==='MM'||t==='DD'||t==='YYYY'){ idx=i; break; }
}
if(idx<0) return 'filled';
fire(combos[idx]);
return 'open:'+labels[idx];
}catch(e){return 'err:'+e;}})()