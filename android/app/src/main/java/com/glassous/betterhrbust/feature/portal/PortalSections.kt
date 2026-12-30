package com.glassous.betterhrbust.feature.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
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
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.model.PortalColumnResult
import com.glassous.betterhrbust.core.model.PortalDownloadsResult
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.betterhrbust.core.ui.components.OrganicIconBadge
import com.glassous.betterhrbust.core.ui.components.AppSharedOrigin
import com.glassous.glescompose.navigation.SecondarySharedOrigin
import com.glassous.glescompose.navigation.SharedCardOriginContainer
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.glescompose.motion.pressClickable
import com.glassous.betterhrbust.data.repository.PortalCatalog
import com.glassous.betterhrbust.data.repository.Resource

/**
 * 门户信息流分区卡片。
 *
 * @param limit 只展示前 N 条（首屏精简），「查看全部」进入三级页面
 * @param onShowAll 右侧「查看全部」入口
 * @param origin 有「查看全部」时传入三级页来源：整张卡片作为共享容器，
 *        三级页从该卡片位置展开，条目本身不参与共享
 */
@Composable
internal fun PortalSectionCard(
    title: String,
    subtitle: String,
    resource: Resource<PortalColumnResult>?,
    emptyText: String,
    onRetry: () -> Unit,
    onOpen: (PortalListItem) -> Unit,
    modifier: Modifier = Modifier,
    limit: Int = Int.MAX_VALUE,
    onShowAll: (() -> Unit)? = null,
    origin: SecondarySharedOrigin? = null
) {
    val cardContent: @Composable (Modifier) -> Unit = { titleModifier ->
        TonalSurfaceCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PortalSectionHeader(
                    title = title,
                    subtitle = subtitle,
                    titleModifier = titleModifier,
                    modifier = Modifier.weight(1f)
                )
                if (onShowAll != null) {
                    TextButton(onClick = onShowAll) {
                        Text(
                            text = L("查看全部", "View All"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            when (resource) {
                null, Resource.Loading -> PortalSectionSkeleton()

                is Resource.Error -> PortalSectionError(resource.message, onRetry)

                is Resource.Success -> {
                    val items = resource.data.items.take(limit)
                    if (items.isEmpty()) {
                        Text(
                            text = emptyText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        items.forEachIndexed { index, item ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                    thickness = 0.5.dp
                                )
                            }
                            PortalArticleRow(item = item, onOpen = { onOpen(item) })
                        }
                    }
                }
            }
        }
    }

    if (origin != null) {
        SharedCardOriginContainer(
            origin = origin,
            shape = AppShapes.Card,
            modifier = modifier
        ) { titleModifier ->
            cardContent(titleModifier)
        }
    } else {
        Box(modifier = modifier) {
            cardContent(Modifier)
        }
    }
}

@Composable
internal fun PortalSectionHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = titleModifier
        )
        if (subtitle.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 单条信息流：标题两行截断，右侧等宽日期，外链附来源标记 */
@Composable
internal fun PortalArticleRow(
    item: PortalListItem,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(AppShapes.BentoTag)
            .pressClickable(pressedScale = 0.985f, onClick = onOpen)
            .padding(vertical = 11.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (item.external) {
                Spacer(modifier = Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = L("校级新闻网", "Campus News"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        if (item.date.isNotBlank()) {
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = item.date.takeLast(5),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun PortalSectionSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(3) { index ->
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (index == 2) 0.66f else 1f)
                    .height(14.dp)
                    .clip(AppShapes.BentoTag)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            )
        }
    }
}

@Composable
internal fun PortalSectionError(message: String, onRetry: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onRetry) {
            Text(text = L("重试", "Retry"), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** 资料下载：按子栏目分区（门户 344 为聚合栏目，需逐子栏目拉取） */
@Composable
internal fun PortalDownloadsCard(
    resource: Resource<PortalDownloadsResult>?,
    onRetry: () -> Unit,
    onOpen: (PortalListItem) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        PortalSectionHeader(
            title = L("资料下载", "Downloads"),
            subtitle = L("按用途分区，附件直接取自教务处官网", "Grouped by category; files come from the official portal")
        )
        Spacer(modifier = Modifier.height(12.dp))

        when (resource) {
            null, Resource.Loading -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .clip(AppShapes.BentoCard)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            )

            is Resource.Error -> PortalSectionError(resource.message, onRetry)

            is Resource.Success -> {
                val groups = resource.data.groups
                val failed = resource.data.failedGroups
                if (failed.isNotEmpty()) {
                    PortalSectionError(
                        message = L("部分资料栏目未读取：${failed.joinToString("、")}。已取得的资料仍可打开。", "Some sections failed: ${failed.joinToString(", ")}. Loaded items are still available."),
                        onRetry = onRetry
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (groups.isEmpty()) {
                    Text(
                        text = if (failed.isEmpty()) L("教务处暂未发布可下载资料", "No downloadable files yet") else L("已读取的栏目没有返回资料；其余栏目请重试。", "No files returned; retry the failed sections."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (group in groups) {
                            TonalSurfaceCard(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                            ) {
                                Text(
                                    text = group.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                for (item in group.items) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(AppShapes.BentoTag)
                                            .pressClickable(pressedScale = 0.985f) { onOpen(item) }
                                            .padding(vertical = 7.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Description,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .padding(top = 2.dp, end = 8.dp)
                                                .size(14.dp)
                                        )
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 常用资料：校历、作息与教学工作要点 */
@Composable
internal fun PortalUsefulCard(
    onOpen: (PortalCatalog.UsefulArticle) -> Unit,
    modifier: Modifier = Modifier
) {
    TonalSurfaceCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
    ) {
        PortalSectionHeader(title = L("常用资料", "Quick Links"), subtitle = L("校历、作息与教学工作要点", "Calendar, bell times, and key documents"))
        Spacer(modifier = Modifier.height(8.dp))
        for (item in PortalCatalog.USEFUL_ARTICLES) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppShapes.BentoTag)
                    .pressClickable(pressedScale = 0.985f) { onOpen(item) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = item.tag,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(AppShapes.BentoTag)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

/** 机构与制度：5 个单篇栏目入口 */
@Composable
internal fun PortalPagesCard(
    onOpen: (PortalCatalog.StaticPage) -> Unit,
    modifier: Modifier = Modifier
) {
    val badgeColors = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    )
    TonalSurfaceCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
    ) {
        PortalSectionHeader(title = L("机构与制度", "Offices & Policies"), subtitle = L("教务处组织架构与办事依据", "Organization and academic regulations"))
        Spacer(modifier = Modifier.height(10.dp))
        PortalCatalog.PAGES.forEachIndexed { index, page ->
            val (container, content) = badgeColors[index % badgeColors.size]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppShapes.BentoTag)
                    .pressClickable(pressedScale = 0.985f) { onOpen(page) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OrganicIconBadge(
                    icon = Icons.Outlined.Description,
                    containerColor = container,
                    contentColor = content,
                    shape = AppShapes.IconTile,
                    size = 38.dp,
                    iconSize = 18.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = page.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = page.summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** 页脚说明：明确信息来源，避免与教务原站数据混淆 */
@Composable
internal fun PortalFootnote(modifier: Modifier = Modifier) {
    Text(
        text = L("信息来自哈尔滨理工大学教务处官网（jwzx.hrbust.edu.cn），以官网为准。门户内容为公开信息，未登录也可查看。", "Data from HRBUST Academic Affairs (jwzx.hrbust.edu.cn). Public content viewable without signing in."),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp)
    )
}
