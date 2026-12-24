import { GITHUB_RELEASE_API, MIRROR_RELEASE_API } from './links.js'

// 把中转接口返回的 data 归一化为 GitHub Release 结构，复用页面既有的附件名 pattern 匹配逻辑。
// 附件 browser_download_url 直接使用服务端给定的 downloadUrl（COS 已转存为 COS 直链，未转存自动是 GitHub 直链）。
function normalizeMirrorData(data) {
  if (!data || typeof data !== 'object') return null
  const tagName = String(data.tagName || '').trim()
  const version = String(data.version || '').trim()
  if (!tagName || !version || !Array.isArray(data.assets)) return null

  const assets = data.assets
    .filter((item) => item && item.name && (item.downloadUrl || item.githubUrl))
    .map((item) => ({
      name: item.name,
      size: item.size || 0,
      digest: item.digest || '',
      browser_download_url: item.downloadUrl || item.githubUrl,
      mirrored: Boolean(item.mirrored)
    }))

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
 * 失败自动回退 GitHub API（8s 超时）；两者都失败时返回 null，页面继续使用兜底链接。
 */
export async function fetchLatestReleaseInfo() {
  try {
    const payload = await fetchJson(MIRROR_RELEASE_API, 5000)
    if (payload && payload.code === 0) {
      const normalized = normalizeMirrorData(payload.data)
      if (normalized) return { release: normalized, source: 'mirror' }
    }
  } catch {
    // 中转接口不可用时静默回退 GitHub
  }

  try {
    const githubRelease = await fetchJson(GITHUB_RELEASE_API, 8000)
    if (githubRelease && typeof githubRelease.tag_name === 'string' && Array.isArray(githubRelease.assets)) {
      return { release: githubRelease, source: 'github' }
    }
  } catch {
    // GitHub API 也不可用：不抛异常、不阻塞页面渲染
  }
  return null
}
