// Run with node --test after installing playwright-core and setting BROWSER_PATH.
// A local test port replaces the Android host. No phone or device commands are involved.
const {test,before,after}=require('node:test');
const assert=require('node:assert/strict');
const {readFileSync,mkdirSync}=require('node:fs');
const {join}=require('node:path');
const {chromium}=require('playwright-core');
const root=join(__dirname,'..','app','src','main','assets');
const captures=join(__dirname,'..','build','screenshots');
const home='https://appassets.androidplatform.net/';
let browser;
before(async()=>{
  mkdirSync(captures,{recursive:true});
  browser=await chromium.launch({executablePath:process.env.BROWSER_PATH,headless:true});
});
after(async()=>{if(browser)await browser.close();});

async function load(t,width=390,height=844,online=false){
  const page=await browser.newPage({viewport:{width,height},deviceScaleFactor:1,isMobile:true,hasTouch:true,
    locale:'zh-CN',userAgent:'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/129.0.0.0 Mobile Safari/537.36 HLocationAndroid/1.0'});
  const errors=[];
  t.after(async()=>{await page.close();assert.deepEqual(errors,[]);});
  page.on('pageerror',e=>errors.push(e.message));
  await page.route('**/*',async route=>{
    const url=route.request().url();
    if(url.startsWith(home)){
      const path=url.slice(home.length);
      if(!/^(leaflet\/)?[\w-]+\.(js|css|svg|html)$/.test(path))return route.abort();
      const mime={css:'text/css',svg:'image/svg+xml',js:'application/javascript',html:'text/html'}[path.split('.').pop()];
      return route.fulfill({contentType:mime+'; charset=utf-8',body:readFileSync(join(root,path))});
    }
    if(online&&url.startsWith('https://wprd02.is.autonavi.com/appmaptile?'))return route.continue();
    await route.abort();
  });
  await page.goto(home+'index.html',{waitUntil:'domcontentloaded'});
  await page.evaluate(()=>{
    const channel=new MessageChannel();
    window.commands=[];
    window.respond=next=>channel.port1.postMessage(JSON.stringify(next));
    channel.port1.onmessage=e=>commands.push(JSON.parse(e.data));
    window.postMessage('HLocation',location.origin,[channel.port2]);
  });
  await page.waitForFunction(()=>commands.some(c=>c.action==='refresh'));
  return page;
}
const ready={allowed:true,location:true,permission:true,notifications:true};
test('武汉商圈按钮和别名只预览，不自动应用',async t=>{
  const p=await load(t,360,740);
  await state(p);
  await p.locator('#search').tap();
  await p.locator('#districts button').first().tap();
  assert.equal(await p.locator('#place').textContent(),'武汉大悦城');
  assert.deepEqual(await p.evaluate(()=>point),[30.490547,114.493363]);
  await p.locator('#search').tap();
  await p.locator('#query').fill('KIC PARK');
  await p.locator('#go').tap();
  assert.equal(await p.locator('#place').textContent(),'光谷创新天地');
  assert.deepEqual(await p.evaluate(()=>point),[30.486429,114.506382]);
  assert.ok(await p.locator('.leaflet-overlay-pane > svg').first().evaluate(el=>el.getBoundingClientRect().width>300));
  assert.ok(!await p.evaluate(()=>commands.some(c=>c.action==='apply')));
  await bounds(p);
});
async function state(page,next=ready){
  await page.evaluate(s=>respond(s),next);
  await page.waitForFunction(s=>Object.keys(s).every(k=>state[k]===s[k]),next);
}
async function bounds(page){
  assert.deepEqual(await page.evaluate(()=>{
    const bad=[];
    for(const id of ['#app','header','.card','.canvas','#primary','#stop','#search','#copy','.coords','#layer']){
      const el=document.querySelector(id),r=el.getBoundingClientRect();
      if(!r.width)continue;
      if(r.left<-.5||r.right>innerWidth+.5||el.scrollWidth>el.clientWidth+1)bad.push(id);
    }
    return bad;
  }),[]);
}
test('first use, manual input, changing selected and active points and recovering',async t=>{
  const p=await load(t);
  await state(p,{allowed:false,permission:false,notifications:false,location:true});
  await p.locator('#offline').waitFor();
  await p.locator('#primary').tap();
  assert.ok(await p.locator('#helpPanel').isVisible());
  await p.locator('#developer').tap();
  await p.waitForFunction(()=>commands.some(c=>c.action==='developer'));
  await state(p);
  await p.locator('#close').tap();
  await p.locator('#edit').tap();
  await p.locator('#query').fill('30,114');
  await p.locator('#go').tap();
  assert.match(await p.locator('#error').textContent(),/范围/);
  await p.locator('[data-crs="gps"]').tap();
  await p.locator('#query').fill('114.310123，30.550321');
  await p.locator('#go').tap();
  assert.equal(await p.locator('#pair').textContent(),'114.310123, 30.550321');
  await p.locator('#system').tap();
  assert.notEqual(await p.locator('#pair').textContent(),'114.310123, 30.550321');
  assert.ok(!await p.evaluate(()=>commands.some(c=>c.action==='apply')));
  await p.locator('#primary').tap();
  await p.waitForFunction(()=>commands.some(c=>c.action==='apply'));
  const submitted=await p.evaluate(()=>commands.find(c=>c.action==='apply'));
  assert.deepEqual(submitted,{action:'apply',lat:30.550321,lon:114.310123});
  await state(p,{...ready,lat:submitted.lat,lon:submitted.lon});
  assert.ok(await p.locator('#primary').isHidden());
  assert.ok(await p.locator('#stop').isVisible());
  await p.locator('#nudge').tap();
  await p.locator('[data-move="east"]').tap();
  await bounds(p);
  assert.equal(await p.locator('#primary').textContent(),'应用新位置');
  assert.equal(await p.evaluate(()=>commands.filter(c=>c.action==='apply').length),1);
  await p.locator('#running').tap();
  assert.ok(await p.locator('#running').isHidden());
  await p.locator('#stop').tap();
  await p.waitForFunction(()=>commands.some(c=>c.action==='stop'));
  await state(p,{...ready,pending:true,allowed:false});
  assert.equal(await p.locator('#state').textContent(),'待恢复');
  assert.ok(await p.locator('#stop').isHidden());
  assert.equal(await p.locator('#primaryText').textContent(),'重新选择模拟位置应用');
  await p.locator('#primary').tap();
  await p.waitForFunction(()=>commands.filter(c=>c.action==='developer').length===2);
  await state(p,{...ready,pending:true});
  assert.ok(await p.locator('#primary').isHidden());
  assert.equal(await p.locator('#stopText').textContent(),'重试恢复');
  await state(p,{...ready,pending:false});
  assert.equal(await p.locator('#state').textContent(),'未模拟');
});
test('map tap, city, layer and copy never apply a mock',async t=>{
  const p=await load(t,360,740);
  await state(p);
  await p.touchscreen.tap(140,225);
  await p.waitForFunction(()=>document.querySelector('#place').textContent==='地图选点');
  await p.locator('#search').tap();
  await p.locator('#query').fill('北京市');
  await p.locator('#go').tap();
  assert.equal(await p.locator('#place').textContent(),'北京市');
  const gps=await p.evaluate(()=>point);
  await p.locator('#layer').tap();
  await p.locator('#world').tap();
  assert.deepEqual(await p.evaluate(()=>point),gps);
  assert.equal(await p.locator('#crsName').textContent(),'WGS-84');
  await p.locator('#copy').tap();
  await p.waitForFunction(()=>commands.some(c=>c.action==='copy'));
  assert.ok(!await p.evaluate(()=>commands.some(c=>c.action==='apply')));
});
test('compact, large, and landscape layouts',async t=>{
  const p=await load(t);
  await state(p);
  for(const [width,height] of [[320,568],[360,740],[390,844],[430,920],[800,390],[1080,760]]){
    await p.setViewportSize({width,height});
    await bounds(p);
    await p.screenshot({path:join(captures,'layout-'+width+'.png')});
    await p.locator('#nudge').tap();
    await bounds(p);
    await p.locator('#nudge').tap();
  }
});
test('online street map and visual snapshots',{skip:process.env.HLOCATION_ONLINE!=='1'},async t=>{
  const p=await load(t,390,844,true);
  await state(p);
  await p.waitForFunction(()=>document.querySelectorAll('.leaflet-tile-loaded').length>=6,null,{timeout:25000});
  await p.waitForTimeout(500);
  for(const id of ['map','help','edit','nudge']){
    if(id!=='map')await p.locator('#'+id).tap();
    await p.waitForTimeout(id==='nudge'?1200:160);
    await p.screenshot({path:join(captures,id+'.png')});
    if(id==='help'||id==='edit')await p.locator('#close').tap();
  }
})
