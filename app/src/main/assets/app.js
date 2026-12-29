'use strict';
const $ = id => document.getElementById(id);
const icons = {
  help:'M22 12A10 10 0 1 1 2 12a10 10 0 1 1 20 0 M9 9a3 3 0 1 1 5 2c-1 1-2 1-2 3 M12 17h.01',
  search:'M18 10.5A7.5 7.5 0 1 1 3 10.5a7.5 7.5 0 1 1 15 0 M16 16l5 5',
  layer:'m2 8 10-5 10 5-10 5z M2 12l10 5 10-5 M2 16l10 5 10-5',
  plus:'M12 5v14 M5 12h14',minus:'M5 12h14',close:'M6 6l12 12 M18 6 6 18',
  retry:'M20 6v5h-5m5 0a8 8 0 1 0-1 6',check:'m4 12 5 5L20 6',
  focus:'M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0 M12 2v4 M12 18v4 M2 12h4 M18 12h4 M15 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0',
  move:'M12 2v20M2 12h20M9 5l3-3 3 3M19 9l3 3-3 3M9 19l3 3 3-3 M5 9l-3 3 3 3',
  edit:'M14 5l5 5M4 16 17 3q1-1 2 0l2 2q1 1 0 2L8 20l-5 1z',
  copy:'M10 8h9q2 0 2 2v9q0 2-2 2h-9q-2 0-2-2v-9q0-2 2-2 M3 15V5q0-2 2-2h10',
  send:'M3 10 21 3l-7 18-3-8-8-3z M11 13 21 3',stop:'M7 5h10q2 0 2 2v10q0 2-2 2H7q-2 0-2-2V7q0-2 2-2',
  left:'M20 12H4m7-7-7 7 7 7',right:'M4 12h16m-7-7 7 7-7 7',up:'M12 20V4m-7 7 7-7 7 7',down:'M12 4v16m-7-7 7 7 7-7',
  switch:'M4 8h15l-4-4M20 16H5l4 4',city:'M3 21V6l10-3v18 M13 10l8 2v9M7 9h1m-1 4h1m-1 4h1m9-2h.5M2 21h20',
  globe:'M22 12A10 10 0 1 1 2 12a10 10 0 1 1 20 0M2 12h20m-10-10q-8 10 0 20 8-10 0-20',
  setting:'M4 7h4m4 0h8M4 17h10m4 0h2M8 7a2 2 0 1 1 4 0 2 2 0 1 1-4 0m6 10a2 2 0 1 1 4 0 2 2 0 1 1-4 0',
  shield:'M12 2l8 3v6q0 7-8 11-8-4-8-11V5z M8 12l3 3 5-6'
};
function icon(el,key){
  el.innerHTML='<svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round"><path d="'+icons[key]+'"/></svg>';
}
document.querySelectorAll('[data-icon]').forEach(el=>icon(el,el.dataset.icon));

let port, timer, state={}, active=null, firstSync=true, clicked=false;
let point=fromMap(...cities['武汉'],true), name='武汉市', domestic=true, showGcj=true;
let inputGcj=true, step=10, tiles, selectedPin, livePin, clickTimer, range;
const inside=([lat,lon])=>lon>=72 && lon<=138 && lat>=0.8 && lat<=56;
const equal=(a,b)=>a && b && Math.abs(a[0]-b[0])<1e-8 && Math.abs(a[1]-b[1])<1e-8;
const display=(p,gcj)=>toMap(p,gcj).slice().reverse().map(v=>v.toFixed(6)).join(', ');
const map=L.map('map',{zoomControl:false,attributionControl:false,minZoom:3,maxZoom:20,
  worldCopyJump:true,zoomAnimation:false,markerZoomAnimation:false}).setView(cities['武汉'],13);
L.control.scale({imperial:false,maxWidth:75}).addTo(map);
const pinIcon=L.divIcon({className:'map-pin',iconSize:[38,48],iconAnchor:[19,46],
  html:'<svg viewBox="0 0 38 48"><path fill="#076b5b" stroke="#fff" stroke-width="2.5" d="M19 46C15 39 2 29 2 19a17 17 0 1 1 34 0C36 29 23 39 19 46Z"/><circle cx="19" cy="19" r="6.7" fill="#fff"/></svg>'});

function tell(text){
  clearTimeout(timer);
  $('toast').textContent=text;
  $('toast').hidden=false;
  timer=setTimeout(()=>{ $('toast').hidden=true; },3200);
}
function send(action,extra){
  if(!port) { tell('请在 HLocation 安卓应用内使用此功能。'); return false; }
  port.postMessage(JSON.stringify(Object.assign({action},extra)));
  return true;
}
function receive(next){
  state=next;
  active=Number.isFinite(next.lat)&&Number.isFinite(next.lon)?[next.lat,next.lon]:null;
  if(firstSync && !clicked && active) select(active,'已选位置',16);
  firstSync=false;
  render();
  if(next.message)tell(next.message);
}
window.addEventListener('message',event=>{
  if(event.data!=='HLocation'||!event.ports||event.ports.length!==1)return;
  if(port)port.close();
  port=event.ports[0];
  port.onmessage=msg=>receive(JSON.parse(msg.data));
  port.start();
  send('refresh');
});

function loadMap(){
  clearTimeout(clickTimer);
  if(tiles)tiles.remove();
  $('credit').textContent=domestic?'© 高德地图 · © OpenStreetMap':'© OpenStreetMap 贡献者';
  $('offline').hidden=true;
  const layer=Wuhan.mapTiles(domestic);
  let good=0,bad=0;
  tiles=layer;
  layer.on('loading',()=>{good=0;bad=0;});
  layer.on('tileload',()=>{if(tiles===layer){good++;$('offline').hidden=true;}});
  layer.on('tileerror',()=>{if(tiles===layer && !good && ++bad>=2)$('offline').hidden=false;});
  layer.addTo(map);
  updateDistricts();
}
function switchLayer(next){
  closePanel();
  if(domestic===next)return;
  const center=map.getCenter().wrap();
  const gpsCenter=fromMap(center.lat,center.lng,domestic);
  if(tiles)tiles.remove();
  domestic=next;
  showGcj=domestic && inside(point);
  map.setView(toMap(gpsCenter,domestic),map.getZoom(),{animate:false});
  loadMap();
  render();
}
function draw(){
  const pos=toMap(point,domestic);
  if(!selectedPin){
    selectedPin=L.marker(pos,{icon:pinIcon,draggable:true,autoPan:true,title:'拖动选点',alt:'所选位置'}).addTo(map);
    selectedPin.on('dragend',()=>{
      const pin=selectedPin.getLatLng().wrap();
      select(fromMap(pin.lat,pin.lng,domestic),'图钉选点');
    });
  }else selectedPin.setLatLng(pos);
  if(livePin){livePin.remove();livePin=null;}
  if(active&&!equal(active,point)){
    livePin=L.circleMarker(toMap(active,domestic),{radius:8,color:'white',weight:3,
      fillColor:'#d66e27',fillOpacity:1,interactive:false}).addTo(map);
  }
  if(range){range.remove();range=null;}
  if(!$('adjust').hidden)range=L.circle(pos,{radius:50,weight:1.5,color:'#096c5e',fillOpacity:.07,
    interactive:false,dashArray:'5 5'}).addTo(map);
}
function select(next,title,zoom){
  if(!Number.isFinite(next[0])||!Number.isFinite(next[1])||Math.abs(next[0])>90||Math.abs(next[1])>180){
    tell('所选位置超出经纬度范围。');draw();return;
  }
  point=next.slice();
  name=title;
  if(!inside(point))showGcj=false;
  if(zoom)map.setView(toMap(point,domestic),zoom,{animate:false});
  render();
}
function render(){
  const pending=state.pending, locked=!!state.starting;
  const changed=active&&!equal(active,point);
  $('place').textContent=name;
  $('pair').textContent=display(point,showGcj);
  $('crsName').textContent=showGcj?'GCJ-02':'WGS-84';
  $('state').textContent=pending?'待恢复':locked?'启动中':active?'模拟中':'未模拟';
  $('status').className='status'+(pending?' warn':active?' on':'');
  $('stop').hidden=!active&&!(pending&&state.allowed);
  $('stopText').textContent=pending?'重试恢复':'停止模拟';
  $('primary').hidden=!!((active&&!changed)||(pending&&state.allowed));
  $('primary').disabled=locked;
  $('stop').disabled=locked;
  $('primaryText').textContent=pending?'重新选择模拟位置应用':locked?'正在启动':!state.allowed?'设置模拟位置':!state.location?'开启系统定位':active?'应用新位置':'开始模拟';
  icon($('primaryIcon'),!state.allowed||!state.location?'setting':'send');
  $('primary').parentElement.classList.toggle('two',!$('primary').hidden&&!$('stop').hidden);
  $('running').hidden=!changed;
  if(changed)$('activeText').textContent='模拟中 · '+(showGcj&&inside(active)?'高德 ':'GPS ')+display(active,showGcj&&inside(active));
  $('hint').classList.toggle('problem',!!pending);
  $('hint').textContent=pending?(state.allowed?'请重试恢复。仍未恢复时请重启手机并核实位置。':'上次模拟可能未清理。请先在开发者选项中重新选择 HLocation。'):
    active?(changed?'当前只在预览，点上方坐标可回到模拟位置。':
      state.notifications?'位置模拟正在运行，可从通知栏停止。':'通知已关闭，请返回本应用停止模拟。'):
    !state.allowed?'首次使用需在开发者选项中选择 HLocation。':
    !state.location?'请打开手机的定位开关，再开始模拟。':
    !state.permission?'首次启动请允许大致位置，用于运行前台服务。':
    '点地图或拖动图钉预览，确认后再开始模拟。';
  $('devStatus').textContent=state.allowed?'已选择 HLocation':'尚未选择 HLocation';
  $('locStatus').textContent=state.location?'已开启':'请开启手机定位';
  $('permStatus').textContent=(state.permission?'位置已允许':'位置未授权')+' · '+(state.notifications?'通知已开启':'通知未开启');
  $('china').classList.toggle('chosen',domestic);
  $('world').classList.toggle('chosen',!domestic);
  draw();
}

let lastFocus;
function openPanel(id,title){
  clearTimeout(clickTimer);
  lastFocus=document.activeElement;
  ['searchPanel','layerPanel','helpPanel'].forEach(p=>{$(p).hidden=id!==p;});
  $('panelTitle').textContent=title;
  $('overlay').hidden=false;
  $('panel').scrollTop=0;
  $('app').setAttribute('aria-hidden','true');
  $('close').focus({preventScroll:true});
}
function closePanel(){
  if($('overlay').hidden){
    if(!$('adjust').hidden){toggleNudge();return true;}
    return false;
  }
  $('query').blur();
  $('overlay').hidden=true;
  $('app').removeAttribute('aria-hidden');
  if(lastFocus && lastFocus.focus)lastFocus.focus({preventScroll:true});
  return true;
}
function crs(value){
  inputGcj=value;
  document.querySelectorAll('[data-crs]').forEach(b=>{
    const selected=(b.dataset.crs==='gcj')===value;
    b.classList.toggle('chosen',selected);
    b.setAttribute('aria-pressed',String(selected));
  });
}
function editor(prefill){
  openPanel('searchPanel',prefill?'输入坐标':'搜索地点或坐标');
  crs(prefill?showGcj:domestic);
  $('query').value=prefill?display(point,inputGcj):'';
  showPlaces();
  // Keep the district shortcuts visible until the user starts typing.
  if(prefill){$('query').focus();$('query').select();}
}
function previewPlace(p){
  clearTimeout(clickTimer);
  if(!$('overlay').hidden)closePanel();
  clicked=true;
  showGcj=domestic;
  select(p.coords,p.name,Wuhan.zoom(p));
}
const updateDistricts=Wuhan.attach(map,()=>domestic,toMap,previewPlace);
function showPlaces(){
  const q=$('query').value.trim(), center=map.getCenter().wrap();
  const numeric=/^[0-9+.,，\s-]+$/.test(q);
  const matches=q&&!numeric?Wuhan.search(q,fromMap(center.lat,center.lng,domestic)):[];
  $('error').hidden=true;
  $('inputTypes').hidden=!!q&&!numeric;
  $('browse').hidden=!!q;
  const list=$('placeResults');
  list.textContent='';
  list.hidden=!matches.length;
  for(const hit of matches){
    const b=document.createElement('button');
    const name=document.createElement('span'), detail=document.createElement('small');
    name.textContent=hit.place.name;
    detail.textContent=hit.detail;
    b.appendChild(name);b.appendChild(detail);
    b.onclick=()=>previewPlace(hit.place);
    list.appendChild(b);
  }
  return matches;
}
function city(key){
  closePanel();
  clicked=true;
  showGcj=domestic;
  select(fromMap(...cities[key],true),key+'市',13);
}
function toggleNudge(){
  $('adjust').hidden=!$('adjust').hidden;
  $('nudge').classList.toggle('chosen',!$('adjust').hidden);
  $('nudge').setAttribute('aria-expanded',String(!$('adjust').hidden));
  map.invalidateSize();
  if(!$('adjust').hidden)map.setView(toMap(point,domestic),Math.max(17,map.getZoom()),{animate:false});
  draw();
}
function help(){
  openPanel('helpPanel','模拟定位设置');
  if(port)send('refresh');
}
// Preview actions never start simulation. Only the primary button sends a point.
$('entry').onsubmit=e=>{
  e.preventDefault();
  const q=$('query').value.trim(), key=q.replace(/市$/,'');
  if(Object.prototype.hasOwnProperty.call(cities,key)){city(key);return;}
  try{
    if(!q)throw new Error('请填写城市或经纬度。');
    if(!/^[0-9+.,，\s-]+$/.test(q)){
      const matches=showPlaces();
      if(!matches.length)throw new Error('未收录这个地点，可缩短关键词、在地图上选点或输入经纬度。');
      if(matches.length===1||(matches[0].exact&&!matches[1].exact))previewPlace(matches[0].place);
      else $('query').blur();
      return;
    }
    const p=parsePair(q,inputGcj);
    closePanel();clicked=true;showGcj=inputGcj;
    if(!inside(p)&&domestic)switchLayer(false);
    select(p,'手动坐标',17);
    if(Math.abs(p[0])>85.05)tell('该纬度超出底图范围，仍可按输入坐标模拟。');
  }catch(err){$('error').textContent=err.message;$('error').hidden=false;}
};
for(const p of Wuhan.featured.slice(0,8)){
  const b=document.createElement('button');b.textContent=p.name;
  b.onclick=()=>previewPlace(p);$('districts').appendChild(b);
}
for(const key of Object.keys(cities)){
  const b=document.createElement('button');b.textContent=key;b.onclick=()=>city(key);$('cities').appendChild(b);
}
for(const n of [5,10,25,50]){
  const b=document.createElement('button');
  b.textContent=n+' 米';b.classList.toggle('chosen',step===n);
  b.onclick=()=>{step=n;Array.from($('steps').children).forEach(el=>el.classList.toggle('chosen',el===b));};
  $('steps').appendChild(b);
}
document.querySelectorAll('[data-crs]').forEach(b=>b.onclick=()=>crs(b.dataset.crs==='gcj'));
document.querySelectorAll('[data-move]').forEach(b=>b.onclick=()=>{
  clicked=true;
  if(Math.abs(point[0])>89.99){tell('极区请直接输入经纬度。');return;}
  select(movePoint(point,b.dataset.move,step),'微调选点',map.getZoom());
});
['developer','location','permissions','coordinates'].forEach(id=>$(id).onclick=()=>send(id));
$('search').onclick=()=>editor(false);
$('edit').onclick=()=>editor(true);
$('query').oninput=showPlaces;
$('help').onclick=help;
$('status').onclick=help;
$('close').onclick=closePanel;
$('overlay').onclick=e=>{if(e.target===$('overlay'))closePanel();};
document.addEventListener('keydown',e=>{if(e.key==='Escape')closePanel();});
$('system').onclick=()=>{
  if(!inside(point)){tell('此处仅显示 GPS 坐标。');return;}
  showGcj=!showGcj;render();
};
$('copy').onclick=()=>send('copy',{text:display(point,showGcj)});
$('layer').onclick=()=>openPanel('layerPanel','选择底图');
$('china').onclick=()=>switchLayer(true);
$('world').onclick=()=>switchLayer(false);
$('credit').onclick=()=>domestic?$('layer').click():send('copyright');
$('osmCredit').onclick=$('layerCredit').onclick=()=>send('copyright');
$('offline').onclick=()=>loadMap();
$('plus').onclick=()=>map.zoomIn();
$('minus').onclick=()=>map.zoomOut();
$('focus').onclick=()=>map.setView(toMap(point,domestic),Math.max(16,map.getZoom()),{animate:false});
$('nudge').onclick=toggleNudge;
$('running').onclick=()=>{if(active)select(active,'已选位置',16);};
$('stop').onclick=()=>send('stop');
$('primary').onclick=()=>{
  if(state.pending&&!state.allowed){send('developer');return;}
  if(!state.allowed){help();return;}
  if(!state.location){send('location');return;}
  if(!state.pending&&!state.starting)send('apply',{lat:point[0],lon:point[1]});
};
map.on('click',event=>{
  const p=event.latlng.wrap();clearTimeout(clickTimer);
  clickTimer=setTimeout(()=>{clicked=true;select(fromMap(p.lat,p.lng,domestic),'地图选点');},280);
});
map.on('dblclick movestart',()=>clearTimeout(clickTimer));
if(typeof ResizeObserver==='function'){
  new ResizeObserver(()=>map.invalidateSize()).observe($('map'));
}else window.addEventListener('resize',()=>map.invalidateSize());
// Let Android establish the local message channel before waiting for remote tiles.
window.addEventListener('load',()=>setTimeout(()=>{if(!tiles)loadMap();},0));
render();
