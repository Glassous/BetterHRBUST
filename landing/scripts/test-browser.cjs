const assert = require('node:assert/strict');
const { createServer } = require('node:http');
const { readFileSync, existsSync, mkdirSync } = require('node:fs');
const path = require('node:path');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const root = path.resolve(__dirname, '../dist');
const prefix = '/BetterHRBUST/';
const output = process.env.PREVIEW_OUTPUT_DIR;
const server = createServer((req, res) => {
  const pathname = new URL(req.url, 'http://localhost').pathname;
  const relative = pathname.slice(prefix.length) || 'index.html';
  const file = path.resolve(root, relative);
  if (!pathname.startsWith(prefix) || !file.startsWith(root + path.sep) || !existsSync(file)) { res.writeHead(404); res.end(); return; }
  const type = file.endsWith('.js') ? 'text/javascript' : file.endsWith('.css') ? 'text/css' : file.endsWith('.png') ? 'image/png' : file.endsWith('.svg') ? 'image/svg+xml' : 'text/html';
  res.writeHead(200, { 'content-type': type }); res.end(readFileSync(file));
});
(async () => {
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const browser = await chromium.launch(process.env.CHROMIUM_EXECUTABLE_PATH
    ? { executablePath: process.env.CHROMIUM_EXECUTABLE_PATH, headless: true }
    : { channel: 'msedge', headless: true });
  const errors = [];
  try {
    for (const viewport of [{ width: 1440, height: 1050 }, { width: 390, height: 844 }]) {
      const page = await browser.newPage({ viewport, reducedMotion: 'reduce' });
      page.on('pageerror', error => errors.push(error.message));
      await page.route('https://awesomemygo.dev/badge.svg', route => route.fulfill({
        contentType: 'image/svg+xml',
        body: '<svg xmlns="http://www.w3.org/2000/svg" width="200" height="28" viewBox="0 0 200 28"><rect width="200" height="28" rx="6" fill="#3fd3f5"/></svg>'
      }));
      await page.route('https://bthadmin.vodyanitsa.top/api/release/latest', route => route.fulfill({
        contentType: 'application/json', body: JSON.stringify({ code: 0, message: 'ok', data: {
          tagName: 'v2.2.0', version: '2.2.0', releaseUrl: 'https://github.com/Glassous/BetterHRBUST/releases/tag/v2.2.0',
          assets: [
            { name: 'BetterHRBUST-2.2.0-android.apk', downloadUrl: 'https://cos.example.test/releases/v2.2.0/BetterHRBUST-2.2.0-android.apk', mirrored: true },
            { name: 'BetterHRBUST-2.2.0-windows-setup.exe', downloadUrl: 'https://cos.example.test/releases/v2.2.0/BetterHRBUST-2.2.0-windows-setup.exe', mirrored: true },
            { name: 'BetterHRBUST-2.2.0-windows-portable.zip', downloadUrl: 'https://cos.example.test/releases/v2.2.0/BetterHRBUST-2.2.0-windows-portable.zip', mirrored: true },
            { name: 'BetterHRBUST-2.2.0-windows-arm64-setup.exe', downloadUrl: 'https://cos.example.test/releases/v2.2.0/BetterHRBUST-2.2.0-windows-arm64-setup.exe', mirrored: true },
            { name: 'BetterHRBUST-2.2.0-windows-arm64-portable.zip', downloadUrl: 'https://cos.example.test/releases/v2.2.0/BetterHRBUST-2.2.0-windows-arm64-portable.zip', mirrored: true },
            { name: 'BetterHRBUST-2.2.0-desktop-all.zip', downloadUrl: 'https://cos.example.test/releases/v2.2.0/BetterHRBUST-2.2.0-desktop-all.zip', mirrored: true },
            { name: 'BetterHRBUST-2.2.0-linux-amd64.deb', downloadUrl: 'https://cos.example.test/releases/v2.2.0/BetterHRBUST-2.2.0-linux-amd64.deb', mirrored: true },
            { name: 'BetterHRBUST-2.2.0-linux-x86_64.rpm', downloadUrl: 'https://cos.example.test/releases/v2.2.0/BetterHRBUST-2.2.0-linux-x86_64.rpm', mirrored: true },
            { name: 'BetterHRBUST-2.2.0-linux-arm64.deb', downloadUrl: 'https://cos.example.test/releases/v2.2.0/BetterHRBUST-2.2.0-linux-arm64.deb', mirrored: true },
            { name: 'BetterHRBUST-2.2.0-linux-aarch64.rpm', downloadUrl: 'https://cos.example.test/releases/v2.2.0/BetterHRBUST-2.2.0-linux-aarch64.rpm', mirrored: true },
            { name: 'BetterHRBUST-2.2.0-macos-arm64.pkg', downloadUrl: 'https://cos.example.test/releases/v2.2.0/BetterHRBUST-2.2.0-macos-arm64.pkg', mirrored: true },
            { name: 'BetterHRBUST-2.2.0-macos-arm64.dmg', downloadUrl: 'https://cos.example.test/releases/v2.2.0/BetterHRBUST-2.2.0-macos-arm64.dmg', mirrored: true },
            { name: 'BetterHRBUST-2.2.0-macos-arm64.app.zip', downloadUrl: 'https://cos.example.test/releases/v2.2.0/BetterHRBUST-2.2.0-macos-arm64.app.zip', mirrored: true }
          ]
        } })
      }));
      await page.route('https://api.github.com/repos/Glassous/BetterHRBUST/releases/latest', route => route.fulfill({
        contentType: 'application/json', body: JSON.stringify({ tag_name: 'v2.2.0', assets: [
          { name: 'BetterHRBUST-2.2.0-android.apk', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-android.apk' },
          { name: 'BetterHRBUST-2.2.0-windows-setup.exe', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-windows-setup.exe' },
          { name: 'BetterHRBUST-2.2.0-windows-portable.zip', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-windows-portable.zip' },
          { name: 'BetterHRBUST-2.2.0-windows-arm64-setup.exe', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-windows-arm64-setup.exe' },
          { name: 'BetterHRBUST-2.2.0-windows-arm64-portable.zip', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-windows-arm64-portable.zip' },
          { name: 'BetterHRBUST-2.2.0-desktop-all.zip', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-desktop-all.zip' },
          { name: 'BetterHRBUST-2.2.0-linux-amd64.deb', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-linux-amd64.deb' },
          { name: 'BetterHRBUST-2.2.0-linux-x86_64.rpm', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-linux-x86_64.rpm' },
          { name: 'BetterHRBUST-2.2.0-linux-arm64.deb', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-linux-arm64.deb' },
          { name: 'BetterHRBUST-2.2.0-linux-aarch64.rpm', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-linux-aarch64.rpm' },
          { name: 'BetterHRBUST-2.2.0-macos-arm64.pkg', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-macos-arm64.pkg' },
          { name: 'BetterHRBUST-2.2.0-macos-arm64.dmg', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-macos-arm64.dmg' },
          { name: 'BetterHRBUST-2.2.0-macos-arm64.app.zip', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-macos-arm64.app.zip' }
        ] })
      }));
      await page.goto(`http://127.0.0.1:${server.address().port}${prefix}`, { waitUntil: 'networkidle' });
      assert.equal(await page.locator('h1').innerText(), 'BetterHRBUST');
      for (const image of await page.locator('img').all()) {
        if (await image.isVisible()) await image.scrollIntoViewIfNeeded();
        await image.evaluate(img => img.decode());
      }
      assert.equal(await page.locator('img').evaluateAll(images => images.every(image => image.complete && image.naturalWidth > 0)), true, '子路径下图片必须正确加载');
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true, '不得出现横向溢出');
      assert.match(await page.getByRole('link', { name: '下载 Android ↗' }).getAttribute('href'), /^https:\/\/cos\.example\.test\/releases\/v2\.2\.0\/.*\.apk$/);
      assert.match(await page.getByRole('link', { name: '.deb 安装包' }).getAttribute('href'), /^https:\/\/cos\.example\.test\/releases\/v2\.2\.0\/BetterHRBUST-2\.2\.0-linux-amd64\.deb$/);
      assert.match(await page.getByRole('link', { name: 'ARM64 安装版' }).getAttribute('href'), /windows-arm64-setup\.exe$/);
      assert.match(await page.getByRole('link', { name: 'ARM64 便携版' }).getAttribute('href'), /windows-arm64-portable\.zip$/);
      assert.match(await page.getByRole('link', { name: 'ARM64 .deb' }).getAttribute('href'), /linux-arm64\.deb$/);
      assert.match(await page.getByRole('link', { name: 'ARM64 .rpm' }).getAttribute('href'), /linux-aarch64\.rpm$/);
      assert.equal(await page.locator('.hero-badge').getAttribute('href'), 'https://awesomemygo.dev/apps/betterhrbust');
      assert.equal(await page.locator('.hero-badge img').getAttribute('src'), 'https://awesomemygo.dev/badge.svg');
      assert.ok(await page.locator('.page-toc').count() === 1, '目录元素必须存在');
      await page.getByRole('button', { name: '切换深色主题' }).click();
      assert.equal(await page.locator('html').getAttribute('data-theme'), 'dark');
      for (const image of await page.locator('img').all()) {
        if (await image.isVisible()) await image.scrollIntoViewIfNeeded();
        await image.evaluate(img => img.decode());
      }
      assert.equal(await page.locator('img').evaluateAll(images => images.every(image => image.complete && image.naturalWidth > 0)), true, '深色主题下图片必须正确加载');
      const desktopSrcsDark = await page.locator('.desktop-media img').evaluateAll(imgs => imgs.map(img => img.getAttribute('src')));
      assert.deepEqual(desktopSrcsDark, [
        './screenshots/desktop-dashboard-dark.png',
        './screenshots/desktop-timetable-dark.png',
        './screenshots/desktop-scores-dark.png',
        './screenshots/desktop-plan-dark.png',
        './screenshots/desktop-resources-dark.png',
        './screenshots/desktop-ai-dark.png'
      ]);
      if (viewport.width > 800) {
        const copyBox = await page.locator('.overview-row .section-heading').boundingBox();
        const demoBox = await page.locator('.workspace-preview').boundingBox();
        assert.ok(demoBox.x >= copyBox.x + copyBox.width, '桌面概览必须位于文字右侧');
        assert.ok(Math.abs((demoBox.y + demoBox.height / 2) - (copyBox.y + copyBox.height / 2)) < 2);
        const positions = ['R'];
        for (const row of await page.locator('.feature-row').all()) {
          const copy = await row.locator('.feature-copy').boundingBox();
          const preview = await row.locator('.tri-preview').boundingBox();
          positions.push(preview.x > copy.x ? 'R' : 'L');
        }
        assert.equal(positions.join(''), 'RLRLRLR', '展示的图片必须左右交替');
      }
      assert.ok(await page.locator('a[href="https://github.com/Glassous/BetterHRBUST/graphs/contributors?all=1"]').isVisible());
      assert.ok(await page.locator('a[href="https://github.com/Glassous/BetterHRBUST/blob/main/LICENSE"]').isVisible());
      assert.ok(await page.locator('a[href="https://beian.miit.gov.cn/"]').isVisible());
      assert.ok(await page.locator('a.beian-gongan img[src*="beian-gongan.png"]').isVisible());
      assert.equal(await page.locator('.feature-copy .tags').filter({ hasText: '每周课表' }).count(), 0);
      await page.getByRole('button', { name: '切换浅色主题' }).click();
      assert.equal(await page.locator('html').getAttribute('data-theme'), 'light');
      const navCases = viewport.width > 800
        ? [['#overview', '概览工作台'], ['#downloads', '下载客户端'], ['#faq', '常见问题'], ['#guide', '使用指南']]
        : [['#downloads', '下载客户端']];
      for (const [hash, activeText] of navCases) {
        await page.locator(`.site-header a[href="${hash}"]`).click();
        await page.waitForFunction(expectedHash => location.hash === expectedHash, hash);
        const position = await page.evaluate(expectedHash => {
          const target = document.getElementById(expectedHash.slice(1));
          const header = document.querySelector('.site-header');
          return {
            top: target.getBoundingClientRect().top,
            headerBottom: header.getBoundingClientRect().bottom,
            active: document.querySelector('.toc-link.active')?.textContent?.trim()
          };
        }, hash);
        assert.ok(position.top >= position.headerBottom, `${hash} 不得被顶栏遮挡`);
        assert.ok(Math.abs(position.top - 96) < 2, `${hash} 应定位到顶栏下方`);
        assert.equal(position.active, activeText, `${hash} 的目录高亮不得停留在上一节`);
      }
      const desktopSrcsLight = await page.locator('.desktop-media img').evaluateAll(imgs => imgs.map(img => img.getAttribute('src')));
      assert.deepEqual(desktopSrcsLight, [
        './screenshots/desktop-dashboard-light.png',
        './screenshots/desktop-timetable-light.png',
        './screenshots/desktop-scores-light.png',
        './screenshots/desktop-plan-light.png',
        './screenshots/desktop-resources-light.png',
        './screenshots/desktop-ai-light.png'
      ]);
      await page.evaluate(() => scrollTo(0, 0));
      if (output) {
        mkdirSync(output, { recursive: true });
        await page.screenshot({ path: path.join(output, `release-${viewport.width}.png`), fullPage: true });
        if (viewport.width === 1440) await page.screenshot({ path: path.join(output, 'release-hero.png') });
      }
      await page.close();
    }
    // 中转不可用、GitHub 可用：自动回退 GitHub 附件直链
    const githubFallback = await browser.newPage();
    await githubFallback.route('https://bthadmin.vodyanitsa.top/**', route => route.abort());
    await githubFallback.route('https://api.github.com/repos/Glassous/BetterHRBUST/releases/latest', route => route.fulfill({
      contentType: 'application/json', body: JSON.stringify({ tag_name: 'v2.2.0', html_url: 'https://github.com/Glassous/BetterHRBUST/releases/tag/v2.2.0', assets: [
        { name: 'BetterHRBUST-2.2.0-android.apk', browser_download_url: 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-android.apk' }
      ] })
    }));
    await githubFallback.goto(`http://127.0.0.1:${server.address().port}${prefix}`, { waitUntil: 'networkidle' });
    assert.equal(await githubFallback.getByRole('link', { name: '下载 Android ↗' }).getAttribute('href'), 'https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0/BetterHRBUST-2.2.0-android.apk');
    await githubFallback.close();

    // 中转与 GitHub 全部不可用：不猜测附件，不白屏，进入正式最新发布页
    const fallback = await browser.newPage();
    await fallback.route('https://api.github.com/**', route => route.abort());
    await fallback.route('https://bthadmin.vodyanitsa.top/**', route => route.abort());
    await fallback.goto(`http://127.0.0.1:${server.address().port}${prefix}`, { waitUntil: 'networkidle' });
    assert.equal(await fallback.getByRole('link', { name: '查看发布页（下载 Android） ↗' }).getAttribute('href'), 'https://github.com/Glassous/BetterHRBUST/releases/latest');
    const animated = await browser.newPage({ viewport: { width: 1440, height: 1050 }, reducedMotion: 'no-preference' });
    animated.on('pageerror', error => errors.push(error.message));
    await animated.route('https://api.github.com/**', route => route.abort());
    await animated.route('https://bthadmin.vodyanitsa.top/**', route => route.abort());
    await animated.goto(`http://127.0.0.1:${server.address().port}${prefix}`, { waitUntil: 'networkidle' });
    await animated.waitForFunction(() => [...document.querySelectorAll('.hero-letter')].every(letter => Number(getComputedStyle(letter).opacity) > .95));
    await animated.locator('.feature-row').first().scrollIntoViewIfNeeded();
    await animated.waitForFunction(() => [...document.querySelector('.feature-copy').children].every(element => Number(getComputedStyle(element).opacity) > .95));
    await animated.emulateMedia({ reducedMotion: 'reduce' });
    await animated.waitForFunction(() => !document.querySelector('.hero-letter').style.transform && !document.querySelector('.shape').style.transform);
    assert.equal(await animated.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
    assert.deepEqual(errors, []);
    console.log('通过：1440/390 布局、项目子路径、概览/课表/GPA/资料/评教真实视图、真实渲染截图与算法示例、双主题、下载回退、入场与滚动动效、减少动态效果切换，无页面异常。');
  } finally { await browser.close(); server.close(); }
})().catch(error => { console.error(error); server.close(); process.exitCode = 1; });
