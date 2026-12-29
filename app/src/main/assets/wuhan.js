'use strict';
// The same local index drives map labels, search and the two map projections.
// Only explicitly selected results go to the app's preview handler.
const Wuhan = (function(data){
  const labels=['商圈','商场','餐饮','咖啡茶饮','地标','地铁站','商店'];
  const groups={
    '商圈':0,'商场':1,'购物中心':1,'购物':1,'餐馆':2,'餐厅':2,'餐饮':2,
    '美食':2,'咖啡':3,'茶饮':3,'地标':4,'地铁':5,'地铁站':5,'商店':6
  };
  function key(value){
    return value.toLowerCase().replace(/[\s·•.，,()（）\-_/]/g,'').replace(/^武汉市?/,'');
  }
  const places=data.places.map(([name,lat,lon,kind,aliases,area],index)=>({
    index,name,coords:[lat/1e6,lon/1e6],kind,area:area||'',
    keys:[name].concat(aliases?aliases.split('|'):[]).map(key).filter(Boolean)
  }));
  const featured=places.filter(p=>p.kind===0);
  const distance=(a,b)=>Math.hypot((a[0]-b[0])*110900,(a[1]-b[1])*95700);
  function search(text,center,limit=8){
    const q=key(text);
    if(!q||!limit)return [];
    const group=Object.prototype.hasOwnProperty.call(groups,q)?groups[q]:null;
    const hits=[];
    for(const p of places){
      let score=4;
      if(group!==null){
        if(group===p.kind || (group===1 && p.kind===0))score=2;
      }else{
        for(const k of p.keys){
          if(k===q){score=0;break;}
          if(k.indexOf(q)===0)score=1;
          else if(k.indexOf(q)>0&&score>2)score=2;
        }
      }
      if(score<4)hits.push({p,score,m:distance(center,p.coords)});
    }
    hits.sort((a,b)=>a.score-b.score||a.m-b.m||a.p.index-b.p.index);
    return hits.slice(0,limit).map(({p,m,score})=>{
      const range=m<1000?Math.round(m)+' 米':(m/1000).toFixed(1)+' 公里';
      return {place:p,exact:score===0,detail:[labels[p.kind],p.area,'距图心 '+range].filter(Boolean).join(' · ')};
    });
  }
  function zoom(place){return place.kind===0||place.kind===1?17:18;}
  function mapTiles(isChina){
    // The detailed road tiles are 256 px and are available through native z19.
    // A 2x display requests one higher level at half CSS size. Cap the URL, not
    // just the Leaflet zoom level, since z20 can return an empty image with HTTP 200.
    const offset=isChina&&window.devicePixelRatio>=1.25?1:0;
    return L.tileLayer(isChina?
      'https://wprd02.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=7&x={x}&y={y}&z={z}':
      'https://tile.openstreetmap.org/{z}/{x}/{y}.png',{
        tileSize:256>>offset,zoomOffset:offset,maxNativeZoom:19-offset,
        maxZoom:20,updateWhenIdle:true,updateWhenZooming:false,keepBuffer:1
      });
  }
  function attach(map,china,project,preview){
    const tags=L.layerGroup().addTo(map);
    // Only the two mall precincts need supplemental outlines over the road map.
    const shapes=L.layerGroup();
    for(const ring of data.outlines){
      const points=ring.map(([lat,lon])=>project([lat/1e6,lon/1e6],true));
      L.polygon(points,{color:'#896aaf',weight:1,opacity:.57,fillOpacity:.095,interactive:false}).addTo(shapes);
    }
    function display(){
      tags.clearLayers();
      const z=map.getZoom(),domestic=china(),bounds=map.getBounds();
      const local=bounds.intersects([[30.28,113.90],[30.85,114.70]]);
      if(local&&domestic&&z>=16){
        if(!map.hasLayer(shapes))shapes.addTo(map);
      }else if(map.hasLayer(shapes))map.removeLayer(shapes);
      if(!local||z<11)return;
      const size=map.getSize(),occupied=[];
      for(const p of featured){
        if(z>=17 && (p.index>1 || !domestic))continue;
        if(z<13 && p.index>=13)continue;
        const pos=project(p.coords,domestic);
        if(!bounds.contains(pos))continue;
        const xy=map.latLngToContainerPoint(pos);
        const width=28+Array.from(p.name).reduce((n,c)=>n+(c.charCodeAt(0)>255?12:8),0);
        if(xy.x<width/2 || xy.x>size.x-width/2 || xy.y<3 || xy.y>size.y-32)continue;
        if(occupied.some(o=>Math.abs(o.y-xy.y)<33&&Math.abs(o.x-xy.x)<(o.width+width)/2+8))continue;
        occupied.push({x:xy.x,y:xy.y,width});
        const text=document.createElement('span');
        text.textContent=p.name;
        const icon=L.divIcon({className:'wh-tag',html:text,iconSize:[width,25],iconAnchor:[width/2,-5]});
        L.marker(pos,{icon,title:p.name,alt:p.name,zIndexOffset:-1200,bubblingMouseEvents:false,
          autoPanOnFocus:false}).on('click',()=>preview(p)).addTo(tags);
      }
    }
    map.on('moveend resize',display);
    display();
    return display;
  }
  return {search,zoom,featured,attach,mapTiles};
})(typeof module==='object'?require('./wuhan-data.js'):wuhanData);
if(typeof module==='object')module.exports=Wuhan;
