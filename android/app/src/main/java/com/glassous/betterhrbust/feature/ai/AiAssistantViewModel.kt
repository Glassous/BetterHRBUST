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
import com.glassous.betterhrbust.core.util.SchoolCalendar
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.widget.TimetableWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class AiAssistantViewModel : ViewModel() {

    private val app: BetterHrbustApp get() = BetterHrbustApp.instance
    private val configStore: AiAssistantConfigStore by lazy { AiAssistantConfigStore(app) }
    private val historyStore: AiChatHistoryStore by lazy { AiChatHistoryStore(app.database.aiChatSessionDao()) }
    private val transport: AiChatTransport by lazy { DeepSeekAssistantClient() }
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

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
    private var currentSessionCreatedAt: Long? = null
    private var activeJob: Job? = null
    private var historyObserverJob: Job? = null
    private var observedStudentId: String? = null
    private var boundStudentId: String? = null
    var activeSemesterId by mutableStateOf("")
        private set
    private val ownedThumbnails = mutableListOf<Bitmap>()

    init {
        refreshSettingsAndWelcome(deferForTransition = true)
        viewModelScope.launch {
            app.preferencesManager.preferencesFlow.map { it.currentSemesterId.orEmpty() }.distinctUntilChanged().collect { semesterId ->
                val previous = activeSemesterId
                activeSemesterId = semesterId
                if (previous != semesterId && isResponding) {
                    stopGeneration()
                    transientToast = "学期已切换，请按当前课表重新提问"
                }
            }
        }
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

    fun sendMessage() {
        if (isResponding || isDecodingImage) return
        val text = inputText.trim()
        val imageBmp = pendingBitmap
        val cropRange = pendingCropRange
        if (text.isBlank() && imageBmp == null) return

        val latestSettings = configStore.loadSettings()
        settings = latestSettings
        val apiKey = configStore.readApiKey()
        if (apiKey.isBlank()) {
            messages = messages + AiChatMessage.Error(
                message = "尚未配置 DeepSeek API Key，请先点击下方按钮完成配置。",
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
        val assistantId = "a_${System.currentTimeMillis()}"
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

                val snapshot = loadSnapshot()
                if (wireHistory.isEmpty()) {
                    wireHistory.add(WireMessage(role = "system", text = buildSystemPrompt(snapshot)))
                } else {
                    wireHistory[0] = WireMessage(role = "system", text = buildSystemPrompt(snapshot))
                }

                // 清理更早历史轮次里的 base64 图片，节省流量与 token
                for (i in 1 until wireHistory.size) {
                    if (wireHistory[i].imageBase64Jpeg != null) {
                        wireHistory[i] = wireHistory[i].withoutImage()
                    }
                }

                val userWireIdx = wireHistory.size
                wireHistory.add(
                    WireMessage(
                        role = "user",
                        text = text.ifBlank { "请识别并分析这张图片的内容，涉及调课、补课、考试或课表信息请帮我整理并生成对应确认卡片。" },
                        imageBase64Jpeg = base64Jpeg
                    )
                )

                val toolDefs = AiAssistantToolset.buildToolDefinitions(latestSettings.sendMaskedProfile)
                val maxRounds = 8
                val collectedProposals = mutableListOf<TimetableActionProposal>()
                val traces = mutableListOf<ToolCallTrace>()
                var finalText = ""

                for (round in 1..maxRounds) {
                    val roundStreamBuffer = StringBuilder()
                    var lastStreamFlushAt = 0L
                    val result = transport.completeStreaming(
                        settings = latestSettings,
                        apiKey = apiKey,
                        messages = wireHistory,
                        tools = toolDefs,
                        onTextDelta = { delta ->
                            roundStreamBuffer.append(delta)
                            val now = System.currentTimeMillis()
                            if (now - lastStreamFlushAt >= 32L) {
                                lastStreamFlushAt = now
                                val snapshotText = roundStreamBuffer.toString()
                                withContext(Dispatchers.Main.immediate) {
                                    updateAssistant(assistantId) {
                                        it.copy(markdown = snapshotText)
                                    }
                                }
                            }
                        }
                    )

                    wireHistory.add(
                        WireMessage(
                            role = "assistant",
                            text = result.content,
                            toolCalls = result.toolCalls
                        )
                    )

                    if (result.toolCalls.isEmpty()) {
                        finalText = result.content.trim()
                        break
                    }

                    // 工具调用轮次如有少量过渡文本先清空，避免下一轮最终回复流式输出时拼接闪烁
                    if (roundStreamBuffer.isNotEmpty()) {
                        updateAssistant(assistantId) { it.copy(markdown = "") }
                    }

                    // 每轮工具调用都读取最新快照，确保实时反映课表状态
                    val freshSnapshot = loadSnapshot()
                    for (call in result.toolCalls) {
                        val trace = ToolCallTrace(
                            toolName = call.name,
                            label = AiAssistantToolset.toolDisplayName(call.name),
                            isRunning = true
                        )
                        traces.add(trace)
                        updateAssistant(assistantId) {
                            it.copy(toolTraces = traces.toList(), proposals = collectedProposals.toList())
                        }

                        val argsObj = parseToolArgs(call.argumentsJson)
                        val exec = if (argsObj != null) {
                            withContext(Dispatchers.Default) {
                                AiAssistantToolset.invoke(call.name, argsObj, freshSnapshot)
                            }
                        } else {
                            ToolExecutionResult(
                                jsonOutput = buildJsonObject {
                                    put("ok", false)
                                    put("error", "工具参数不是合法 JSON")
                                }.toString(),
                                displaySummary = "参数解析失败",
                                isError = true
                            )
                        }

                        if (exec.proposal != null) {
                            collectedProposals.add(exec.proposal)
                            val coalesced = AiAssistantToolset.coalesceProposals(collectedProposals)
                            if (coalesced.size != collectedProposals.size || coalesced != collectedProposals) {
                                collectedProposals.clear()
                                collectedProposals.addAll(coalesced)
                            }
                        }
                        val idx = traces.indexOfFirst { it.id == trace.id }
                        if (idx >= 0) {
                            traces[idx] = trace.copy(
                                summary = exec.displaySummary,
                                isRunning = false,
                                isError = exec.isError
                            )
                        }
                        updateAssistant(assistantId) {
                            it.copy(toolTraces = traces.toList(), proposals = collectedProposals.toList())
                        }

                        wireHistory.add(
                            WireMessage(
                                role = "tool",
                                toolCallId = call.id,
                                text = exec.jsonOutput
                            )
                        )
                    }

                    if (round == maxRounds) {
                        finalText = result.content.ifBlank {
                            if (collectedProposals.isNotEmpty()) {
                                "已为你准备好上方的课表变更确认卡片，请核对后点击「确认」。"
                            } else {
                                "本轮查询步骤较多已达到上限，请把需求拆小一步再试试。"
                            }
                        }
                    }
                }

                // 当轮完成后把本次 user 消息里的 base64 也折叠，避免下一轮继续重传
                if (userWireIdx in wireHistory.indices && wireHistory[userWireIdx].imageBase64Jpeg != null) {
                    wireHistory[userWireIdx] = wireHistory[userWireIdx].withoutImage()
                }

                updateAssistant(assistantId) {
                    it.copy(
                        markdown = finalText.ifBlank {
                            if (collectedProposals.isNotEmpty()) "已为你生成课表变更卡片，请核对后点击下方按钮确认保存。"
                            else "已完成处理。"
                        },
                        toolTraces = traces.map { t -> t.copy(isRunning = false) },
                        proposals = collectedProposals.toList(),
                        isLoading = false
                    )
                }

                // 仅当本轮成功完成回复后才保存/更新历史会话（新开对话或失败轮次绝不落盘）
                persistCurrentSessionIfReady(snapshot.studentId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (imageBmp != null && !imageBmp.isRecycled) imageBmp.recycle()
                // 若本轮失败且最后一条是孤立 user/tool，回退到上一轮稳定边界
                rollbackIncompleteTurn()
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
            if (prop is TimetableActionProposal.MoveCourse && aiProposalSemesterMatches(prop.semesterId, activeSemesterId)) {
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
        val owner = boundStudentId?.takeUnless { it.isBlank() } ?: return
        val currentProp = findProposal(messageId, proposalId) ?: return
        if (currentProp.status != ProposalStatus.PENDING && currentProp.status != ProposalStatus.FAILED) return
        if (!aiProposalSemesterMatches(currentProp.semesterId, activeSemesterId)) {
            updateProposal(messageId, proposalId) {
                it.withStatus(ProposalStatus.DISMISSED, "该方案所属学期已变更或未确认，请重新生成")
            }
            persistExistingSessionIfAny()
            return
        }
        val semesterId = currentProp.semesterId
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
                require(prefs.studentId == owner && boundStudentId == owner &&
                    aiProposalSemesterMatches(semesterId, prefs.currentSemesterId)) {
                    "账号或学期已变更，请重新生成方案"
                }
                val studentId = owner
                val repo = app.academicRepository
                app.database.withTransaction {
                    val verified = app.preferencesManager.preferencesFlow.first()
                    require(verified.studentId == owner && aiProposalSemesterMatches(semesterId, verified.currentSemesterId)) {
                        "账号或学期已变更，请重新生成方案"
                    }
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
                                        note = currentProp.note,
                                        semesterId = semesterId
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
                                    note = currentProp.note,
                                    semesterId = semesterId
                                )
                            )
                        }

                        is TimetableActionProposal.DeleteOrRestore -> {
                            when (currentProp.kind) {
                                DeleteRestoreKind.DELETE_CUSTOM -> {
                                    val current = TimetableOverrides.scopeToSemester(repo.getTimetableOverridesSnapshot(studentId), semesterId)
                                    require(current.customCourses.any { it.id == currentProp.targetId }) { "该学期已无此自定义课程，请重新查询" }
                                    repo.removeCustomCourse(studentId, currentProp.targetId, semesterId)
                                }

                                DeleteRestoreKind.CANCEL_SCHEDULED -> {
                                    val match = checkNotNull(currentProp.sourceMatch) { "缺少原课程匹配信息" }
                                    repo.upsertCancelledCourse(
                                        studentId,
                                        CancelledCourseEntry(
                                            id = "",
                                            week = currentProp.week,
                                            sourceMatch = match,
                                            reason = currentProp.reason,
                                            semesterId = semesterId
                                        )
                                    )
                                }

                                DeleteRestoreKind.RESTORE_RESCHEDULE -> {
                                    val current = TimetableOverrides.scopeToSemester(repo.getTimetableOverridesSnapshot(studentId), semesterId)
                                    require(current.reschedules.any { it.id == currentProp.targetId }) { "该学期已无此调课记录，请重新查询" }
                                    repo.removeTimetableReschedule(studentId, currentProp.targetId, semesterId)
                                }

                                DeleteRestoreKind.RESTORE_CANCELLED -> {
                                    val current = TimetableOverrides.scopeToSemester(repo.getTimetableOverridesSnapshot(studentId), semesterId)
                                    require(current.cancelledCourses.any { it.id == currentProp.targetId }) { "该学期已无此停课记录，请重新查询" }
                                    repo.removeCancelledCourse(studentId, currentProp.targetId, semesterId)
                                }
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
                if (boundStudentId == owner && messages.any { it.id == messageId }) {
                    updateProposal(messageId, proposalId) { it.withStatus(ProposalStatus.APPLIED, okMsg) }
                    persistExistingSessionIfAny()
                    refreshSettingsAndWelcome()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (boundStudentId != owner || messages.none { it.id == messageId }) return@launch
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
        val today = LocalDate.now()
        val maxWeeks = prefs.semesterTeachingWeeks.coerceIn(1, 26)
        val semesterScope = prefs.currentSemesterScope()
        val firstMonday = semesterScope?.startDate ?: AiAssistantToolset.resolveSemesterFirstMonday(
            today = today,
            currentWeek = prefs.currentWeek,
            referenceDate = prefs.currentWeekReferenceDate,
            maxTeachingWeeks = maxWeeks
        )
        val currentWeek = if (firstMonday != null) {
            val w = (java.time.temporal.ChronoUnit.DAYS.between(firstMonday, today) / 7 + 1).toInt()
            if (w in 1..maxWeeks) w else prefs.currentWeek.coerceIn(1, maxWeeks)
        } else {
            prefs.currentWeek.coerceIn(1, maxWeeks)
        }
        val semesterName = SchoolCalendar.semesterFor(prefs.year, prefs.term)?.label
            ?: listOf(prefs.year, if (prefs.term == "1") "春" else if (prefs.term == "2") "秋" else prefs.term)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        val lastSyncText = if (prefs.lastLoginAt > 0L) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(prefs.lastLoginAt))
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
                exams = TimetableOverrides.filterExamsForSemester(examsDef.await().orEmpty(), semesterScope),
                curriculum = curriculumDef.await(),
                currentCourses = currentCoursesDef.await(),
                profile = profileDef.await(),
                notices = noticesDef.await(),
                semesterId = prefs.currentSemesterId.orEmpty(),
                semesterScope = semesterScope
            )
        }
    }

    private fun buildSystemPrompt(snap: AcademicAssistantSnapshot): String =
        AiAssistantPrompt.buildSystemPrompt(
            today = snap.today,
            currentWeek = snap.currentWeek,
            maxTeachingWeeks = snap.maxTeachingWeeks,
            semesterName = snap.semesterName,
            firstMonday = snap.firstMonday,
            studentClass = snap.profile?.className.orEmpty(),
            sendMaskedProfile = snap.sendMaskedProfile
        )

    private fun parseToolArgs(raw: String): JsonObject? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null") return buildJsonObject {}
        return runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
    }

    private fun rollbackIncompleteTurn() {
        while (wireHistory.size > 1 && wireHistory.last().role != "assistant") {
            wireHistory.removeAt(wireHistory.lastIndex)
        }
        if (wireHistory.size > 1 && wireHistory.last().toolCalls.isNotEmpty()) {
            wireHistory.removeAt(wireHistory.lastIndex)
            while (wireHistory.size > 1 && wireHistory.last().role != "assistant") {
                wireHistory.removeAt(wireHistory.lastIndex)
            }
        }
    }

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
