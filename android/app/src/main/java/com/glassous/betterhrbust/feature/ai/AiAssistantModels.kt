package com.glassous.betterhrbust.feature.ai

import android.graphics.Bitmap
import com.glassous.betterhrbust.core.model.RescheduleSourceMatch
import com.glassous.betterhrbust.core.model.TimetableCell
import java.util.UUID

/** 聊天流中的单条消息。 */
sealed interface AiChatMessage {
    val id: String

    data class User(
        override val id: String = newMsgId("u"),
        val text: String,
        /** 仅内存持有的缩略图，便于对话流展示用户发送的截图，绝不落盘。 */
        val thumbnail: Bitmap? = null,
        val hadImage: Boolean = false
    ) : AiChatMessage

    data class Assistant(
        override val id: String = newMsgId("a"),
        val markdown: String = "",
        val toolTraces: List<ToolCallTrace> = emptyList(),
        val proposals: List<TimetableActionProposal> = emptyList(),
        val isLoading: Boolean = false
    ) : AiChatMessage

    data class Error(
        override val id: String = newMsgId("e"),
        val message: String,
        val showSettingsAction: Boolean = false
    ) : AiChatMessage
}

/** 助手气泡内展示的工具调用轨迹徽章。 */
data class ToolCallTrace(
    val id: String = newMsgId("t"),
    val toolName: String,
    val label: String,
    val summary: String = "",
    val isRunning: Boolean = true,
    val isError: Boolean = false
)

enum class ProposalStatus {
    PENDING,
    EXECUTING,
    APPLIED,
    DISMISSED,
    FAILED
}

enum class DeleteRestoreKind {
    DELETE_CUSTOM,
    CANCEL_SCHEDULED,
    RESTORE_RESCHEDULE,
    RESTORE_CANCELLED
}

/**
 * 写操作确认卡片模型：
 * 所有课表变更（新增 / 调课 / 删除或停课 / 还原）都先在对话气泡内生成确认卡片，
 * 经用户明确点击「确认」后再通过 Room 事务落盘，并同步刷新小组件和上课提醒。
 */
sealed interface TimetableActionProposal {
    val id: String
    val status: ProposalStatus
    val statusMessage: String
    val semesterId: String
    val jumpWeek: Int
    val jumpDay: Int

    fun withStatus(status: ProposalStatus, message: String = statusMessage): TimetableActionProposal

    data class AddCourse(
        override val id: String = newMsgId("prop_add"),
        val courseName: String,
        val weeks: List<Int>,
        val day: Int,
        val dateSummary: String,
        val timeMode: String, // "slot" | "custom"
        val slotType: String, // "combine" | "base"
        val slotPeriod: Int,
        val slotSpan: Int,
        val startTime: String,
        val endTime: String,
        val timeLabel: String,
        val location: String,
        val teacher: String,
        val category: String, // "custom" | "lab"
        val note: String,
        val conflictWarning: String = "",
        val duplicateWarning: String = "",
        override val status: ProposalStatus = ProposalStatus.PENDING,
        override val statusMessage: String = "",
        override val semesterId: String = ""
    ) : TimetableActionProposal {
        override val jumpWeek: Int get() = weeks.firstOrNull() ?: 1
        override val jumpDay: Int get() = day
        override fun withStatus(status: ProposalStatus, message: String): AddCourse =
            copy(status = status, statusMessage = message)
    }

    data class MoveCourse(
        override val id: String = newMsgId("prop_move"),
        val courseName: String,
        val sourceWeek: Int,
        val sourceCell: TimetableCell?,
        val candidates: List<TimetableCell> = emptyList(),
        val sourceSummary: String,
        val targetWeek: Int,
        val targetDay: Int,
        val targetSectionMode: String, // "combine" | "base"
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
        override val status: ProposalStatus = ProposalStatus.PENDING,
        override val statusMessage: String = "",
        override val semesterId: String = ""
    ) : TimetableActionProposal {
        override val jumpWeek: Int get() = targetWeek
        override val jumpDay: Int get() = targetDay
        override fun withStatus(status: ProposalStatus, message: String): MoveCourse =
            copy(status = status, statusMessage = message)
    }

    data class DeleteOrRestore(
        override val id: String = newMsgId("prop_del"),
        val kind: DeleteRestoreKind,
        val courseName: String,
        val week: Int,
        val day: Int,
        val timeSummary: String,
        val detailSummary: String,
        val targetId: String,
        val sourceMatch: RescheduleSourceMatch? = null,
        val reason: String = "",
        override val status: ProposalStatus = ProposalStatus.PENDING,
        override val statusMessage: String = "",
        override val semesterId: String = ""
    ) : TimetableActionProposal {
        override val jumpWeek: Int get() = week
        override val jumpDay: Int get() = day
        override fun withStatus(status: ProposalStatus, message: String): DeleteOrRestore =
            copy(status = status, statusMessage = message)
    }
}

private fun newMsgId(prefix: String): String =
    "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
