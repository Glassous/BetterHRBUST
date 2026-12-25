// 全站统一的真实跳转地址（来自仓库 README）。
// 注意：以下导出常量是「兜底链接」——当版本中转接口与 GitHub API 同时不可用时使用。
// 兜底链接指向真实存在的 tag 下的精确附件地址，不再使用 releases/latest/download/<带旧版本号文件名>
// （那种写法在发布新版本、附件文件名变化后必然 404）。
export const GITHUB_REPO = 'https://github.com/Glassous/BetterHRBUST'
export const RELEASES = `${GITHUB_REPO}/releases`

export const MIRROR_RELEASE_API = 'https://bthadmin.vodyanitsa.top/api/release/latest'
export const GITHUB_RELEASE_API = 'https://api.github.com/repos/Glassous/BetterHRBUST/releases/latest'

export const FALLBACK_RELEASE_TAG = 'v2.2.0'
export const FALLBACK_RELEASE_VERSION = '2.2.0'

export function buildReleaseAssetUrl(tag, assetName) {
  return `${RELEASES}/download/${encodeURIComponent(tag)}/${encodeURIComponent(assetName)}`
}

function fallbackAsset(suffix) {
  return buildReleaseAssetUrl(
    FALLBACK_RELEASE_TAG,
    `BetterHRBUST-${FALLBACK_RELEASE_VERSION}-${suffix}`
  )
}

// 桌面端全平台整合包：解压后同时得到 Linux（deb / rpm）与 Windows（安装版 / 免安装版）
export const DESKTOP_ALL = fallbackAsset('desktop-all.zip')
export const WINDOWS_SETUP = fallbackAsset('windows-setup.exe')
export const WINDOWS_PORTABLE = fallbackAsset('windows-portable.zip')
export const WINDOWS_ARM64_SETUP = fallbackAsset('windows-arm64-setup.exe')
export const WINDOWS_ARM64_PORTABLE = fallbackAsset('windows-arm64-portable.zip')
export const LINUX_DEB = fallbackAsset('linux-amd64.deb')
export const LINUX_RPM = fallbackAsset('linux-x86_64.rpm')
export const LINUX_ARM64_DEB = fallbackAsset('linux-arm64.deb')
export const LINUX_ARM64_RPM = fallbackAsset('linux-aarch64.rpm')
export const MACOS_PKG = fallbackAsset('macos-arm64.pkg')
export const MACOS_DMG = fallbackAsset('macos-arm64.dmg')
export const MACOS_APP_ZIP = fallbackAsset('macos-arm64.app.zip')
export const ANDROID_APK = fallbackAsset('android.apk')
export const IOS_IPA = fallbackAsset('ios-unsigned.ipa')
export const FALLBACK_RELEASE_PAGE = `${RELEASES}/tag/${FALLBACK_RELEASE_TAG}`
export const IOS_DOCS_HASH = '#/docs/ios'

export const USERSCRIPT =
  'https://raw.githubusercontent.com/Glassous/BetterHRBUST/dist/better-hrbust.user.js'

// 六端品牌图标（顺序与「随处可用」卡片一致），供 Hero「查看全部版本」按钮的堆叠图标使用
export const PLATFORM_LOGOS = [
  '/Tampermonkey_logo.svg',
  '/Windows_logo.svg',
  '/Android_logo.svg',
  '/Linux_logo.svg',
  '/Apple_logo.svg',
  '/App_Store_logo.svg'
]
