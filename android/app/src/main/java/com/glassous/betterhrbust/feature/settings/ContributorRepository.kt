package com.glassous.betterhrbust.feature.settings

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** GitHub 公共 API 网络客户端（超时 10 秒，不改动教务会话客户端）。 */
internal object ContributorNetwork {
    const val API_URL = "https://api.github.com/repos/Glassous/BetterHRBUST/contributors"
    private const val USER_AGENT = "BetterHRBUST/2.0"

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    fun fetchPage(page: Int): List<Contributor> {
        val url = "$API_URL?per_page=${ContributorLogic.PER_PAGE}&page=$page"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("Cache-Control", "no-store")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 403 || response.code == 429) {
                throw IOException("GitHub 请求被限流，请稍后再试")
            }
            if (!response.isSuccessful) {
                throw IOException("GitHub API 返回 ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            return ContributorLogic.parsePage(body)
        }
    }

    /** 下载头像字节（失败返回 null，由 UI 回退默认头像）。 */
    fun fetchBytes(url: String): ByteArray? {
        if (url.isBlank()) return null
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body ?: return null
                if (body.contentLength() > MAX_IMAGE_BYTES) return null
                body.bytes().takeIf { it.size <= MAX_IMAGE_BYTES }
            }
        }.getOrNull()
    }

    private const val MAX_IMAGE_BYTES = 2 * 1024 * 1024
}

internal class ContributorRepository(
    private val context: Context,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val cacheFile: File
        get() = File(context.filesDir, "contributors-cache.json")

    suspend fun load(): ContributorLoadResult = withContext(Dispatchers.IO) {
        ContributorLogic.load(
            now = now(),
            readCache = {
                runCatching { cacheFile.takeIf { it.exists() }?.readText() }.getOrNull()
            },
            writeCache = { payload ->
                val target = cacheFile
                val tmp = File(target.parentFile, "${target.name}.tmp")
                tmp.writeText(payload)
                if (!tmp.renameTo(target)) {
                    target.writeText(payload)
                    tmp.delete()
                }
            },
            fetch = { ContributorLogic.fetchAll { page -> ContributorNetwork.fetchPage(page) } }
        )
    }
}
