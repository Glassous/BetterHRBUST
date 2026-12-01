package com.glassous.betterhrbust.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassous.betterhrbust.core.model.PortalBlock
import com.glassous.betterhrbust.core.model.PortalSpan
import com.glassous.betterhrbust.core.ui.theme.AppShapes

/**
 * 门户正文渲染：直接消费 [PortalBlock] 结构，不做 HTML 解析。
 *
 * 段落行高按中文长文调过（21sp），表格横向滚动、表头弱化，图片交给 [PortalImage] 采样加载。
 * 正文内的链接不在此处决定去留，统一回调给页面（页面负责白名单校验后打开浏览器）。
 */
@Composable
fun PortalRichText(
    blocks: List<PortalBlock>,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val linkColor = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        for (block in blocks) {
            when (block) {
                is PortalBlock.Heading -> Text(
                    text = spansToAnnotated(block.spans, linkColor, onLinkClick),
                    style = when (block.level) {
                        1, 2 -> MaterialTheme.typography.titleMedium
                        3 -> MaterialTheme.typography.titleSmall
                        else -> MaterialTheme.typography.bodyLarge
                    }.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )

                is PortalBlock.Paragraph -> Text(
                    text = spansToAnnotated(block.spans, linkColor, onLinkClick),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurface
                )

                is PortalBlock.BulletList -> Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (item in block.items) {
                        Row {
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.bodyMedium,
                                color = linkColor,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Text(
                                text = spansToAnnotated(item, linkColor, onLinkClick),
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                is PortalBlock.Table -> PortalTable(block)

                is PortalBlock.Image -> PortalImage(src = block.src, alt = block.alt)

                PortalBlock.Divider -> HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun PortalTable(block: PortalBlock.Table) {
    val columnCount = maxOf(block.header.size, block.rows.maxOfOrNull { it.size } ?: 0)
    if (columnCount == 0) return

    val border = MaterialTheme.colorScheme.outlineVariant
    val cellWidth = when {
        columnCount <= 2 -> 150.dp
        columnCount == 3 -> 112.dp
        else -> 92.dp
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clip(AppShapes.InnerCard)
            .border(1.dp, border, AppShapes.InnerCard)
    ) {
        if (block.header.isNotEmpty()) {
            Row(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                repeat(columnCount) { index ->
                    PortalTableCell(
                        text = block.header.getOrNull(index).orEmpty(),
                        width = cellWidth,
                        border = border,
                        header = true
                    )
                }
            }
        }
        for (row in block.rows) {
            HorizontalDivider(color = border)
            Row {
                repeat(columnCount) { index ->
                    PortalTableCell(
                        text = row.getOrNull(index).orEmpty(),
                        width = cellWidth,
                        border = border,
                        header = false
                    )
                }
            }
        }
    }
}

@Composable
private fun PortalTableCell(
    text: String,
    width: Dp,
    border: Color,
    header: Boolean
) {
    Box(
        modifier = Modifier
            .width(width)
            .border(0.5.dp, border)
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Text(
            text = text.ifBlank { "—" },
            style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
            color = if (header) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        )
    }
}

private fun spansToAnnotated(
    spans: List<PortalSpan>,
    linkColor: Color,
    onLinkClick: (String) -> Unit
): AnnotatedString = buildAnnotatedString {
    for (span in spans) {
        val text = span.text
        if (text.isEmpty()) continue

        if (span.link.isNotEmpty()) {
            withLink(
                LinkAnnotation.Clickable(
                    tag = span.link,
                    styles = TextLinkStyles(
                        style = SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline
                        )
                    ),
                    linkInteractionListener = { onLinkClick(span.link) }
                )
            ) {
                if (span.bold) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text) }
                } else {
                    append(text)
                }
            }
        } else if (span.bold) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text) }
        } else {
            append(text)
        }
    }
}
