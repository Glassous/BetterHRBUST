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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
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
    private val ownedThumbnails = mutableListOf<Bitmap>()
    private val historyGate = AiHistoryRequestGate()
    private val turnGate = AiHistoryRequestGate()
    private val imageGate = AiHistoryRequestGate()
    private var lastPersistTime = 0L
    private var academicContext: AiAcademicContext? = null

    init {
        refreshSettingsAndWelcome()
        // Observe owner changes even while the assistant stays open.
        viewModelScope.launch {
            app.preferencesManager.preferencesFlow.map { it.studentId }.distinctUntilChanged().collect { studentId ->
                val previous = boundStudentId
                if (previous != null && previous != studentId) {
                    resetConversationInternal(keepToast = false)
                    transientToast = "检测到账号已切换，已重置对话"
                }
                if (previous != studentId) {
                    boundStudentId = studentId
                    historySessions = emptyList()
                    ensureHistoryObserved(studentId)
                }
            }
        }
    }

    fun refreshSettingsAndWelcome() {
        viewModelScope.launch {
            settings = withContext(Dispatchers.IO) { configStore.loadSettings() }
        }
    }

    private fun ensureHistoryObserved(studentId: String) {
        if (observedStudentId == studentId && historyObserverJob?.isActive == true) return
        observedStudentId = studentId
        historyObserverJob?.cancel()
        historyObserverJob = if (studentId.isBlank()) null else viewModelScope.launch {
            historyStore.observeSessions(studentId).collect { sessions ->
                if (boundStudentId == studentId && observedStudentId == studentId) {
                    historySessions = sessions
                    lastPersistTime = maxOf(lastPersistTime, sessions.maxOfOrNull { it.updatedAt } ?: 0L)
                }
            }
        }
    }

    private suspend fun resolveStudentId(): String = withContext(Dispatchers.IO) {
        app.preferencesManager.preferencesFlow.first().studentId
    }

    private fun nextPersistTime(): Long {
        lastPersistTime = nextAiHistoryTime(lastPersistTime, System.currentTimeMillis())
        return lastPersistTime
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
        // The next send builds its system prompt from the current settings and owner.
    }

    fun pickImage(context: Context, uri: Uri) {
        val ticket = imageGate.begin(boundStudentId) ?: return
        isDecodingImage = true
        viewModelScope.launch {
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
                if (imageGate.accepts(ticket, boundStudentId) &&
                    resolveStudentId() == ticket.owner && imageGate.accepts(ticket, boundStudentId)
                ) replacePendingBitmap(decoded)
                else if (!decoded.isRecycled) decoded.recycle()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (imageGate.accepts(ticket, boundStudentId)) transientToast = "读取图片失败，请重新选择"
            } finally {
                if (imageGate.accepts(ticket, boundStudentId)) isDecodingImage = false
            }
        }
    }

    fun clearPendingImage() {
        imageGate.invalidate()
        isDecodingImage = false
        replacePendingBitmap(null)
    }

    fun resetCropRange() {
        pendingCropRange = 0f..1f
    }

    fun stopGeneration() {
        turnGate.invalidate()
        activeJob?.cancel()
        activeJob = null
        isResponding = false
        messages = messages.map { msg ->
            if (msg is AiChatMessage.Assistant && msg.isLoading) {
                msg.copy(
                    isLoading = false,
                    markdown = msg.markdown.ifBlank { "已停止本次生成。" },
                    toolTraces = msg.toolTraces.map { it.copy(isRunning = false) },
                    proposals = msg.proposals.map { proposal ->
                        if (proposal.status == ProposalStatus.PENDING || proposal.status == ProposalStatus.FAILED) {
                            proposal.withStatus(ProposalStatus.DISMISSED, "生成已停止，未保存方案")
                        } else proposal
                    }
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
        val ticket = historyGate.begin(boundStudentId) ?: return
        if (isResponding) stopGeneration()
        viewModelScope.launch {
            val loaded = try {
                historyStore.loadSession(sessionId, ticket.owner)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (historyGate.accepts(ticket, boundStudentId)) transientToast = "读取历史失败，请重试"
                return@launch
            }
            // Cancellation and the account flow are deliberately separate checks:
            // a slow DB read cannot reopen another account or override a newer action.
            if (!historyGate.accepts(ticket, boundStudentId) || resolveStudentId() != ticket.owner ||
                !historyGate.accepts(ticket, boundStudentId)) return@launch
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
        val owner = boundStudentId?.takeUnless { it.isBlank() } ?: return
        historyGate.invalidate()
        viewModelScope.launch {
            try {
                historyStore.deleteSession(sessionId, owner)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (boundStudentId == owner) transientToast = "删除历史失败，请重试"
                return@launch
            }
            if (boundStudentId == owner && currentSessionId == sessionId) {
                resetConversationInternal(keepToast = false)
            }
        }
    }

    fun sendQuickPrompt(text: String) {
        // A shortcut cannot silently replace an unfinished draft or attach a pending screenshot.
        if (isResponding || isDecodingImage || inputText.isNotBlank() || pendingBitmap != null) return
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
                message = "当前模型 ${latestSettings.model} 不支持图片输入，请打开设置选择支持图片的模型。",
                showSettingsAction = true
            )
            return
        }

        val turn = turnGate.begin(boundStudentId) ?: run {
            transientToast = "教务账号正在加载，请稍后发送"
            return
        }
        historyGate.invalidate()
        val turnWire = wireHistory.toMutableList()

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
                if (!turnGate.accepts(turn, boundStudentId) || snapshot.studentId != turn.owner) {
                    throw CancellationException("Account or turn changed")
                }
                val local = if (mayBeLocal) answerAiAcademicQuestion(text, snapshot, previousAcademicContext) else null
                if (local != null) {
                    academicContext = local.context
                    if (turnWire.isEmpty()) turnWire.add(WireMessage(role = "system", text = buildSystemPrompt(snapshot)))
                    else turnWire[0] = WireMessage(role = "system", text = buildSystemPrompt(snapshot))
                    turnWire.add(WireMessage(role = "user", text = text))
                    turnWire.add(WireMessage(role = "assistant", text = local.text))
                    wireHistory = turnWire
                    updateAssistant(assistantId) {
                        val traces = local.toolName?.let { name ->
                            listOf(ToolCallTrace(toolName = name, label = AiAssistantToolset.toolDisplayName(name),
                                summary = "本地缓存", isRunning = false))
                        }.orEmpty()
                        it.copy(markdown = local.text, toolTraces = traces, isLoading = false)
                    }
                    try {
                        persistCurrentSessionIfReady(turn)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        if (turnGate.accepts(turn, boundStudentId)) transientToast = "回复已完成，历史保存失败"
                    }
                    return@launch
                }
                academicContext = null
                val requestKey = if (mayBeLocal) runCatching { configStore.readApiKey() }.getOrDefault("") else apiKey
                if (requestKey.isBlank()) {
                    inputText = text
                    messages = messages.filterNot { it.id == assistantId || it.id == userMsg.id } +
                        AiChatMessage.Error(message = "此问题需要 AI 接口，请先设置 API Key。", showSettingsAction = true)
                    return@launch
                }

                val requestPolicy = chooseAiRequestPolicy(text, imageBmp != null)
                if (turnWire.isEmpty()) {
                    turnWire.add(WireMessage(role = "system", text = buildSystemPrompt(snapshot, requestPolicy.kind)))
                } else {
                    turnWire[0] = WireMessage(role = "system", text = buildSystemPrompt(snapshot, requestPolicy.kind))
                }

                // 清理更早历史轮次里的 base64 图片，节省流量与 token
                for (i in 1 until turnWire.size) {
                    if (turnWire[i].imageBase64Jpeg != null) {
                        turnWire[i] = turnWire[i].withoutImage()
                    }
                }

                val userWireIdx = turnWire.size
                turnWire.add(
                    WireMessage(
                        role = "user",
                        text = text.ifBlank { "请识别并分析这张图片的内容，涉及调课、补课、考试或课表信息请帮我整理并生成对应确认卡片。" },
                        imageBase64Jpeg = base64Jpeg
                    )
                )

                val toolDefs = selectedAiTools(AiAssistantToolset.buildToolDefinitions(latestSettings.sendMaskedProfile), requestPolicy)
                val allowedNames = toolDefs.mapNotNull { it.jsonObject["function"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull }.toSet()
                val maxRounds = if (toolDefs.isEmpty()) 0 else requestPolicy.maxToolRounds
                val toolResults = mutableMapOf<String, ToolExecutionResult>()
                var forceFinal = false
                val needsProtocolReasoning = officialAiReasoningEffort(latestSettings, requestPolicy) != null && toolDefs.isNotEmpty()
                val collectedProposals = mutableListOf<TimetableActionProposal>()
                val traces = mutableListOf<ToolCallTrace>()
                var finalText = ""

                for (round in 0..maxRounds) {
                    if (!turnGate.accepts(turn, boundStudentId)) return@launch
                    val finalRequest = forceFinal || round == maxRounds
                    val roundPolicy = requestPolicy.copy(forceFinal = finalRequest,
                        requireTool = round == 0 && requestPolicy.requiresToolForFacts && !finalRequest)
                    val roundStreamBuffer = StringBuilder()
                    var lastStreamFlushAt = 0L
                    val result = transport.completePlannedStreaming(
                        settings = latestSettings,
                        apiKey = requestKey,
                        messages = turnWire,
                        tools = toolDefs,
                        policy = roundPolicy,
                        onTextDelta = { delta ->
                            roundStreamBuffer.append(delta)
                            val now = System.currentTimeMillis()
                            if (now - lastStreamFlushAt >= 32L) {
                                lastStreamFlushAt = now
                                val snapshotText = roundStreamBuffer.toString()
                                withContext(Dispatchers.Main.immediate) {
                                    if (turnGate.accepts(turn, boundStudentId) &&
                                        (!requestPolicy.requiresToolForFacts || toolResults.isNotEmpty())
                                    ) updateAssistant(assistantId) { it.copy(markdown = snapshotText) }
                                }
                            }
                        }
                    )

                    if (!turnGate.accepts(turn, boundStudentId)) return@launch
                    if (result.finishReason in setOf("length", "content_filter")) {
                        finalText = if (result.finishReason == "length")
                            (if (requestPolicy.requiresToolForFacts && toolResults.isEmpty()) "" else result.content.trim() + "\n") +
                                "本轮达到回复长度上限，未执行未完整返回的工具调用。"
                        else "当前接口未返回完整回答，请尝试更具体的问题。"
                        break
                    }
                    if (result.toolCalls.isEmpty()) {
                        finalText = when {
                            requestPolicy.requiresToolForFacts && toolResults.isEmpty() ->
                                "本轮未取得需要的本地数据，请重新指定要查询的课程或项目。"
                            requestPolicy.requiresToolForFacts && toolResults.values.all { it.isError } ->
                                toolResults.values.mapNotNull { runCatching {
                                    json.parseToJsonElement(it.jsonOutput).jsonObject["error"]?.jsonPrimitive?.contentOrNull
                                }.getOrNull() }.distinct().joinToString("；").ifBlank { "本地暂时无法查询该数据，请同步后重试。" }
                            else -> result.content.trim()
                        }
                        turnWire.add(WireMessage(role = "assistant", text = finalText))
                        break
                    }
                    if (finalRequest) {
                        finalText = result.content.takeIf { it.isNotBlank() }
                            ?: "本轮已达到工具调用上限，请把剩余需求拆小一步再试。"
                        break
                    }
                    if (result.toolCalls.size > 12) {
                        finalText = "本次接口返回过多工具操作，请将需求拆成几项处理。"
                        break
                    }
                    if (result.toolCalls.any { it.id.isBlank() } || result.toolCalls.map { it.id }.distinct().size != result.toolCalls.size) {
                        finalText = "接口返回的工具编号不完整，请重试本轮。"
                        break
                    }
                    if (needsProtocolReasoning && result.providerReasoning == null) {
                        finalText = "当前接口未返回继续思考所需的协议字段，无法安全完成本轮，请重试。"
                        break
                    }
                    turnWire.add(
                        WireMessage(role = "assistant", text = result.content, toolCalls = result.toolCalls,
                            providerReasoning = result.providerReasoning.takeIf { needsProtocolReasoning })
                    )

                    // 工具调用轮次如有少量过渡文本先清空，避免下一轮最终回复流式输出时拼接闪烁
                    if (roundStreamBuffer.isNotEmpty()) {
                        updateAssistant(assistantId) { it.copy(markdown = "") }
                    }

                    // 每轮工具调用都读取最新快照，确保实时反映课表状态
                    val freshSnapshot = loadSnapshot().copy(sendMaskedProfile = latestSettings.sendMaskedProfile)
                    if (!turnGate.accepts(turn, boundStudentId) || freshSnapshot.studentId != turn.owner) {
                        throw CancellationException("Account or turn changed")
                    }
                    var newExecutions = 0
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
                        val key = argsObj?.let { aiToolCallKey(call.name, it) }
                        val cached = key?.let(toolResults::get)
                        val exec = when {
                            call.name !in allowedNames -> ToolExecutionResult(
                                jsonOutput = """{"ok":false,"error":"本轮未开放该工具"}""",
                                displaySummary = "该工具不适用于本轮", isError = true
                            )
                            argsObj == null -> ToolExecutionResult(
                                jsonOutput = """{"ok":false,"error":"工具参数不是合法 JSON"}""",
                                displaySummary = "参数解析失败", isError = true
                            )
                            cached != null -> cached
                            toolResults.size >= 12 -> ToolExecutionResult(
                                jsonOutput = """{"ok":false,"error":"本轮工具数量已达上限，请汇总已有结果或请用户拆分任务"}""",
                                displaySummary = "本轮工具数量已达上限", isError = true
                            )
                            else -> withContext(Dispatchers.Default) {
                                AiAssistantToolset.invoke(call.name, argsObj, freshSnapshot)
                            }.also { value ->
                                if (key != null) toolResults[key] = value
                                newExecutions++
                            }
                        }
                        if (!turnGate.accepts(turn, boundStudentId)) return@launch
                        if (exec.proposal != null && cached == null) {
                            collectedProposals.add(exec.proposal)
                            val coalesced = AiAssistantToolset.coalesceProposals(collectedProposals)
                            if (coalesced != collectedProposals) {
                                collectedProposals.clear()
                                collectedProposals.addAll(coalesced)
                            }
                        }
                        val idx = traces.indexOfFirst { it.id == trace.id }
                        if (idx >= 0) {
                            traces[idx] = trace.copy(
                                summary = if (cached != null) "复用本轮查询" else exec.displaySummary,
                                isRunning = false,
                                isError = exec.isError
                            )
                        }
                        updateAssistant(assistantId) {
                            it.copy(toolTraces = traces.toList(), proposals = collectedProposals.toList())
                        }

                        turnWire.add(
                            WireMessage(
                                role = "tool",
                                toolCallId = call.id,
                                text = exec.jsonOutput
                            )
                        )
                    }

                    if (newExecutions == 0 || toolResults.size >= 12) forceFinal = true
                }

                // 当轮完成后把本次 user 消息里的 base64 也折叠，避免下一轮继续重传
                if (userWireIdx in turnWire.indices && turnWire[userWireIdx].imageBase64Jpeg != null) {
                    turnWire[userWireIdx] = turnWire[userWireIdx].withoutImage()
                }

                if (!turnGate.accepts(turn, boundStudentId)) return@launch
                val displayReply = finalText.ifBlank {
                    if (collectedProposals.isNotEmpty()) "已为你生成课表变更卡片，请核对后点击下方按钮确认保存。"
                    else "已完成处理。"
                }
                // A tool-limited round must end at a valid assistant boundary.
                if (turnWire.lastOrNull()?.role != "assistant" || turnWire.lastOrNull()?.toolCalls?.isNotEmpty() == true) {
                    turnWire.add(WireMessage(role = "assistant", text = displayReply))
                } else if (turnWire.last().text.isBlank()) {
                    turnWire[turnWire.lastIndex] = WireMessage(role = "assistant", text = displayReply)
                }
                // Provider reasoning is only carried while this request round is active.
                wireHistory = DeepSeekAssistantClient.prepareOutgoingMessages(
                    turnWire.map(WireMessage::withoutReasoning)
                ).toMutableList()
                updateAssistant(assistantId) {
                    it.copy(
                        markdown = displayReply,
                        toolTraces = traces.map { t -> t.copy(isRunning = false) },
                        proposals = collectedProposals.toList(),
                        isLoading = false
                    )
                }

                // 仅当本轮成功完成回复后才保存/更新历史会话（新开对话或失败轮次绝不落盘）
                try {
                    persistCurrentSessionIfReady(turn)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (turnGate.accepts(turn, boundStudentId)) transientToast = "回复已完成，历史保存失败"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (imageBmp != null && !imageBmp.isRecycled) imageBmp.recycle()
                if (!turnGate.accepts(turn, boundStudentId)) return@launch
                // The incomplete turn only touched its private buffer.
                messages = messages.filterNot { it.id == assistantId } + AiChatMessage.Error(
                    message = e.message ?: "请求失败，请检查网络或 API Key 后重试",
                    showSettingsAction = (e.message.orEmpty().contains("Key", ignoreCase = true) ||
                        e.message.orEmpty().contains("模型"))
                )
            } finally {
                if (imageBmp != null && !imageBmp.isRecycled) imageBmp.recycle()
                if (turnGate.accepts(turn, boundStudentId)) {
                    isResponding = false
                    activeJob = null
                }
            }
        }
    }

    fun selectMoveCandidate(messageId: String, proposalId: String, cell: TimetableCell) {
        val assistant = messages.firstOrNull { it.id == messageId } as? AiChatMessage.Assistant ?: return
        if (assistant.isLoading) return
        updateProposal(messageId, proposalId) { prop ->
            if (prop is TimetableActionProposal.MoveCourse &&
                (prop.status == ProposalStatus.PENDING || prop.status == ProposalStatus.FAILED) &&
                prop.candidates.any { it.id == cell.id }
            ) {
                val srcSummary = "第 ${prop.sourceWeek} 周 ${AiAssistantPrompt.weekdayCn(cell.day)} · 第 ${cell.sectionIndex} 大节 · ${cell.location.ifBlank { "待定教室" }}"
                prop.copy(
                    courseName = cell.courseName,
                    sourceCell = cell,
                    sourceSummary = srcSummary,
                    status = ProposalStatus.PENDING,
                    statusMessage = "",
                    targetSummary = moveTargetWithLocation(prop.targetSummary, resolveMoveField(prop.location, cell.location)),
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
        // Capture the owner at the user action, not after a suspend point.
        val owner = boundStudentId?.takeUnless { it.isBlank() } ?: return
        val assistant = messages.firstOrNull { it.id == messageId } as? AiChatMessage.Assistant ?: return
        val currentProp = assistant.proposals.firstOrNull { it.id == proposalId } ?: return
        val pending = currentProp.status == ProposalStatus.PENDING || currentProp.status == ProposalStatus.FAILED
        val hasSource = currentProp !is TimetableActionProposal.MoveCourse || currentProp.sourceCell != null
        if (!proposalCanConfirm(assistant.isLoading, pending, hasSource)) {
            if (!assistant.isLoading && pending && !hasSource) {
                updateProposal(messageId, proposalId) {
                    it.withStatus(ProposalStatus.FAILED, "请先在上方点选具体要调整的原课程")
                }
            }
            return
        }

        updateProposal(messageId, proposalId) { it.withStatus(ProposalStatus.EXECUTING, "正在保存...") }

        viewModelScope.launch {
            var committed = false
            try {
                val prefs = app.preferencesManager.preferencesFlow.first()
                require(prefs.studentId == owner && boundStudentId == owner) {
                    "检测到账号已切换，请新建对话后再操作"
                }
                val studentId = owner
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
                                    location = resolveMoveField(currentProp.location, cell.location),
                                    teacher = resolveMoveField(currentProp.teacher, cell.teacher),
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
        val campusNow = ZonedDateTime.now(ZoneId.of("Asia/Shanghai")).toLocalDateTime()
        val today = campusNow.toLocalDate()
        val maxWeeks = prefs.semesterTeachingWeeks.coerceIn(1, 26)
        val firstMonday = AiAssistantToolset.resolveSemesterFirstMonday(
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
        val semesterName = SchoolCalendar.semesterOn(today)?.label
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
            val semesterScope = prefs.currentSemesterScope()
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
                exams = examsDef.await()?.let { records ->
                    if (semesterScope == null) records else TimetableOverrides.filterExamsForSemester(records, semesterScope)
                },
                curriculum = curriculumDef.await(),
                currentCourses = currentCoursesDef.await(),
                profile = profileDef.await(),
                notices = noticesDef.await(),
                semesterScope = semesterScope,
                campusNow = campusNow
            )
        }
    }

    private fun buildSystemPrompt(snap: AcademicAssistantSnapshot, taskKind: AiTaskKind = AiTaskKind.Balanced): String =
        AiAssistantPrompt.buildSystemPrompt(
            today = snap.today,
            currentWeek = snap.currentWeek,
            maxTeachingWeeks = snap.maxTeachingWeeks,
            semesterName = snap.semesterName,
            firstMonday = snap.firstMonday,
            studentClass = snap.profile?.className.orEmpty(),
            sendMaskedProfile = snap.sendMaskedProfile,
            campusNow = snap.campusNow,
            taskKind = taskKind
        )

    private fun parseToolArgs(raw: String): JsonObject? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null") return buildJsonObject {}
        return runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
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

    private suspend fun persistCurrentSessionIfReady(turn: AiHistoryRequestGate.Ticket) {
        if (!turnGate.accepts(turn, boundStudentId)) return
        val saved = historyStore.saveOrUpdateSession(
            sessionId = currentSessionId,
            studentId = turn.owner,
            messages = messages.toList(),
            wireHistory = wireHistory.toList(),
            existingCreatedAt = currentSessionCreatedAt,
            updateTime = nextPersistTime()
        )
        if (saved != null && turnGate.accepts(turn, boundStudentId)) {
            currentSessionId = saved.id
            currentSessionCreatedAt = saved.createdAt
        }
    }

    private fun persistExistingSessionIfAny() {
        val sid = currentSessionId ?: return
        val studentId = boundStudentId?.takeUnless { it.isBlank() } ?: return
        val snapshotMessages = messages.toList()
        val snapshotWire = wireHistory.toList()
        val createdAt = currentSessionCreatedAt
        val updateTime = nextPersistTime()
        viewModelScope.launch {
            try {
                historyStore.saveOrUpdateSession(
                    sessionId = sid,
                    studentId = studentId,
                    messages = snapshotMessages,
                    wireHistory = snapshotWire,
                    existingCreatedAt = createdAt,
                    updateTime = updateTime
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (boundStudentId == studentId && currentSessionId == sid) transientToast = "历史保存失败"
            }
        }
    }

    private fun resetConversationInternal(keepToast: Boolean) {
        historyGate.invalidate()
        turnGate.invalidate()
        imageGate.invalidate()
        academicContext = null
        isDecodingImage = false
        activeJob?.cancel()
        activeJob = null
        isResponding = false
        currentSessionId = null
        currentSessionCreatedAt = null
        wireHistory.clear()
        messages = emptyList()
        inputText = ""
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
