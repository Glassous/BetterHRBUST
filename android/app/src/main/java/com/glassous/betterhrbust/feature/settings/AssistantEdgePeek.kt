package com.glassous.betterhrbust.feature.settings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.R
import com.glassous.betterhrbust.core.ui.components.AssistantEdgePolicy
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.delay

/** The mascot is clipped by the actual window edge; only the safe, transparent target is clickable. */
@Composable
internal fun AssistantEdgePeek(
    avatar: AssistantAvatar?,
    safeStart: Float,
    allowMotion: Boolean,
    artworkHeight: Float = AssistantEdgePolicy.PreferredArtworkHeight,
    peekRequested: Boolean = false,
    revealForContext: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val pressed by source.collectIsPressedAsState()
    val systemSaving = rememberEdgePowerSaving()
    val motion = allowMotion && !systemSaving
    var entered by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    val latestClick by rememberUpdatedState(onClick)

    // The original portrait arrives gently once and stays quiet until an actual
    // touch, keyboard focus or contextual hint. There is no idle animation loop.
    LaunchedEffect(Unit) { entered = true }
    val reveal = opening || pressed || focused || peekRequested || revealForContext
    val progress by animateFloatAsState(
        targetValue = if (reveal) 1f else 0f,
        animationSpec = if (motion) spring(dampingRatio = .86f, stiffness = Spring.StiffnessMedium) else snap(),
        label = "mascotLean"
    )
    val speech by animateFloatAsState(
        targetValue = if (revealForContext) 1f else 0f,
        animationSpec = if (motion) tween(100) else snap(),
        label = "mascotSpeak"
    )
    val entrance by animateFloatAsState(
        targetValue = if (entered || !motion) 1f else 0f,
        animationSpec = if (motion) tween(160) else snap(),
        label = "mascotEntrance"
    )
    LaunchedEffect(opening, motion) {
        if (!opening) return@LaunchedEffect
        // A single quick tap gives the character time to greet the user before opening the existing AI page.
        // Reduced motion and power saving open it immediately.
        if (motion && coroutineContext[MotionDurationScale]?.scaleFactor != 0f) delay(170)
        opening = false
        latestClick()
    }

    val direction = LocalLayoutDirection.current
    val idle = if (avatar == null) painterResource(R.drawable.assistant_edge_idle) else null
    val wave = if (avatar == null) painterResource(R.drawable.assistant_edge_wave) else null
    val speak = if (avatar == null) painterResource(R.drawable.assistant_edge_speak) else null
    val custom = remember(avatar) { avatar?.let { BitmapPainter(it.bitmap) } }
    val colors = MaterialTheme.colorScheme
    val visualHeight = if (avatar == null) artworkHeight else AssistantEdgePolicy.Height
    Box(
        modifier = modifier
            .size((safeStart + AssistantEdgePolicy.Width).dp, visualHeight.dp)
            .clipToBounds(),
    ) {
        // Transparent illustrations share the same hand and baseline. In an RTL layout
        // mirror only the original edge poses (never a user's custom portrait).
        Canvas(Modifier.matchParentSize()) {
            if (custom != null && avatar != null) {
                val side = 47.dp.toPx()
                val x = if (direction == LayoutDirection.Ltr) (safeStart + (AssistantEdgePolicy.Width - 47f) / 2).dp.toPx()
                    else size.width - side - (safeStart + (AssistantEdgePolicy.Width - 47f) / 2).dp.toPx()
                translate(left = x, top = (size.height - side) / 2f) {
                    if (avatar.showBorder) {
                        val circle = Path().apply { addOval(Rect(0f, 0f, side, side)) }
                        clipPath(circle) { with(custom) { draw(Size(side, side), alpha = entrance) } }
                        val stroke = 1.dp.toPx()
                        drawCircle(colors.outlineVariant.copy(alpha = entrance), side / 2f - stroke / 2f,
                            center = Offset(side / 2f, side / 2f), style = Stroke(stroke))
                    } else with(custom) { draw(Size(side, side), alpha = entrance) }
                }
            } else {
                val frame = AssistantEdgePolicy.nativeFrame(safeStart, progress, speech, entrance, visualHeight)
                val height = visualHeight.dp.toPx()
                // Anchor the fingers to the physical start edge, not to the transparent hitbox.
                fun drawPose(painter: androidx.compose.ui.graphics.painter.Painter?,
                             pose: AssistantEdgePolicy.Pose, alpha: Float) {
                    if (painter == null || alpha <= 0f) return
                    val width = (pose.widthAt(visualHeight) * frame.scaleX).dp.toPx()
                    val ltr = direction == LayoutDirection.Ltr
                    val x = if (ltr) frame.x.dp.toPx() else size.width - width - frame.x.dp.toPx()
                    translate(left = x, top = frame.y.dp.toPx()) {
                        if (ltr) with(painter) { draw(Size(width, height), alpha = alpha) }
                        else scale(-1f, 1f, pivot = Offset(width / 2, height / 2)) {
                            with(painter) { draw(Size(width, height), alpha = alpha) }
                        }
                    }
                }
                drawPose(idle, AssistantEdgePolicy.Pose.IDLE, frame.idleAlpha)
                drawPose(wave, AssistantEdgePolicy.Pose.WAVE, frame.waveAlpha)
                drawPose(speak, AssistantEdgePolicy.Pose.SPEAK, frame.speakAlpha)
            }
        }
        // The part drawn inside the system gesture strip is purely decorative. The actual
        // click/keyboard/accessibility target starts beyond it and stays 54 x 54 dp.
        Box(
            Modifier.align(Alignment.TopEnd)
                .size(AssistantEdgePolicy.Width.dp, AssistantEdgePolicy.Height.dp)
                .testTag("assistant_edge_peek")
                .then(if (focused) Modifier.border(1.dp, colors.primary, CircleShape) else Modifier)
                .clickable(interactionSource = source, indication = null, role = Role.Button,
                    enabled = !opening, onClick = { opening = true })
                .semantics { contentDescription = "打开 AI 教务助手" }
        )
    }
}

@Composable
private fun rememberEdgePowerSaving(): Boolean {
    val context = LocalContext.current.applicationContext
    val manager = remember(context) { context.getSystemService(PowerManager::class.java) }
    var saving by remember(manager) { mutableStateOf(manager?.isPowerSaveMode == true) }
    DisposableEffect(context, manager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                saving = manager?.isPowerSaveMode == true
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        saving = manager?.isPowerSaveMode == true
        onDispose { context.unregisterReceiver(receiver) }
    }
    return saving
}
