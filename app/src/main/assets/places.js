'use strict';
// Approximate mainland GCJ-02 offsets in degrees. Only used for explicitly selected GCJ input.
function gps(lon,lat) {
  const rad=Math.PI/180, sin=Math.sin, cos=Math.cos;
  function offset(lng,phi){
    const x=lng-105, y=phi-35;
    const wave=(n,a,b,f,g)=>2/3*(a*sin(n*Math.PI*f)+b*sin(n*Math.PI*g));
    const h=wave(x,20,20,6,2)+.1*x*y;
    const dy=-100+2*x+3*y+.2*y*y+.2*Math.sqrt(Math.abs(x))+h+wave(y,20,40,1,1/3)+wave(y,160,320,1/12,1/30);
    const dx=300+x+2*y+.1*x*x+.1*Math.sqrt(Math.abs(x))+h+wave(x,20,40,1,1/3)+wave(x,150,300,1/12,1/30);
    const e=0.006693421622965943, m=1-e*sin(phi*rad)**2, r=6378245/Math.sqrt(m);
    return [dx/(r*cos(phi*rad)*rad),dy*m/(r*(1-e)*rad)];
  }
  let lng=lon, phi=lat;
  for (let i=0;i<4;i++){
    const [dx,dy]=offset(lng,phi); lng=lon-dx;phi=lat-dy;
  }
  return [phi,lng];
}
function parsePair(text, gcj=false){
  const parts=text.trim().split(/\s*[,，]\s*|\s+/);
  if(parts.length!==2 || parts.some(p=>!/^[-+]?\d{1,3}(\.\d+)?$/.test(p)))
    throw new Error('请按“经度，纬度”输入两个数字。');
  const [lon,lat]=parts.map(Number);
  if(Math.abs(lon)>180 || Math.abs(lat)>90) throw new Error('经度范围 ±180，纬度范围 ±90。请检查顺序。');
  if(gcj && (lon<72 || lon>138 || lat<0.8 || lat>56))throw new Error('GCJ-02 转换仅适用于中国大陆，请核对坐标或切换至 GPS。');
  return gcj?gps(lon,lat):[lat,lon];
}

const cities={
  '北京':[39.9042,116.4074],'上海':[31.2304,121.4737],'广州':[23.1291,113.2644],'深圳':[22.5431,114.0579],
  '杭州':[30.2741,120.1551],'成都':[30.5728,104.0668],'重庆':[29.563,106.5516],'武汉':[30.5928,114.3055],
  '南京':[32.0603,118.7969],'苏州':[31.2989,120.5853],'西安':[34.2658,108.9541],'长沙':[28.2282,112.9388],
  '郑州':[34.7466,113.6254],'天津':[39.0842,117.201],'青岛':[36.0671,120.3826],'济南':[36.6512,117.12],
  '厦门':[24.4798,118.0894],'福州':[26.0745,119.2965],'宁波':[29.8683,121.544],'合肥':[31.8206,117.2272],
  '昆明':[25.0389,102.7183],'贵阳':[26.647,106.63],'南宁':[22.817,108.367],'南昌':[28.682,115.858],
  '沈阳':[41.8057,123.4315],'大连':[38.914,121.615],'哈尔滨':[45.8,126.535],'长春':[43.817,125.324],
  '太原':[37.8706,112.5489],'石家庄':[38.0428,114.5149],'呼和浩特':[40.8426,111.7492],'海口':[20.044,110.1999],
  '兰州':[36.0611,103.8343],'西宁':[36.6171,101.7782],'银川':[38.4872,106.2309],'乌鲁木齐':[43.8256,87.6168],
  '拉萨':[29.65,91.14],'无锡':[31.49,120.3119],'东莞':[23.0207,113.7518],'佛山':[23.0215,113.1214]
};
function toMap(coords,domestic){
  const [lat,lon]=coords;
  if(!domestic || lon<72 || lon>138 || lat<0.8 || lat>56)return coords;
  let a=lat,b=lon;
  for(let i=0;i<3;i++){
    const [y,x]=gps(b,a);
    a+=lat-y; b+=lon-x;
  }
  return [a,b];
}
function fromMap(lat,lon,domestic){
  return domestic && lon>=72 && lon<=138 && lat>=0.8 && lat<=56?gps(lon,lat):[lat,lon];
}
// Translate the stored GPS point in metres on the local WGS-84 ellipsoid.
function movePoint([lat,lon],direction,metres){
  const rad=Math.PI/180, phi=lat*rad, e=0.00669437999014;
  const m=1-e*Math.sin(phi)**2, n=6378137/Math.sqrt(m);
  const east=direction==='east'?1:direction==='west'?-1:0;
  const north=direction==='north'?1:direction==='south'?-1:0;
  const deltaLat=north*metres/(rad*n*(1-e)/m);
  const deltaLon=east*metres/(rad*n*Math.cos(phi));
  return [lat+deltaLat,((lon+deltaLon+540)%360)-180];
}
if(typeof module==='object')module.exports={cities,gps,parsePair,toMap,fromMap,movePoint};
