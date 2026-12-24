package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.model.GitHubAsset
import com.glassous.betterhrbust.core.model.GitHubRelease
import com.glassous.betterhrbust.core.util.MirrorReleaseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MirrorReleaseParserTest {
    private val fallbackPage = "https://github.com/Glassous/BetterHRBUST/releases"

    @Test
    fun `中转响应优先返回 COS APK 直链`() {
        val body = """
            {
              "code": 0,
              "message": "ok",
              "data": {
                "tagName": "v2.2.0",
                "version": "2.2.0",
                "name": "BetterHRBUST v2.2.0",
                "notes": "更新说明正文",
                "releaseUrl": "https://github.com/Glassous/BetterHRBUST/releases/tag/v2.2.0",
                "publishedAt": "2026-12-24T08:00:00Z",
                "assets": [
                  {
                    "name": "BetterHRBUST-2.2.0-windows-setup.exe",
                    "size": 1000,
                    "downloadUrl": "https://cos.example.com/releases/v2.2.0/win.exe",
                    "mirrored": true
                  },
                  {
                    "name": "BetterHRBUST-2.2.0-android.apk",
                    "size": 2000,
                    "downloadUrl": "https://cos.example.com/releases/v2.2.0/BetterHRBUST-2.2.0-android.apk",
                    "mirrored": true
                  }
                ]
              }
            }
        """.trimIndent()

        val parsed = MirrorReleaseParser.parseMirror(body, fallbackPage)
        requireNotNull(parsed)
        assertEquals("2.2.0", parsed.version)
        assertEquals("更新说明正文", parsed.notes)
        assertEquals("https://cos.example.com/releases/v2.2.0/BetterHRBUST-2.2.0-android.apk", parsed.downloadUrl)
        assertEquals("2026-12-24", parsed.publishedDate)
    }

    @Test
    fun `未转存附件回退 GitHub 附件直链且无 APK 时回退 Release 页`() {
        val githubAssetFallback = """
            {
              "code": 0,
              "data": {
                "tagName": "v2.3.0",
                "version": "2.3.0",
                "notes": "notes",
                "releaseUrl": "https://github.com/Glassous/BetterHRBUST/releases/tag/v2.3.0",
                "assets": [
                  {
                    "name": "BetterHRBUST-2.3.0-android.apk",
                    "downloadUrl": "https://github.com/Glassous/BetterHRBUST/releases/download/v2.3.0/BetterHRBUST-2.3.0-android.apk",
                    "mirrored": false
                  }
                ]
              }
            }
        """.trimIndent()
        assertEquals(
            "https://github.com/Glassous/BetterHRBUST/releases/download/v2.3.0/BetterHRBUST-2.3.0-android.apk",
            MirrorReleaseParser.parseMirror(githubAssetFallback, fallbackPage)?.downloadUrl
        )

        val noAssets = """
            {
              "code": 0,
              "data": {
                "tagName": "desktop-v2.3.1",
                "version": "2.3.1",
                "releaseUrl": "https://github.com/Glassous/BetterHRBUST/releases/tag/v2.3.1",
                "assets": []
              }
            }
        """.trimIndent()
        val parsedNoAssets = MirrorReleaseParser.parseMirror(noAssets, fallbackPage)
        requireNotNull(parsedNoAssets)
        assertEquals("2.3.1", parsedNoAssets.version)
        assertEquals("https://github.com/Glassous/BetterHRBUST/releases/tag/v2.3.1", parsedNoAssets.downloadUrl)
    }

    @Test
    fun `中转异常响应返回 null 触发调用方回退 GitHub`() {
        assertNull(MirrorReleaseParser.parseMirror("", fallbackPage))
        assertNull(MirrorReleaseParser.parseMirror("not-json", fallbackPage))
        assertNull(MirrorReleaseParser.parseMirror("""{"code":3001,"message":"暂无版本"}""", fallbackPage))
        assertNull(MirrorReleaseParser.parseMirror("""{"code":0,"data":null}""", fallbackPage))
        assertNull(
            MirrorReleaseParser.parseMirror(
                """{"code":0,"data":{"tagName":"nightly","version":"nightly"}}""",
                fallbackPage
            )
        )
    }

    @Test
    fun `GitHub 直连解析 APK 直链并过滤草稿预发布`() {
        val rel = GitHubRelease(
            tagName = "v2.4.0",
            body = "body",
            htmlUrl = "https://github.com/Glassous/BetterHRBUST/releases/tag/v2.4.0",
            publishedAt = "2026-12-24T10:00:00Z",
            assets = listOf(
                GitHubAsset("BetterHRBUST-2.4.0-android.apk", "https://github.com/a.apk"),
                GitHubAsset("BetterHRBUST-2.4.0-windows-setup.exe", "https://github.com/w.exe")
            )
        )
        val parsed = MirrorReleaseParser.fromGitHub(rel, fallbackPage)
        requireNotNull(parsed)
        assertEquals("https://github.com/a.apk", parsed.downloadUrl)
        assertEquals("2026-12-24", parsed.publishedDate)

        assertNull(MirrorReleaseParser.fromGitHub(rel.copy(draft = true), fallbackPage))
        assertNull(MirrorReleaseParser.fromGitHub(rel.copy(prerelease = true), fallbackPage))
    }
}
