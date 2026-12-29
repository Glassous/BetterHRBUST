package com.glassous.betterhrbust.feature.settings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.R
import com.glassous.betterhrbust.core.ui.components.AssistantEdgePolicy
import com.glassous.betterhrbust.core.ui.components.dockGlass
import com.glassous.glescompose.glass.LocalRootBackdrop
import kotlin.coroutines.coroutineContext

/** A small, independent invitation to the assistant. No timer, swipe interception or expanded overlay. */
@Composable
internal fun AssistantEdgePeek(
    avatar: AssistantAvatar?,
    allowMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp, topEnd = 28.dp, bottomEnd = 28.dp)
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val systemSaving = rememberEdgePowerSaving()
    val motion = allowMotion && !systemSaving
    val offset = remember { Animatable(if (motion) -9f else 0f) }
    LaunchedEffect(motion) {
        if (!motion || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) offset.snapTo(0f)
        else offset.animateTo(0f, spring(dampingRatio = .8f, stiffness = Spring.StiffnessMedium))
    }
    val scale by animateFloatAsState(
        targetValue = if (motion && pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = .85f, stiffness = Spring.StiffnessMedium),
        label = "edgeAssistantPress"
    )
    Box(
        modifier = modifier
            .size(AssistantEdgePolicy.Width.dp, AssistantEdgePolicy.Height.dp)
            .testTag("assistant_edge_peek")
            .clip(shape)
            .dockGlass(backdrop = LocalRootBackdrop.current, shape = { shape }, enabled = motion)
            .border(if (focused || pressed) 2.dp else 1.dp,
                if (focused || pressed) colors.primary else colors.outlineVariant, shape)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "打开 AI 教务助手" },
        contentAlignment = Alignment.Center,
    ) {
        // The rail is a visual edge, not a global gesture handle.
        Box(Modifier.align(Alignment.CenterStart).width(3.dp).height(28.dp)
            .clip(RoundedCornerShape(3.dp)).background(colors.primary))
        val imageModifier = Modifier
            .size(47.dp)
            .graphicsLayer {
                translationX = if (motion) offset.value.dp.toPx() else 0f
                scaleX = if (motion) scale else 1f
                scaleY = scaleX
                if (avatar == null) rotationZ = -7f
            }
        if (avatar == null) {
            // Reuse the existing project mascot (MIT); the tilted pose is a 2D transformation.
            Image(painterResource(R.drawable.ic_ai_copilot), contentDescription = null,
                modifier = imageModifier, contentScale = ContentScale.Fit)
        } else {
            // The original dock also uses this prepared bitmap. No animated decoders in the edge.
            Image(bitmap = avatar.bitmap, contentDescription = null,
                modifier = if (avatar.showBorder) imageModifier.clip(CircleShape)
                    .border(1.dp, colors.outlineVariant, CircleShape) else imageModifier,
                contentScale = if (avatar.showBorder) ContentScale.Crop else ContentScale.Fit)
        }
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
