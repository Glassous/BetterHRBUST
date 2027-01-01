package com.glassous.betterhrbust.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.glescompose.dialog.LiquidGlassDialog
import com.glassous.glescompose.dialog.LiquidGlassDialogAction
import com.glassous.glescompose.dialog.LocalLiquidGlassDialogDismiss
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.ui.components.MarkdownText
import com.glassous.betterhrbust.core.ui.theme.AppShapes

/**
 * 版本更新说明弹窗
 *
 * 更新日志改用 Markdown 渲染，并在弹窗中展示；关闭按钮统一放在右上角。
 */
@Composable
fun UpdateDialog(
    currentVersion: String,
    latestVersion: String,
    publishedDate: String,
    notes: String,
    onDownload: () -> Unit,
    onIgnore: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    LiquidGlassDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        val dialogDismiss = LocalLiquidGlassDialogDismiss.current
        Column(modifier = Modifier.fillMaxWidth()) {
            // 标题行：关闭按钮固定在右上角
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = L("发现新版本 v$latestVersion", "Update available: v$latestVersion"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            append(L("当前版本 v$currentVersion", "Current v$currentVersion"))
                            if (publishedDate.isNotBlank()) {
                                append(" · ")
                                append(L("$publishedDate 发布", "Released $publishedDate"))
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = dialogDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = L("关闭", "Close"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                if (notes.isBlank()) {
                    Text(
                        text = L(
                            "该版本未提供更新说明，可前往 Release 页面查看详情。",
                            "No release notes provided. View details on the Releases page."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    MarkdownText(markdown = notes)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onIgnore != null) {
                    LiquidGlassDialogAction {
                        TextButton(onClick = onIgnore) {
                            Text(L("忽略此版本", "Ignore"))
                        }
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                LiquidGlassDialogAction {
                    TextButton(onClick = dialogDismiss) {
                        Text(L("稍后", "Later"))
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                LiquidGlassDialogAction {
                    Button(
                        onClick = onDownload,
                        shape = AppShapes.Pill
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("前往下载")
                    }
                }
            }
        }
    }
}
