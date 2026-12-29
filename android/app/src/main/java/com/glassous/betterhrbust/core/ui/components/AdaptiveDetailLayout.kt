package com.glassous.betterhrbust.core.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.FloatingSheetConcentricMetrics
import com.glassous.glescompose.sheet.LocalFloatingSheetMetrics
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// The pager keeps neighbouring tabs composed. Only the visible tab can own a sheet or Back.
internal val LocalDetailOwner = compositionLocalOf { true }

@Composable
internal inline fun <reified T : Any> rememberDetailSelection(): MutableState<T?> =
    rememberSaveable(stateSaver = Saver<T?, String>(
        save = { it?.let { item -> Json.encodeToString(item) } },
        restore = { Json.decodeFromString<T>(it) }
    )) { mutableStateOf(null) }

// Width is measured inside the dock and any parent pane, not against the physical display.
internal fun detailWidth(available: Dp, minMain: Dp, fontScale: Float): Dp {
    val minimum = 360.dp * fontScale.coerceIn(1f, 1.35f)
    if (available < minMain + minimum) return 0.dp
    return (available * 0.40f).coerceIn(minimum, 520.dp).coerceAtMost(available - minMain)
}

@Composable
internal fun AdaptiveDetailLayout(
    selected: Boolean,
    modifier: Modifier = Modifier,
    minMain: Dp = 440.dp,
    detail: @Composable (inline: Boolean) -> Unit,
    main: @Composable () -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = detailWidth(maxWidth, minMain, LocalDensity.current.fontScale)
        val active = LocalDetailOwner.current && selected
        val sideBySide = active && width > 0.dp
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight()) { main() }
            if (sideBySide) {
                Box(Modifier.width(width).fillMaxHeight()) { detail(true) }
            }
        }
        if (active && !sideBySide) detail(false)
    }
}

/** Reuse the same GLES concentric shapes and actions in a pane and in a floating sheet. */
@Composable
internal fun DetailSurface(
    inPane: Boolean,
    title: String,
    onDismiss: () -> Unit,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    topInset: Dp = LocalTopContentInset.current + 16.dp,
    content: @Composable (FloatingSheetConcentricMetrics, Dp) -> Unit
) {
    if (!inPane) {
        FloatingBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true),
            containerColor = color
        ) { content(sheetMetrics, handleTopInset) }
        return
    }
    BackHandler(onBack = onDismiss)
    Surface(
        modifier = Modifier.fillMaxSize().padding(
            top = topInset, end = 16.dp, bottom = LocalBottomContentInset.current + 16.dp
        ),
        shape = MaterialTheme.shapes.extraLarge,
        color = color
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭$title")
                }
            }
            content(LocalFloatingSheetMetrics.current, 0.dp)
        }
    }
}
