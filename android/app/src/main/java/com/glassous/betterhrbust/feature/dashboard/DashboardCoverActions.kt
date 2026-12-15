package com.glassous.betterhrbust.feature.dashboard

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.ui.components.LiquidGlassSwitch
import com.glassous.betterhrbust.core.ui.components.dockGlass
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal class CoverControls {
    var previewMonet by mutableStateOf(false)
    var pending by mutableStateOf<Bitmap?>(null)
    var photo by mutableStateOf<Bitmap?>(null)
    var frame by mutableStateOf(IntSize.Zero)
    var anchor by mutableStateOf(Offset.Zero)
    var root by mutableStateOf(Offset.Zero)
    var progress by mutableStateOf<State<Float>?>(null)
}

@Composable
internal fun LoadCoverPhoto(name: String?, store: DashboardCoverStore, controls: CoverControls) {
    LaunchedEffect(name) {
        controls.photo = name?.let {
            try {
                store.read(it)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                store.remove(it)
                null
            }
        }
    }
}

@Composable
internal fun DashboardCoverActions(
    controls: CoverControls, backdrop: Backdrop, store: DashboardCoverStore,
    editor: CoverEditor?, prefs: AppPreferences?, manager: UserPreferencesManager, selected: Boolean,
    syncing: Boolean, onSync: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun perform(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, "封面处理失败，请重试", Toast.LENGTH_SHORT).show()
            } finally {
                busy = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) perform {
            if (controls.pending == null) controls.previewMonet = prefs?.monetEnabled == true
            controls.pending = store.open(uri)
        }
    }
    val frame = controls.frame
    val pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    editor?.let {
        BackHandler { if (!busy) controls.pending = null }
    }
    val progress = controls.progress ?: return
    val alpha = progress.value.fade(0f, .20f)
    if (alpha <= 0f) return
    var expanded by remember(selected) { mutableStateOf(false) }
    val file = prefs?.coverFile
    val pressedSource = remember { MutableInteractionSource() }
    val pressed by pressedSource.collectIsPressedAsState()
    val motion = remember { Animatable(0f) }
    LaunchedEffect(expanded, pressed) {
        val target = when {
            expanded -> 1f
            pressed -> -.032f
            else -> 0f
        }
        motion.animateTo(target, spring(dampingRatio = .78f, stiffness = if (expanded) 280f else 480f,
            visibilityThreshold = .002f))
    }
    BackHandler(expanded) { expanded = false }
    val p = motion.value
    val density = LocalDensity.current
    val offset = controls.anchor - controls.root
    // Keep all rows mounted while the card shrinks after restoring the default.
    var closingWithCover by remember { mutableStateOf(false) }
    if (expanded) SideEffect { closingWithCover = file != null }
    val showCoverRows = if (expanded) file != null else closingWithCover
    val row = maxOf(52.dp, with(density) { 26.sp.toDp() + 16.dp })
    val labelStyle = MaterialTheme.typography.bodyLarge
    val measurer = rememberTextMeasurer()
    val width = remember(showCoverRows, measurer, labelStyle, frame.width, density) {
        with(density) {
            fun label(text: String) = measurer.measure(text, labelStyle, softWrap = false).size.width.toDp()
            val content = if (showCoverRows) {
                maxOf(label("修改封面"), label("恢复默认封面"), label("莫奈取色") + SwitchGap + CoverSwitchWidth)
            } else label("设置封面")
            (content + MenuInset * 2 + 1.dp).coerceAtMost((frame.width.toDp() - 48.dp).coerceAtLeast(96.dp))
        }
    }
    val height = if (!showCoverRows) row + 8.dp else row * 3 + 12.dp
    val shape = RoundedCornerShape((24 + 4 * p).dp)
    val buttonsAlpha = p.fade(0f, .32f)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxMenuHeight = (maxHeight - with(density) { offset.y.toDp() } - 12.dp).coerceAtLeast(48.dp)
        val targetHeight = minOf(height, maxMenuHeight)
        if (expanded || p > .02f) {
            Box(Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.pressed && !it.previousPressed }) expanded = false
                        event.changes.forEach { it.consume() }
                    }
                }
            })
        }
        Box(Modifier
            .absoluteOffset { IntOffset((offset.x + (96.dp - width).toPx() * p).roundToInt(), offset.y.roundToInt()) }
            .size(96.dp + (width - 96.dp) * p, 48.dp + (targetHeight - 48.dp) * p)
            .graphicsLayer { this.alpha = alpha }
            .dockGlass(backdrop, { shape }).clip(shape),
            contentAlignment = Alignment.TopEnd
        ) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                if (buttonsAlpha > 0f) {
                    Row(Modifier.requiredSize(96.dp, 48.dp).graphicsLayer { this.alpha = buttonsAlpha }) {
                        IconButton(onClick = onSync, enabled = !syncing && !expanded, modifier = Modifier.size(48.dp)) {
                            if (syncing) LoadingIndicator(Modifier.size(22.dp).semantics { contentDescription = "正在同步教务数据" })
                            else Icon(Icons.Default.Refresh, "同步教务数据")
                        }
                        IconButton(onClick = { expanded = true }, interactionSource = pressedSource,
                            modifier = Modifier.size(48.dp)) { Icon(Icons.Default.MoreVert, "封面菜单") }
                    }
                }
                if (p > .18f) {
                    Column(Modifier.wrapContentSize(Alignment.TopEnd, unbounded = true)
                        .requiredSize(width, targetHeight).verticalScroll(rememberScrollState()).padding(vertical = if (showCoverRows) 6.dp else 4.dp)) {
                        CoverRow(if (!showCoverRows) "设置封面" else "修改封面", row, p, .18f, {
                            expanded = false
                            if (!busy) pick()
                        })
                        if (showCoverRows) {
                            val checked = prefs?.monetEnabled == true
                            val toggle: (Boolean) -> Unit = { perform { manager.setMonetEnabled(it) } }
                            CoverRow("莫奈取色", row, p, .32f, { toggle(!checked) }) {
                                Spacer(Modifier.width(SwitchGap))
                                LiquidGlassSwitch(checked, toggle, Modifier.width(CoverSwitchWidth))
                            }
                            CoverRow("恢复默认封面", row, p, .46f, {
                                expanded = false
                                if (file != null) perform { store.remove(file) }
                            })
                        }
                    }
                }
            }
        }
        if (editor != null) {
            CoverEditorOverlay(
                editor, backdrop, busy, controls.previewMonet,
                onMonetChange = { controls.previewMonet = it },
                onCancel = { controls.pending = null }, onReselect = pick,
                onConfirm = {
                    perform {
                        controls.photo = store.save(editor.bitmap, editor.crop, editor.frame, controls.previewMonet)
                        controls.pending = null
                    }
                }
            )
        }
    }
}

private val MenuInset = 22.dp
private val CoverSwitchWidth = 54.dp
private val SwitchGap = 18.dp

@Composable
private fun CoverRow(
    title: String, height: Dp, progress: Float, start: Float,
    action: () -> Unit, trailing: @Composable () -> Unit = {}
) {
    val opacity = 1f - progress.fade(start, start + .5f)
    Row(Modifier.fillMaxWidth().heightIn(min = height)
        .graphicsLayer { alpha = opacity; translationY = -8.dp.toPx() * (1 - opacity) }
        .clickable(enabled = opacity > .6f, onClick = action).padding(horizontal = MenuInset),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge)
        trailing()
    }
}
