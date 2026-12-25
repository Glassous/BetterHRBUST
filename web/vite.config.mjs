import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import tailwindcss from '@tailwindcss/vite'
import path from 'node:path'
import { createATrustMiddleware } from './scripts/atrust-middleware.mjs'

// 教务在线地址（开发 / 自托管代理目标）：默认官方，可用 BETTER_HRBUST_ACADEMIC 覆盖。
// 支持粘贴完整主页链接或裸域名，这里统一归一化为 origin。
const OFFICIAL_ACADEMIC_ORIGIN = 'http://jwzx.hrbust.edu.cn'

function resolveAcademicOrigin(raw) {
  const text = String(raw || '').trim()
  if (!text) return OFFICIAL_ACADEMIC_ORIGIN
  try {
    const withScheme = /^[a-z][a-z0-9+.-]*:\/\//i.test(text) ? text : `http://${text}`
    const url = new URL(withScheme)
    if (!['http:', 'https:'].includes(url.protocol)) throw new Error('仅支持 http/https')
    return url.origin
  } catch (err) {
    console.warn(`[vite] BETTER_HRBUST_ACADEMIC 无法解析（${text}）：${err.message}，已回退官方教务地址`)
    return OFFICIAL_ACADEMIC_ORIGIN
  }
}

const academicOrigin = resolveAcademicOrigin(process.env.BETTER_HRBUST_ACADEMIC)
const academicAuthority = new URL(academicOrigin).host

// 前端在运行时切换教务地址时附带的提示头（设置页保存自定义地址后开始发送）
const ACADEMIC_BASE_HEADER = 'x-betterhrbust-academic-base'

function escapeRegExp(text) {
  return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

// 与 Rust 侧 rewrite_location 等价：把指向上游的 302 绝对地址收敛回本地相对路径
function academicLocationPattern(authority) {
  return new RegExp(`^https?:\\/\\/${escapeRegExp(authority)}\\/academic\\/?`, 'i')
}

// configure 时捕获代理实例，供运行时按请求改写上游（换地址无需重启 dev server）
let academicProxyServer = null
let homepageProxyServer = null

const academicProxy = {
  target: academicOrigin,
  changeOrigin: true,
  autoRewrite: true,
  cookieDomainRewrite: '',
  headers: {
    Host: academicAuthority,
    Referer: `${academicOrigin}/academic/`
  },
  configure: (proxy, _options) => {
    academicProxyServer = proxy
    proxy.on('proxyRes', (proxyRes, req, res) => {
      const location = proxyRes.headers['location'];
      if (location) {
        // 关键：教务系统 302 跳转会带上完整域名 http://jwzx.hrbust.edu.cn/academic/...
        // 现代浏览器会触发 HTTPS 自动升级或跨域拦截，由于教务系统未开启 443 HTTPS 端口会导致 ERR_CONNECTION_CLOSED
        // 此处将重定向地址统一重写为本地相对路径 /academic/...（自定义上游同样适用）
        const authority = req.__academicAuthority || academicAuthority
        proxyRes.headers['location'] = location.replace(academicLocationPattern(authority), '/academic/');
      }
    });
  }
};

// 教务处门户反代：与 academicProxy 同源同规则，但 302 只收敛 /homepage 路径。
// 门户是公开站，不需要会话；保留 Cookie 处理是为了登录表单 302 回 academic 时不受影响。
const homepageLocationPattern = (authority) =>
  new RegExp(`^https?:\\/\\/${escapeRegExp(authority)}\\/homepage\\/?`, 'i')

const homepageProxy = {
  target: academicOrigin,
  changeOrigin: true,
  autoRewrite: true,
  cookieDomainRewrite: '',
  headers: {
    Host: academicAuthority,
    Referer: `${academicOrigin}/homepage/`
  },
  configure: (proxy, _options) => {
    homepageProxyServer = proxy
    proxy.on('proxyRes', (proxyRes, req) => {
      const location = proxyRes.headers['location']
      if (!location) return
      const authority = req.__academicAuthority || academicAuthority
      proxyRes.headers['location'] = location.replace(homepageLocationPattern(authority), '/homepage/')
    })
  }
}

// 允许运行时切换的教务上游白名单（防止任意内网/外部目标 SSRF）
const ALLOWED_ACADEMIC_ORIGINS = new Set([
  OFFICIAL_ACADEMIC_ORIGIN,
  'http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080',
  academicOrigin
])

function parseAllowedAcademicOrigin(raw) {
  const text = String(raw || '').trim()
  if (!text) return null
  try {
    const withScheme = /^[a-z][a-z0-9+.-]*:\/\//i.test(text) ? text : `http://${text}`
    const url = new URL(withScheme)
    if (!['http:', 'https:'].includes(url.protocol)) return null
    if (url.username || url.password) return null
    if (!ALLOWED_ACADEMIC_ORIGINS.has(url.origin)) return null
    return url.origin
  } catch {
    return null
  }
}

const PROXY_PATH_RE = /^\/(?:academic|homepage)(?:\/|$|\?)/
const HOMEPAGE_PATH_RE = /^\/homepage(?:\/|$|\?)/

/**
 * 运行时上游中间件：网页版在设置页换教务地址（或启用校外 aTrust）后，前端会给
 * `/academic` 与 `/homepage` 请求带上 `x-betterhrbust-academic-base`，这里按请求转发：
 *   - `/__atrust/*` 以及指向 aTrust 泛域名的请求交给 atrustMiddleware（带独立 CookieJar 与续签）；
 *   - 其他白名单内的教务地址交给同源代理实例，Cookie 与 302 均收敛在本地，无需重启 dev server。
 */
function academicRuntimeProxy() {
  const atrust = createATrustMiddleware()
  const handle = (req, res, next) => {
    const raw = req.headers[ACADEMIC_BASE_HEADER]
    const url = req.url || ''
    if (!raw || !PROXY_PATH_RE.test(url)) {
      return next()
    }
    const origin = parseAllowedAcademicOrigin(raw)
    if (!origin) {
      res.statusCode = 403
      res.setHeader('Content-Type', 'application/json; charset=utf-8')
      res.end(JSON.stringify({ error: '仅允许代理官方教务在线或哈理工 aTrust 网关地址' }))
      return
    }
    const isHomepage = HOMEPAGE_PATH_RE.test(url)
    const proxy = isHomepage ? homepageProxyServer : academicProxyServer
    if (!proxy) return next()
    const authority = new URL(origin).host
    req.__academicAuthority = authority
    proxy.web(req, res, {
      target: origin,
      changeOrigin: true,
      autoRewrite: true,
      cookieDomainRewrite: '',
      headers: {
        Host: authority,
        Referer: `${origin}${isHomepage ? '/homepage/' : '/academic/'}`
      }
    })
  }
  return {
    name: 'betterhrbust-academic-runtime-proxy',
    configureServer(server) {
      server.middlewares.use(atrust)
      server.middlewares.use(handle)
    },
    configurePreviewServer(server) {
      server.middlewares.use(atrust)
      server.middlewares.use(handle)
    }
  }
}

export default defineConfig({
  plugins: [vue(), tailwindcss(), academicRuntimeProxy()],
  resolve: {
    alias: {
      '@': path.resolve(process.cwd(), './src')
    }
  },
  server: {
    port: 5173,
    proxy: {
      // 注意顺序：'/api/probe'（探测工具）必须位于 '/api' 之前，前缀更具体者优先匹配
      '/api/probe': {
        target: 'http://127.0.0.1:7788',
        changeOrigin: true,
        rewrite: (p) => p.replace(/^\/api\/probe/, '')
      },
      // BetterHRBUST 服务端（Go + Gin）：意见反馈与管理端接口
      '/api': {
        target: process.env.BETTER_HRBUST_API || 'http://127.0.0.1:9191',
        changeOrigin: true
      },
      '/academic': academicProxy,
      '/homepage': homepageProxy
    }
  },
  preview: {
    port: 5173,
    proxy: {
      '/api': {
        target: process.env.BETTER_HRBUST_API || 'http://127.0.0.1:9191',
        changeOrigin: true
      },
      '/academic': academicProxy,
      '/homepage': homepageProxy
    }
  }
})
