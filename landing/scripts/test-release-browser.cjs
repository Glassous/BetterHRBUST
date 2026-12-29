// Exercise the built landing page at its GitHub Pages subpath with synthetic
// release responses. No actual downloads, mirror or GitHub requests are made.
const assert = require('node:assert/strict')
const { createServer } = require('node:http')
const { readFileSync, statSync } = require('node:fs')
const path = require('node:path')
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright')
const root = path.resolve(__dirname, '../dist')
const prefix = '/BetterHRBUST/'
const repo = 'https://github.com/Glassous/BetterHRBUST/releases'
const mirrorAPI = 'https://bthadmin.vodyanitsa.top/api/release/latest'
const githubAPI = 'https://api.github.com/repos/Glassous/BetterHRBUST/releases/latest'
const version = '2.99.0'
const tag = 'v' + version
const apk = 'BetterHRBUST-' + version + '-android.apk'
const debugAPK = 'BetterHRBUST-' + version + '-android-debug.apk'
const ipa = 'BetterHRBUST-' + version + '-ios-unsigned.ipa'
const url = name => repo + '/download/' + tag + '/' + name
const mirrorUrl = name => 'https://cos.example.test/' + name
const githubRelease = names => ({
  tag_name: tag,
  html_url: repo + '/tag/' + tag,
  assets: names.map(name => ({ name, browser_download_url: url(name) }))
})
const mirrorRelease = (names, stale = false) => ({
  code: 0, data: {
    tagName: stale ? 'v2.98.0' : tag,
    version: stale ? '2.98.0' : version,
    releaseUrl: repo + '/tag/' + (stale ? 'v2.98.0' : tag),
    stale,
    assets: names.map(name => ({ name, downloadUrl: mirrorUrl(name), mirrored: true }))
  }
})
const server = createServer((req, res) => {
  const pathname = new URL(req.url, 'http://localhost').pathname
  const relative = pathname.slice(prefix.length) || 'index.html'
  const file = path.resolve(root, relative)
  try {
    if (!pathname.startsWith(prefix) || !file.startsWith(root + path.sep) || !statSync(file).isFile()) throw new Error('404')
    const ext = path.extname(file)
    const type = { '.js': 'text/javascript', '.css': 'text/css', '.png': 'image/png', '.svg': 'image/svg+xml', '.html': 'text/html' }[ext] || 'application/octet-stream'
    res.writeHead(200, { 'content-type': type }); res.end(readFileSync(file))
  } catch { res.writeHead(404); res.end() }
})

;(async () => {
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve))
  const origin = 'http://127.0.0.1:' + server.address().port
  const options = process.env.CHROMIUM_EXECUTABLE_PATH
    ? { headless: true, executablePath: process.env.CHROMIUM_EXECUTABLE_PATH }
    : { headless: true, channel: 'msedge' }
  const browser = await chromium.launch(options)
  let failures = 0
  async function check(name, fixture, fn) {
    const page = await browser.newPage({ viewport: { width: 390, height: 844 }, reducedMotion: 'reduce' })
    const errors = []
    page.on('pageerror', error => errors.push(error.message))
    try {
      await page.route('**/*', route => {
        const requestURL = route.request().url()
        if (requestURL.startsWith(origin + '/')) return route.continue()
        const payload = requestURL === mirrorAPI ? fixture.mirror : requestURL === githubAPI ? fixture.github : null
        if (payload) return route.fulfill({ contentType: 'application/json', body: JSON.stringify(payload) })
        if (requestURL === 'https://awesomemygo.dev/badge.svg') return route.fulfill({ contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg"/>' })
        return route.abort()
      })
      await page.goto(origin + prefix, { waitUntil: 'networkidle' })
      assert.equal(await page.locator('h1').innerText(), 'BetterHRBUST')
      await fn(page)
      assert.deepEqual(errors, [])
      console.log('PASS', name)
    } catch (error) {
      failures++
      console.error('FAIL', name, error.message)
    } finally { await page.close() }
  }
  function card(page, name) {
    return page.locator('.download-card').filter({ has: page.getByRole('heading', { name, exact: true }) })
  }
  function androidLink(page) { return card(page, 'Android 客户端').locator('.download-card-actions > a') }
  function macLink(page) { return card(page, 'macOS 桌面版').locator('.download-card-actions > a') }
  function iosLink(page) { return page.locator('.docs-card-actions a.primary') }
  async function openIOS(page) {
    await card(page, 'iOS 客户端').locator('.download-card-actions > a').click()
    await page.locator('.docs-download-card').waitFor()
  }
  try {
    await check('正式 APK 不被 debug 附件抢占；已有 IPA 可直接下载', {
      mirror: mirrorRelease([debugAPK, apk, ipa])
    }, async page => {
      assert.equal(await androidLink(page).getAttribute('href'), mirrorUrl(apk))
      await openIOS(page)
      assert.equal(await iosLink(page).getAttribute('href'), mirrorUrl(ipa))
    })
    await check('中转 stale 时使用可访问的 GitHub 最新正式版本', {
      mirror: mirrorRelease(['BetterHRBUST-2.98.0-android.apk'], true),
      github: githubRelease([apk])
    }, async page => {
      assert.equal(await androidLink(page).getAttribute('href'), url(apk))
      assert.match(await page.locator('#downloads .section-subtitle').innerText(), /v2\.99\.0.*GitHub/)
    })
    await check('中转 stale 且 GitHub 不可达时保留已有可用附件并标出状态', {
      mirror: mirrorRelease(['BetterHRBUST-2.98.0-android.apk'], true)
    }, async page => {
      assert.equal(await androidLink(page).getAttribute('href'), mirrorUrl('BetterHRBUST-2.98.0-android.apk'))
      assert.match(await page.locator('#downloads .section-subtitle').innerText(), /缓存|可能不是最新/)
    })
    await check('最新版本缺少 macOS/IPA：跳转当前正式发布页，而非猜测下载地址', {
      github: githubRelease([apk])
    }, async page => {
      assert.equal(await macLink(page).getAttribute('href'), repo + '/tag/' + tag)
      assert.match(await macLink(page).innerText(), /查看.*发布页/)
      await openIOS(page)
      assert.equal(await iosLink(page).getAttribute('href'), repo + '/tag/' + tag)
      assert.match(await iosLink(page).innerText(), /查看.*发布页/)
      assert.match(await page.locator('.docs-download-card small').innerText(), /暂无|未列出/)
    })
    await check('接口双双不可用：所有未知安装包进入正式最新发布页，不显示猜测版本', {}, async page => {
      assert.equal(await androidLink(page).getAttribute('href'), repo + '/latest')
      assert.match(await page.locator('#downloads .section-subtitle').innerText(), /未能|无法/)
      await openIOS(page)
      assert.equal(await iosLink(page).getAttribute('href'), repo + '/latest')
      assert.match(await page.locator('.docs-download-card small').innerText(), /未能|无法/)
    })
    await check('无效非 HTTPS 附件不可导航；仍可进入官方发布页', {
      mirror: { ...mirrorRelease([]), data: { ...mirrorRelease([]).data,
        assets: [{ name: apk, downloadUrl: 'javascript:alert(1)' }]
      } }
    }, async page => {
      assert.equal(await androidLink(page).getAttribute('href'), repo + '/tag/' + tag)
    })
  } finally {
    await browser.close()
    server.close()
  }
  if (failures) process.exitCode = 1
})().catch(error => { console.error(error); server.close(); process.exitCode = 1 })
