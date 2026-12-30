/** Off-network real browser regression for exam radar composition and input. */
const assert = require('node:assert/strict');
const { readFileSync, existsSync } = require('node:fs');
const path = require('node:path');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');

const dist = path.resolve(__dirname, '../dist');
const origin = 'https://bth-fixture.invalid';
const exams = [
  { courseId: 'EX1', courseName: '演示·软件质量保证与测试技术', time: '2026-12-30 15:30--17:10', location: '西区 示例教学楼 H407', property: '正常考试' },
  { courseId: 'EX2', courseName: '演示·算法设计与分析', time: '2027-01-02', location: '西区 示例教学楼 A310', property: '正常考试' },
  { courseId: 'EX3', courseName: '演示·软件体系结构与设计模式', time: '2027-01-05 10:10--11:50', location: '西区 示例教学楼 G407', property: '正常考试' },
  { courseId: 'EX4', courseName: '演示·Python 程序设计', time: '2026-12-28 18:00--19:40', location: '西区 示例教学楼 E1329', property: '正常考试' }
];
const types = { '.html':'text/html', '.js':'text/javascript', '.css':'text/css', '.png':'image/png', '.webp':'image/webp', '.svg':'image/svg+xml', '.woff2':'font/woff2' };
const seed = {
  better_hrbust_has_session: 'true',
  better_hrbust_cached_profile: JSON.stringify({ studentNumber: 'test-student', internalId: '101', realName: '演示用户' }),
  better_hrbust_cache_sync_meta: JSON.stringify({ lastSyncDate:'2026-12-30' }),
  better_hrbust_cache_exams: JSON.stringify(exams)
};

async function run() {
  const executablePath = process.env.PLAYWRIGHT_EXECUTABLE_PATH;
  const browser = await chromium.launch({
    ...(executablePath ? { executablePath } : { channel:process.env.PLAYWRIGHT_CHANNEL || 'msedge' }),
    headless: true,
    args: ['--no-proxy-server', '--host-resolver-rules=MAP * ~NOTFOUND']
  });
  try {
    for (const [width, height, scheme, reducedMotion] of [
      [1440, 1024, 'light', 'no-preference'],
      [960, 720, 'light', 'reduce'],
      [768, 800, 'dark', 'reduce'],
      [390, 844, 'light', 'reduce'],
      [320, 720, 'dark', 'reduce']
    ]) {
      const context = await browser.newContext({ viewport: { width,height }, colorScheme:scheme, reducedMotion, timezoneId:'Asia/Shanghai', serviceWorkers:'block', acceptDownloads:true });
      try {
        const errors = [], unexpected = [];
        const page = await context.newPage();
        page.on('pageerror', err => errors.push(err.message));
        await context.addInitScript(values => {
          window.showSaveFilePicker = undefined;
          Object.entries(values).forEach(([key,value]) => localStorage.setItem(key,value));
        }, seed);
        await context.route('**/*', async route => {
          const url = new URL(route.request().url());
          if (url.origin !== origin) { unexpected.push(url.origin); return route.abort(); }
          const relative = ['/','/exam'].includes(url.pathname) ? '/index.html' : url.pathname;
          const file = path.join(dist, relative);
          if (!existsSync(file)) { unexpected.push(relative); return route.fulfill({ status:404, body:'offline fixture only' }); }
          return route.fulfill({ status:200, contentType:types[path.extname(file)] || 'application/octet-stream', body:readFileSync(file) });
        });
        await page.clock.setFixedTime(new Date('2026-12-30T09:00:00+08:00'));
        await page.goto(origin+'/exam');
        const cards = page.locator('.exam-radar-card');
        await cards.first().waitFor();
        assert.equal(await cards.count(),3);
        const metrics = await cards.evaluateAll(nodes => {
          function channel(c) { c/=255; return c<=0.04045? c/12.92 : ((c+0.055)/1.055)**2.4; }
          function lum(color) { const [r,g,b]=color.match(/[\d.]+/g).map(Number);return .2126*channel(r)+.7152*channel(g)+.0722*channel(b); }
          function contrast(a,b) { const x=lum(a),y=lum(b); return (Math.max(x,y)+.05)/(Math.min(x,y)+.05); }
          return nodes.map(card=>{
            const rect=card.getBoundingClientRect(), style=getComputedStyle(card);
            const title=card.querySelector('h4'), details=card.querySelector('.exam-radar-details');
            const btn=card.querySelector('button');
            return { y:Math.round(rect.y), width:Math.round(rect.width), height:Math.round(rect.height),
              overflow:card.scrollWidth>card.clientWidth+1 || title.scrollWidth>title.clientWidth+1 || details.scrollWidth>details.clientWidth+1,
              contrast:contrast(getComputedStyle(title).color,style.backgroundColor),
              target:Math.round(btn.getBoundingClientRect().height) };
          });
        });
        assert.ok(metrics.every(m=>!m.overflow && m.contrast>=4.5 && m.target>=24),JSON.stringify(metrics));
        assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true,'页面不得出现水平溢出');
        if (width===1440) assert.equal(new Set(metrics.map(m=>m.y)).size,1,'三门考试在宽屏应该同排');
        if (width<=390) assert.equal(new Set(metrics.map(m=>m.y)).size,3,'窄屏自动单列');
        for (const exam of exams.slice(0,3)) {
          const card = cards.filter({ hasText:exam.courseName });
          assert.equal(await card.getByText(exam.location,{exact:true}).count(),1);
          assert.ok((await card.innerText()).includes(exam.time),'不能隐藏实际时间');
        }
        const action = cards.first().getByRole('button',{name:'加到日历'});
        await action.focus();
        assert.equal(await action.evaluate(el=>document.activeElement===el),true);
        await page.waitForTimeout(300);
        const motion = await action.locator('.exam-radar-action-icon').evaluate(el=>({transform:getComputedStyle(el).transform,transition:getComputedStyle(el).transitionDuration}));
        if (reducedMotion==='reduce') {
          assert.equal(motion.transform,'none'); assert.ok(parseFloat(motion.transition)<=0.001,'reduce-motion disables visible transition');
        } else {
          assert.notEqual(motion.transform,'none','焦点微动效应生效');
        }
        if (width===1440) {
          const downloadPromise = page.waitForEvent('download');
          await page.keyboard.press('Enter');
          const download = await downloadPromise;
          const calendar = readFileSync(await download.path(),'utf8');
          assert.ok(calendar.includes('BEGIN:VCALENDAR') && calendar.includes('演示·软件质量保证与测试技术'));
        }
        assert.deepEqual(errors,[]);
        assert.deepEqual(unexpected,[]);
        console.log(JSON.stringify({ width,scheme,reducedMotion,metrics,motion }));
      } finally { await context.close(); }
    }
  } finally { await browser.close(); }
}
run().catch(error=>{console.error(error);process.exitCode=1;});
