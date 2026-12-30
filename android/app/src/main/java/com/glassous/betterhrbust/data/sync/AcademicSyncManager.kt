package com.glassous.betterhrbust.data.sync

import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.data.repository.AcademicRepository
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.AuthRepository
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.network.AcademicAccessDeniedException
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.core.network.VpnExpiredException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.last
import java.time.LocalDate
import java.io.IOException
import java.time.format.DateTimeFormatter

/**
 * 教务数据全量同步管理器
 *
 * 策略：
 * 1. 登录成功后一次性全量拉取（档案 / 课表 / 成绩 / 考试 / 培养方案 / 公告）并写入 Room 持久化；
 * 2. 之后冷启动与各页面一律仅读本地缓存（`cacheOnly = true`），不再自动联网刷新；
 * 3. 仅在【用户主动登录】与【用户手动刷新】时触网，满 7 天未登录由 AuthRepository 离线提示一次重新登录；
 * 4. 手动刷新时若会话已失效，则无条件提示重新登录。
 */
class AcademicSyncManager(
    private val academicRepo: AcademicRepository,
    private val prefs: UserPreferencesManager,
    private val authRepo: AuthRepository
) {

    companion object {
        internal fun sameLogin(expected: AppPreferences, current: AppPreferences?): Boolean =
            current != null && current.studentId == expected.studentId &&
                current.username == expected.username && current.lastLoginAt == expected.lastLoginAt

        internal fun matchesSession(
            expected: AppPreferences, current: AppPreferences?, remoteStudentId: String?
        ): Boolean {
            if (!sameLogin(expected, current)) throw AccountSwitchedException()
            // The context page can be unavailable even when the other endpoints work.
            return remoteStudentId == null || remoteStudentId == expected.studentId
        }

        /** 至少一项远端身份核验成功；任何已知的身份矛盾都不能放行。 */
        internal fun hasVerifiedRemoteOwner(
            profileVerified: Boolean, expectedStudentId: String, remoteStudentId: String?
        ): Boolean {
            val remote = remoteStudentId?.takeIf { it.isNotBlank() }
            return expectedStudentId.isNotBlank() &&
                (remote == null || remote == expectedStudentId) &&
                (profileVerified || remote == expectedStudentId)
        }

        /** 没有失败并不等于所有项目均已刷新：单项重试的覆盖范围可能不足。 */
        internal fun fullSyncVerified(
            required: Set<Item>, successes: Set<Item>, failures: Map<Item, Failure>
        ): Boolean = required.isNotEmpty() && successes.containsAll(required) && failures.isEmpty()

        internal fun wasFullyRefreshed(results: List<Any>): Boolean = results.none {
            it is Resource.Error || (it is Resource.Success<*> && it.isOfflineCache)
        }
    }

    enum class Item(val label: String) {
        TIMETABLE("课表"), SCORES("成绩单"), EXAMS("考试日程"),
        COURSES("本学期课程"), CURRICULUM("培养方案"), NOTICES("教学公告"),
        WEEK("教学周"), PROFILE("个人档案")
    }

    @Serializable
    data class Failure(val reason: String, val endpoint: String? = null)

    @Serializable
    data class Report(
        val loginAt: Long,
        val successes: Set<Item> = emptySet(),
        val failures: Map<Item, Failure> = emptyMap(),
        val pending: Set<Item> = emptySet(),
        val running: Boolean = false,
        val expired: Boolean = false,
        val stopped: Boolean = false
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loginSync: Job? = null
    private var syncingLogin: AppPreferences? = null
    private val _report = MutableStateFlow<Report?>(null)
    val report: StateFlow<Report?> = _report

    /** A recreated process can display the previous failure without repeating its requests. */
    fun restoreReport(snapshot: AppPreferences) {
        if (_report.value?.loginAt == snapshot.lastLoginAt) return
        val stored = runCatching { Json.decodeFromString<Report>(snapshot.firstRunSyncReport) }
            .getOrNull()?.takeIf { it.loginAt == snapshot.lastLoginAt } ?: return
        _report.value = if (stored.running) stored.copy(
            running = false,
            stopped = true,
            failures = stored.failures + stored.pending.associateWith { Failure("上次同步已中断，请重试") },
            pending = emptySet()
        ) else stored
    }

    /** App-scoped work survives activity recreation. An explicit retry can narrow the run. */
    fun startAfterLogin(snapshot: AppPreferences, retry: Set<Item>? = null) {
        // 空重试请求既不是全量同步，也没有任何项目需要发起请求。
        if (retry?.isEmpty() == true) return
        val expectedEpoch = authRepo.sessionEpoch()
        scope.launch {
            // Login callbacks and activity recreation can reach here from different threads.
            if (!sameLogin(snapshot, prefs.preferencesFlow.firstOrNull()) ||
                authRepo.sessionEpoch() != expectedEpoch) return@launch
            if (loginSync?.isActive == true && sameLogin(snapshot, syncingLogin)) return@launch
            if (retry == null && _report.value?.loginAt == snapshot.lastLoginAt) return@launch
            loginSync?.cancel()
            val job = currentCoroutineContext()[Job]
            loginSync = job
            syncingLogin = snapshot
            try {
                syncAll(manual = retry != null, items = retry,
                    expectedLogin = snapshot, expectedEpoch = expectedEpoch)
            } finally {
                if (loginSync === job) {
                    loginSync = null
                    syncingLogin = null
                }
            }
        }
    }

    fun cancelLoginSync() { loginSync?.cancel() }

    private val syncMutex = kotlinx.coroutines.sync.Mutex()

    /** 同步结果 */
    data class SyncOutcome(
        val success: Boolean,
        /** 会话失效（需要重新登录） */
        val expired: Boolean,
        val message: String,
        /** true = 本轮未执行（已有另一轮同步进行中），ensureDailySync 据此如实返回 */
        val skipped: Boolean = false
    )

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing

    private val _lastSyncMessage = MutableStateFlow("")
    val lastSyncMessage: StateFlow<String> = _lastSyncMessage

    private fun todayKey(): String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

    /** 今天是否尚未做过全量同步 */
    suspend fun needsDailySync(): Boolean {
        val snapshot = prefs.preferencesFlow.firstOrNull() ?: return false
        if (snapshot.studentId.isEmpty()) return false
        return snapshot.lastFullSyncDate != todayKey()
    }

    /**
     * 每天首次打开应用时自动全量同步
     * @return 是否真正执行了同步（另一轮同步进行中时返回 false，与注释契约一致）
     */
    suspend fun ensureDailySync(): Boolean {
        // 切号时先等待旧轮次退出，再重查新账号是否需要同步，避免 tryLock 忙碌后漏同步。
        syncMutex.withLock { }
        if (!needsDailySync()) return false
        val outcome = syncAll(manual = false)
        return !outcome.skipped
    }

    /**
     * 执行一次全量同步（各端点并发）
     * @param manual 是否由用户手动刷新触发（失效时无条件要求重新登录）
     */
    suspend fun syncAll(manual: Boolean = false): SyncOutcome = syncAll(manual, items = null)

    /** UI callbacks must not start a full refresh under a later login identity. */
    suspend fun syncAllForLogin(snapshot: AppPreferences, manual: Boolean = true): SyncOutcome =
        syncAll(manual, items = null, expectedLogin = snapshot)

    private suspend fun syncAll(
        manual: Boolean, items: Set<Item>?, expectedLogin: AppPreferences? = null,
        expectedEpoch: Long = authRepo.sessionEpoch()
    ): SyncOutcome {
        if (expectedLogin != null) {
            syncMutex.lock()
        } else if (!syncMutex.tryLock()) {
            return SyncOutcome(success = false, expired = false, message = "正在同步中，请稍候", skipped = true)
        }

        var journalSnapshot: AppPreferences? = null
        // 新登录可能已开始但尚未提交新的账号和 lastLoginAt。两种身份标识
        // 以及等待同步锁之前捕获的轮次都必须仍然一致。
        val sessionEpoch = expectedEpoch
        var discardedLogin = false
        try {
            val snapshot = prefs.preferencesFlow.firstOrNull()
                ?: return SyncOutcome(success = false, expired = false, message = "无法读取本地登录信息")

            suspend fun requireCurrentLogin() {
                if (authRepo.sessionEpoch() != sessionEpoch ||
                    !sameLogin(snapshot, prefs.preferencesFlow.firstOrNull()) ||
                    authRepo.sessionEpoch() != sessionEpoch) {
                    throw AccountSwitchedException()
                }
            }

            suspend fun setExpiry(expired: Boolean) {
                requireCurrentLogin()
                if (!authRepo.markSessionExpiredIfCurrent(expired, sessionEpoch, snapshot)) {
                    throw AccountSwitchedException()
                }
            }

            if (expectedLogin != null) {
                if (!sameLogin(expectedLogin, snapshot)) {
                    return SyncOutcome(false, false, "账号已切换，旧同步结果已丢弃", skipped = true)
                }
                restoreReport(snapshot)
                if (!manual && items == null && _report.value?.loginAt == snapshot.lastLoginAt) {
                    return SyncOutcome(false, false, "本次登录已发起同步", skipped = true)
                }
            }
            if (authRepo.sessionEpoch() != sessionEpoch) {
                return SyncOutcome(false, false, "登录会话已切换，旧同步结果已丢弃", skipped = true)
            }
            if (manual && !authRepo.notifyManualRefreshIntentIfCurrent(sessionEpoch)) {
                return SyncOutcome(false, false, "登录会话已切换，旧同步结果已丢弃", skipped = true)
            }

            if (snapshot.studentId.isEmpty()) {
                if (!authRepo.markSessionExpiredIfCurrent(true, sessionEpoch, snapshot)) {
                    return SyncOutcome(false, false, "登录会话已切换，旧同步结果已丢弃", skipped = true)
                }
                return SyncOutcome(success = false, expired = true, message = "当前未登录，请重新登录后再刷新数据")
            }

            if (snapshot.firstRunGuideStep == 0 || snapshot.firstRunSyncReport.isNotBlank()) journalSnapshot = snapshot
            _isSyncing.value = true
            _lastSyncMessage.value = ""

            val required = Item.entries.toSet().filter {
                it != Item.PROFILE || snapshot.username.isNotEmpty()
            }.toSet()
            val requested = items ?: required
            val previous = _report.value?.takeIf { items != null && it.loginAt == snapshot.lastLoginAt }
            _report.value = Report(
                loginAt = snapshot.lastLoginAt,
                successes = previous?.successes.orEmpty() - requested,
                failures = previous?.failures.orEmpty() - requested,
                pending = requested,
                running = true
            )

            var sessionExpiredDuringRun = false
            var vpnExpiredDuringRun = false
            var vpnErrorMessage: String? = null
            var sessionVerifiedAlive = false

            fun record(item: Item, result: Resource<*>) {
                synchronized(_report) {
                    val current = checkNotNull(_report.value)
                    val success = result is Resource.Success && !result.isOfflineCache
                    val cause = when (result) {
                        is Resource.Error -> result.cause
                        is Resource.Success -> result.refreshError
                        Resource.Loading -> null
                    }
                    if (cause is SessionExpiredException) {
                        sessionExpiredDuringRun = true
                    } else if (cause is VpnExpiredException) {
                        vpnExpiredDuringRun = true
                        if (vpnErrorMessage.isNullOrBlank()) {
                            vpnErrorMessage = cause.message ?: "校外 aTrust 会话已过期，请重新连接"
                        }
                    }
                    val failure = Failure(
                        (result as? Resource.Error)?.message ?: cause?.message ?: "未取得新数据，已保留本地缓存",
                        (cause as? AcademicAccessDeniedException)?.endpoint
                    )
                    _report.value = current.copy(
                        successes = if (success) current.successes + item else current.successes,
                        failures = if (success) current.failures else current.failures + (item to failure),
                        pending = current.pending - item
                    )
                }
            }

            return try {
                journalSnapshot?.let { prefs.saveFirstRunSyncReport(it, Json.encodeToString(checkNotNull(_report.value))) }
                val studentId = snapshot.studentId
                val finished = withTimeoutOrNull(90_000) {
                    // 先通过 showPersonalInfo.do 核验 aTrust 与教务会话：
                    // 1) 避免历史残留的 isSessionExpired=true 阻塞已恢复的同步；
                    // 2) 若 aTrust 或教务会话确实已失效，立即快速中止并返回准确原因，不并发刷 8 条报错。
                    try {
                        val profile = authRepo.fetchPersonalInfo()
                        requireCurrentLogin()
                        if (snapshot.username.isNotBlank() &&
                            profile.studentNumber.trim() != snapshot.username.trim()
                        ) {
                            sessionExpiredDuringRun = true
                            setExpiry(true)
                            requested.forEach { record(it, Resource.Error("教务会话账号已变化，请重新登录")) }
                            return@withTimeoutOrNull true
                        }
                        // 缺失本机学号时，个人档案无法证明它对应当前学生；
                        // 仍可使用随后返回的内部 studentId 核验。
                        sessionVerifiedAlive = snapshot.username.isNotBlank()
                        if (sessionVerifiedAlive && authRepo.isSessionExpired.value) {
                            setExpiry(false)
                        }
                    } catch (vpn: VpnExpiredException) {
                        requireCurrentLogin()
                        vpnExpiredDuringRun = true
                        vpnErrorMessage = vpn.message ?: "校外 aTrust 会话已过期，请重新连接"
                        requested.forEach { record(it, Resource.Error(vpnErrorMessage!!, vpn)) }
                        return@withTimeoutOrNull true
                    } catch (expired: SessionExpiredException) {
                        setExpiry(true)
                        sessionExpiredDuringRun = true
                        requested.forEach { record(it, Resource.Error(expired.message ?: "登录状态已失效，请重新登录", expired)) }
                        return@withTimeoutOrNull true
                    } catch (_: IOException) {
                        // 瞬时网络波动不直接短路，交由后续端点继续尝试
                    }

                    requireCurrentLogin()
                    // Verify before starting any cache-writing request, including single-item retries.
                    val context = try {
                        authRepo.fetchStudentContext()
                    } catch (vpn: VpnExpiredException) {
                        requireCurrentLogin()
                        vpnExpiredDuringRun = true
                        vpnErrorMessage = vpn.message ?: "校外 aTrust 会话已过期，请重新连接"
                        requested.forEach { record(it, Resource.Error(vpnErrorMessage!!, vpn)) }
                        return@withTimeoutOrNull true
                    } catch (_: IOException) {
                        null
                    }
                    requireCurrentLogin()
                    val remoteStudentId = context?.studentId?.takeIf { it.isNotBlank() }
                    if (!matchesSession(snapshot, prefs.preferencesFlow.firstOrNull(), remoteStudentId)) {
                        sessionExpiredDuringRun = true
                        setExpiry(true)
                        requested.forEach { record(it, Resource.Error("教务会话账号已变化，请重新登录")) }
                        return@withTimeoutOrNull true
                    }
                    if (!hasVerifiedRemoteOwner(sessionVerifiedAlive, studentId, remoteStudentId)) {
                        // 两个身份核验入口均未得到可信结果，不能让会话绑定的
                        // 成绩/考试/培养方案等写入当前学生的缓存键。保留本机数据，
                        // 不把网络错误冒充新的账号过期状态。
                        requested.forEach { item ->
                            record(item, Resource.Error("暂未核验教务账号，已保留本机缓存，请稍后重试"))
                        }
                        return@withTimeoutOrNull true
                    }
                    if (!sessionVerifiedAlive) {
                        // 个人档案接口不可用，但内部学生 ID 与当前账号一致，
                        // 仍能证明本轮会话，不将其他端点普通错误误判为登录失效。
                        sessionVerifiedAlive = true
                        if (authRepo.isSessionExpired.value) setExpiry(false)
                    }
                    if (Item.TIMETABLE in requested && context != null && context.year.isNotBlank() && context.term.isNotBlank()) {
                        prefs.updateSemester(context.year, context.term, expected = snapshot)
                        requireCurrentLogin()
                    }
                    coroutineScope {
                        requested.map { item ->
                            async {
                                val result = try {
                                    requireCurrentLogin()
                                    when (item) {
                                        Item.TIMETABLE -> {
                                            if (context == null || context.year.isBlank() || context.term.isBlank()) {
                                                Resource.Error("未取得当前学年学期")
                                            } else {
                                                academicRepo.getTimetable(studentId, context.year, context.term, forceRefresh = true).last()
                                            }
                                        }
                                        Item.COURSES -> academicRepo.getCurrentCourses(studentId, forceRefresh = true).last()
                                        Item.SCORES -> academicRepo.getScores(studentId, forceRefresh = true).last()
                                        Item.CURRICULUM -> academicRepo.getCurriculumPlan(studentId, forceRefresh = true).last()
                                        Item.EXAMS -> academicRepo.getExams(studentId, forceRefresh = true).last()
                                        Item.NOTICES -> academicRepo.getNotices(forceRefresh = true).last()
                                        Item.WEEK -> academicRepo.getTeachingWeek().last()
                                        Item.PROFILE -> academicRepo.getPersonalInfo(snapshot.username, forceRefresh = true).last()
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: AccountSwitchedException) {
                                    throw e
                                } catch (e: Exception) {
                                    Resource.Error(e.message ?: "同步失败，请重试", e)
                                }
                                currentCoroutineContext().ensureActive()
                                requireCurrentLogin()
                                record(item, result)
                            }
                        }.awaitAll()
                    }
                    true
                } ?: false
                if (!finished) {
                    checkNotNull(_report.value).pending.forEach { record(it, Resource.Error("请求超时，请重试")) }
                }

                val current = prefs.preferencesFlow.firstOrNull()
                if (authRepo.sessionEpoch() != sessionEpoch || !sameLogin(snapshot, current)) {
                    discardedLogin = true
                    return SyncOutcome(success = false, expired = false, message = "账号已切换，旧同步结果已丢弃")
                }
                val report = checkNotNull(_report.value)
                val failures = report.failures
                val complete = fullSyncVerified(required, report.successes, failures)
                if (complete && !sessionExpiredDuringRun) {
                    if (authRepo.isSessionExpired.value) {
                        setExpiry(false)
                    }
                    prefs.setLastFullSyncDate(todayKey(), expected = snapshot)
                    val message = "数据已全部同步"
                    _lastSyncMessage.value = message
                    SyncOutcome(success = true, expired = false, message = message)
                } else if (!sessionExpiredDuringRun && failures.isEmpty() &&
                    requested.isNotEmpty() && report.successes.containsAll(requested)) {
                    // 没有此前完整报告的单项重试可以成功，但不能把它
                    // 伪装成教务全部数据均已更新，也不能写 lastFullSyncDate。
                    val message = "已同步所选项目，其他项目尚未同步"
                    _lastSyncMessage.value = message
                    SyncOutcome(success = true, expired = false, message = message)
                } else if (vpnExpiredDuringRun && !sessionExpiredDuringRun) {
                    val message = vpnErrorMessage ?: "校外 aTrust 会话已过期，请重新连接"
                    _lastSyncMessage.value = message
                    SyncOutcome(success = false, expired = false, message = message)
                } else if (sessionExpiredDuringRun || (!sessionVerifiedAlive && authRepo.isSessionExpired.value)) {
                    // 登录后自动触发的同步没有页面消费返回值，后续接口失效
                    // 也需要在此发布经过账号和登录轮次核验的会话状态。
                    if (manual || !authRepo.isSessionExpired.value) setExpiry(true)
                    SyncOutcome(success = false, expired = true, message = "登录状态已失效，请重新登录后再刷新数据")
                } else {
                    val message = failures.entries.joinToString("；") { (item, failure) ->
                        "${item.label}：${failure.reason}"
                    }
                    _lastSyncMessage.value = message
                    SyncOutcome(success = false, expired = false, message = message)
                }
            } catch (switched: AccountSwitchedException) {
                discardedLogin = true
                // 账号切换不是异常场景：旧同步结果作废，静默返回（不再用
                // CancellationException 承载该信号——那会取消兄弟任务并穿透本 catch）
                SyncOutcome(success = false, expired = false, message = "账号已切换，旧同步结果已丢弃")
            } catch (e: kotlinx.coroutines.CancellationException) {
                val report = checkNotNull(_report.value)
                report.pending.forEach { record(it, Resource.Error("同步已取消，请重试")) }
                _report.value = _report.value?.copy(stopped = true)
                throw e
            } catch (e: Exception) {
                val message = "同步异常：${e.message ?: "未知错误"}"
                _lastSyncMessage.value = message
                SyncOutcome(success = false,
                    expired = !discardedLogin && authRepo.sessionEpoch() == sessionEpoch && authRepo.isSessionExpired.value,
                    message = message)
            }
        } finally {
            _report.value?.takeIf { it.running }?.let { report ->
                val terminal = report.copy(
                    running = false,
                    expired = !discardedLogin && authRepo.sessionEpoch() == sessionEpoch && authRepo.isSessionExpired.value,
                    failures = report.failures + report.pending.associateWith { Failure("同步未完成，请重试") },
                    pending = emptySet()
                )
                journalSnapshot?.let {
                    withContext(NonCancellable) {
                        runCatching { prefs.saveFirstRunSyncReport(it, Json.encodeToString(terminal)) }
                    }
                }
                _report.value = terminal
            }
            _isSyncing.value = false
            syncMutex.unlock()
        }
    }
}
