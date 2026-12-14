#!/usr/bin/env node
/**
 * 用模拟教务评价接口启动 Web 端（Vite dev），并用无头浏览器截取「一键评教」界面截图。
 * 产出（写入 poster/public/web-evaluation.png）
 */
import { spawn } from 'node:child_process'
import { existsSync, mkdirSync } from 'node:fs'
import { createRequire } from 'node:module'
import path from 'node:path'
import { setTimeout as sleep } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'

const here = path.dirname(fileURLToPath(import.meta.url))
const posterRoot = path.resolve(here, '..')
const repoRoot = path.resolve(posterRoot, '..')
const webRoot = path.join(repoRoot, 'web')
const outDir = path.join(posterRoot, 'public')
const PORT = Number(process.env.CAPTURE_EVAL_PORT || 5198)
const BASE_URL = `http://127.0.0.1:${PORT}`

const requireFromWeb = createRequire(path.join(webRoot, 'package.json'))
const { chromium } = requireFromWeb('playwright-core')

function resolveChromiumExecutable() {
  const candidates = [
    process.env.CAPTURE_BROWSER_PATH,
    chromium.executablePath(),
    'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
    'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
  ].filter(Boolean)
  return candidates.find((c) => existsSync(c))
}

async function waitForServer(url, timeoutMs = 60_000) {
  const deadline = Date.now() + timeoutMs
  while (Date.now() < deadline) {
    try {
      const res = await fetch(url)
      if (res.ok) return
    } catch {
      // wait
    }
    await sleep(300)
  }
  throw new Error(`Web dev server did not start within ${timeoutMs}ms`)
}

function stopProcess(child) {
  if (!child || child.killed) return
  if (process.platform === 'win32') {
    spawn('taskkill', ['/pid', String(child.pid), '/T', '/F'], { stdio: 'ignore' })
  } else {
    child.kill('SIGTERM')
  }
}

const TASK_LIST_HTML = `<!doctype html><html><head><meta charset="utf-8"><title>eva</title></head><body>
<table class="infolist_tab">
  <tr><th>教师</th><th>课程</th><th>状态</th><th>操作</th></tr>
  <tr><td>张伟</td><td>高等数学 A(上)</td><td>未评估</td><td><a href="/academic/eva/index/questionnaire.jsdo?task=1">进入评价</a></td></tr>
  <tr><td>刘洋</td><td>数据结构</td><td>未评估</td><td><a href="/academic/eva/index/questionnaire.jsdo?task=2">进入评价</a></td></tr>
  <tr><td>陈晨</td><td>计算机网络</td><td>未评估</td><td><a href="/academic/eva/index/questionnaire.jsdo?task=3">进入评价</a></td></tr>
  <tr><td>林老师</td><td>操作系统</td><td>已评估</td><td><a href="/academic/eva/stat/resultstat_user.jsdo?task=4">查看结果</a></td></tr>
  <tr><td>周敏</td><td>软件工程</td><td>已评估</td><td><a href="/academic/eva/stat/resultstat_user.jsdo?task=5">查看结果</a></td></tr>
</table>
</body></html>`

const QUESTIONNAIRE_HTML = `<!doctype html><html><head><meta charset="utf-8"><title>questionnaire</title></head><body>
<form method="post" action="/academic/eva/index/submit.jsdo" enctype="application/x-www-form-urlencoded">
  <input type="hidden" name="token" value="mock_token_200" />
  <table>
    <tr><td>1. 教学态度认真，备课充分，精神饱满</td><td>
      <input type="radio" name="q1" value="5" id="q1_5"><label for="q1_5">优秀</label>
      <input type="radio" name="q1" value="4" id="q1_4"><label for="q1_4">良好</label>
      <input type="radio" name="q1" value="3" id="q1_3"><label for="q1_3">中等</label>
    </td></tr>
    <tr><td>2. 教学内容充实，重点难点突出，条理清晰</td><td>
      <input type="radio" name="q2" value="5" id="q2_5"><label for="q2_5">优秀</label>
      <input type="radio" name="q2" value="4" id="q2_4"><label for="q2_4">良好</label>
      <input type="radio" name="q2" value="3" id="q2_3"><label for="q2_3">中等</label>
    </td></tr>
    <tr><td>3. 注重启发式教学，课堂互动良好</td><td>
      <input type="radio" name="q3" value="5" id="q3_5"><label for="q3_5">优秀</label>
      <input type="radio" name="q3" value="4" id="q3_4"><label for="q3_4">良好</label>
      <input type="radio" name="q3" value="3" id="q3_3"><label for="q3_3">中等</label>
    </td></tr>
    <tr><td>4. 课程总体评价与教学效果</td><td>
      <input type="radio" name="q4" value="5" id="q4_5"><label for="q4_5">优秀</label>
      <input type="radio" name="q4" value="4" id="q4_4"><label for="q4_4">良好</label>
      <input type="radio" name="q4" value="3" id="q4_3"><label for="q4_3">中等</label>
    </td></tr>
    <tr><td>对本课程教师教学的意见或建议</td><td><textarea name="comment" maxlength="200"></textarea></td></tr>
  </table>
</form>
</body></html>`

async function main() {
  mkdirSync(outDir, { recursive: true })
  const viteBin = path.join(webRoot, 'node_modules', 'vite', 'bin', 'vite.js')
  const server = spawn(process.execPath, [viteBin, '--port', String(PORT), '--strictPort', '--host', '127.0.0.1'], {
    cwd: webRoot,
    stdio: 'ignore',
    env: { ...process.env, BROWSER: 'none' }
  })

  let browser
  try {
    await waitForServer(BASE_URL)
    browser = await chromium.launch({ headless: true, executablePath: resolveChromiumExecutable() })
    const context = await browser.newContext({ viewport: { width: 1320, height: 860 }, deviceScaleFactor: 2 })

    await context.addInitScript(() => {
      localStorage.setItem('better_hrbust_has_session', 'true')
      localStorage.setItem('better_hrbust_last_login_at', String(Date.now()))
      localStorage.setItem('better_hrbust_theme', 'light')
      localStorage.setItem('better_hrbust_cached_profile', JSON.stringify({
        internalId: '2401234567',
        studentNumber: '2401234567',
        name: '林同学'
      }))
      localStorage.setItem('better_hrbust_cache_sync_meta', JSON.stringify({
        lastSyncDate: '2026-12-15',
        lastSyncAt: Date.now() - 300000,
        lastError: ''
      }))
      localStorage.setItem('better_hrbust_cache_current_courses', JSON.stringify([
        { courseName: '高等数学 A(上)', courseSeq: '01', credit: 5, teacher: '张伟' }
      ]))
      localStorage.setItem('better_hrbust_cache_timetable', JSON.stringify({ cells: [], unarranged: [] }))
      localStorage.setItem('better_hrbust_cache_timetable_base', JSON.stringify({ cells: [], unarranged: [] }))
      localStorage.setItem('better_hrbust_cache_scores', JSON.stringify([]))
      localStorage.setItem('better_hrbust_cache_exams', JSON.stringify([]))
      localStorage.setItem('better_hrbust_cache_notices', JSON.stringify([]))
      localStorage.setItem('better_hrbust_timetable_only_current_week', 'false')
    })

    const page = await context.newPage()
    page.on('console', (msg) => {
      if (msg.type() === 'error') console.warn('[web]', msg.text())
    })
    await page.route((url) => url.pathname.startsWith('/academic/'), async (route) => {
      const url = route.request().url()
      if (url.includes('questionnaire')) {
        return route.fulfill({ status: 200, contentType: 'text/html; charset=utf-8', body: QUESTIONNAIRE_HTML })
      }
      if (url.includes('eva/')) {
        return route.fulfill({ status: 200, contentType: 'text/html; charset=utf-8', body: TASK_LIST_HTML })
      }
      return route.fulfill({ status: 200, contentType: 'text/html; charset=utf-8', body: '<html><body></body></html>' })
    })

    await page.goto(BASE_URL, { waitUntil: 'networkidle' })
    await sleep(600)
    await page.getByRole('button', { name: '教学评价助手' }).click()
    await sleep(1000)

    const oneClickBtn = page.getByRole('button', { name: '一键评教' })
    if (await oneClickBtn.count()) {
      await oneClickBtn.first().click()
      await sleep(700)
    }

    const target = path.join(outDir, 'web-evaluation.png')
    await page.screenshot({ path: target })
    console.log(`Saved ${target}`)
  } finally {
    await browser?.close()
    stopProcess(server)
  }
}

main().catch((err) => {
  console.error(err)
  process.exitCode = 1
})
