package com.glassous.betterhrbust.feature.ai

/** A welcome tile is an operation, not an unconditional send. */
internal enum class AiEntry {
    Progress, Timetable, Exams, AddCourse, Image, Voice
}

internal enum class AiEntryRoute {
    SendQuery, Compose, Configure, PickImage, StartVoice, Busy
}

internal data class AiEntryPlan(
    val route: AiEntryRoute,
    val textToInsert: String? = null,
    val note: String? = null
)

/**
 * Preserve unfinished text and attachments. Read-only shortcuts can send a genuine
 * question when the composer is empty; changing the timetable always starts a draft.
 * When setup is necessary, prefill the user's intent without sending anything.
 */
internal fun planAiEntry(
    entry: AiEntry,
    configured: Boolean,
    supportsVision: Boolean,
    draft: String,
    hasImage: Boolean,
    busy: Boolean
): AiEntryPlan {
    if (busy) return AiEntryPlan(AiEntryRoute.Busy, note = "正在处理上一项，请稍候")
    val query = when (entry) {
        AiEntry.Progress -> "帮我查一下现在的必修课 GPA、学位绩点和学分完成进度"
        AiEntry.Timetable -> "今天和明天都有什么课？几点在哪个教室？"
        AiEntry.Exams -> "帮我查一下最近有哪些考试安排、时间和考场"
        AiEntry.AddCourse -> "帮我加一节课："
        AiEntry.Image, AiEntry.Voice -> null
    }
    val hasDraft = draft.isNotBlank() || hasImage
    val prefill = query?.takeUnless { hasDraft }
    if (!configured && entry == AiEntry.Exams) {
        return if (hasDraft) AiEntryPlan(AiEntryRoute.Compose, note = "已保留当前草稿")
            else AiEntryPlan(AiEntryRoute.SendQuery, prefill)
    }
    if (!configured) return AiEntryPlan(AiEntryRoute.Configure, prefill)
    if (entry == AiEntry.Image && !supportsVision) {
        return AiEntryPlan(AiEntryRoute.Configure, note = "当前模型不支持图片输入")
    }
    return when (entry) {
        AiEntry.Image -> AiEntryPlan(AiEntryRoute.PickImage)
        AiEntry.Voice -> AiEntryPlan(AiEntryRoute.StartVoice)
        AiEntry.AddCourse -> AiEntryPlan(
            AiEntryRoute.Compose, prefill,
            if (hasDraft) "已保留当前草稿" else "补充课程、时间和地点后发送"
        )
        else -> if (hasDraft) AiEntryPlan(AiEntryRoute.Compose, note = "已保留当前草稿")
            else AiEntryPlan(AiEntryRoute.SendQuery, prefill)
    }
}

/** Execution remains disabled until the assistant completed the proposal and any ambiguity was resolved. */
internal fun proposalCanConfirm(messageLoading: Boolean, pendingOrFailed: Boolean, hasSource: Boolean): Boolean =
    !messageLoading && pendingOrFailed && hasSource

/** Full-width actions preserve readable labels at large font scale or narrow panel widths. */
internal fun stackProposalActions(availableWidthDp: Float, fontScale: Float): Boolean =
    availableWidthDp < 248f || fontScale.coerceAtLeast(1f) * 188f + 24f > availableWidthDp

internal data class AiHistoryHeaderLayout(
    val showStandaloneNewChat: Boolean,
    val centerMaxWidthDp: Float,
    val avatarWidthDp: Float
)

/** Preserve 48dp targets and a gap around the actual 88dp profile avatar. */
internal fun aiHistoryHeaderLayout(panelWidthDp: Float, fontScale: Float, hasConversation: Boolean): AiHistoryHeaderLayout {
    val paddingAndGap = 24f
    val single = 48f
    val dual = 100f // two 48dp targets plus 4dp spacing
    val centerMin = maxOf(88f, 140f * fontScale.coerceAtLeast(1f))
    val dualFits = hasConversation && panelWidthDp >= 2f * (paddingAndGap + dual) + centerMin
    val center = (panelWidthDp - 2f * (paddingAndGap + if (dualFits) dual else single)).coerceAtLeast(0f)
    return AiHistoryHeaderLayout(dualFits, center, minOf(88f, center))
}

/** The actual dock includes attachment/voice/multiline content and its system insets. */
internal fun aiChatBottomPaddingDp(systemInsetDp: Float, measuredDockDp: Float): Float =
    maxOf(systemInsetDp.coerceAtLeast(0f) + 104f, measuredDockDp.coerceAtLeast(0f))

internal fun aiSnackbarAboveDockDp(systemInsetDp: Float, measuredDockDp: Float): Float =
    maxOf(92f, measuredDockDp - systemInsetDp.coerceAtLeast(0f) + 8f)

internal fun forceAiComposerMultiline(panelWidthDp: Float, fontScale: Float): Boolean =
    panelWidthDp < 420f && fontScale >= 1.5f

/** Brand assets distinguish the actual official endpoint from arbitrary compatible services. */
internal fun isOfficialAiEndpoint(baseUrl: String): Boolean = runCatching {
    val uri = java.net.URI(baseUrl.trim())
    uri.scheme.equals("https", ignoreCase = true) &&
        uri.host.equals("api.deepseek.com", ignoreCase = true) &&
        uri.userInfo == null && (uri.port == -1 || uri.port == 443)
}.getOrDefault(false)


internal data class AiEndpointPlan(
    val endpoint: String?,
    val requiresNewKey: Boolean,
    val canTest: Boolean,
    val canSave: Boolean,
    val error: String?
)

/** Match the transport's endpoint completion convention without contacting a service. */
internal fun canonicalAiEndpoint(raw: String): String? {
    val trimmed = raw.trim().trimEnd('/').ifBlank { "https://api.deepseek.com/chat/completions" }
    val candidate = if (trimmed.endsWith("/chat/completions", ignoreCase = true)) trimmed
        else "$trimmed/chat/completions"
    val uri = runCatching { java.net.URI(candidate) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    val host = uri.host?.lowercase() ?: return null
    if (scheme !in setOf("http", "https") || host.isBlank() || uri.userInfo != null ||
        uri.query != null || uri.fragment != null || uri.port !in -1..65535) return null
    val port = if ((scheme == "https" && uri.port == 443) || (scheme == "http" && uri.port == 80)) -1 else uri.port
    // Keep an encoded path byte-for-byte; decoding %2F would change the provider route.
    if (uri.port == 0) return null
    val hostPart = if (':' in host && !host.startsWith('[')) "[$host]" else host
    return "$scheme://$hostPart${if (port == -1) "" else ":$port"}${uri.rawPath}"
}

/**
 * Reusing a saved secret is allowed only for the same actual endpoint. Changing the
 * URL never silently sends the old service's key to a new provider.
 */
internal fun aiEndpointPlan(
    savedEndpoint: String,
    draftEndpoint: String,
    savedKeyConfigured: Boolean,
    newKey: String
): AiEndpointPlan {
    val endpoint = canonicalAiEndpoint(draftEndpoint)
        ?: return AiEndpointPlan(null, false, false, false, "请输入有效的 HTTP 或 HTTPS 接口地址")
    val requiresNewKey = savedKeyConfigured && canonicalAiEndpoint(savedEndpoint) != endpoint && newKey.isBlank()
    val safeKey = newKey.trim()
    if (safeKey.isNotEmpty() && safeKey.any { it.code !in 33..126 }) {
        return AiEndpointPlan(endpoint, false, false, false, "请检查 API Key 格式")
    }
    val usable = newKey.isNotBlank() || (savedKeyConfigured && !requiresNewKey)
    return AiEndpointPlan(endpoint, requiresNewKey, usable, !requiresNewKey,
        if (requiresNewKey) "接口已更换，请填写对应的 API Key" else null)
}

/** Three form actions fit on one line only when their labels have room. */
internal fun stackAiSettingsActions(widthDp: Float, fontScale: Float, hasSavedKey: Boolean): Boolean =
    widthDp < (if (hasSavedKey) 282f else 178f) * fontScale.coerceAtLeast(1f)
