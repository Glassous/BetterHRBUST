package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.GitHubRelease
import com.glassous.betterhrbust.core.model.MirrorReleaseEnvelope
import kotlinx.serialization.json.Json
import java.net.URI

/** 更新检测解析后的纯数据载荷（与 UpdateRepository 内部结构一一对应，便于纯 JVM 单测）。 */
data class ParsedReleasePayload(
    val version: String,
    val notes: String,
    /** 浏览器下载目标：优先 Android APK 直链（COS 优先 / GitHub 兜底），无附件时回退 Release 页 */
    val downloadUrl: String,
    val publishedDate: String,
    val stale: Boolean = false
)

/**
 * 解析自建版本中转接口与 GitHub Release 响应的纯函数工具：
 * 不依赖 Android 框架类，便于本地 JVM 单元测试覆盖回退与直链选择规则。
 */
object MirrorReleaseParser {
    private val json = Json { ignoreUnknownKeys = true }

    private fun safeHttpsUrl(value: String?): String? {
        val text = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        return text.takeIf {
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() && uri.userInfo == null
        }
    }

    private fun expectedApk(name: String, version: String): Boolean =
        name.equals("BetterHRBUST-$version-android.apk", ignoreCase = true)

    private fun releasePage(url: String, fallback: String): String =
        safeHttpsUrl(url) ?: safeHttpsUrl(fallback) ?: "https://github.com/Glassous/BetterHRBUST/releases"

    /** 解析中转接口响应；code != 0、缺少 data 或版本号无法解析时返回 null（调用方据此回退 GitHub）。 */
    fun parseMirror(body: String, fallbackReleasePage: String): ParsedReleasePayload? {
        if (body.isBlank()) return null
        val envelope = runCatching {
            json.decodeFromString(MirrorReleaseEnvelope.serializer(), body)
        }.getOrNull() ?: return null
        val data = envelope.data ?: return null
        if (envelope.code != 0) return null

        val version = VersionComparator.normalize(data.version.ifBlank { data.tagName })
        if (version.isEmpty()) return null

        val apkUrl = data.assets.asSequence()
            .filter { expectedApk(it.name, version) }
            .mapNotNull { safeHttpsUrl(it.downloadUrl) ?: safeHttpsUrl(it.githubUrl) }
            .firstOrNull()

        return ParsedReleasePayload(
            version = version,
            notes = data.notes.trim(),
            downloadUrl = apkUrl ?: releasePage(data.releaseUrl, fallbackReleasePage),
            publishedDate = data.publishedAt.take(10),
            stale = data.stale
        )
    }

    /** 从 GitHub Release 响应提取载荷与 Android 附件直链（无匹配附件时回退 Release 页面）。 */
    fun fromGitHub(release: GitHubRelease, fallbackReleasePage: String): ParsedReleasePayload? {
        if (release.draft || release.prerelease) return null
        val version = VersionComparator.normalize(release.tagName.ifBlank { release.name })
        if (version.isEmpty()) return null

        val apkUrl = release.assets.asSequence()
            .filter { expectedApk(it.name, version) }
            .mapNotNull { safeHttpsUrl(it.browserDownloadUrl) }
            .firstOrNull()

        return ParsedReleasePayload(
            version = version,
            notes = release.body.trim(),
            downloadUrl = apkUrl ?: releasePage(release.htmlUrl, fallbackReleasePage),
            publishedDate = release.publishedAt.take(10)
        )
    }
}
