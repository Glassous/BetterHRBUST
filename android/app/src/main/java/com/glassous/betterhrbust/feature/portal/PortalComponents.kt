package com.glassous.betterhrbust.feature.portal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.betterhrbust.core.ui.components.BentoAccentCard
import com.glassous.betterhrbust.core.ui.components.MetricPill
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.glescompose.motion.pressClickable
import com.glassous.betterhrbust.data.repository.PortalCatalog
import com.glassous.betterhrbust.data.repository.Resource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 门户两个二级页面共用的 Hero 卡。
 *
 * 「教务动态」带站内搜索；「教务资料」不需要搜索，只保留更新时间与刷新，
 * 通过 [showSearch] 区分，避免两页各写一份几乎相同的头部。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PortalHeroCard(
    title: String,
    subtitle: String,
    updatedText: String,
    onRefresh: () -> Unit,
    refreshing: Boolean = false,
    modifier: Modifier = Modifier,
    showSearch: Boolean = false,
    searchInput: String = "",
    onSearchChange: (String) -> Unit = {},
    onSearchSubmit: () -> Unit = {},
    searching: Boolean = false,
    searchEnabled: Boolean = false,
    onClearSearch: () -> Unit = {},
    pills: @Composable () -> Unit = {}
) {
    BentoAccentCard(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = AppShapes.Hero,
        decorShape = AppShapes.SoftBurst,
        decorSize = 132.dp,
        contentPadding = PaddingValues(20.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(text = subtitle, style = MaterialTheme.typography.bodySmall)
                }
                PortalRefreshButton(refreshing = refreshing, onClick = onRefresh)
            }

            Spacer(modifier = Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MetricPill(
                    text = if (refreshing) L("正在读取栏目", "Loading") else updatedText,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MetricPill(
                    text = L("无需教务登录", "No Sign-in Needed"),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            if (showSearch) {
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = searchInput,
                    onValueChange = onSearchChange,
                    placeholder = { Text(L("搜索教务公告关键词", "Search notices…")) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchInput.isNotEmpty()) IconButton(onClick = onClearSearch) {
                            Icon(Icons.Outlined.Close, contentDescription = L("清空搜索", "Clear search"))
                        }
                    },
                    singleLine = true,
                    shape = AppTextFieldShape,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .registerInputField()
                )
                Spacer(modifier = Modifier.height(6.dp))
                FilledTonalButton(onClick = onSearchSubmit, enabled = searchEnabled,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    if (searching) {
                        CircularWavyProgressIndicator(modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (searching) L("正在搜索", "Searching") else L("搜索公告", "Search Notices"))
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) { pills() }
        }
    }
}

@Composable
private fun PortalRefreshButton(refreshing: Boolean, onClick: () -> Unit) {
    Surface(
        shape = AppShapes.Pill,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .size(48.dp)
            .pressClickable(pressedScale = 0.9f, enabled = !refreshing, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (refreshing) CircularWavyProgressIndicator(modifier = Modifier.size(20.dp))
            else Icon(Icons.Outlined.Refresh, contentDescription = L("刷新栏目", "Refresh"), modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
internal fun PortalQuickPill(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        shape = AppShapes.Pill,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.pressClickable(pressedScale = 0.94f, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(text = text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun PortalSearchResultCard(
    keyword: String,
    resource: Resource<List<PortalListItem>>?,
    onRetry: () -> Unit,
    onOpen: (PortalListItem) -> Unit
) {
    TonalSurfaceCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
        PortalSectionHeader(title = L("搜索结果", "Search Results"), subtitle = L("关键词：$keyword", "Keyword: $keyword"))
        Spacer(modifier = Modifier.height(10.dp))
        when (resource) {
            null, Resource.Loading -> PortalSectionSkeleton()

            is Resource.Error -> PortalSectionError(resource.message, onRetry)

            is Resource.Success -> {
                val items = resource.data
                if (items.isEmpty()) {
                    Text(
                        text = L("未找到匹配的公告，试试更短的关键词。", "No matching notices. Try a shorter keyword."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    items.forEachIndexed { index, item ->
                        if (index > 0) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                thickness = 0.5.dp
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressClickable(pressedScale = 0.985f) { onOpen(item) }
                                .padding(vertical = 11.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2
                                )
                                if (item.column.isNotBlank()) {
                                    Text(
                                        text = item.column,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (item.date.isNotBlank()) {
                                Text(
                                    text = item.date.takeLast(5),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PortalMailboxCard(
    onCopy: () -> Unit,
    onMail: () -> Unit
) {
    TonalSurfaceCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
        PortalSectionHeader(
            title = L("教务处处长信箱", "Dean's Mailbox"),
            subtitle = L("对教学工作有建议或意见，可直接来信", "Send feedback directly to Academic Affairs")
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = L("教务处会尽快答复，或将问题转交上级部门处理。来信可实名也可匿名。", "Academic Affairs will reply or forward as appropriate. Anonymous messages are accepted."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressClickable(pressedScale = 0.985f, onClick = onCopy)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Mail,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = PortalCatalog.MAILBOX,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = L("复制", "Copy"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        TextButton(onClick = onMail) {
            Text(text = L("打开邮件应用写信", "Compose Email"), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun formatUpdatedAt(stamp: Long): String {
    if (stamp <= 0L) return L("尚未读取", "Not loaded")
    return L("读取于 ${SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(stamp))}", "Updated ${SimpleDateFormat("HH:mm", Locale.ROOT).format(Date(stamp))}")
}
