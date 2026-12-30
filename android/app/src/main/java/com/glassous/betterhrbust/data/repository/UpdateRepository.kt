package com.glassous.betterhrbust.data.repository

import android.util.Log
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.model.GitHubRelease
import com.glassous.betterhrbust.core.model.UpdateState
import com.glassous.betterhrbust.core.util.MirrorReleaseParser
import com.glassous.betterhrbust.core.util.VersionComparator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * 版本更新检测仓库（数据源：自建版本中转优先，失败回退 GitHub Release）
 *
 * - 优先请求自建中转接口 `https://bthadmin.vodyanitsa.top/api/release/latest`，国内网络无需直连 GitHub API 即可查更新；
 *   中转失败、超时或响应无效时自动回退 `https://api.github.com/repos/Glassous/BetterHRBUST/releases/latest`；
 * - 发现新版本时下载入口指向 Android APK 附件直链（COS 优先、GitHub 兜底），仍跳浏览器下载，不做应用内下载安装；
 * - 仓库尚无任何 Release 时返回 404，属正常状态：按「暂无更新」处理，不报错；
 * - 版本比较走 [VersionComparator]（剥离 v / android-v 等前缀后按段数值比较）；
 * - 检测结果以 [UpdateState] 暴露，UI 侧只做展示与跳转。
 *
 * 节流：启动时的静默检测按天节流（见 [checkIfNeeded]），把请求量压到日均 ≤1 次。
 *
 * 使用独立的 OkHttpClient：不携带教务 Cookie / Referer，避免污染教务会话链路。
 */
class UpdateRepository(
    /** 当前应用版本（versionName，由 Application 从 PackageManager 读取） */
    val currentVersion: String,
    private val prefs: UserPreferencesManager,
    private val mirrorApiUrl: String = MIRROR_API,
    private val githubApiUrl: String = RELEASE_API,
    okHttpClient: OkHttpClient? = null
) {
    companion object {
        private const val TAG = "UpdateRepository"
        private const val RELEASE_API =
            "https://api.github.com/repos/Glassous/BetterHRBUST/releases/latest"
        const val MIRROR_API = "https://bthadmin.vodyanitsa.top/api/release/latest"
        const val RELEASES_PAGE = "https://github.com/Glassous/BetterHRBUST/releases"
        private const val USE_MOCK_UPDATE_FOR_TEST = false
    }

    private val client = okHttpClient ?: OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** 中转探测使用更短的超时，国内网络不通或中转故障时快速回退 GitHub。 */
    private val mirrorClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    private val _showGlobalPrompt = MutableStateFlow(false)
    val showGlobalPrompt: StateFlow<Boolean> = _showGlobalPrompt

    /** 检测互斥：并发触发时后到者直接返回，避免重复请求 */
    private val checkMutex = Mutex()

    /** 内部解析结果（UI 只消费 [UpdateState]） */
    private data class ReleasePayload(
        val version: String,
        val notes: String,
        val releaseUrl: String,
        val publishedDate: String,
        val stale: Boolean = false
    )

    fun dismissPrompt() {
        _showGlobalPrompt.value = false
    }

    suspend fun ignoreVersion(version: String) {
        prefs.setIgnoredUpdateVersion(version)
        _showGlobalPrompt.value = false
    }

    /**
     * 调试用：注入一条模拟新版本数据，便于测试全局更新弹窗与「忽略此版本」流程。
     * @param silent true 模拟启动静默检测（若已忽略 9.9.0 则不弹窗）；false 模拟手动触发（清除忽略并弹窗）
     */
    suspend fun triggerMockUpdate(silent: Boolean = false) {
        val isDebug = (com.glassous.betterhrbust.BetterHrbustApp.instance.applicationInfo.flags and
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!isDebug) return
        if (!silent) {
            prefs.setIgnoredUpdateVersion("")
        }
        val mockVersion = "9.9.0"
        _state.value = UpdateState.Available(
            currentVersion = currentVersion,
            latestVersion = mockVersion,
            notes = "### 模拟新版本 v$mockVersion\n\n- 全局版本更新弹窗提醒\n- 支持「忽略此版本」，手动检查更新后恢复提醒\n- 仅用于调试测试",
            releaseUrl = RELEASES_PAGE,
            publishedDate = "2026-12-04"
        )
        val ignored = prefs.preferencesFlow.firstOrNull()?.ignoredUpdateVersion.orEmpty()
        if (!silent || mockVersion != ignored) {
            _showGlobalPrompt.value = true
        }
    }

    /**
     * 启动时自动静默检测（不可关闭）；若发现未忽略的新版本则触发全局弹窗。
     */
    suspend fun checkIfNeeded() {
        check(silent = true)
    }

    /**
     * 执行一次更新检测
     * @param silent 静默检测（启动时）：无更新清除旧提示，失败保留此前状态；手动检测时取消忽略记录
     */
    suspend fun check(silent: Boolean = false) {
        if (!checkMutex.tryLock()) return
        val previousState = _state.value
        try {
            if (silent) {
                val lastCheck = prefs.preferencesFlow.firstOrNull()?.lastUpdateCheckAt ?: 0L
                if (isSameDay(lastCheck, System.currentTimeMillis())) return
            }
            if (!silent) {
                prefs.setIgnoredUpdateVersion("")
            }
            _state.value = UpdateState.Checking
            val release = fetchLatestRelease()
            if (release?.stale != true) prefs.setLastUpdateCheckAt(System.currentTimeMillis())

            when {
                release != null && VersionComparator.isNewer(release.version, currentVersion) -> {
                    _state.value = UpdateState.Available(
                        currentVersion = currentVersion,
                        latestVersion = release.version,
                        notes = release.notes,
                        releaseUrl = release.releaseUrl,
                        publishedDate = release.publishedDate
                    )
                    val ignored = prefs.preferencesFlow.firstOrNull()?.ignoredUpdateVersion.orEmpty()
                    _showGlobalPrompt.value = !silent || release.version != ignored
                }
                else -> {
                    _showGlobalPrompt.value = false
                    // 静默检测无更新：保持初始态，避免用户尚未主动查询就看到结果
                    _state.value = if (silent) UpdateState.Idle else UpdateState.UpToDate(currentVersion)
                }
            }
        } catch (e: CancellationException) {
            _state.value = previousState
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "更新检测失败", e)
            if (silent) {
                _state.value = previousState
            } else {
                _state.value = UpdateState.Error(describeError(e))
            }
        } finally {
            checkMutex.unlock()
        }
    }

    /** 优先请求自建中转接口，失败或超时回退 GitHub；仓库暂无 Release（404）时返回 null */
    private suspend fun fetchLatestRelease(): ReleasePayload? = withContext(Dispatchers.IO) {
        if (USE_MOCK_UPDATE_FOR_TEST) {
            return@withContext ReleasePayload(
                version = "9.9.0",
                notes = "### 模拟新版本 v9.9.0\n\n- 全局版本更新弹窗提醒\n- 支持「忽略此版本」，手动检查更新后恢复提醒\n- 仅用于调试测试",
                releaseUrl = RELEASES_PAGE,
                publishedDate = "2026-12-04"
            )
        }

        var staleMirror: ReleasePayload? = null
        if (mirrorApiUrl.isNotBlank()) {
            try {
                fetchFromMirror()?.let {
                    if (!it.stale) return@withContext it
                    staleMirror = it
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "中转接口不可用，回退 GitHub 直连", e)
            }
        }

        try {
            fetchFromGitHub()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            val cached = staleMirror ?: throw e
            if (VersionComparator.isNewer(cached.version, currentVersion)) {
                cached.copy(notes = "镜像缓存可能不是最新版本；当前无法连接 GitHub 核对。\n\n" + cached.notes)
            } else {
                throw IOException("镜像缓存已过期，暂无法核对最新版本", e)
            }
        }
    }

    private fun fetchFromMirror(): ReleasePayload? {
        val request = Request.Builder()
            .url(mirrorApiUrl)
            .header("Accept", "application/json")
            .header("User-Agent", "BetterHRBUST-Android/$currentVersion")
            .build()

        mirrorClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("中转接口返回 ${response.code}")
            val parsed = MirrorReleaseParser.parseMirror(response.body?.string().orEmpty(), RELEASES_PAGE)
                ?: throw IOException("中转接口响应缺少有效版本数据")
            return ReleasePayload(
                version = parsed.version,
                notes = parsed.notes,
                releaseUrl = parsed.downloadUrl,
                publishedDate = parsed.publishedDate,
                stale = parsed.stale
            )
        }
    }

    private fun fetchFromGitHub(): ReleasePayload? {
        val request = Request.Builder()
            .url(githubApiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "BetterHRBUST-Android/$currentVersion")
            .build()

        client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (response.code == 403 || response.code == 429) {
                throw IOException("请求过于频繁，请稍后再试")
            }
            if (!response.isSuccessful) {
                throw IOException("GitHub API 返回 ${response.code}")
            }

            val payload = response.body?.string().orEmpty()
            if (payload.isBlank()) throw IOException("GitHub API 返回空版本信息")

            val release = json.decodeFromString<GitHubRelease>(payload)
            val parsed = MirrorReleaseParser.fromGitHub(release, RELEASES_PAGE)
                ?: throw IOException("GitHub API 未返回有效版本信息")
            return ReleasePayload(
                version = parsed.version,
                notes = parsed.notes,
                releaseUrl = parsed.downloadUrl,
                publishedDate = parsed.publishedDate
            )
        }
    }

    private fun describeError(e: Exception): String {
        val raw = e.message.orEmpty()
        return when {
            raw.startsWith("请求过于频繁") || raw.startsWith("GitHub API") || raw.startsWith("镜像缓存") -> raw
            e is IOException -> "网络连接失败，请检查网络后重试"
            else -> "检查更新失败，请稍后重试"
        }
    }

    private fun isSameDay(a: Long, b: Long): Boolean {
        if (a <= 0L || a > b) return false
        val zone = ZoneId.systemDefault()
        val dayA = Instant.ofEpochMilli(a).atZone(zone).toLocalDate()
        val dayB = Instant.ofEpochMilli(b).atZone(zone).toLocalDate()
        return dayA == dayB
    }
}
