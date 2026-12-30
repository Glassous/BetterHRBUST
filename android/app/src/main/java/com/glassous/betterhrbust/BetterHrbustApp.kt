package com.glassous.betterhrbust

import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import com.glassous.betterhrbust.core.database.AppDatabase
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.network.SessionCookieJar
import java.io.File
import com.glassous.betterhrbust.data.repository.AcademicRepository
import com.glassous.betterhrbust.data.repository.AuthRepository
import com.glassous.betterhrbust.data.repository.FeedbackRepository
import com.glassous.betterhrbust.data.repository.PortalRepository
import com.glassous.betterhrbust.data.repository.TeachingProcessRepository
import com.glassous.betterhrbust.data.repository.UpdateRepository
import com.glassous.betterhrbust.data.sync.AcademicSyncManager

/** 触发小部件刷新的本地偏好键：身份 + 封面 / 莫奈 / 小部件样式模式。 */
private data class WidgetPrefsKey(
    val studentId: String,
    val username: String,
    val year: String,
    val term: String,
    val coverFile: String?,
    val coverSeed: Int?,
    val monetEnabled: Boolean,
    val widgetStyleMode: String
)

class BetterHrbustApp : Application() {
    private val widgetScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)


    lateinit var database: AppDatabase
        private set

    lateinit var preferencesManager: UserPreferencesManager
        private set

    lateinit var atrustCookieJar: com.glassous.betterhrbust.core.network.ATrustCookieJar
        private set

    lateinit var atrustClient: com.glassous.betterhrbust.core.network.ATrustClient
        private set

    lateinit var httpClient: AcademicHttpClient
        private set

    lateinit var authRepository: AuthRepository
        private set

    lateinit var academicRepository: AcademicRepository
        private set

    lateinit var syncManager: AcademicSyncManager
        private set

    lateinit var updateRepository: UpdateRepository
        private set

    lateinit var feedbackRepository: FeedbackRepository
        private set

    lateinit var teachingProcessRepository: TeachingProcessRepository
        private set

    lateinit var portalRepository: PortalRepository
        private set

    lateinit var oauthManager: com.glassous.betterhrbust.core.oauth.OAuthManager
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        if (com.glassous.betterhrbust.core.notify.isDebuggable(this)) {
            com.glassous.betterhrbust.core.util.DebugScheduleMock.init(this)
            com.glassous.betterhrbust.core.util.DebugFestivalMock.init(this)
            com.glassous.betterhrbust.core.util.DebugWinterSnowMock.init(this)
        }
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
            override fun onActivityStarted(activity: android.app.Activity) {
                com.glassous.betterhrbust.core.util.AppIconManager.onActivityStarted()
            }
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivityStopped(activity: android.app.Activity) {
                com.glassous.betterhrbust.core.util.AppIconManager.onActivityStopped(this@BetterHrbustApp)
            }
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })

        database = AppDatabase.getInstance(this)
        preferencesManager = UserPreferencesManager(this)
        atrustCookieJar = com.glassous.betterhrbust.core.network.ATrustCookieJar(
            storageFile = File(filesDir, "datastore/atrust_cookies.json")
        )
        atrustClient = com.glassous.betterhrbust.core.network.ATrustClient(cookieJar = atrustCookieJar)
        httpClient = AcademicHttpClient(
            cookieJar = SessionCookieJar(storageFile = File(filesDir, "datastore/session_cookies.json")),
            atrustCookieJar = atrustCookieJar
        )
        authRepository = AuthRepository(httpClient, preferencesManager, database)
        httpClient.onConnectionChanged = authRepository::onAcademicConnectionChanged
        httpClient.onSessionExpired = {
            authRepository.markSessionExpired(true)
        }
        httpClient.onVpnExpired = {
            atrustClient.markDisconnected("校外 aTrust 会话已过期，请重新连接")
        }
        academicRepository = AcademicRepository(httpClient, database, preferencesManager)
        portalRepository = PortalRepository(httpClient)
        syncManager = AcademicSyncManager(academicRepository, preferencesManager, authRepository)
        authRepository.onLoginCommitted = { syncManager.startAfterLogin(it) }

        // 保持网络客户端根地址与用户持久化接入模式同步（校园网直连 / 校外 aTrust / 自定义地址）
        widgetScope.launch {
            preferencesManager.preferencesFlow
                .map { it.academicBaseUrl }
                .distinctUntilChanged()
                .collect { baseUrl ->
                    val previous = httpClient.currentBaseUrl()
                    httpClient.setBaseUrl(baseUrl)
                    if (previous != httpClient.currentBaseUrl()) {
                        portalRepository.clearCache()
                    }
                }
        }
<<<<<<< HEAD
        // 冷启动核验：失效的 aTrust 会话提示重新连接。保留用户选择的校外接入方式；
        // 不应在校外静默切到无法访问的校园网直连。
=======
        // 冷启动只核验用户选择的接入方式；通道暂时不可用不删除配置或门户认证。
>>>>>>> pr-merge-163
        widgetScope.launch(Dispatchers.IO) {
            val initialPrefs = preferencesManager.preferencesFlow.first()
            httpClient.setBaseUrl(initialPrefs.academicBaseUrl)
            if (initialPrefs.connectionMode == "atrust") {
                atrustCookieJar.awaitLoaded()
<<<<<<< HEAD
                val startEpoch = atrustClient.disconnectEpoch()
                if (!atrustCookieJar.hasWebProxyToken()) {
                    if (atrustClient.disconnectEpoch() == startEpoch && !atrustClient.statusFlow.value.connected) {
                        atrustCookieJar.clearCookies()
                        atrustClient.markDisconnected("上次 aTrust 连接未完成，请重新连接")
                        portalRepository.clearCache()
                    }
                } else {
                    val checked = runCatching { atrustClient.checkOnline() }.getOrNull()
                    if (checked?.connected != true &&
                        atrustClient.disconnectEpoch() == startEpoch &&
                        !atrustClient.statusFlow.value.connected
                    ) {
                        atrustCookieJar.clearCookies()
                        atrustClient.markDisconnected("校外 aTrust 会话已过期，请重新连接")
                        portalRepository.clearCache()
                    }
=======
                // 等待 Cookie 加载时用户可能已经切换连接方式。
                if (preferencesManager.preferencesFlow.first().connectionMode == "atrust") {
                    atrustClient.checkOnline()
>>>>>>> pr-merge-163
                }
            }
        }
        // 登录、退出、同步和教学周变动都刷新桌面；仅观察本地存储，不额外联网。
        // 外层只取身份键（studentId + username）且去重：DataStore 任意键写入
        // （主题/导航坞/更新检查等）不再触发内层重订阅——内层 combine 收集时
        // 即发射当前值，会造成全部小部件无差别重建。真正的数据变化由内层的
        // Room 表 flow 自行驱动。
        widgetScope.launch {
            preferencesManager.preferencesFlow
                .map { prefs ->
                    WidgetPrefsKey(
                        studentId = prefs.studentId,
                        username = prefs.username,
                        year = prefs.year,
                        term = prefs.term,
                        coverFile = prefs.coverFile,
                        coverSeed = prefs.coverSeed,
                        monetEnabled = prefs.monetEnabled,
                        widgetStyleMode = prefs.widgetStyleMode
                    )
                }
                .distinctUntilChanged()
                .collectLatest { key ->
                    kotlinx.coroutines.flow.combine(
                        database.timetableDao().getTimetable(key.studentId),
                        database.profileDao().getProfile(key.username)
                    ) { timetable, profile -> timetable to profile }.collect {
                        refreshWidgets()
                    }
                }
        }
        updateRepository = UpdateRepository(
            currentVersion = resolveAppVersion(),
            prefs = preferencesManager
        )
        feedbackRepository = FeedbackRepository()
        teachingProcessRepository = TeachingProcessRepository(this)
        oauthManager = com.glassous.betterhrbust.core.oauth.OAuthManager(httpClient)
        // 上课提示：全设备启动调度，通知通道按需创建，形态由系统能力决定（超级岛 / 实况通知 / 普通通知）
        com.glassous.betterhrbust.core.notify.ClassReminderTicker.start(this)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // 主进程存活时，系统主题/字号变化立即重算组件，而非复用旧密度布局。
        widgetScope.launch { refreshWidgets() }
    }

    private suspend fun refreshWidgets() {
        try {
            com.glassous.betterhrbust.widget.TimetableWidgetProvider.refreshAll(this)
            com.glassous.betterhrbust.widget.TimetableWidgetUpdater.refreshAll(this)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // 后续本地数据/系统更新会重试，不影响应用启动。
        }
    }

    /** 读取当前应用版本号（versionName）；异常时回退为占位版本 */
    private fun resolveAppVersion(): String = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }
        info.versionName?.takeIf { it.isNotBlank() } ?: "1.0"
    }.getOrDefault("1.0")

    companion object {
        lateinit var instance: BetterHrbustApp
            private set
    }
}
