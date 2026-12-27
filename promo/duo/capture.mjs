import puppeteer from 'puppeteer-core'
import { existsSync, mkdirSync, readFileSync } from 'node:fs'
import { fileURLToPath, pathToFileURL } from 'node:url'
import path from 'node:path'

const here = path.dirname(fileURLToPath(import.meta.url))
const dir = path.resolve(here, '../build/duo/linked/ui')
mkdirSync(dir, { recursive: true })
const browserPath = [
  process.env.CAPTURE_BROWSER_PATH, process.env.HYPERFRAMES_BROWSER_PATH,
  'C:/Program Files/Google/Chrome/Application/chrome.exe',
  'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
  '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  '/usr/bin/google-chrome', '/usr/bin/chromium'
].find(p => p && existsSync(p))
if (!browserPath) throw Error('Set CAPTURE_BROWSER_PATH to Chrome or Edge.')
const browser = await puppeteer.launch({ executablePath: browserPath, args: ['--force-color-profile=srgb'] })
try {
  const page = await browser.newPage()
  page.on('pageerror', e => { throw e })
  await page.setViewport({width:951,height:678,deviceScaleFactor: Number(process.argv[3] || 3)})
  await page.goto(pathToFileURL(path.join(here,'dashboard.html')).href)
  await page.evaluate(() => document.fonts.ready)
  const frames = process.argv[2] ? JSON.parse(readFileSync(process.argv[2],'utf8')) : {cover:0, half:0.5, open:1}
  for (const [id,p] of Object.entries(frames)) {
    const inner = id !== 'cover'
    await page.evaluate((a,b) => window.layout(a,b),p,inner)
    await page.screenshot({ optimizeForSpeed:true, path:path.join(dir,id+'.png'), clip:{x:0,y:0,width:inner?951:466,height:inner?669:678} })
  }
} finally {
  await browser.close()
}
