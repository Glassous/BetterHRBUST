package com.glassous.betterhrbust.feature.onboarding

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.glassous.betterhrbust.R
import com.glassous.betterhrbust.core.ui.theme.AppBackgroundDark
import com.glassous.betterhrbust.core.ui.theme.AppBackgroundLight
import com.glassous.betterhrbust.core.ui.theme.AppMotion
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

internal val LocalGuideReplay = compositionLocalOf { false }

private const val CELEBRATION_TITLE = "准备好啦！"
private const val CELEBRATION_SUBTITLE = "和理工娘一起，开启校园新日常。"
private val CometFlightEasing = CubicBezierEasing(0.32f, 0.0f, 0.22f, 1.0f)

/**
 * 新手导览完成庆祝动效的统一时间轴与纯数学曲线（总时长 3800ms）。
 *
 * 所有视觉阶段均由同一 `elapsedMs` 派生，保证背景、光晕、粒子、角色动画、文字错峰
 * 与星光回流按同一时间轴播放，且纯函数可直接进行 JVM 单元测试。
 */
internal object GuideCelebrationTimeline {
    const val TOTAL_DURATION_MS = 3800

    // Phase 1：空间背景过渡与天蓝预期光晕
    const val BACKDROP_ENTER_END_MS = 350f
    const val BACKDROP_EXIT_START_MS = 3350f
    const val ANTICIPATION_START_MS = 50f
    const val ANTICIPATION_END_MS = 450f

    // Phase 2–6：理工娘透明 Animated WebP 角色演出
    const val MASCOT_START_MS = 300f
    const val MASCOT_FADE_IN_START_MS = 260f
    const val MASCOT_FADE_IN_END_MS = 340f
    const val MASCOT_EXIT_START_MS = 3300f
    const val MASCOT_EXIT_END_MS = 3520f

    // Phase 3：跳跃顶点双层涟漪与光晕爆发
    const val BURST_START_MS = 850f
    const val RIPPLE_0_START_MS = 850f
    const val RIPPLE_0_DURATION_MS = 700f
    const val RIPPLE_1_START_MS = 970f
    const val RIPPLE_1_DURATION_MS = 630f

    // Phase 6：主标题逐字错峰浮现 + 副标题 150ms 后柔和上浮
    const val TITLE_START_MS = 1600f
    const val TITLE_CHAR_STAGGER_MS = 28f
    const val TITLE_CHAR_DURATION_MS = 320f
    const val SUBTITLE_DELAY_MS = 150f
    const val SUBTITLE_START_MS = TITLE_START_MS + SUBTITLE_DELAY_MS
    const val SUBTITLE_DURATION_MS = 360f
    const val TEXT_EXIT_START_MS = 3280f
    const val TEXT_EXIT_END_MS = 3600f

    // Phase 7：星光凝结、弧线归巢与底栏 AI 入口跃动
    const val ORB_MORPH_START_MS = 3260f
    const val ORB_MORPH_PEAK_MS = 3400f
    const val ORB_MORPH_END_MS = 3520f
    const val COMET_START_MS = 3340f
    const val COMET_END_MS = 3680f
    const val AI_PULSE_TRIGGER_MS = 3650f
    const val LANDING_SHIMMER_START_MS = 3630f
    const val LANDING_SHIMMER_END_MS = 3800f

    /**
     * 省电与无障碍动效开关判断：应用省电模式、系统省电模式或系统关闭动画时一律跳过庆祝动效。
     */
    fun shouldPlayCelebration(
        powerSavingMode: Boolean,
        systemPowerSave: Boolean,
        motionScale: Float,
    ): Boolean = !powerSavingMode && !systemPowerSave && motionScale > 0f

    /** 背景柔光幕布的归一化进度（0f..1f），供渐变与透明度共同驱动。 */
    fun backdropEnvelope(elapsedMs: Float): Float = when {
        elapsedMs <= 0f || elapsedMs >= TOTAL_DURATION_MS -> 0f
        elapsedMs < BACKDROP_ENTER_END_MS -> {
            AppMotion.EmphasizedDecelerate.transform(
                (elapsedMs / BACKDROP_ENTER_END_MS).coerceIn(0f, 1f)
            )
        }
        elapsedMs <= BACKDROP_EXIT_START_MS -> 1f
        else -> {
            val exitT = ((elapsedMs - BACKDROP_EXIT_START_MS) /
                (TOTAL_DURATION_MS - BACKDROP_EXIT_START_MS)).coerceIn(0f, 1f)
            1f - AppMotion.EmphasizedAccelerate.transform(exitT)
        }
    }

    /** 主题自适应背景最大不透明度（浅色 0.86 / 深色 0.88），避免生硬白/黑闪屏。 */
    fun backdropAlpha(elapsedMs: Float, isDark: Boolean): Float {
        val maxAlpha = if (isDark) 0.88f else 0.86f
        return backdropEnvelope(elapsedMs) * maxAlpha
    }

    /** Phase 1 预期光晕的扩张半径系数（0.35f -> 1.0f）。 */
    fun anticipationGlowRadiusFactor(elapsedMs: Float): Float {
        if (elapsedMs <= ANTICIPATION_START_MS) return 0f
        val raw = ((elapsedMs - ANTICIPATION_START_MS) /
            (ANTICIPATION_END_MS - ANTICIPATION_START_MS)).coerceIn(0f, 1f)
        val bloom = AppMotion.EmphasizedDecelerate.transform(raw)
        return 0.35f + 0.65f * bloom
    }

    /** Phase 1 预期光晕与后续柔和背景光的透明度包络（0f..1f）。 */
    fun anticipationGlowEnvelope(elapsedMs: Float): Float = when {
        elapsedMs <= ANTICIPATION_START_MS || elapsedMs >= 3650f -> 0f
        elapsedMs < ANTICIPATION_END_MS -> {
            AppMotion.EmphasizedDecelerate.transform(
                ((elapsedMs - ANTICIPATION_START_MS) /
                    (ANTICIPATION_END_MS - ANTICIPATION_START_MS)).coerceIn(0f, 1f)
            )
        }
        elapsedMs <= BACKDROP_EXIT_START_MS -> 1f
        else -> {
            val out = ((elapsedMs - BACKDROP_EXIT_START_MS) / (3650f - BACKDROP_EXIT_START_MS))
                .coerceIn(0f, 1f)
            1f - AppMotion.EmphasizedAccelerate.transform(out)
        }
    }

    /** 角色 Animated WebP 启动门控（精确对齐 Phase 2 起点 300ms）。 */
    fun shouldStartMascot(elapsedMs: Float): Boolean = elapsedMs >= MASCOT_START_MS

    /** 角色舞台不透明度：淡入衔接 300ms 起播，Phase 7 柔和收束为星光。 */
    fun mascotStageAlpha(elapsedMs: Float): Float = when {
        elapsedMs <= MASCOT_FADE_IN_START_MS || elapsedMs >= MASCOT_EXIT_END_MS -> 0f
        elapsedMs < MASCOT_FADE_IN_END_MS -> {
            ((elapsedMs - MASCOT_FADE_IN_START_MS) /
                (MASCOT_FADE_IN_END_MS - MASCOT_FADE_IN_START_MS)).coerceIn(0f, 1f)
        }
        elapsedMs <= MASCOT_EXIT_START_MS -> 1f
        else -> {
            val exitT = ((elapsedMs - MASCOT_EXIT_START_MS) /
                (MASCOT_EXIT_END_MS - MASCOT_EXIT_START_MS)).coerceIn(0f, 1f)
            1f - AppMotion.EmphasizedAccelerate.transform(exitT)
        }
    }

    /**
     * 角色退场缩放：Phase 2–6 严格保持 `1f`（绝不用外层缩放伪造角色表演），
     * 仅在 Phase 7（3300–3520ms）轻微收拢为蓝白星光球。
     */
    fun mascotStageExitScale(elapsedMs: Float): Float {
        if (elapsedMs <= MASCOT_EXIT_START_MS) return 1f
        val t = ((elapsedMs - MASCOT_EXIT_START_MS) /
            (MASCOT_EXIT_END_MS - MASCOT_EXIT_START_MS)).coerceIn(0f, 1f)
        val eased = AppMotion.EmphasizedAccelerate.transform(t)
        return 1f - 0.58f * eased
    }

    /** Phase 7 角色中心凝结为星光点的柔和光球强度（0f..1f）。 */
    fun mascotOrbMorphAlpha(elapsedMs: Float): Float = when {
        elapsedMs <= ORB_MORPH_START_MS || elapsedMs >= ORB_MORPH_END_MS -> 0f
        elapsedMs <= ORB_MORPH_PEAK_MS -> {
            AppMotion.EmphasizedDecelerate.transform(
                ((elapsedMs - ORB_MORPH_START_MS) /
                    (ORB_MORPH_PEAK_MS - ORB_MORPH_START_MS)).coerceIn(0f, 1f)
            )
        }
        else -> {
            val out = ((elapsedMs - ORB_MORPH_PEAK_MS) /
                (ORB_MORPH_END_MS - ORB_MORPH_PEAK_MS)).coerceIn(0f, 1f)
            1f - out
        }
    }

    /** Phase 3 双层同心扩散涟漪的归一化进度（0f..1f）。 */
    fun rippleProgress(elapsedMs: Float, ringIndex: Int): Float {
        val start = if (ringIndex == 0) RIPPLE_0_START_MS else RIPPLE_1_START_MS
        val duration = if (ringIndex == 0) RIPPLE_0_DURATION_MS else RIPPLE_1_DURATION_MS
        if (elapsedMs <= start) return 0f
        val raw = ((elapsedMs - start) / duration).coerceIn(0f, 1f)
        return AppMotion.EmphasizedDecelerate.transform(raw)
    }

    /** 同心涟漪的平滑衰减透明度。 */
    fun rippleAlpha(progress: Float, isDark: Boolean, ringIndex: Int): Float {
        if (progress <= 0f || progress >= 1f) return 0f
        val peak = when {
            ringIndex == 0 && isDark -> 0.42f
            ringIndex == 0 -> 0.36f
            isDark -> 0.32f
            else -> 0.28f
        }
        val fadeIn = (progress / 0.14f).coerceIn(0f, 1f)
        val fadeOut = (1f - progress).pow(1.65f)
        return peak * fadeIn * fadeOut
    }

    /** Phase 3 跳跃顶点的柔和暖亮背景光晕增量（0f..1f）。 */
    fun burstAuraIntensity(elapsedMs: Float): Float = when {
        elapsedMs <= BURST_START_MS || elapsedMs >= 1750f -> 0f
        elapsedMs < 1020f -> {
            AppMotion.EmphasizedDecelerate.transform(
                ((elapsedMs - BURST_START_MS) / (1020f - BURST_START_MS)).coerceIn(0f, 1f)
            )
        }
        else -> {
            val decay = ((elapsedMs - 1020f) / (1750f - 1020f)).coerceIn(0f, 1f)
            (1f - decay).pow(1.5f)
        }
    }

    /** 粒子物理模拟时间（秒），精确从 Phase 3 跳跃顶点 850ms 起算。 */
    fun particleElapsedSec(elapsedMs: Float): Float =
        ((elapsedMs - BURST_START_MS) / 1000f).coerceAtLeast(0f)

    /** 粒子全局收尾淡出系数（确保 Phase 7 结束前干净消散）。 */
    fun particleGlobalFade(elapsedMs: Float): Float = when {
        elapsedMs < BURST_START_MS -> 0f
        elapsedMs <= 3050f -> 1f
        elapsedMs >= 3420f -> 0f
        else -> 1f - ((elapsedMs - 3050f) / (3420f - 3050f)).coerceIn(0f, 1f)
    }

    /** Phase 6 主标题单字错峰入场进度（28ms/字，MD3E 强调型减速曲线）。 */
    fun titleCharProgress(elapsedMs: Float, charIndex: Int): Float {
        val start = TITLE_START_MS + charIndex.coerceAtLeast(0) * TITLE_CHAR_STAGGER_MS
        if (elapsedMs <= start) return 0f
        val raw = ((elapsedMs - start) / TITLE_CHAR_DURATION_MS).coerceIn(0f, 1f)
        return AppMotion.EmphasizedDecelerate.transform(raw)
    }

    /** Phase 6 副标题入场进度（延迟主标题 150ms，1750ms 开始柔和上浮）。 */
    fun subtitleProgress(elapsedMs: Float): Float {
        if (elapsedMs <= SUBTITLE_START_MS) return 0f
        val raw = ((elapsedMs - SUBTITLE_START_MS) / SUBTITLE_DURATION_MS).coerceIn(0f, 1f)
        return AppMotion.EmphasizedDecelerate.transform(raw)
    }

    /** Phase 7 文案退场透明度（3280–3600ms）。 */
    fun textExitAlpha(elapsedMs: Float): Float = when {
        elapsedMs <= TEXT_EXIT_START_MS -> 1f
        elapsedMs >= TEXT_EXIT_END_MS -> 0f
        else -> {
            val out = ((elapsedMs - TEXT_EXIT_START_MS) /
                (TEXT_EXIT_END_MS - TEXT_EXIT_START_MS)).coerceIn(0f, 1f)
            1f - AppMotion.EmphasizedAccelerate.transform(out)
        }
    }

    /** Phase 7 星光彗星沿贝塞尔弧线飞向底栏 AI 入口的缓动进度（0f..1f）。 */
    fun cometProgress(elapsedMs: Float): Float {
        if (elapsedMs <= COMET_START_MS) return 0f
        val raw = ((elapsedMs - COMET_START_MS) / (COMET_END_MS - COMET_START_MS)).coerceIn(0f, 1f)
        return CometFlightEasing.transform(raw)
    }

    /** 到达底栏 AI 入口附近时触发实体的弹簧跃动（3650ms）。 */
    fun shouldTriggerAiPulse(elapsedMs: Float): Boolean = elapsedMs >= AI_PULSE_TRIGGER_MS

    /**
     * 二次贝塞尔星光弧线位置：从角色中心优雅弧形滑入底栏/侧栏 AI 入口图标。
     */
    fun starlightArcPosition(start: Offset, end: Offset, t: Float): Offset {
        val u = t.coerceIn(0f, 1f)
        val dx = end.x - start.x
        val dy = end.y - start.y
        val distance = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        val lateralSign = if (dx <= 0f) -1f else 1f
        val control = Offset(
            x = (start.x + end.x) * 0.5f + lateralSign * distance * 0.18f,
            y = minOf(start.y, end.y) + abs(dy) * 0.24f - distance * 0.06f,
        )
        val inv = 1f - u
        return Offset(
            x = inv * inv * start.x + 2f * inv * u * control.x + u * u * end.x,
            y = inv * inv * start.y + 2f * inv * u * control.y + u * u * end.y,
        )
    }

    /** 星光抵达 AI 入口时的微光波纹进度（3630–3800ms）。 */
    fun landingShimmerProgress(elapsedMs: Float): Float {
        if (elapsedMs <= LANDING_SHIMMER_START_MS) return 0f
        val raw = ((elapsedMs - LANDING_SHIMMER_START_MS) /
            (LANDING_SHIMMER_END_MS - LANDING_SHIMMER_START_MS)).coerceIn(0f, 1f)
        return AppMotion.EmphasizedDecelerate.transform(raw)
    }
}

/**
 * 新手导览完成全屏庆祝浮层（总时长 3800ms，统一播放时钟）。
 *
 * - 全屏指针盾在 `PointerEventPass.Initial` 消费所有触摸，轻触抬手或按返回键即刻安全跳过，零穿透下层页面；
 * - 不对父级语义树调用 `clearAndSetSemantics`，保持底层无障碍与自动化测试兼容；
 * - 若传入有效的 [aiEntryAnchorInRoot]，Phase 7 化作天蓝星光沿贝塞尔弧线飞回底栏 AI 入口并触发 [onAiEntryPulse]。
 */
@Composable
internal fun GuideCelebration(
    aiEntryAnchorInRoot: Offset? = null,
    onAiEntryPulse: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val isDark = LocalDarkTheme.current
    val elapsed = remember { mutableFloatStateOf(0f) }
    var mascotReady by remember { mutableStateOf(false) }
    var dismissed by remember { mutableStateOf(false) }
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val latestOnAiEntryPulse by rememberUpdatedState(onAiEntryPulse)

    fun dismissOnce() {
        if (dismissed) return
        dismissed = true
        latestOnDismiss()
    }

    BackHandler(onBack = ::dismissOnce)

    // AnimatedImageDrawable plays in real time. A scaled Compose tween would cut the
    // animation short at 0.5x or leave the mascot frozen at 2x. Zero scale is gated by the host.
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        var pausedMs = 0f
        while (elapsed.floatValue < GuideCelebrationTimeline.TOTAL_DURATION_MS) {
            val wallMs = withFrameNanos { (it - start) / 1_000_000f }
            if (!mascotReady) {
                // Keep the entrance glow moving while the decoder warms up, but never stall on I/O.
                pausedMs = (wallMs - GuideCelebrationTimeline.MASCOT_START_MS).coerceIn(0f, 500f)
            }
            elapsed.floatValue = wallMs - pausedMs
        }
        dismissOnce()
    }

    var containerOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var mascotCenterInRoot by remember { mutableStateOf<Offset?>(null) }

    val elapsedMsProvider = remember(elapsed) {
        { elapsed.floatValue }
    }

    val targetAnchorLocal = remember(aiEntryAnchorInRoot, containerOriginInRoot, containerSize) {
        aiEntryAnchorInRoot?.let { anchorInRoot ->
            val local = anchorInRoot - containerOriginInRoot
            if (containerSize.width > 0 && containerSize.height > 0 &&
                local.x in 0f..containerSize.width.toFloat() &&
                local.y in 0f..containerSize.height.toFloat()
            ) {
                local
            } else {
                null
            }
        }
    }

    val mascotCenterLocal = remember(mascotCenterInRoot, containerOriginInRoot, containerSize) {
        mascotCenterInRoot?.let { centerInRoot ->
            centerInRoot - containerOriginInRoot
        } ?: if (containerSize.width > 0 && containerSize.height > 0) {
            Offset(containerSize.width * 0.5f, containerSize.height * 0.42f)
        } else {
            null
        }
    }

    var aiPulseSent by remember { mutableStateOf(false) }
    val aiPulseDue by remember(targetAnchorLocal) {
        derivedStateOf {
            targetAnchorLocal != null &&
                GuideCelebrationTimeline.shouldTriggerAiPulse(elapsedMsProvider())
        }
    }
    LaunchedEffect(aiPulseDue) {
        if (aiPulseDue && !aiPulseSent) {
            aiPulseSent = true
            latestOnAiEntryPulse()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    containerOriginInRoot = coords.positionInRoot()
                    containerSize = coords.size
                }
            }
            .semantics {
                contentDescription = "新手导览完成庆祝动画，轻触可跳过"
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val lifted = event.changes.any { !it.pressed && it.previousPressed }
                        event.changes.forEach { it.consume() }
                        if (lifted) {
                            dismissOnce()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        CelebrationBackground(
            elapsedMsProvider = elapsedMsProvider,
            isDark = isDark,
            modifier = Modifier.fillMaxSize(),
        )

        CelebrationGlow(
            elapsedMsProvider = elapsedMsProvider,
            mascotCenterLocal = mascotCenterLocal,
            isDark = isDark,
            modifier = Modifier.fillMaxSize(),
        )

        CelebrationParticles(
            elapsedMsProvider = elapsedMsProvider,
            mascotCenterLocal = mascotCenterLocal,
            isDark = isDark,
            modifier = Modifier.fillMaxSize(),
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 22.dp),
        ) {
            MascotAnimation(
                elapsedMsProvider = elapsedMsProvider,
                onCenterInRootMeasured = { mascotCenterInRoot = it },
                onReady = { mascotReady = true },
            )
            Spacer(Modifier.height(22.dp))
            CelebrationMessage(elapsedMsProvider = elapsedMsProvider)
        }

        CompletionTransition(
            elapsedMsProvider = elapsedMsProvider,
            mascotCenterLocal = mascotCenterLocal,
            targetAnchorLocal = targetAnchorLocal,
            isDark = isDark,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * 主题自适应柔光幕布：在浅色/深色模式下以克制的透光蓝紫氛围承托角色演出，
 * 平滑进出而不产生生硬白/黑闪屏。
 */
@Composable
private fun CelebrationBackground(
    elapsedMsProvider: () -> Float,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val baseColor = if (isDark) AppBackgroundDark else AppBackgroundLight
    val centerGlow = if (isDark) Color(0xFF1D2B53) else Color(0xFFE8EEFF)
    val vignetteTint = if (isDark) Color(0xFF0A0D14) else Color(0xFFDCE3FA)

    Canvas(modifier = modifier) {
        val elapsedMs = elapsedMsProvider()
        val envelope = GuideCelebrationTimeline.backdropEnvelope(elapsedMs)
        if (envelope <= 0.002f) return@Canvas

        val scrimAlpha = GuideCelebrationTimeline.backdropAlpha(elapsedMs, isDark)
        drawRect(color = baseColor.copy(alpha = scrimAlpha))

        val focusCenter = Offset(size.width * 0.5f, size.height * 0.42f)
        val radialRadius = size.maxDimension * 0.72f
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    centerGlow.copy(alpha = (if (isDark) 0.40f else 0.32f) * envelope),
                    Color.Transparent,
                    vignetteTint.copy(alpha = (if (isDark) 0.28f else 0.22f) * envelope),
                ),
                center = focusCenter,
                radius = radialRadius,
            )
        )
    }
}

/**
 * 角色后方光晕层：Phase 1 柔蓝预期光环 + Phase 3 跳跃顶点双层细涟漪与暖亮氛围光。
 */
@Composable
private fun CelebrationGlow(
    elapsedMsProvider: () -> Float,
    mascotCenterLocal: Offset?,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val skyGlow = Color(0xFF93C5FD)
    val softHalo = if (isDark) colors.primary else colors.inversePrimary
    val warmAura = if (isDark) Color(0xFFBFDBFE) else Color(0xFFE0F2FE)

    Canvas(modifier = modifier) {
        val elapsedMs = elapsedMsProvider()
        val origin = mascotCenterLocal ?: Offset(size.width * 0.5f, size.height * 0.42f)

        // Phase 1 预期光晕 + 轻柔常驻底光
        val env = GuideCelebrationTimeline.anticipationGlowEnvelope(elapsedMs)
        if (env > 0.002f) {
            val radiusFactor = GuideCelebrationTimeline.anticipationGlowRadiusFactor(elapsedMs)
            val baseRadius = 152.dp.toPx() * radiusFactor
            val coreAlpha = (if (isDark) 0.24f else 0.28f) * env
            val midAlpha = (if (isDark) 0.12f else 0.15f) * env
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        skyGlow.copy(alpha = coreAlpha),
                        softHalo.copy(alpha = midAlpha),
                        Color.Transparent,
                    ),
                    center = origin,
                    radius = baseRadius.coerceAtLeast(1f),
                ),
                radius = baseRadius,
                center = origin,
            )
        }

        // Phase 3 跳跃顶点暖亮呼吸光晕
        val burstIntensity = GuideCelebrationTimeline.burstAuraIntensity(elapsedMs)
        if (burstIntensity > 0.002f) {
            val auraRadius = (128.dp + 44.dp * burstIntensity).toPx()
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        warmAura.copy(alpha = (if (isDark) 0.26f else 0.42f) * burstIntensity),
                        skyGlow.copy(alpha = (if (isDark) 0.14f else 0.20f) * burstIntensity),
                        Color.Transparent,
                    ),
                    center = origin,
                    radius = auraRadius,
                ),
                radius = auraRadius,
                center = origin,
            )
        }

        // Phase 3 两道精致同心扩散细涟漪
        val ring0Progress = GuideCelebrationTimeline.rippleProgress(elapsedMs, ringIndex = 0)
        val ring0Alpha = GuideCelebrationTimeline.rippleAlpha(ring0Progress, isDark, ringIndex = 0)
        if (ring0Alpha > 0.002f) {
            val radius = (46.dp + 144.dp * ring0Progress).toPx()
            val stroke = (2.2.dp - 1.3.dp * ring0Progress).toPx().coerceAtLeast(0.8f)
            drawCircle(
                color = skyGlow.copy(alpha = ring0Alpha),
                radius = radius,
                center = origin,
                style = Stroke(width = stroke),
            )
        }

        val ring1Progress = GuideCelebrationTimeline.rippleProgress(elapsedMs, ringIndex = 1)
        val ring1Alpha = GuideCelebrationTimeline.rippleAlpha(ring1Progress, isDark, ringIndex = 1)
        if (ring1Alpha > 0.002f) {
            val radius = (40.dp + 118.dp * ring1Progress).toPx()
            val stroke = (1.6.dp - 0.9.dp * ring1Progress).toPx().coerceAtLeast(0.6f)
            drawCircle(
                color = softHalo.copy(alpha = ring1Alpha),
                radius = radius,
                center = origin,
                style = Stroke(width = stroke),
            )
        }
    }
}

private enum class CelebrationParticleKind {
    SPARKLE_4PT,
    LUMINOUS_DOT,
    CONFETTI_RIBBON,
}

private data class CelebrationParticleSpec(
    val kind: CelebrationParticleKind,
    val side: Float,
    val spawnOffsetXDp: Float,
    val spawnOffsetYDp: Float,
    val vxDpPerSec: Float,
    val vyDpPerSec: Float,
    val drag: Float,
    val gravityDpPerSec2: Float,
    val sizeDp: Float,
    val aspectRatio: Float,
    val initialAngleDeg: Float,
    val spinDegPerSec: Float,
    val flipFreqRadPerSec: Float,
    val twinklePhase: Float,
    val lifeSec: Float,
    val colorIndex: Int,
    val maxAlpha: Float,
)

private fun buildCelebrationParticles(): List<CelebrationParticleSpec> {
    var seed = 0x5B2E94A1L
    fun nextFloat(): Float {
        seed = (seed * 6364136223846793005L + 1442695040888963407L)
        val bits = ((seed ushr 40) and 0xFFFFFFL).toInt()
        return bits / 16777216f
    }

    val totalCount = 38
    return List(totalCount) { index ->
        val side = if (index % 2 == 0) -1f else 1f
        val kind = when {
            index % 3 == 0 -> CelebrationParticleKind.SPARKLE_4PT
            index % 3 == 1 -> CelebrationParticleKind.CONFETTI_RIBBON
            else -> CelebrationParticleKind.LUMINOUS_DOT
        }
        // 严格从角色左右双翼外侧发射并向外扩散，避开面部与居中文字区域
        val spawnX = side * (64f + nextFloat() * 38f)
        val spawnY = -44f + nextFloat() * 68f
        val vx = side * (98f + nextFloat() * 172f)
        val vy = -(138f + nextFloat() * 204f)
        val drag = when (kind) {
            CelebrationParticleKind.CONFETTI_RIBBON -> 1.80f + nextFloat() * 0.45f
            CelebrationParticleKind.SPARKLE_4PT -> 1.38f + nextFloat() * 0.38f
            CelebrationParticleKind.LUMINOUS_DOT -> 1.48f + nextFloat() * 0.42f
        }
        val gravity = when (kind) {
            CelebrationParticleKind.CONFETTI_RIBBON -> 195f + nextFloat() * 85f
            CelebrationParticleKind.SPARKLE_4PT -> 145f + nextFloat() * 70f
            CelebrationParticleKind.LUMINOUS_DOT -> 160f + nextFloat() * 80f
        }
        val sizeDp = when (kind) {
            CelebrationParticleKind.SPARKLE_4PT -> 6.5f + nextFloat() * 5.0f
            CelebrationParticleKind.CONFETTI_RIBBON -> 4.2f + nextFloat() * 2.6f
            CelebrationParticleKind.LUMINOUS_DOT -> 2.8f + nextFloat() * 2.4f
        }
        val aspect = if (kind == CelebrationParticleKind.CONFETTI_RIBBON) {
            1.7f + nextFloat() * 0.9f
        } else {
            1f
        }
        CelebrationParticleSpec(
            kind = kind,
            side = side,
            spawnOffsetXDp = spawnX,
            spawnOffsetYDp = spawnY,
            vxDpPerSec = vx,
            vyDpPerSec = vy,
            drag = drag,
            gravityDpPerSec2 = gravity,
            sizeDp = sizeDp,
            aspectRatio = aspect,
            initialAngleDeg = nextFloat() * 360f,
            spinDegPerSec = side * (110f + nextFloat() * 210f),
            flipFreqRadPerSec = 5.5f + nextFloat() * 5.5f,
            twinklePhase = nextFloat() * (2f * PI.toFloat()),
            lifeSec = 1.48f + nextFloat() * 0.88f,
            colorIndex = index % 6,
            maxAlpha = when (kind) {
                CelebrationParticleKind.SPARKLE_4PT -> 0.92f
                CelebrationParticleKind.CONFETTI_RIBBON -> 0.86f
                CelebrationParticleKind.LUMINOUS_DOT -> 0.78f
            },
        )
    }
}

/**
 * 确定性闭式物理粒子层（零逐帧对象分配）：
 * 混合四角星芒、柔和光点与轻盈几何飘带，采用空气阻力 + 重力 + 翻转自旋，
 * 并通过双翼侧向发射留出角色面部与文案净空区。
 */
@Composable
private fun CelebrationParticles(
    elapsedMsProvider: () -> Float,
    mascotCenterLocal: Offset?,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val particles = remember { buildCelebrationParticles() }
    val reusableStarPath = remember { Path() }
    val palette = remember(isDark) {
        if (isDark) {
            listOf(
                Color(0xFF93C5FD),
                Color(0xFFB8C4FF),
                Color(0xFFBFDBFE),
                Color(0xFFA5B4FC),
                Color(0xFFE0F2FE),
                Color(0xFFFFFFFF),
            )
        } else {
            listOf(
                Color(0xFF60A5FA),
                Color(0xFF4355B9),
                Color(0xFF93C5FD),
                Color(0xFF818CF8),
                Color(0xFFBAE6FD),
                Color(0xFFFFFFFF),
            )
        }
    }

    Canvas(modifier = modifier) {
        val elapsedMs = elapsedMsProvider()
        val t = GuideCelebrationTimeline.particleElapsedSec(elapsedMs)
        val globalFade = GuideCelebrationTimeline.particleGlobalFade(elapsedMs)
        if (t <= 0f || globalFade <= 0.002f) return@Canvas

        val origin = mascotCenterLocal ?: Offset(size.width * 0.5f, size.height * 0.42f)
        val densityScale = density

        for (i in particles.indices) {
            val p = particles[i]
            if (t >= p.lifeSec) continue

            val lifeRatio = (t / p.lifeSec).coerceIn(0f, 1f)
            val scaleIn = (t / 0.11f).coerceIn(0f, 1f)
            val fadeOut = (1f - ((lifeRatio - 0.52f) / 0.48f).coerceIn(0f, 1f)).pow(1.4f)
            val baseAlpha = p.maxAlpha * scaleIn * fadeOut * globalFade
            if (baseAlpha <= 0.005f) continue

            // 闭式阻尼弹道：严格绑定主时间轴，无帧率漂移
            val k = p.drag
            val decay = (1f - exp((-k * t).toDouble()).toFloat()) / k
            val terminalV = p.gravityDpPerSec2 / k
            val x = origin.x + (p.spawnOffsetXDp + p.vxDpPerSec * decay) * densityScale
            val y = origin.y + (p.spawnOffsetYDp + (p.vyDpPerSec - terminalV) * decay + terminalV * t) * densityScale
            val color = palette[p.colorIndex]

            when (p.kind) {
                CelebrationParticleKind.SPARKLE_4PT -> {
                    val twinkle = 0.78f + 0.22f * sin(p.twinklePhase + t * 7.5f)
                    val outerR = p.sizeDp * densityScale * (0.55f + 0.45f * scaleIn) * twinkle
                    val innerR = outerR * 0.24f
                    val angle = p.initialAngleDeg + p.spinDegPerSec * 0.35f * t
                    rotate(degrees = angle, pivot = Offset(x, y)) {
                        drawFourPointStar(
                            path = reusableStarPath,
                            cx = x,
                            cy = y,
                            outerRadius = outerR,
                            innerRadius = innerR,
                            color = color.copy(alpha = baseAlpha * twinkle),
                        )
                    }
                }

                CelebrationParticleKind.LUMINOUS_DOT -> {
                    val r = p.sizeDp * densityScale * (0.6f + 0.4f * scaleIn)
                    drawCircle(
                        color = color.copy(alpha = baseAlpha * 0.26f),
                        radius = r * 2.1f,
                        center = Offset(x, y),
                    )
                    drawCircle(
                        color = color.copy(alpha = baseAlpha),
                        radius = r,
                        center = Offset(x, y),
                    )
                }

                CelebrationParticleKind.CONFETTI_RIBBON -> {
                    val w = p.sizeDp * densityScale * (0.65f + 0.35f * scaleIn)
                    val flipFactor = 0.28f + 0.72f * abs(cos(p.twinklePhase + t * p.flipFreqRadPerSec))
                    val h = w * p.aspectRatio * flipFactor
                    val angle = p.initialAngleDeg + p.spinDegPerSec * t
                    rotate(degrees = angle, pivot = Offset(x, y)) {
                        drawRoundRect(
                            color = color.copy(alpha = baseAlpha),
                            topLeft = Offset(x - w * 0.5f, y - h * 0.5f),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(w * 0.38f, w * 0.38f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 理工娘透明 Animated WebP 角色舞台：
 * - 在 `Dispatchers.IO` 异步通过原生 `ImageDecoder` 解码 `R.raw.mascot_guide_celebration`，设定 `repeatCount = 0`；
 * - 精准在 Phase 2 起点（300ms）启动播放，Phase 2–6 不施加伪缩放变形，仅在 Phase 7 柔和凝结退场；
 * - 异常机型解码失败时优雅回退至静态 `R.drawable.ic_ai_copilot`，离开组合即刻停止并释放回调。
 */
@Composable
private fun MascotAnimation(
    elapsedMsProvider: () -> Float,
    onCenterInRootMeasured: (Offset) -> Unit,
    onReady: () -> Unit,
) {
    val context = LocalContext.current
    val latestOnMeasured by rememberUpdatedState(onCenterInRootMeasured)

    val decodeState by produceState<MascotDecodeResult>(
        initialValue = MascotDecodeResult.Loading,
        key1 = context,
    ) {
        value = withContext(Dispatchers.IO) {
            val decoded = runCatching {
                val source = ImageDecoder.createSource(
                    context.resources,
                    R.raw.mascot_guide_celebration,
                )
                ImageDecoder.decodeDrawable(source).also { drawable ->
                    if (drawable is AnimatedImageDrawable) {
                        drawable.repeatCount = 0
                    }
                }
            }.getOrNull()
            if (decoded != null) {
                MascotDecodeResult.Ready(decoded)
            } else {
                MascotDecodeResult.Fallback
            }
        }
    }

    LaunchedEffect(decodeState) {
        if (decodeState !is MascotDecodeResult.Loading) onReady()
    }
    val readyDrawable = (decodeState as? MascotDecodeResult.Ready)?.drawable
    DisposableEffect(readyDrawable) {
        onDispose {
            (readyDrawable as? AnimatedImageDrawable)?.apply {
                stop()
                clearAnimationCallbacks()
            }
        }
    }

    val shouldStartPlayback by remember {
        derivedStateOf { GuideCelebrationTimeline.shouldStartMascot(elapsedMsProvider()) }
    }
    val hasStartedRef = remember(readyDrawable) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .sizeIn(maxWidth = 248.dp, maxHeight = 248.dp)
            .aspectRatio(1f)
            .onGloballyPositioned { coords ->
                if (coords.isAttached && coords.size.width > 0 && coords.size.height > 0) {
                    val pos = coords.positionInRoot()
                    latestOnMeasured(
                        Offset(
                            x = pos.x + coords.size.width * 0.5f,
                            y = pos.y + coords.size.height * 0.5f,
                        )
                    )
                }
            }
            .graphicsLayer {
                val elapsedMs = elapsedMsProvider()
                val exitScale = GuideCelebrationTimeline.mascotStageExitScale(elapsedMs)
                alpha = GuideCelebrationTimeline.mascotStageAlpha(elapsedMs)
                scaleX = exitScale
                scaleY = exitScale
            },
        contentAlignment = Alignment.Center,
    ) {
        when (val state = decodeState) {
            is MascotDecodeResult.Ready -> {
                AndroidView(
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        }
                    },
                    update = { imageView ->
                        if (imageView.drawable !== state.drawable) {
                            imageView.setImageDrawable(state.drawable)
                        }
                        if (shouldStartPlayback && !hasStartedRef.value) {
                            hasStartedRef.value = true
                            (state.drawable as? AnimatedImageDrawable)?.start()
                        }
                    },
                    onRelease = { imageView ->
                        (imageView.drawable as? AnimatedImageDrawable)?.apply {
                            stop()
                            clearAnimationCallbacks()
                        }
                        imageView.setImageDrawable(null)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            MascotDecodeResult.Fallback -> {
                Image(
                    painter = painterResource(R.drawable.ic_ai_copilot),
                    contentDescription = "理工娘",
                    modifier = Modifier.size(164.dp),
                )
            }

            MascotDecodeResult.Loading -> Unit
        }
    }
}

private sealed interface MascotDecodeResult {
    data object Loading : MascotDecodeResult
    data class Ready(val drawable: Drawable) : MascotDecodeResult
    data object Fallback : MascotDecodeResult
}

/**
 * 原生 Compose 排版文案层：
 * - 主标题「准备好啦！」30sp Bold，在 1.60s 起以 28ms 错峰柔和上浮淡入；
 * - 副标题「和理工娘一起，开启校园新日常。」16sp，延迟 150ms（1.75s）温润跟进。
 */
@Composable
private fun CelebrationMessage(
    elapsedMsProvider: () -> Float,
) {
    val colors = MaterialTheme.colorScheme
    val titleSize = minOf(30f, 48f / androidx.compose.ui.platform.LocalDensity.current.fontScale).sp
    val titleChars = remember { CELEBRATION_TITLE.map { it.toString() } }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.graphicsLayer {
            alpha = GuideCelebrationTimeline.textExitAlpha(elapsedMsProvider())
        },
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clearAndSetSemantics {
                text = AnnotatedString(CELEBRATION_TITLE)
            },
        ) {
            titleChars.forEachIndexed { index, ch ->
                Text(
                    text = ch,
                    fontSize = titleSize,
                    lineHeight = titleSize * 1.25f,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                    color = colors.onSurface,
                    modifier = Modifier.graphicsLayer {
                        val p = GuideCelebrationTimeline.titleCharProgress(
                            elapsedMs = elapsedMsProvider(),
                            charIndex = index,
                        )
                        alpha = p
                        // A soft staggered landing as each glyph reaches the baseline.
                        val lift = kotlin.math.sin(p * Math.PI).toFloat()
                        translationY = (14f * (1f - p) - 6f * lift).dp.toPx()
                        scaleX = 0.94f + 0.06f * p + 0.055f * lift
                        scaleY = scaleX
                    },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = CELEBRATION_SUBTITLE,
            fontSize = 16.sp,
            lineHeight = 23.sp,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer {
                val p = GuideCelebrationTimeline.subtitleProgress(elapsedMsProvider())
                alpha = p
                translationY = 12.dp.toPx() * (1f - p)
            },
        )
    }
}

/**
 * Phase 7 品牌彩蛋收尾：
 * 角色柔和收束为天蓝星光，若有可见的底栏/侧栏 AI 入口坐标，则划出柔和星尘弧线飞回该图标并点亮微光涟漪；
 * 若入口不可见，则仅完成星光柔和消散，绝无突兀跳变。
 */
@Composable
private fun CompletionTransition(
    elapsedMsProvider: () -> Float,
    mascotCenterLocal: Offset?,
    targetAnchorLocal: Offset?,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val reusableStarPath = remember { Path() }
    val starlightBlue = if (isDark) Color(0xFF93C5FD) else Color(0xFF60A5FA)
    val starlightIce = Color(0xFFE0F2FE)

    Canvas(modifier = modifier) {
        val elapsedMs = elapsedMsProvider()
        if (elapsedMs < GuideCelebrationTimeline.ORB_MORPH_START_MS) return@Canvas

        val origin = mascotCenterLocal ?: Offset(size.width * 0.5f, size.height * 0.42f)

        // 1. 角色中心凝结成柔和星光球（3260–3520ms）
        val orbAlpha = GuideCelebrationTimeline.mascotOrbMorphAlpha(elapsedMs)
        if (orbAlpha > 0.002f) {
            val haloRadius = (24.dp + 12.dp * orbAlpha).toPx()
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.85f * orbAlpha),
                        starlightBlue.copy(alpha = 0.52f * orbAlpha),
                        Color.Transparent,
                    ),
                    center = origin,
                    radius = haloRadius,
                ),
                radius = haloRadius,
                center = origin,
            )
            val starR = (10.dp + 5.dp * orbAlpha).toPx()
            drawFourPointStar(
                path = reusableStarPath,
                cx = origin.x,
                cy = origin.y,
                outerRadius = starR,
                innerRadius = starR * 0.24f,
                color = Color.White.copy(alpha = 0.92f * orbAlpha),
            )
        }

        val target = targetAnchorLocal ?: return@Canvas

        // 2. 星光彗星沿二次贝塞尔弧线飞向底栏 AI 入口（3340–3680ms）
        val cometP = GuideCelebrationTimeline.cometProgress(elapsedMs)
        if (cometP > 0.002f && elapsedMs <= GuideCelebrationTimeline.COMET_END_MS + 70f) {
            val arrivalFade = if (elapsedMs <= GuideCelebrationTimeline.COMET_END_MS) {
                1f
            } else {
                1f - ((elapsedMs - GuideCelebrationTimeline.COMET_END_MS) / 70f).coerceIn(0f, 1f)
            }
            val launchFade = (cometP / 0.12f).coerceIn(0f, 1f)
            val cometAlpha = launchFade * arrivalFade

            // 精致星尘拖尾（沿同一条贝塞尔弧线等距采样，零额外分配）
            val trailSamples = 11
            var prevPoint: Offset? = null
            for (step in trailSamples downTo 0) {
                val sampleT = (cometP - step * 0.032f).coerceAtLeast(0f)
                val point = GuideCelebrationTimeline.starlightArcPosition(origin, target, sampleT)
                val tailWeight = (1f - step.toFloat() / trailSamples).pow(1.6f)
                prevPoint?.let { prev ->
                    drawLine(
                        color = starlightBlue.copy(alpha = 0.42f * tailWeight * cometAlpha),
                        start = prev,
                        end = point,
                        strokeWidth = (4.5.dp.toPx() * tailWeight).coerceAtLeast(0.8f),
                        cap = StrokeCap.Round,
                    )
                }
                if (step in 1..8) {
                    val dotRadius = (2.8.dp.toPx() * tailWeight).coerceAtLeast(0.8f)
                    drawCircle(
                        color = starlightIce.copy(alpha = 0.65f * tailWeight * cometAlpha),
                        radius = dotRadius,
                        center = point,
                    )
                }
                prevPoint = point
            }

            // 彗星头部光晕与旋转四角星
            val head = GuideCelebrationTimeline.starlightArcPosition(origin, target, cometP)
            val headHaloRadius = 19.dp.toPx()
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.90f * cometAlpha),
                        starlightBlue.copy(alpha = 0.56f * cometAlpha),
                        Color.Transparent,
                    ),
                    center = head,
                    radius = headHaloRadius,
                ),
                radius = headHaloRadius,
                center = head,
            )
            val headStarR = 11.dp.toPx() * (0.85f + 0.15f * sin(cometP * PI.toFloat()))
            rotate(degrees = cometP * 145f, pivot = head) {
                drawFourPointStar(
                    path = reusableStarPath,
                    cx = head.x,
                    cy = head.y,
                    outerRadius = headStarR,
                    innerRadius = headStarR * 0.25f,
                    color = Color.White.copy(alpha = 0.96f * cometAlpha),
                )
            }
        }

        // 3. 抵达 AI 入口时的轻柔微光涟漪（3630–3800ms）
        val landingP = GuideCelebrationTimeline.landingShimmerProgress(elapsedMs)
        if (landingP > 0.002f && landingP < 0.998f) {
            val fade = (1f - landingP).pow(1.4f)
            val ringRadius = (10.dp + 24.dp * landingP).toPx()
            drawCircle(
                color = starlightBlue.copy(alpha = (if (isDark) 0.58f else 0.48f) * fade),
                radius = ringRadius,
                center = target,
                style = Stroke(width = (2.dp * fade).toPx().coerceAtLeast(0.7f)),
            )
        }
    }
}

/** 用预分配 [Path] 绘制清脆内凹四角星，避免每帧创建对象。 */
private fun DrawScope.drawFourPointStar(
    path: Path,
    cx: Float,
    cy: Float,
    outerRadius: Float,
    innerRadius: Float,
    color: Color,
) {
    path.reset()
    path.moveTo(cx, cy - outerRadius)
    path.quadraticTo(cx + innerRadius, cy - innerRadius, cx + outerRadius, cy)
    path.quadraticTo(cx + innerRadius, cy + innerRadius, cx, cy + outerRadius)
    path.quadraticTo(cx - innerRadius, cy + innerRadius, cx - outerRadius, cy)
    path.quadraticTo(cx - innerRadius, cy - innerRadius, cx, cy - outerRadius)
    path.close()
    drawPath(path = path, color = color)
}
