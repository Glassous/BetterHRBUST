package com.glassous.betterhrbust.feature.ai

import com.glassous.betterhrbust.core.database.AiChatSessionDao
import com.glassous.betterhrbust.core.database.AiChatSessionEntity
import com.glassous.betterhrbust.core.model.RescheduleSourceMatch
import com.glassous.betterhrbust.core.model.TimetableCell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

data class AiChatSessionSummary(
    val id: String,
    val title: String,
    val preview: String,
    val turnCount: Int,
    val createdAt: Long,
    val updatedAt: Long
)

data class LoadedAiChatSession(
    val id: String,
    val title: String,
    val messages: List<AiChatMessage>,
    val wireHistory: List<WireMessage>,
    val createdAt: Long
)

@Serializable
private data class StoredWireToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

@Serializable
private data class StoredWireMessage(
    val role: String,
    val text: String = "",
    val toolCalls: List<StoredWireToolCall> = emptyList(),
    val toolCallId: String? = null
)

@Serializable
private data class StoredToolTrace(
    val id: String,
    val toolName: String,
    val label: String,
    val summary: String = "",
    val isError: Boolean = false
)

@Serializable
private sealed interface StoredProposal {
    @Serializable
    @SerialName("add")
    data class AddCourse(
        val id: String,
        val courseName: String,
        val weeks: List<Int>,
        val day: Int,
        val dateSummary: String,
        val timeMode: String,
        val slotType: String,
        val slotPeriod: Int,
        val slotSpan: Int,
        val startTime: String,
        val endTime: String,
        val timeLabel: String,
        val location: String,
        val teacher: String,
        val category: String,
        val note: String,
        val conflictWarning: String = "",
        val duplicateWarning: String = "",
        val status: ProposalStatus = ProposalStatus.PENDING,
        val statusMessage: String = "",
        val semesterId: String = ""
    ) : StoredProposal

    @Serializable
    @SerialName("move")
    data class MoveCourse(
        val id: String,
        val courseName: String,
        val sourceWeek: Int,
        val sourceCell: TimetableCell?,
        val candidates: List<TimetableCell> = emptyList(),
        val sourceSummary: String,
        val targetWeek: Int,
        val targetDay: Int,
        val targetSectionMode: String,
        val targetCombineSection: Int,
        val targetBaseSection: Int,
        val targetSummary: String,
        val location: String,
        val teacher: String,
        val note: String,
        val isRoomOnlyChange: Boolean = false,
        val applicableClasses: List<String> = emptyList(),
        val classNotice: String = "",
        val conflictWarning: String = "",
        val status: ProposalStatus = ProposalStatus.PENDING,
        val statusMessage: String = "",
        val semesterId: String = ""
    ) : StoredProposal

    @Serializable
    @SerialName("delete_restore")
    data class DeleteOrRestore(
        val id: String,
        val kind: DeleteRestoreKind,
        val courseName: String,
        val week: Int,
        val day: Int,
        val timeSummary: String,
        val detailSummary: String,
        val targetId: String,
        val sourceMatch: RescheduleSourceMatch? = null,
        val reason: String = "",
        val status: ProposalStatus = ProposalStatus.PENDING,
        val statusMessage: String = "",
        val semesterId: String = ""
    ) : StoredProposal
}

@Serializable
private sealed interface StoredChatMessage {
    @Serializable
    @SerialName("user")
    data class User(
        val id: String,
        val text: String,
        val hadImage: Boolean = false
    ) : StoredChatMessage

    @Serializable
    @SerialName("assistant")
    data class Assistant(
        val id: String,
        val markdown: String = "",
        val toolTraces: List<StoredToolTrace> = emptyList(),
        val proposals: List<StoredProposal> = emptyList()
    ) : StoredChatMessage
}

/**
 * AI 对话历史本地持久化仓库：
 * - 仅在单轮请求成功完成回复后才创建或更新数据库会话；
 * - 不将 Bitmap / Base64 图片落盘，仅保留 `hadImage` 标记。
 */
class AiChatHistoryStore(private val dao: AiChatSessionDao) {

    fun observeSessions(studentId: String): Flow<List<AiChatSessionSummary>> =
        dao.observeSessions(studentId).map { list -> list.map { it.toSummary() } }

    suspend fun loadSession(sessionId: String, studentId: String): LoadedAiChatSession? = withContext(Dispatchers.IO) {
        if (studentId.isBlank()) return@withContext null
        val entity = dao.getSession(sessionId, studentId) ?: return@withContext null
        val storedMessages = runCatching {
            historyJson.decodeFromString<List<StoredChatMessage>>(entity.messagesJson)
        }.getOrDefault(emptyList())
        val storedWire = runCatching {
            historyJson.decodeFromString<List<StoredWireMessage>>(entity.wireHistoryJson)
        }.getOrDefault(emptyList())

        LoadedAiChatSession(
            id = entity.id,
            title = entity.title,
            messages = storedMessages.map { it.toDomain() },
            wireHistory = storedWire.map { it.toDomain() },
            createdAt = entity.createdAt
        )
    }

    /** 保存或更新已成功完成的对话；若无有效助手回复则不落盘。 */
    suspend fun saveOrUpdateSession(
        sessionId: String?,
        studentId: String,
        messages: List<AiChatMessage>,
        wireHistory: List<WireMessage>,
        existingCreatedAt: Long? = null,
        updateTime: Long = System.currentTimeMillis()
    ): AiChatSessionEntity? = withContext(Dispatchers.IO) {
        if (studentId.isBlank()) return@withContext null
        val persistableMessages = messages.filter { msg ->
            when (msg) {
                is AiChatMessage.User -> true
                is AiChatMessage.Assistant -> !msg.isLoading && (msg.markdown.isNotBlank() || msg.proposals.isNotEmpty())
                is AiChatMessage.Error -> false
            }
        }
        val hasAssistantSuccess = persistableMessages.any { it is AiChatMessage.Assistant }
        if (!hasAssistantSuccess) return@withContext null

        val now = updateTime
        val resolvedId = sessionId ?: "ai_chat_${now}_${UUID.randomUUID().toString().take(6)}"
        val existing = if (sessionId == null) null
            else dao.getSession(sessionId, studentId) ?: return@withContext null
        val createdAt = existing?.createdAt ?: existingCreatedAt ?: now
        val turnCount = persistableMessages.count { it is AiChatMessage.User }
        val title = deriveTitle(persistableMessages)

        val storedMessages = persistableMessages.mapNotNull { it.toStoredOrNull() }
        val storedWire = wireHistory.map { it.withoutImage().toStored() }

        val entity = AiChatSessionEntity(
            id = resolvedId,
            studentId = studentId,
            title = title,
            messagesJson = historyJson.encodeToString(storedMessages),
            wireHistoryJson = historyJson.encodeToString(storedWire),
            turnCount = turnCount,
            createdAt = createdAt,
            updatedAt = now
        )
        val stored = if (sessionId == null) {
            dao.insertIfAbsent(entity) != -1L
        } else {
            dao.updateOwned(entity.id, studentId, entity.title, entity.messagesJson,
                entity.wireHistoryJson, entity.turnCount, entity.updatedAt) == 1
        }
        entity.takeIf { stored }
    }

    suspend fun deleteSession(sessionId: String, studentId: String) = withContext(Dispatchers.IO) {
        if (studentId.isNotBlank()) dao.deleteById(sessionId, studentId)
    }

    private fun AiChatSessionEntity.toSummary(): AiChatSessionSummary {
        val lastAssistantPreview = runCatching {
            historyJson.decodeFromString<List<StoredChatMessage>>(messagesJson)
                .lastOrNull { it is StoredChatMessage.Assistant }
                ?.let { (it as StoredChatMessage.Assistant).markdown }
                ?.replace(Regex("[#*`>\\n]+"), " ")
                ?.trim()
                ?.take(48)
                .orEmpty()
        }.getOrDefault("")
        return AiChatSessionSummary(
            id = id,
            title = title,
            preview = lastAssistantPreview,
            turnCount = turnCount,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    companion object {
        private val historyJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }

        internal fun deriveTitle(messages: List<AiChatMessage>): String {
            val firstUser = messages.firstOrNull { it is AiChatMessage.User } as? AiChatMessage.User
                ?: return "新对话"
            val clean = firstUser.text.replace(Regex("\\s+"), " ").trim()
            if (clean.isBlank()) {
                return if (firstUser.hadImage) "图片识别对话" else "新对话"
            }
            return if (clean.length > 22) clean.take(22) + "…" else clean
        }

        internal fun encodeMessagesForTest(messages: List<AiChatMessage>): String =
            historyJson.encodeToString(messages.mapNotNull { it.toStoredOrNull() })

        internal fun decodeMessagesForTest(raw: String): List<AiChatMessage> =
            historyJson.decodeFromString<List<StoredChatMessage>>(raw).map { it.toDomain() }

        internal fun encodeWireForTest(wire: List<WireMessage>): String =
            historyJson.encodeToString(wire.map { it.withoutImage().toStored() })

        internal fun decodeWireForTest(raw: String): List<WireMessage> =
            historyJson.decodeFromString<List<StoredWireMessage>>(raw).map { it.toDomain() }
    }
}

private fun WireMessage.toStored(): StoredWireMessage = StoredWireMessage(
    role = role,
    text = text,
    toolCalls = toolCalls.map { StoredWireToolCall(it.id, it.name, it.argumentsJson) },
    toolCallId = toolCallId
)

private fun StoredWireMessage.toDomain(): WireMessage = WireMessage(
    role = role,
    text = text,
    imageBase64Jpeg = null,
    toolCalls = toolCalls.map { WireToolCall(it.id, it.name, it.argumentsJson) },
    toolCallId = toolCallId
)

private fun AiChatMessage.toStoredOrNull(): StoredChatMessage? = when (this) {
    is AiChatMessage.User -> StoredChatMessage.User(
        id = id,
        text = text,
        hadImage = hadImage
    )
    is AiChatMessage.Assistant -> StoredChatMessage.Assistant(
        id = id,
        markdown = markdown,
        toolTraces = toolTraces.map {
            StoredToolTrace(
                id = it.id,
                toolName = it.toolName,
                label = it.label,
                summary = it.summary,
                isError = it.isError
            )
        },
        proposals = proposals.map { it.toStored() }
    )
    is AiChatMessage.Error -> null
}

private fun StoredChatMessage.toDomain(): AiChatMessage = when (this) {
    is StoredChatMessage.User -> AiChatMessage.User(
        id = id,
        text = text,
        thumbnail = null,
        hadImage = hadImage
    )
    is StoredChatMessage.Assistant -> AiChatMessage.Assistant(
        id = id,
        markdown = markdown,
        toolTraces = toolTraces.map {
            ToolCallTrace(
                id = it.id,
                toolName = it.toolName,
                label = it.label,
                summary = it.summary,
                isRunning = false,
                isError = it.isError
            )
        },
        proposals = proposals.map { it.toDomain().safeAfterHistoryLoad() },
        isLoading = false
    )
}

private fun TimetableActionProposal.toStored(): StoredProposal = when (this) {
    is TimetableActionProposal.AddCourse -> StoredProposal.AddCourse(
        id = id,
        courseName = courseName,
        weeks = weeks,
        day = day,
        dateSummary = dateSummary,
        timeMode = timeMode,
        slotType = slotType,
        slotPeriod = slotPeriod,
        slotSpan = slotSpan,
        startTime = startTime,
        endTime = endTime,
        timeLabel = timeLabel,
        location = location,
        teacher = teacher,
        category = category,
        note = note,
        conflictWarning = conflictWarning,
        duplicateWarning = duplicateWarning,
        status = if (status == ProposalStatus.EXECUTING) ProposalStatus.PENDING else status,
        statusMessage = statusMessage,
        semesterId = semesterId
    )
    is TimetableActionProposal.MoveCourse -> StoredProposal.MoveCourse(
        id = id,
        courseName = courseName,
        sourceWeek = sourceWeek,
        sourceCell = sourceCell,
        candidates = candidates,
        sourceSummary = sourceSummary,
        targetWeek = targetWeek,
        targetDay = targetDay,
        targetSectionMode = targetSectionMode,
        targetCombineSection = targetCombineSection,
        targetBaseSection = targetBaseSection,
        targetSummary = targetSummary,
        location = location,
        teacher = teacher,
        note = note,
        isRoomOnlyChange = isRoomOnlyChange,
        applicableClasses = applicableClasses,
        classNotice = classNotice,
        conflictWarning = conflictWarning,
        status = if (status == ProposalStatus.EXECUTING) ProposalStatus.PENDING else status,
        statusMessage = statusMessage,
        semesterId = semesterId
    )
    is TimetableActionProposal.DeleteOrRestore -> StoredProposal.DeleteOrRestore(
        id = id,
        kind = kind,
        courseName = courseName,
        week = week,
        day = day,
        timeSummary = timeSummary,
        detailSummary = detailSummary,
        targetId = targetId,
        sourceMatch = sourceMatch,
        reason = reason,
        status = if (status == ProposalStatus.EXECUTING) ProposalStatus.PENDING else status,
        statusMessage = statusMessage,
        semesterId = semesterId
    )
}

private fun StoredProposal.toDomain(): TimetableActionProposal = when (this) {
    is StoredProposal.AddCourse -> TimetableActionProposal.AddCourse(
        id = id,
        courseName = courseName,
        weeks = weeks,
        day = day,
        dateSummary = dateSummary,
        timeMode = timeMode,
        slotType = slotType,
        slotPeriod = slotPeriod,
        slotSpan = slotSpan,
        startTime = startTime,
        endTime = endTime,
        timeLabel = timeLabel,
        location = location,
        teacher = teacher,
        category = category,
        note = note,
        conflictWarning = conflictWarning,
        duplicateWarning = duplicateWarning,
        status = status,
        statusMessage = statusMessage,
        semesterId = semesterId
    )
    is StoredProposal.MoveCourse -> TimetableActionProposal.MoveCourse(
        id = id,
        courseName = courseName,
        sourceWeek = sourceWeek,
        sourceCell = sourceCell,
        candidates = candidates,
        sourceSummary = sourceSummary,
        targetWeek = targetWeek,
        targetDay = targetDay,
        targetSectionMode = targetSectionMode,
        targetCombineSection = targetCombineSection,
        targetBaseSection = targetBaseSection,
        targetSummary = targetSummary,
        location = location,
        teacher = teacher,
        note = note,
        isRoomOnlyChange = isRoomOnlyChange,
        applicableClasses = applicableClasses,
        classNotice = classNotice,
        conflictWarning = conflictWarning,
        status = status,
        statusMessage = statusMessage,
        semesterId = semesterId
    )
    is StoredProposal.DeleteOrRestore -> TimetableActionProposal.DeleteOrRestore(
        id = id,
        kind = kind,
        courseName = courseName,
        week = week,
        day = day,
        timeSummary = timeSummary,
        detailSummary = detailSummary,
        targetId = targetId,
        sourceMatch = sourceMatch,
        reason = reason,
        status = status,
        statusMessage = statusMessage,
        semesterId = semesterId
    )
}
