package com.glassous.betterhrbust.data.repository

import android.content.Context
import com.glassous.betterhrbust.core.database.AppDatabase
import com.glassous.betterhrbust.feature.ai.AiAssistantConfigStore
import com.glassous.betterhrbust.feature.auth.CaptchaAiSolver
import com.glassous.betterhrbust.core.database.CurrentCoursesEntity
import com.glassous.betterhrbust.core.database.ProfileEntity
import androidx.room.withTransaction
import kotlinx.serialization.encodeToString
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.model.AuthState
import com.glassous.betterhrbust.core.model.StudentContext
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.network.CharsetDecoderHelper
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.core.parser.AcademicParsers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

class AuthRepository(
    private val client: AcademicHttpClient,
    private val prefs: UserPreferencesManager,
    private val database: AppDatabase
) {
    companion object {
        /** 会话失效提示间隔：一周 */
        const val PROMPT_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000
        internal fun needsAccountPreparation(previous: String?, prepared: String?, target: String, hasSession: Boolean): Boolean =
            !previous.isNullOrBlank() && previous != target && prepared != target && hasSession
    }

    private var preparedLoginAccount: String? = null
    private val sessionGeneration = java.util.concurrent.atomic.AtomicLong()
    /** 只保护快速状态变更，不在此锁内等待 DataStore 或网络。 */
    private val promptLock = Any()
    private var sessionStateRevision = 0L
    // 同一登录轮次仍可能连续收到过期与恢复。将实际持久化串行化，
    // 防止较早但较慢的写入最终覆盖内存中的最新状态。
    private val sessionStateWrites = Mutex()
    // Room and DataStore are separate stores. Older auth operations must not
    // publish after a later login or explicit logout has committed.
    private val identityCommit = Mutex()

    private fun requireCurrentAuthAttempt(attempt: Long) {
        if (sessionGeneration.get() != attempt) {
            throw IOException("登录或退出操作已被更新的账号操作取代")
        }
    }

    private data class StateWrite(val generation: Long, val revision: Long)
    private fun stateWrite(next: Boolean = false): StateWrite = synchronized(promptLock) {
        if (next) sessionStateRevision++
        StateWrite(sessionGeneration.get(), sessionStateRevision)
    }
    private fun isCurrentStateWrite(write: StateWrite): Boolean = synchronized(promptLock) {
        write.generation == sessionGeneration.get() && write.revision == sessionStateRevision
    }

    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
    )

    private val _isSessionExpired = kotlinx.coroutines.flow.MutableStateFlow(false)
    val isSessionExpired: kotlinx.coroutines.flow.StateFlow<Boolean> = _isSessionExpired

    /**
     * 是否应主动弹出"登录状态已失效"提示（按一周节流后的判定结果）。
     * 规则：上次登录/上次提示在一周内且用户未手动刷新 → 不提示（仅在登录页展示已失效）；
     * 手动刷新 → 无条件提示；距上次提示满一周 → 提示一次，用户忽略后再过一周再提示。
     */
    private val _shouldPromptReLogin = kotlinx.coroutines.flow.MutableStateFlow(false)
    val shouldPromptReLogin: kotlinx.coroutines.flow.StateFlow<Boolean> = _shouldPromptReLogin

    /** 用户已忽略本轮失效提示（点击"忽略"后收起横幅） */
    private val _sessionPromptDismissed = kotlinx.coroutines.flow.MutableStateFlow(false)
    val sessionPromptDismissed: kotlinx.coroutines.flow.StateFlow<Boolean> = _sessionPromptDismissed

    /** 用户点击忽略：收起本轮失效横幅 */
    fun dismissSessionPrompt() {
        _sessionPromptDismissed.value = true
    }

    /**
     * 冷启动离线检查：不发起任何自动联网请求，仅根据本地记录的上次登录 / 上次提示时间，
     * 若距今已满 7 天则弹出一次「重新登录」提示横幅。
     */
    fun checkWeeklyReLoginPrompt() {
        val write = stateWrite()
        scope.launch {
            sessionStateWrites.withLock {
                val snapshot = prefs.preferencesFlow.firstOrNull() ?: return@withLock
                if (!isCurrentStateWrite(write) ||
                    snapshot.username.isEmpty() || snapshot.studentId.isEmpty()) return@withLock
                val now = System.currentTimeMillis()
                val base = maxOf(snapshot.lastLoginAt, snapshot.lastPromptAt)
                if (base <= 0L || (now - base) >= PROMPT_INTERVAL_MS) {
                    synchronized(promptLock) {
                        if (!isCurrentStateWrite(write)) return@withLock
                        _shouldPromptReLogin.value = true
                        _sessionPromptDismissed.value = false
                    }
                    if (isCurrentStateWrite(write)) prefs.setLastPromptAt(now, expected = snapshot)
                }
            }
        }
    }

    /** 用户已发起手动刷新：随后的会话失效需要无条件要求重新登录 */
    private var pendingManualPrompt = false

    /**
     * 本次进程内是否已对"当前这一轮会话失效"做过节流判定。
     * 置位后同一进程内不再重复评估，避免后续请求把提示时间不断后推；
     * 进程重启（冷启动）后归零，因此"再过一周再提示"仍能正常生效。
     */
    private var promptDecided = false

    var onLoginCommitted: ((com.glassous.betterhrbust.core.datastore.AppPreferences) -> Unit)? = null

    val authState: Flow<AuthState> = prefs.preferencesFlow.map { pref ->
        if (pref.username.isNotEmpty() && pref.studentId.isNotEmpty()) {
            AuthState.Authenticated(username = pref.username, studentId = pref.studentId)
        } else {
            AuthState.Unauthenticated
        }
    }

    init {
        // 冷启动只恢复"会话已失效"状态（用于登录页提示与刷新拦截），
        // 不恢复"是否弹提示"：用户已看过一次提示后，下次启动不再重复弹出，
        // 而是继续按一周节流（lastPromptAt）计算下一次提示时机。
        val initWrite = stateWrite()
        scope.launch {
            // 迁移清理：历史版本曾明文持久化教务密码，启动时删除残留键
            prefs.purgeLegacySavedPassword()
            val snapshot = prefs.preferencesFlow.firstOrNull() ?: return@launch
            if (!isCurrentStateWrite(initWrite)) return@launch
            val targetHost = AcademicHttpClient.normalizeBaseUrl(snapshot.academicBaseUrl)
                .let { runCatching { java.net.URI(it).host }.getOrNull() }
                ?.takeIf { it.isNotBlank() }
                ?: client.currentHost()
            val missingCookie = snapshot.username.isNotEmpty() &&
                snapshot.studentId.isNotEmpty() &&
                !snapshot.sessionExpired &&
                !client.hasActiveSession(targetHost)
            if (!isCurrentStateWrite(initWrite)) return@launch
            synchronized(promptLock) {
                // 初始化期间若已有网络事件，则不以启动时读取的旧值覆盖它。
                if (!isCurrentStateWrite(initWrite)) return@launch
                _isSessionExpired.value = missingCookie || snapshot.sessionExpired
            }
            if (missingCookie) {
                sessionStateWrites.withLock {
                    if (isCurrentStateWrite(initWrite)) {
                        prefs.setSessionState(expired = true, expected = snapshot)
                    }
                }
            }
            // 提示标志初始即为 false，不覆盖并发的每周提示判定。
        }
    }

    /** 标记用户发起了手动刷新（刷新时若会话失效，必须重新登录） */
    fun notifyManualRefreshIntent() {
        synchronized(promptLock) { pendingManualPrompt = true }
    }

    /** 区分登录尝试轮次：新登录可能先开始，后提交本机偏好。 */
    internal fun sessionEpoch(): Long = sessionGeneration.get()

    internal fun onAcademicConnectionChanged() {
        synchronized(promptLock) {
            sessionGeneration.incrementAndGet()
            // 不把旧线路的手动刷新意图和提示节流带到新线路；
            // 已过期标记本身仍需实际教务响应核验后才能清除。
            pendingManualPrompt = false
            promptDecided = false
        }
    }

    internal fun notifyManualRefreshIntentIfCurrent(expectedEpoch: Long): Boolean =
        synchronized(promptLock) {
            if (sessionGeneration.get() != expectedEpoch) return@synchronized false
            pendingManualPrompt = true
            true
        }

    private fun sameExpiryOwner(expected: AppPreferences?, actual: AppPreferences?): Boolean =
        expected == null || (actual != null && expected.studentId == actual.studentId &&
            expected.username == actual.username && expected.lastLoginAt == actual.lastLoginAt)

    internal fun markSessionExpiredIfCurrent(
        expired: Boolean, expectedEpoch: Long, expectedLogin: AppPreferences
    ): Boolean = synchronized(promptLock) {
        if (sessionGeneration.get() != expectedEpoch ||
            !sameExpiryOwner(expectedLogin, prefs.latest)) return@synchronized false
        markSessionExpired(expired, expectedLogin)
        true
    }

    fun markSessionExpired(expired: Boolean = true) = synchronized(promptLock) {
        markSessionExpired(expired, null)
    }

    private fun markSessionExpired(expired: Boolean, expectedLogin: AppPreferences?) {
        val generation = sessionGeneration.get()
        if (!expired) {
            val write = synchronized(promptLock) {
                _isSessionExpired.value = false
                _shouldPromptReLogin.value = false
                _sessionPromptDismissed.value = false
                pendingManualPrompt = false
                promptDecided = false
                stateWrite(next = true)
            }
            scope.launch {
                sessionStateWrites.withLock {
                    val snapshot = prefs.preferencesFlow.firstOrNull() ?: return@withLock
                    if (generation == sessionGeneration.get() &&
                        sameExpiryOwner(expectedLogin, snapshot) &&
                        isCurrentStateWrite(write)
                    ) {
                        prefs.setSessionState(expired = false, expected = expectedLogin ?: snapshot)
                    }
                }
            }
            return
        }

        val (manual, write) = synchronized(promptLock) {
            val manual = pendingManualPrompt
            pendingManualPrompt = false

            // 本次进程内本轮失效只判定一次，避免后续重复请求把提示时间不断后推
            if (promptDecided && !manual) return
            promptDecided = true
            _isSessionExpired.value = true
            manual to stateWrite(next = true)
        }

        scope.launch {
            sessionStateWrites.withLock {
                val snapshot = prefs.preferencesFlow.firstOrNull()
                if (generation != sessionGeneration.get() ||
                    !sameExpiryOwner(expectedLogin, snapshot) ||
                    !isCurrentStateWrite(write)
                ) return@withLock
                val now = System.currentTimeMillis()
                val base = maxOf(snapshot?.lastLoginAt ?: 0L, snapshot?.lastPromptAt ?: 0L)
                val shouldPrompt = manual || base <= 0L || (now - base) >= PROMPT_INTERVAL_MS
                synchronized(promptLock) {
                    if (generation != sessionGeneration.get() ||
                        !sameExpiryOwner(expectedLogin, prefs.latest) ||
                        !isCurrentStateWrite(write)
                    ) return@withLock
                    _shouldPromptReLogin.value = shouldPrompt
                    // 新的一次提示：重新展示横幅（覆盖上一次的"忽略"）
                    if (shouldPrompt) _sessionPromptDismissed.value = false
                }
                if (shouldPrompt && isCurrentStateWrite(write)) {
                    prefs.setLastPromptAt(now, expected = expectedLogin ?: snapshot)
                }
                if (isCurrentStateWrite(write)) {
                    prefs.setSessionState(expired = true, expected = expectedLogin ?: snapshot)
                }
            }
        }
    }

    suspend fun getCaptcha(): ByteArray {
        awaitPendingLogout()
        return client.downloadCaptcha()
    }

    suspend fun checkCaptcha(code: String): Boolean {
        awaitPendingLogout()
        return client.checkCaptcha(code)
    }

    internal suspend fun fetchPersonalInfo() =
        AcademicParsers.parsePersonalInfo(client.get("showPersonalInfo.do", CharsetDecoderHelper.UTF_8)).also {
            if (it.studentNumber.isBlank()) throw IOException("教务个人资料页缺少账号字段")
        }

    private suspend fun fetchContextPage(path: String): String {
        // 可选接口的权限提示或登录页只影响该接口，身份由个人资料接口确认。
        val html = client.get(path, preferredCharset = CharsetDecoderHelper.GBK, sessionSensitive = false)
        return if (AcademicParsers.isLoginPage(html) || AcademicParsers.isUrupErrorPage(html)) "" else html
    }

    internal suspend fun fetchStudentContext(): StudentContext {
        val context = AcademicParsers.parseStudentContext(try {
            fetchContextPage("student/currcourse/currcourse.jsdo")
        } catch (_: IOException) {
            ""
        })
        if (context.studentId.isNotEmpty() && context.year.toIntOrNull() != null &&
            (context.term == "1" || context.term == "2")) return context

        val studentId = context.studentId.ifEmpty {
            AcademicParsers.parseStudentRecordId(fetchContextPage("student/studentinfo/studentInfoModifyIndex.do"))
        }
        if (studentId.isEmpty()) throw IOException("教务学籍页缺少内部学生 ID")

        val (year, term) = try {
            AcademicParsers.parseSelectedSemester(fetchContextPage("manager/score/studentOwnScore.do"))
        } catch (_: IOException) {
            "" to ""
        }
        return context.copy(studentId = studentId, year = year, term = term)
    }

    /**
     * 静默自动登录：仅在开启静默登录、AI 已配置且支持视觉、存在已记住账号密码时触发；
     * 若当前会话仍有效则直接跳过；否则最多尝试 3 次，失败 3 次静默放弃。
     */
    suspend fun trySilentLogin(context: Context): Boolean {
        val store = AiAssistantConfigStore(context)
        val settings = runCatching { store.loadSettings() }.getOrNull() ?: return false
        if (!settings.silentLogin || !settings.apiKeyConfigured || !settings.supportsVision) return false
        val apiKey = runCatching { store.readApiKey(settings.baseUrl) }.getOrDefault("")
        if (apiKey.isBlank()) return false

        val snapshot = prefs.preferencesFlow.firstOrNull() ?: return false
        client.setBaseUrl(snapshot.academicBaseUrl)
        if (client.isUsingATrust() && client.atrustCookieJar?.hasAnyGatewaySession() != true) {
            return false
        }
        val username = snapshot.username.trim()
        val password = UserPreferencesManager.resolveSavedPassword(username, snapshot.savedCredential)
        if (username.isEmpty() || password.isNullOrEmpty()) return false

        if (client.hasActiveSession()) {
            try {
                if (fetchPersonalInfo().studentNumber != username) return false
                markSessionExpired(false)
                return true
            } catch (_: SessionExpiredException) {
                // 教务确认会话已失效，继续尝试重登。
            } catch (_: com.glassous.betterhrbust.core.network.VpnExpiredException) {
                return false
            } catch (_: IOException) {
                return false
            }
        }

        val nonRetryable = Regex("学号|密码|账号|不存在|锁定|不一致")
        repeat(CaptchaAiSolver.MAX_ATTEMPTS) {
            try {
                val bytes = getCaptcha()
                val code = CaptchaAiSolver.recognize(settings, apiKey, bytes) ?: return@repeat
                if (!checkCaptcha(code)) return@repeat
                var success = false
                var fatalError = false
                login(username, password, code, rememberPassword = true).collect { resource ->
                    when (resource) {
                        is Resource.Success -> success = true
                        is Resource.Error -> {
                            if (resource.cause is com.glassous.betterhrbust.core.network.VpnExpiredException ||
                                nonRetryable.containsMatchIn(resource.message)
                            ) {
                                fatalError = true
                            }
                        }
                        is Resource.Loading -> Unit
                    }
                }
                if (success) return true
                if (fatalError) return false
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: com.glassous.betterhrbust.core.network.VpnExpiredException) {
                // 校外 aTrust 未连通或已过期时立即停止，不消耗多余的 AI 视觉识别次数
                return false
            } catch (_: Exception) {
                // 网络或识别异常计入 3 次上限
            }
        }
        return false
    }

    /**
     * 登录教务系统。
     *
     * @param rememberPassword 用户在登录页勾选「记住密码」时为 true：
     *   登录成功后把密码混淆后存入本地，供下次打开自动填入；未勾选则清除本机已保存的密码。
     */
    fun login(
        username: String,
        password: String,
        captcha: String,
        rememberPassword: Boolean = false
    ): Flow<Resource<StudentContext>> = flow {
<<<<<<< HEAD
        awaitPendingLogout()
        client.invalidateSessionRequests()
        synchronized(promptLock) { sessionGeneration.incrementAndGet() }
=======
        val attempt = synchronized(promptLock) { sessionGeneration.incrementAndGet() }
>>>>>>> pr-merge-114
        emit(Resource.Loading)
        try {
            val previous = prefs.preferencesFlow.firstOrNull()
            requireCurrentAuthAttempt(attempt)
            if (needsAccountPreparation(previous?.username, preparedLoginAccount, username, client.hasActiveSession())) {
                client.logout()
                identityCommit.withLock {
                    requireCurrentAuthAttempt(attempt)
                    preparedLoginAccount = username
                    _isSessionExpired.value = true
                    prefs.setSessionState(expired = true, expected = previous)
                }
                emit(Resource.Error("账号已切换，请填写新验证码后登录"))
                return@flow
            }
            val responseHtml = client.login(username, password, captcha)
            requireCurrentAuthAttempt(attempt)
            if (AcademicParsers.isLoginPage(responseHtml)) {
                val errorReason = AcademicParsers.parseLoginFailureReason(responseHtml)
                emit(Resource.Error(errorReason))
                return@flow
            }

            val profile = fetchPersonalInfo()
            requireCurrentAuthAttempt(attempt)
            if (profile.studentNumber.trim() != username.trim()) {
                client.logout()
                requireCurrentAuthAttempt(attempt)
                emit(Resource.Error("教务返回的账号与输入学号不一致，请刷新验证码重新登录"))
                return@flow
            }
            val studentContext = fetchStudentContext()
            requireCurrentAuthAttempt(attempt)

            identityCommit.withLock {
                requireCurrentAuthAttempt(attempt)
                val isSameStudent = !previous?.studentId.isNullOrEmpty() &&
                    previous?.studentId == studentContext.studentId
                database.withTransaction {
                    requireCurrentAuthAttempt(attempt)
                    if (!isSameStudent) {
                        database.timetableDao().clear(studentContext.studentId)
                        database.timetableOverrideDao().clear(studentContext.studentId)
                        database.scoreDao().clear(studentContext.studentId)
                        database.examDao().clear(studentContext.studentId)
                        database.curriculumDao().clear(studentContext.studentId)
                        database.currentCoursesDao().clear(studentContext.studentId)
                    }
                    if (studentContext.courses.isNotEmpty()) {
                        val semesterId = com.glassous.betterhrbust.core.util.SchoolCalendar.normalizeSemesterId(
                            studentContext.year,
                            studentContext.term
                        ).orEmpty()
                        database.currentCoursesDao().insert(
                            CurrentCoursesEntity(
                                studentId = studentContext.studentId,
                                json = kotlinx.serialization.json.Json.encodeToString(studentContext.courses),
                                semesterId = semesterId
                            )
                        )
                    }
                    database.profileDao().insert(ProfileEntity(studentNumber = username, json = kotlinx.serialization.json.Json.encodeToString(profile)))
                    requireCurrentAuthAttempt(attempt)
                }
                // 发布新账号后，登录页会被卸载。将会话提交和同步派发一起完成。
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    requireCurrentAuthAttempt(attempt)
                    val saved = prefs.saveAuthIfCurrent(
                        username = username,
                        studentId = studentContext.studentId,
                        year = studentContext.year,
                        term = studentContext.term,
                        realName = profile.realName,
                        isCurrent = { sessionGeneration.get() == attempt }
                    )
                    if (!saved) requireCurrentAuthAttempt(attempt)
                    requireCurrentAuthAttempt(attempt)
                    if (rememberPassword) prefs.setSavedCredential(username, password)
                    else prefs.clearSavedCredential()
                    synchronized(promptLock) {
                        requireCurrentAuthAttempt(attempt)
                        preparedLoginAccount = null
                        _isSessionExpired.value = false
                        _shouldPromptReLogin.value = false
                        _sessionPromptDismissed.value = false
                        pendingManualPrompt = false
                        promptDecided = false
                    }
                    val committed = prefs.preferencesFlow.firstOrNull()
                    synchronized(promptLock) {
                        requireCurrentAuthAttempt(attempt)
                        committed?.takeIf { it.studentId == studentContext.studentId && it.username == username }
                            ?.let { onLoginCommitted?.invoke(it) }
                    }
                }
            }
            requireCurrentAuthAttempt(attempt)
            emit(Resource.Success(studentContext))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(Resource.Error(e.message ?: "登录请求发生异常", e))
        }
    }

    // Once confirmed, logout is owned by the repository rather than a
    // settings screen's coroutine. Navigating away must not cancel local cleanup.
    private val logoutLock = Any()
    private var pendingLogout: Deferred<Resource<Unit>>? = null

    /** A newly opened login page must not fetch a CAPTCHA while the old
     * confirmed logout can still clear its session Cookie. */
    private suspend fun awaitPendingLogout() {
        val operation = synchronized(logoutLock) {
            pendingLogout?.takeUnless { it.isCompleted }
        }
        operation?.await()
    }

    fun logout(): Flow<Resource<Unit>> = flow {
        val operation = synchronized(logoutLock) {
            pendingLogout?.takeUnless { it.isCompleted } ?: run {
                client.invalidateSessionRequests()
                val attempt = synchronized(promptLock) { sessionGeneration.incrementAndGet() }
                preparedLoginAccount = null
                scope.async { performLogout(attempt) }.also { pendingLogout = it }
            }
        }
        emit(Resource.Loading)
        emit(operation.await())
    }

    private suspend fun performLogout(attempt: Long): Resource<Unit> {
        val studentId = try {
            prefs.preferencesFlow.firstOrNull()?.studentId.orEmpty()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Still invalidate the network session and attempt local logout.
            ""
        }
        try {
            client.logout()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Remote logout failure does not prevent local cleanup.
        }
        if (sessionGeneration.get() != attempt) {
            return Resource.Error("退出操作已被更新的账号操作取代")
        }
        return try {
            val committed = identityCommit.withLock {
                if (sessionGeneration.get() != attempt) return@withLock false
                val currentStudentId = prefs.preferencesFlow.firstOrNull()?.studentId.orEmpty().ifEmpty { studentId }
                try {
                    if (currentStudentId.isNotEmpty()) {
                        database.timetableDao().clear(currentStudentId)
                        database.timetableOverrideDao().clear(currentStudentId)
                        database.scoreDao().clear(currentStudentId)
                        database.examDao().clear(currentStudentId)
                        database.curriculumDao().clear(currentStudentId)
                        database.currentCoursesDao().clear(currentStudentId)
                    }
                    database.profileDao().clearAll()
                    database.noticeDao().clearAll()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Keep the existing behavior: a cache cleanup failure must not block logout.
                }
                if (sessionGeneration.get() != attempt) return@withLock false
                // The auth-state observer may remove the current screen immediately.
                // All final side effects are already independent of that screen.
                prefs.clearSession()
                synchronized(promptLock) {
                    if (sessionGeneration.get() != attempt) return@withLock false
                    _isSessionExpired.value = false
                    _shouldPromptReLogin.value = false
                    _sessionPromptDismissed.value = false
                    pendingManualPrompt = false
                    promptDecided = false
                }
                true
            }
            if (committed && sessionGeneration.get() == attempt) Resource.Success(Unit)
            else Resource.Error("退出操作已被更新的账号操作取代")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // The local session has not been cleared. Do not report success or navigate.
            _isSessionExpired.value = true
            Resource.Error("退出登录失败，请重试", e)
        }
    }
}
