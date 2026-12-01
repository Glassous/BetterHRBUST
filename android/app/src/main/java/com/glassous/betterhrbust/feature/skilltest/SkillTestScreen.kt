package com.glassous.betterhrbust.feature.skilltest

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.SkillTestResult
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.FixedPageTopBar
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.data.repository.PortalCatalog
import com.glassous.betterhrbust.data.repository.Resource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 等级考试成绩（四六级、计算机等级等校内记录）。
 *
 * 教务返回的是普通 HTML 表格，未参加或未出分时为空表属正常，这里走空态而不是错误态。
 */
@Composable
fun SkillTestScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val repository = remember { BetterHrbustApp.instance.academicRepository }
    val scope = rememberCoroutineScope()

    var resource by remember { mutableStateOf<Resource<SkillTestResult>?>(null) }

    fun load() {
        scope.launch {
            try {
                repository.skillTestScores().collect { resource = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (expired: SessionExpiredException) {
                resource = Resource.Error("教务会话已失效，请重新登录")
            } catch (e: Exception) {
                resource = Resource.Error(e.message ?: "等级考试成绩查询失败")
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = pageTopBarTopPadding(),
                bottom = LocalBottomContentInset.current + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "intro") {
                TonalSurfaceCard(contentPadding = PaddingValues(18.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "等级考试成绩",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "四六级、计算机等级等考试的校内成绩记录",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (resource is Resource.Loading) {
                            CircularWavyProgressIndicator(modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "成绩由教务处等级考试模块维护；未参加或未出分时为空属正常。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { load() }) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .size(15.dp)
                            )
                            Text(text = "刷新", style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                ExternalLinks.open(context, "academic/${PortalCatalog.SKILL_TEST_PATH}")
                            }
                        ) {
                            Text(text = "教务原站", style = MaterialTheme.typography.labelMedium)
                            Icon(
                                imageVector = Icons.Outlined.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .size(14.dp)
                            )
                        }
                    }
                }
            }

            item(key = "table") {
                TonalSurfaceCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
                    val current = resource
                    Text(
                        text = "成绩记录",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    when (current) {
                        null, Resource.Loading -> Text(
                            text = "正在读取等级考试成绩…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )

                        is Resource.Error -> Column(modifier = Modifier.padding(vertical = 6.dp)) {
                            Text(
                                text = current.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            TextButton(onClick = { load() }) {
                                Text(text = "重新加载", style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        is Resource.Success -> {
                            val result = current.data
                            if (result.rows.isEmpty()) {
                                Text(
                                    text = "暂无等级考试成绩记录。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 16.dp)
                                )
                            } else {
                                Text(
                                    text = "共 ${result.rows.size} 条",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                SkillTestTable(result)
                            }
                        }
                    }
                }
            }

            item(key = "foot") {
                Text(
                    text = "等级考试成绩与报名入口相互独立：报名在教务原站完成，此处只读展示已出分记录。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        FixedPageTopBar(title = "等级考试成绩", onBack = onBack)
    }
}

@Composable
private fun SkillTestTable(result: SkillTestResult) {
    val border = MaterialTheme.colorScheme.outlineVariant
    val columnCount = maxOf(
        result.headers.size,
        result.rows.maxOfOrNull { it.size } ?: 0
    )
    if (columnCount == 0) return

    val cellWidth: Dp = when {
        columnCount <= 3 -> 118.dp
        columnCount == 4 -> 100.dp
        else -> 88.dp
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clip(AppShapes.InnerCard)
            .border(1.dp, border, AppShapes.InnerCard)
    ) {
        if (result.headers.isNotEmpty()) {
            Row(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                repeat(columnCount) { index ->
                    TableCell(
                        text = result.headers.getOrNull(index).orEmpty(),
                        width = cellWidth,
                        border = border,
                        header = true,
                        emphasize = false
                    )
                }
            }
        }
        result.rows.forEachIndexed { rowIndex, row ->
            HorizontalDivider(color = border, thickness = 0.5.dp)
            Row {
                repeat(columnCount) { index ->
                    TableCell(
                        text = row.getOrNull(index).orEmpty(),
                        width = cellWidth,
                        border = border,
                        header = false,
                        emphasize = index == 0 && rowIndex >= 0
                    )
                }
            }
        }
    }
}

@Composable
private fun TableCell(
    text: String,
    width: Dp,
    border: Color,
    header: Boolean,
    emphasize: Boolean
) {
    Box(
        modifier = Modifier
            .width(width)
            .border(0.5.dp, border)
            .padding(horizontal = 9.dp, vertical = 9.dp)
    ) {
        Text(
            text = text.ifBlank { "—" },
            style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
            fontWeight = if (emphasize && !header) FontWeight.Medium else FontWeight.Normal,
            color = when {
                header -> MaterialTheme.colorScheme.onSurfaceVariant
                emphasize -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
