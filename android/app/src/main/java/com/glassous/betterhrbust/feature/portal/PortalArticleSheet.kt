package com.glassous.betterhrbust.feature.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassous.betterhrbust.core.model.PortalArticle
import com.glassous.betterhrbust.core.ui.components.FloatingBottomSheet
import com.glassous.betterhrbust.core.ui.components.FloatingSheetSectionPosition
import com.glassous.betterhrbust.core.ui.components.MetricPill
import com.glassous.betterhrbust.core.ui.components.PortalRichText
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.pressClickable

/**
 * 门户文章详情浮层。
 *
 * 正文交给 [PortalRichText] 结构化渲染；附件与原文都通过回调交给页面做域名校验后跳浏览器，
 * 应用内不做任何下载与代提交。
 */
@Composable
internal fun PortalArticleSheet(
    article: PortalArticle?,
    loading: Boolean,
    error: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onOpenExternal: (String) -> Unit
) {
    FloatingBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = defaultTonalCardColor()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = handleTopInset, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val metaShape = sheetMetrics.concentricCardShape(
                FloatingSheetSectionPosition.Top,
                insetPadding = 20.dp
            )

            if (article != null) {
                MetricPill(
                    text = article.date.ifBlank { "教务处门户" },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = article.title.ifBlank { "文章详情" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (article.views.isNotBlank()) {
                        Text(
                            text = "浏览次数 ${article.views}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Text(
                        text = "内容来自教务处官网",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            when {
                loading -> Text(
                    text = "正在读取正文…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp)
                )

                error.isNotBlank() -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(metaShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    TextButton(onClick = onRetry) {
                        Text(text = "重新加载", style = MaterialTheme.typography.labelLarge)
                    }
                }

                article != null -> {
                    if (article.note.isNotBlank()) {
                        Text(
                            text = article.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (article.blocks.isNotEmpty()) {
                        PortalRichText(
                            blocks = article.blocks,
                            onLinkClick = onOpenExternal
                        )
                    }
                    if (article.attachments.isNotEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "附件（${article.attachments.size}）",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            for (attachment in article.attachments) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(AppShapes.BentoTag)
                                        .pressClickable(pressedScale = 0.985f) {
                                            onOpenExternal(attachment.href)
                                        }
                                        .padding(vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AttachFile,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .padding(end = 8.dp)
                                            .size(16.dp)
                                    )
                                    Text(
                                        text = attachment.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        imageVector = Icons.Outlined.OpenInNew,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (article.blocks.isEmpty() && article.note.isBlank() && article.attachments.isEmpty()) {
                        Text(
                            text = "该文章正文无法在应用内解析，请打开原文查看。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (article != null && article.sourceUrl.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                TextButton(onClick = { onOpenExternal(article.sourceUrl) }) {
                    Icon(
                        imageVector = Icons.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(15.dp)
                    )
                    Text(
                        text = if (article.external) "在浏览器打开原文" else "在浏览器打开教务处页面",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Text(
                text = "门户内容为公开信息，具体以教务处官网为准。",
                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
