// npm run build && node --test scripts/test-classroom-free-slots-browser.cjs
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const path = require('node:path');
const {test} = require('node:test');
const {chromium} = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const dist = path.resolve(process.env.BTH_ROOM_DIST || path.join(__dirname,'../dist'));
const site='https://rooms.fixture.test';
const mime={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml'};
const select=(name,value)=>'<select name="'+name+'"><option value="'+value+'">'+value+'</option></select>';
const options=select('aid','A')+select('buildingid','B')+select('whichweek','18');
function room(id,isOccupied) {
  const periods=Array.from({length:12},(_,i)=>i+1);
  return '<tr id="tr'+id+'"><td>'+id+'</td><td>40</td><td>40</td><td>20</td><td></td><td>Room</td><td><table><tr>'
    +periods.map(i=>'<td>'+i+'</td>').join('')+'</tr><tr>'
    +periods.map(i=>'<td>'+(isOccupied(i)?'<font color="red">X</font>':'')+'</td>').join('')
    +'</tr></table></td></tr>';
}
const occupancy='<table class="infolist_tab"><tr><th>Room</th></tr>'+room('A101',p=>p%2===0)+room('A102',()=>true)+'</table>';

test('room availability distinguishes short gaps from a full day and reveals every period', async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||undefined});
  try{
    for(const [width,theme] of [[320,'light'],[390,'light'],[390,'dark'],[1280,'light'],[1280,'dark']]){
      const ctx=await browser.newContext({viewport:{width,height:900},colorScheme:theme,reducedMotion:'reduce',serviceWorkers:'block'});
      await ctx.addInitScript(()=>{
        localStorage.setItem('better_hrbust_has_session','true');
        localStorage.setItem('better_hrbust_cache_sync_meta',JSON.stringify({lastSyncDate:new Date().toLocaleDateString('en-CA')}));
      });
      const served=[];
      await ctx.route('**/*',async route=>{
        const url=new URL(route.request().url());
        if(url.origin!==site)return route.abort();
        const send=body=>route.fulfill({contentType:'text/html; charset=utf-8',body});
        if(url.pathname.endsWith('currcourse.jsdo'))return send('<script>var studentid="101";var year="2026";</script><select name="term"><option selected value="1">1</option></select>');
        if(url.pathname.endsWith('showPersonalInfo.do'))return send('<table class="form"></table>');
        if(url.pathname.endsWith('roomschedulequery.jsdo'))return send(options);
        if(url.pathname.endsWith('roomschedule_week.jsdo')){
          served.push(new URLSearchParams(route.request().postData()).get('week'));
          return send(occupancy);
        }
        const relative=url.pathname==='/classroom'?'index.html':url.pathname.slice(1);
        try{return await route.fulfill({body:await fs.readFile(path.join(dist,relative)),contentType:mime[path.extname(relative)]||'application/octet-stream'});}
        catch{return route.fulfill({status:404,body:'Fixture'});}
      });
      const page=await ctx.newPage();page.setDefaultTimeout(4000);
      await page.goto(site+'/classroom');
      const short=page.getByRole('listitem').filter({hasText:'A101'});
      const full=page.getByRole('listitem').filter({hasText:'A102'});
      await short.waitFor();
      await page.getByText(/可连续自习至少 2 节 0 间/).waitFor();
      assert.equal(await short.getByText('已排满',{exact:true}).count(),0,'six single-period gaps are not a fully occupied room');
      await short.getByText('有空档，最长 1 节',{exact:true}).waitFor();
      const status=short.getByText('有空档，最长 1 节',{exact:true});
      await status.scrollIntoViewIfNeeded();
      const measure=await status.evaluate(el=>{
        const rect=el.getBoundingClientRect();const text=getComputedStyle(el).color;
        let node=el;let bg='transparent';
        while(node){bg=getComputedStyle(node).backgroundColor;if(bg!=='transparent' && bg!=='rgba(0, 0, 0, 0)')break;node=node.parentElement;}
        const lum=color=>{const v=color.match(/[\d.]+/g).slice(0,3).map(n=>{const x=Number(n)/255;return x<=.04045?x/12.92:((x+.055)/1.055)**2.4;});return .2126*v[0]+.7152*v[1]+.0722*v[2];};
        const a=lum(text),b=lum(bg);
        return {inView:rect.left>=0 && rect.right<=innerWidth,ratio:(Math.max(a,b)+.05)/(Math.min(a,b)+.05)};
      });
      assert.ok(measure.inView && measure.ratio>=4.5,'readable short gap: '+JSON.stringify(measure));
      assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
      if(process.env.BTH_CLASSROOM_AUDIT)await page.screenshot({path:path.join(process.env.BTH_CLASSROOM_AUDIT,'short-'+width+'-'+theme+'.png')});
      await full.getByText('已排满',{exact:true}).waitFor();
      const span=page.getByRole('button',{name:'最小连续节次'});
      const only=page.getByRole('button',{name:'只看符合条件',exact:true});
      await only.click();
      await short.waitFor({state:'hidden'});
      await page.getByRole('button',{name:'查看所有教室'}).click();
      await full.waitFor();
      await only.click();
      assert.equal(await only.getAttribute('aria-pressed'),'true');
      await span.click();
      await page.getByRole('option',{name:'连续≥1节',exact:true}).click();
      await short.waitFor();
      await full.waitFor({state:'hidden'});
      const more=short.getByRole('button',{name:'展开剩余 1 段'});
      assert.equal(await short.getByText(/ 11 节$/).count(),0);
      await more.focus();await page.keyboard.press('Enter');
      await short.getByText(/ 11 节$/).waitFor();
      assert.equal(await short.getByRole('button',{name:'收起时段'}).getAttribute('aria-expanded'),'true');
      const group=page.getByRole('group',{name:'空闲时段筛选'});
      await group.scrollIntoViewIfNeeded();
      for(const control of [group.getByRole('searchbox'),span,only]){
        const bounds=await control.boundingBox();
        assert.ok(bounds && bounds.x>=0 && bounds.x+bounds.width<=width,'filter controls fit at '+width+'px');
      }
      if(process.env.BTH_CLASSROOM_AUDIT)await page.screenshot({path:path.join(process.env.BTH_CLASSROOM_AUDIT,'slots-'+width+'-'+theme+'.png')});
      await short.getByRole('button',{name:'收起时段'}).click();
      assert.equal(await short.getByText(/ 11 节$/).count(),0);
      assert.equal(served.length,1,'local duration filters do not requery the school');
      await ctx.close();
    }
  }finally{await browser.close();}
});
