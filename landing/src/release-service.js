import { GITHUB_RELEASE_API, MIRROR_RELEASE_API, RELEASES } from './links.js'

// 把中转接口返回的 data 归一化为 GitHub Release 结构，复用页面既有的附件名 pattern 匹配逻辑。
// 附件可能来自镜像的统计跳转地址或 GitHub 直链，以服务端给定的 HTTPS URL 为准。
function normalizeMirrorData(data) {
  if (!data || typeof data !== 'object') return null
  const tagName = String(data.tagName || '').trim()
  const version = String(data.version || '').trim()
  if (!tagName || !version || !Array.isArray(data.assets)) return null

  const assets = data.assets
    .filter((item) => item && typeof item.name === 'string')
    .map((item) => ({
      name: item.name,
      size: item.size || 0,
      digest: item.digest || '',
      browser_download_url: safeHttpsUrl(item.downloadUrl) || safeHttpsUrl(item.githubUrl),
      mirrored: Boolean(item.mirrored)
    }))
    .filter((item) => item.browser_download_url)

  return {
    tag_name: tagName,
    name: data.name || tagName,
    body: data.notes || '',
    html_url: data.releaseUrl || '',
    published_at: data.publishedAt || '',
    stale: Boolean(data.stale),
    assets
  }
}

// 附件地址可能指向配置的国内镜像域名，不能简单限制为 github.com；
// 但绝不把任意协议（javascript:、data:、http: 等）当作下载链接。
function safeHttpsUrl(value) {
  if (typeof value !== 'string') return ''
  try {
    const url = new URL(value)
    if (url.protocol === 'https:' && !url.username && !url.password) return value
  } catch {}
  return ''
}

// 不猜测不存在的安装包：只使用版本接口实际报告的附件。
export function releaseAsset(release, pattern) {
  if (!Array.isArray(release?.assets) || !pattern) return null
  return release.assets.find((item) =>
    typeof item?.name === 'string' && pattern.test(item.name) &&
    safeHttpsUrl(item.browser_download_url)
  ) || null
}

export function releasePageUrl(release) {
  const tag = typeof release?.tag_name === 'string' && release.tag_name.trim()
  return tag ? `${RELEASES}/tag/${encodeURIComponent(tag)}` : `${RELEASES}/latest`
}

export function releaseStatus(release, source, t) {
  if (!release) {
    if (source === 'loading') {
      return t ? t('releaseStatus.loading') : '正在核对版本信息…'
    }
    return t ? t('releaseStatus.unavailable') : '未能获取版本信息，请在 GitHub 最新发布页核对附件'
  }
  if (release.stale) {
    return t
      ? t('releaseStatus.stale', { tag: release.tag_name })
      : `${release.tag_name} · 镜像缓存，可能不是最新版本`
  }
  if (source === 'mirror') {
    return t
      ? t('releaseStatus.mirror', { tag: release.tag_name })
      : `${release.tag_name} · 版本信息来自国内分发接口，源站为 GitHub Release`
  }
  return t
    ? t('releaseStatus.github', { tag: release.tag_name })
    : `${release.tag_name} · 版本信息来自 GitHub Release`
}

async function fetchJson(url, timeoutMs) {
  const response = await fetch(url, {
    headers: { Accept: 'application/json' },
    signal: AbortSignal.timeout(timeoutMs)
  })
  if (!response.ok) throw new Error(`HTTP ${response.status}`)
  return response.json()
}

/**
 * 获取最新 Release：优先自建中转接口（5s 超时，返回 COS/GitHub 最优直链），
 * 镜像缓存过期时优先查询 GitHub API（8s 超时）；GitHub 不可达才保留 stale
 * 缓存并由页面明确标记。两者均无可用版本则返回 null。
 */
export async function fetchLatestReleaseInfo() {
  let staleMirror = null
  try {
    const payload = await fetchJson(MIRROR_RELEASE_API, 5000)
    if (payload && payload.code === 0) {
      const normalized = normalizeMirrorData(payload.data)
      if (normalized) {
        if (!normalized.stale) return { release: normalized, source: 'mirror' }
        staleMirror = { release: normalized, source: 'mirror' }
      }
    }
  } catch {
    // 中转接口不可用时静默回退 GitHub
  }

  try {
    const githubRelease = await fetchJson(GITHUB_RELEASE_API, 8000)
    if (githubRelease && typeof githubRelease.tag_name === 'string' && githubRelease.tag_name.trim() && Array.isArray(githubRelease.assets)) {
      return { release: githubRelease, source: 'github' }
    }
  } catch {
    // GitHub API 也不可用：不抛异常、不阻塞页面渲染
  }
  return staleMirror
}
