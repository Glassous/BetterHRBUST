package com.glassous.betterhrbust.feature.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.scale
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.CancelledCourseEntry
import com.glassous.betterhrbust.core.model.CustomCourseEntry
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableRescheduleEntry
import com.glassous.betterhrbust.core.notify.ClassReminderTicker
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.util.SchoolCalendar
import com.glassous.betterhrbust.core.util.TeachingWeek
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.widget.TimetableWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class AiAssistantViewModel : ViewModel() {

    private val app: BetterHrbustApp get() = BetterHrbustApp.instance
    private val configStore: AiAssistantConfigStore by lazy { AiAssistantConfigStore(app) }
    private val historyStore: AiChatHistoryStore by lazy { AiChatHistoryStore(app.database.aiChatSessionDao()) }
    private val transport: AiChatTransport by lazy { DeepSeekAssistantClient() }

    var settings by mutableStateOf(AiAssistantConfigStore.peekCachedSettings() ?: AiAssistantSettings())
        private set

    var messages by mutableStateOf<List<AiChatMessage>>(emptyList())
        private set

    var historySessions by mutableStateOf<List<AiChatSessionSummary>>(emptyList())
        private set

    var currentSessionId by mutableStateOf<String?>(null)
        private set

    var inputText by mutableStateOf("")

    var isResponding by mutableStateOf(false)
        private set

    var isDecodingImage by mutableStateOf(false)
        private set

    var pendingBitmap by mutableStateOf<Bitmap?>(null)
        private set

    var pendingCropRange by mutableStateOf(0f..1f)

    var transientToast by mutableStateOf("")

    private var wireHistory = mutableListOf<WireMessage>()
    private var academicContext: AiAcademicContext? = null
    private var currentSessionCreatedAt: Long? = null
    private var activeJob: Job? = null
    private var historyObserverJob: Job? = null
    private var observedStudentId: String? = null
    private var boundStudentId: String? = null
    private val ownedThumbnails = mutableListOf<Bitmap>()

    init {
        refreshSettingsAndWelcome(deferForTransition = true)
    }

    fun refreshSettingsAndWelcome(deferForTransition: Boolean = false) {
        viewModelScope.launch {
            // 配置读取移至 IO 线程，避免首帧阻塞在 SharedPreferences / Keystore 文件探测
            val loadedSettings = withContext(Dispatchers.IO) { configStore.loadSettings() }
            settings = loadedSettings

            // 首次进入页面时避开前 140ms 共享元素展开关键帧，避免状态切换引发 GC 抖动
            if (deferForTransition) {
                delay(140L)
            }

            val studentId = resolveStudentId()
            val prev = boundStudentId
            if (prev != null && prev != studentId) {
                resetConversationInternal(keepToast = false)
                transientToast = "检测到账号已切换，已重置对话"
            }
            boundStudentId = studentId
            ensureHistoryObserved(studentId)
        }
    }

    private fun ensureHistoryObserved(studentId: String) {
        if (observedStudentId == studentId && historyObserverJob?.isActive == true) return
        observedStudentId = studentId
        historyObserverJob?.cancel()
        historyObserverJob = viewModelScope.launch {
            historyStore.observeSessions(studentId).collect { sessions ->
                historySessions = sessions
            }
        }
    }

    /** 仅读取当前登录学号（用于历史对话按学号隔离），不再为已移除的欢迎页上下文标签计算课表与 GPA。 */
    private suspend fun resolveStudentId(): String = withContext(Dispatchers.IO) {
        app.preferencesManager.preferencesFlow.first().studentId
    }

    fun saveSettings(
        apiKeyInput: String,
        clearKey: Boolean,
        baseUrl: String,
        model: String,
        sendMaskedProfile: Boolean,
        autoFillCaptcha: Boolean = settings.autoFillCaptcha,
        silentLogin: Boolean = settings.silentLogin
    ) {
        if (clearKey) {
            configStore.clearApiKey()
        } else if (apiKeyInput.isNotBlank()) {
            configStore.saveApiKey(apiKeyInput.trim())
        }
        settings = configStore.savePreferences(
            baseUrl = baseUrl,
            model = model,
            sendMaskedProfile = sendMaskedProfile,
            autoFillCaptcha = autoFillCaptcha,
            silentLogin = silentLogin
        )
        // 隐私开关或模型变更时更新 system prompt
        if (wireHistory.isNotEmpty()) {
            viewModelScope.launch {
                val snap = loadSnapshot()
                wireHistory[0] = WireMessage(role = "system", text = buildSystemPrompt(snap))
            }
        }
    }

    fun pickImage(context: Context, uri: Uri) {
        viewModelScope.launch {
            isDecodingImage = true
            try {
                val decoded = withContext(Dispatchers.IO) {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val longest = maxOf(info.size.width, info.size.height).coerceAtLeast(1)
                        val ratio = (2048.0 / longest).coerceAtMost(1.0)
                        decoder.setTargetSize(
                            (ratio * info.size.width).roundToInt().coerceAtLeast(1),
                            (ratio * info.size.height).roundToInt().coerceAtLeast(1)
                        )
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                }
                replacePendingBitmap(decoded)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                transientToast = "读取图片失败，请重新选择"
            } finally {
                isDecodingImage = false
            }
        }
    }

    fun clearPendingImage() {
        replacePendingBitmap(null)
    }

    fun resetCropRange() {
        pendingCropRange = 0f..1f
    }

    fun stopGeneration() {
        activeJob?.cancel()
        activeJob = null
        isResponding = false
        messages = messages.map { msg ->
            if (msg is AiChatMessage.Assistant && msg.isLoading) {
                msg.copy(
                    isLoading = false,
                    markdown = msg.markdown.ifBlank { "已停止本次生成。" },
                    toolTraces = msg.toolTraces.map { it.copy(isRunning = false) }
                )
            } else msg
        }
    }

    fun startNewChat() {
        resetConversationInternal(keepToast = false)
        refreshSettingsAndWelcome()
    }

    // “我的”也能修改配置。冷启动尚无缓存时等待读取结果，避免按占位值打开错误的子页。
    suspend fun settingsForPanel(): AiAssistantSettings {
        settings = AiAssistantConfigStore.peekCachedSettings()
            ?: withContext(Dispatchers.IO) { configStore.loadSettings() }
        return settings
    }

    fun readApiKey(): String = configStore.readApiKey()

    fun loadHistorySession(sessionId: String) {
        if (isResponding) {
            activeJob?.cancel()
            activeJob = null
            isResponding = false
        }
        viewModelScope.launch {
            val loaded = historyStore.loadSession(sessionId)
            if (loaded == null) {
                transientToast = "该历史对话不存在或已被删除"
                return@launch
            }
            resetConversationInternal(keepToast = false)
            currentSessionId = loaded.id
            currentSessionCreatedAt = loaded.createdAt
            wireHistory.addAll(loaded.wireHistory)
            messages = loaded.messages
        }
    }

    fun deleteHistorySession(sessionId: String) {
        viewModelScope.launch {
            historyStore.deleteSession(sessionId)
            if (currentSessionId == sessionId) {
                resetConversationInternal(keepToast = false)
            }
        }
    }

    fun sendQuickPrompt(text: String) {
        inputText = text
        sendMessage()
    }

    fun canAnswerLocalAcademicInput(): Boolean =
        pendingBitmap == null && looksLikeLocalAcademicQuestion(inputText, academicContext)

    fun sendMessage() {
        if (isResponding || isDecodingImage) return
        val text = inputText.trim()
        val imageBmp = pendingBitmap
        val cropRange = pendingCropRange
        if (text.isBlank() && imageBmp == null) return

        val mayBeLocal = imageBmp == null && looksLikeLocalAcademicQuestion(text, academicContext)
        val previousAcademicContext = academicContext
        val stableWire = wireHistory.toList()
        val startingOwner = boundStudentId
        val latestSettings = configStore.loadSettings()
        settings = latestSettings
        val apiKey = if (mayBeLocal) "" else runCatching { configStore.readApiKey() }.getOrDefault("")
        if (!mayBeLocal && apiKey.isBlank()) {
            messages = messages + AiChatMessage.Error(
                message = "未读取到 API Key，请打开设置填写或重新保存。",
                showSettingsAction = true
            )
            return
        }
        if (imageBmp != null && !latestSettings.supportsVision) {
            messages = messages + AiChatMessage.Error(
                message = "当前模型 ${latestSettings.model} 不支持图片输入，请在右上角设置切换为 deepseek-flash。",
                showSettingsAction = true
            )
            return
        }

        // 取出待发图片：生成轻缩略图留在消息气泡里，原图编码完后立即回收
        val bubbleThumb = imageBmp?.let { createBubbleThumbnail(it, cropRange) }
        if (bubbleThumb != null) ownedThumbnails.add(bubbleThumb)

        val displayUserText = text.ifBlank { "请帮我识别这张图片的内容" }
        val userMsg = AiChatMessage.User(
            text = displayUserText,
            thumbnail = bubbleThumb,
            hadImage = imageBmp != null
        )
        val assistantId = "a_${java.util.UUID.randomUUID()}"
        val assistantPlaceholder = AiChatMessage.Assistant(
            id = assistantId,
            isLoading = true
        )

        inputText = ""
        pendingBitmap = null
        pendingCropRange = 0f..1f
        messages = messages + userMsg + assistantPlaceholder
        isResponding = true

        activeJob = viewModelScope.launch {
            try {
                val base64Jpeg = if (imageBmp != null) {
                    withContext(Dispatchers.IO) {
                        try {
                            encodeCroppedJpeg(imageBmp, cropRange)
                        } finally {
                            if (!imageBmp.isRecycled) imageBmp.recycle()
                        }
                    }
                } else null

                val snapshot = loadSnapshot().copy(sendMaskedProfile = latestSettings.sendMaskedProfile)
                fun stillCurrent(): Boolean = messages.any { it.id == assistantId && it is AiChatMessage.Assistant && it.isLoading } &&
                    (startingOwner == null || boundStudentId == startingOwner && snapshot.studentId == startingOwner)
                if (!stillCurrent()) throw CancellationException("AI turn changed")

                val local = if (mayBeLocal) answerAiAcademicQuestion(text, snapshot, previousAcademicContext) else null
                if (local != null) {
                    academicContext = local.context
                    val history = stableWire.toMutableList()
                    val system = WireMessage("system", adaptiveAiSystemPrompt(snapshot, AiTaskKind.QuickAcademic))
                    if (history.firstOrNull()?.role == "system") history[0] = system else history.add(0, system)
                    history.add(WireMessage("user", text))
                    history.add(WireMessage("assistant", local.text))
                    wireHistory = history
                    updateAssistant(assistantId) {
                        val traces = local.toolName?.let { name ->
                            listOf(ToolCallTrace(toolName = name, label = AiAssistantToolset.toolDisplayName(name),
                                summary = "本地缓存", isRunning = false))
                        }.orEmpty()
                        it.copy(markdown = local.text, toolTraces = traces, isLoading = false)
                    }
                } else {
                    academicContext = null
                    val requestKey = if (mayBeLocal) runCatching { configStore.readApiKey() }.getOrDefault("") else apiKey
                    if (requestKey.isBlank()) {
                        inputText = text
                        messages = messages.filterNot { it.id == assistantId || it.id == userMsg.id } +
                            AiChatMessage.Error(message = "此问题需要 AI 接口，请先设置 API Key。", showSettingsAction = true)
                        return@launch
                    }
                    val result = AiModelTurnEngine(transport).run(
                        settings = latestSettings, apiKey = requestKey, text = text, imageBase64Jpeg = base64Jpeg,
                        stableWire = stableWire, initialSnapshot = snapshot, freshSnapshot = { loadSnapshot() },
                        stillCurrent = { stillCurrent() },
                        onUpdate = { markdown, traces, proposals ->
                            withContext(Dispatchers.Main.immediate) {
                                if (stillCurrent()) updateAssistant(assistantId) {
                                    it.copy(markdown = markdown ?: it.markdown, toolTraces = traces, proposals = proposals)
                                }
                            }
                        }
                    )
                    if (!stillCurrent()) throw CancellationException("AI turn changed")
                    wireHistory = result.wireHistory.toMutableList()
                    updateAssistant(assistantId) {
                        it.copy(markdown = result.markdown, toolTraces = result.traces, proposals = result.proposals, isLoading = false)
                    }
                }

                try {
                    persistCurrentSessionIfReady(snapshot.studentId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    transientToast = "回复已完成，历史保存失败"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (imageBmp != null && !imageBmp.isRecycled) imageBmp.recycle()
                messages = messages.filterNot { it.id == assistantId } + AiChatMessage.Error(
                    message = e.message ?: "请求失败，请检查网络或 API Key 后重试",
                    showSettingsAction = (e.message.orEmpty().contains("Key", ignoreCase = true) ||
                        e.message.orEmpty().contains("模型"))
                )
            } finally {
                isResponding = false
                activeJob = null
            }
        }
    }

    fun selectMoveCandidate(messageId: String, proposalId: String, cell: TimetableCell) {
        updateProposal(messageId, proposalId) { prop ->
            if (prop is TimetableActionProposal.MoveCourse) {
                val srcSummary = "第 ${prop.sourceWeek} 周 ${AiAssistantPrompt.weekdayCn(cell.day)} · 第 ${cell.sectionIndex} 大节 · ${cell.location.ifBlank { "待定教室" }}"
                prop.copy(
                    courseName = cell.courseName,
                    sourceCell = cell,
                    sourceSummary = srcSummary,
                    location = prop.location.ifBlank { cell.location },
                    teacher = prop.teacher.ifBlank { cell.teacher },
                    isRoomOnlyChange = prop.targetWeek == prop.sourceWeek &&
                        prop.targetDay == cell.day &&
                        prop.targetSectionMode == "combine" &&
                        prop.targetCombineSection == cell.sectionIndex
                )
            } else prop
        }
    }

    fun dismissProposal(messageId: String, proposalId: String) {
        updateProposal(messageId, proposalId) { prop ->
            if (prop.status == ProposalStatus.PENDING || prop.status == ProposalStatus.FAILED) {
                prop.withStatus(ProposalStatus.DISMISSED, "已取消，未修改课表")
            } else prop
        }
        persistExistingSessionIfAny()
    }

    fun confirmProposal(messageId: String, proposalId: String) {
        val currentProp = findProposal(messageId, proposalId) ?: return
        if (currentProp.status != ProposalStatus.PENDING && currentProp.status != ProposalStatus.FAILED) return
        if (currentProp is TimetableActionProposal.MoveCourse && currentProp.sourceCell == null) {
            updateProposal(messageId, proposalId) {
                it.withStatus(ProposalStatus.FAILED, "请先在上方点选具体要调整的原课程")
            }
            return
        }

        updateProposal(messageId, proposalId) { it.withStatus(ProposalStatus.EXECUTING, "正在保存...") }

        viewModelScope.launch {
            var committed = false
            try {
                val prefs = app.preferencesManager.preferencesFlow.first()
                val studentId = prefs.studentId
                require(studentId.isNotBlank()) { "当前未登录教务账号，无法写入课表" }
                if (boundStudentId != null && boundStudentId != studentId) {
                    error("检测到账号已切换，请新建对话后再操作")
                }

                val repo = app.academicRepository
                app.database.withTransaction {
                    when (currentProp) {
                        is TimetableActionProposal.AddCourse -> {
                            currentProp.weeks.forEach { w ->
                                repo.upsertCustomCourse(
                                    studentId,
                                    CustomCourseEntry(
                                        id = "",
                                        category = currentProp.category,
                                        courseName = currentProp.courseName,
                                        location = currentProp.location,
                                        teacher = currentProp.teacher,
                                        week = w,
                                        day = currentProp.day,
                                        timeMode = currentProp.timeMode,
                                        slotType = currentProp.slotType,
                                        slotPeriod = currentProp.slotPeriod,
                                        slotSpan = currentProp.slotSpan,
                                        startTime = currentProp.startTime,
                                        endTime = currentProp.endTime,
                                        note = currentProp.note
                                    )
                                )
                            }
                        }

                        is TimetableActionProposal.MoveCourse -> {
                            val cell = checkNotNull(currentProp.sourceCell) { "未选定原课程" }
                            val match = TimetableOverrides.buildRescheduleSourceMatch(cell)
                            repo.upsertTimetableReschedule(
                                studentId,
                                TimetableRescheduleEntry(
                                    id = "",
                                    week = currentProp.sourceWeek,
                                    targetWeek = currentProp.targetWeek,
                                    sourceMatch = match,
                                    targetDay = currentProp.targetDay,
                                    targetSectionMode = currentProp.targetSectionMode,
                                    targetCombineSection = currentProp.targetCombineSection,
                                    targetBaseSection = currentProp.targetBaseSection,
                                    location = currentProp.location,
                                    teacher = currentProp.teacher,
                                    note = currentProp.note
                                )
                            )
                        }

                        is TimetableActionProposal.DeleteOrRestore -> {
                            when (currentProp.kind) {
                                DeleteRestoreKind.DELETE_CUSTOM ->
                                    repo.removeCustomCourse(studentId, currentProp.targetId)

                                DeleteRestoreKind.CANCEL_SCHEDULED -> {
                                    val match = checkNotNull(currentProp.sourceMatch) { "缺少原课程匹配信息" }
                                    repo.upsertCancelledCourse(
                                        studentId,
                                        CancelledCourseEntry(
                                            id = "",
                                            week = currentProp.week,
                                            sourceMatch = match,
                                            reason = currentProp.reason
                                        )
                                    )
                                }

                                DeleteRestoreKind.RESTORE_RESCHEDULE ->
                                    repo.removeTimetableReschedule(studentId, currentProp.targetId)

                                DeleteRestoreKind.RESTORE_CANCELLED ->
                                    repo.removeCancelledCourse(studentId, currentProp.targetId)
                            }
                        }
                    }
                }
                committed = true

                val widgetOk = runCatching { TimetableWidgetUpdater.refreshAllWidgets(app) }.isSuccess
                val reminderOk = runCatching { ClassReminderTicker.evaluateOnce(app, forceReschedule = true) }.isSuccess
                val okMsg = if (widgetOk && reminderOk) {
                    "已写入课表，小组件与上课提醒已同步"
                } else {
                    "已写入课表（小组件或提醒刷新异常，可手动刷新）"
                }
                updateProposal(messageId, proposalId) { it.withStatus(ProposalStatus.APPLIED, okMsg) }
                persistExistingSessionIfAny()
                refreshSettingsAndWelcome()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (committed) {
                    updateProposal(messageId, proposalId) {
                        it.withStatus(ProposalStatus.APPLIED, "已写入课表，后续刷新异常")
                    }
                } else {
                    updateProposal(messageId, proposalId) {
                        it.withStatus(ProposalStatus.FAILED, e.message ?: "保存失败，请重试")
                    }
                }
            }
        }
    }

    private suspend fun loadSnapshot(): AcademicAssistantSnapshot = withContext(Dispatchers.IO) {
        val prefs = app.preferencesManager.preferencesFlow.first()
        val repo = app.academicRepository
        val campusNow = ZonedDateTime.now(ZoneId.of("Asia/Shanghai")).toLocalDateTime()
        val today = campusNow.toLocalDate()
        val semesterScope = prefs.currentSemesterScope()
        val maxWeeks = (semesterScope?.teachingWeeks ?: prefs.semesterTeachingWeeks).coerceIn(1, 26)
        val firstMonday = semesterScope?.startDate ?: when {
            prefs.year.isBlank() -> AiAssistantToolset.resolveSemesterFirstMonday(
                today, prefs.currentWeek, prefs.currentWeekReferenceDate, maxWeeks
            )
            prefs.currentSemesterId != null -> TeachingWeek.mondayForWeek(
                referenceWeek = prefs.currentWeek, referenceDate = prefs.currentWeekReferenceDate,
                selectedWeek = 1, maxWeeks = maxWeeks
            )
            else -> null
        }
        val currentWeek = prefs.teachingWeekOn(today)?.takeIf { it in 1..maxWeeks }
            ?: semesterScope?.teachingWeeks?.coerceIn(1, maxWeeks)
            ?: prefs.currentWeek.coerceIn(1, maxWeeks)
        val semesterName = SchoolCalendar.semesterFor(prefs.year, prefs.term)?.label
            ?: prefs.currentSemesterId?.let { id -> id.substringBefore('-') + if (id.endsWith("-1")) " 春" else " 秋" }
            ?: if (prefs.year.isBlank()) SchoolCalendar.semesterOn(today)?.label.orEmpty() else ""
        val lastSyncText = if (prefs.lastLoginAt > 0L) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).apply {
                timeZone = java.util.TimeZone.getTimeZone("Asia/Shanghai")
            }.format(Date(prefs.lastLoginAt))
        } else "本地缓存"

        val sid = prefs.studentId
        val uname = prefs.username
        coroutineScope {
            val timetableDef = async { repo.getCachedTimetableOnce(sid) }
            val overridesDef = async { repo.getTimetableOverridesSnapshot(sid) }
            val scoresDef = async { repo.getCachedScoresOnce(sid)?.scores }
            val examsDef = async { repo.getCachedExamsOnce(sid) }
            val curriculumDef = async { repo.getCachedCurriculumOnce(sid) }
            val currentCoursesDef = async { repo.getCachedCurrentCoursesOnce(sid) }
            val profileDef = async { repo.getCachedProfileOnce(uname) }
            val noticesDef = async { repo.getCachedNoticesOnce() }
            val rawExams = examsDef.await()
            AcademicAssistantSnapshot(
                studentId = sid,
                username = uname,
                today = today,
                currentWeek = currentWeek,
                maxTeachingWeeks = maxWeeks,
                semesterName = semesterName,
                firstMonday = firstMonday,
                lastSyncText = lastSyncText,
                sendMaskedProfile = configStore.loadSettings().sendMaskedProfile,
                timetable = timetableDef.await(),
                overrides = TimetableOverrides.scopeToSemester(overridesDef.await(), semesterScope?.semesterId),
                scores = scoresDef.await(),
                exams = rawExams?.let { records ->
                    if (semesterScope == null) records else TimetableOverrides.filterExamsForSemester(records, semesterScope)
                },
                curriculum = curriculumDef.await(),
                currentCourses = currentCoursesDef.await(),
                profile = profileDef.await(),
                notices = noticesDef.await(),
                semesterScope = semesterScope,
                campusNow = campusNow,
                unknownScopedExamDateCount = if (semesterScope != null) rawExams.orEmpty().count {
                    AcademicParsers.parseExamDateTime(it.time) == null
                } else 0
            )
        }
    }

    private fun buildSystemPrompt(snap: AcademicAssistantSnapshot): String = adaptiveAiSystemPrompt(snap)

    private fun updateAssistant(
        assistantId: String,
        transform: (AiChatMessage.Assistant) -> AiChatMessage.Assistant
    ) {
        messages = messages.map { msg ->
            if (msg is AiChatMessage.Assistant && msg.id == assistantId) transform(msg) else msg
        }
    }

    private fun findProposal(messageId: String, proposalId: String): TimetableActionProposal? {
        val msg = messages.firstOrNull { it.id == messageId } as? AiChatMessage.Assistant ?: return null
        return msg.proposals.firstOrNull { it.id == proposalId }
    }

    private fun updateProposal(
        messageId: String,
        proposalId: String,
        transform: (TimetableActionProposal) -> TimetableActionProposal
    ) {
        updateAssistant(messageId) { msg ->
            msg.copy(
                proposals = msg.proposals.map { p -> if (p.id == proposalId) transform(p) else p }
            )
        }
    }

    private fun replacePendingBitmap(next: Bitmap?) {
        val old = pendingBitmap
        pendingBitmap = next
        pendingCropRange = 0f..1f
        if (old != null && old !== next && !old.isRecycled) {
            old.recycle()
        }
    }

    private suspend fun persistCurrentSessionIfReady(studentId: String) {
        val saved = historyStore.saveOrUpdateSession(
            sessionId = currentSessionId,
            studentId = studentId,
            messages = messages,
            wireHistory = wireHistory,
            existingCreatedAt = currentSessionCreatedAt
        )
        if (saved != null) {
            currentSessionId = saved.id
            currentSessionCreatedAt = saved.createdAt
        }
    }

    private fun persistExistingSessionIfAny() {
        val sid = currentSessionId ?: return
        val studentId = boundStudentId ?: return
        viewModelScope.launch {
            historyStore.saveOrUpdateSession(
                sessionId = sid,
                studentId = studentId,
                messages = messages,
                wireHistory = wireHistory,
                existingCreatedAt = currentSessionCreatedAt
            )
        }
    }

    private fun resetConversationInternal(keepToast: Boolean) {
        academicContext = null
        activeJob?.cancel()
        activeJob = null
        isResponding = false
        currentSessionId = null
        currentSessionCreatedAt = null
        wireHistory.clear()
        messages = emptyList()
        replacePendingBitmap(null)
        ownedThumbnails.forEach { if (!it.isRecycled) it.recycle() }
        ownedThumbnails.clear()
        if (!keepToast) transientToast = ""
    }

    override fun onCleared() {
        resetConversationInternal(keepToast = false)
    }

    companion object {
        private fun encodeCroppedJpeg(source: Bitmap, range: ClosedFloatingPointRange<Float>): String {
            require(!source.isRecycled && source.width > 0 && source.height > 0) { "图片无效，请重新选择" }
            val firstY = (range.start * source.height).roundToInt().coerceIn(0, source.height - 1)
            val lastY = (range.endInclusive * source.height).roundToInt().coerceIn(firstY + 1, source.height)
            val cropHeight = (lastY - firstY).coerceAtLeast(1)

            var cropped: Bitmap? = null
            var scaled: Bitmap? = null
            try {
                val cut = Bitmap.createBitmap(source, 0, firstY, source.width, cropHeight)
                cropped = cut
                val maxDim = 1600
                val longest = maxOf(cut.width, cut.height)
                val target = if (longest > maxDim) {
                    val ratio = maxDim.toFloat() / longest
                    cut.scale(
                        (cut.width * ratio).roundToInt().coerceAtLeast(1),
                        (cut.height * ratio).roundToInt().coerceAtLeast(1)
                    ).also { scaled = it }
                } else cut
                val out = ByteArrayOutputStream()
                check(target.compress(Bitmap.CompressFormat.JPEG, 86, out)) { "图片压缩失败" }
                return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } finally {
                scaled?.let { if (it !== cropped && !it.isRecycled) it.recycle() }
                cropped?.let { if (it !== source && !it.isRecycled) it.recycle() }
            }
        }

        private fun createBubbleThumbnail(source: Bitmap, range: ClosedFloatingPointRange<Float>): Bitmap? {
            return runCatching {
                val firstY = (range.start * source.height).roundToInt().coerceIn(0, source.height - 1)
                val lastY = (range.endInclusive * source.height).roundToInt().coerceIn(firstY + 1, source.height)
                val cut = Bitmap.createBitmap(source, 0, firstY, source.width, (lastY - firstY).coerceAtLeast(1))
                val maxDim = 480
                val longest = maxOf(cut.width, cut.height)
                if (longest > maxDim) {
                    val ratio = maxDim.toFloat() / longest
                    val small = cut.scale(
                        (cut.width * ratio).roundToInt().coerceAtLeast(1),
                        (cut.height * ratio).roundToInt().coerceAtLeast(1)
                    )
                    // 当 range=0..1 且原图不可变时，Bitmap.createBitmap 可能直接返回 source 本身，绝不能误回收 source
                    if (cut !== source && small !== cut && !cut.isRecycled) cut.recycle()
                    small
                } else if (cut === source) {
                    source.copy(source.config ?: Bitmap.Config.ARGB_8888, false)
                } else cut
            }.getOrNull()
        }
    }
}
