package com.glassous.betterhrbust.feature.nativeentry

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.FixedPageTopBar
import com.glassous.betterhrbust.core.ui.components.LocalSecondaryPageNavigator
import com.glassous.betterhrbust.core.ui.components.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.MetricPill
import com.glassous.betterhrbust.core.ui.components.OrganicIconBadge
import com.glassous.betterhrbust.core.ui.components.SecondarySharedOrigin
import com.glassous.betterhrbust.core.ui.components.SharedCardOriginContainer
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.data.repository.PortalCatalog
import com.glassous.betterhrbust.navigation.WebContainerRoute

/**
 * 教务原生功能入口。
 *
 * 选课、等级考试报名、重修报名与改密都涉及名额、冲突校验、审批流与账号凭证，
 * 规则由教务实时判定，客户端只提供入口，不复制业务逻辑、不代提交。
 */
@Composable
fun NativeEntriesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val secondaryNavigator = LocalSecondaryPageNavigator.current
    val icons = remember {
        mapOf(
            2050 to Icons.Outlined.School,
            2090 to Icons.Outlined.Assignment,
            2010 to Icons.Outlined.Replay,
            155 to Icons.Outlined.Key
        )
    }
    val badgeColors = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.primary
    )

    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = "教务原生功能", onBack = onBack) }
    ) {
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
                    Text(
                        text = "教务原生功能",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "选课、等级考试报名、重修报名与修改密码都在教务原站完成。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "这些操作会真实改动教务数据，本应用只提供入口，不代提交。进入后由教务系统判断当前是否开放，非窗口期会提示「现在不能选课」等说明。未登录时可能需要先在浏览器登录教务账号。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item(key = "entries") {
                val origins = remember {
                    mapOf(
                        2050 to SecondarySharedOrigin.NATIVE_ENTRY_COURSE,
                        2090 to SecondarySharedOrigin.NATIVE_ENTRY_EXAM,
                        2010 to SecondarySharedOrigin.NATIVE_ENTRY_RETAKE,
                        155 to SecondarySharedOrigin.NATIVE_ENTRY_PASSWORD
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SharedCardOriginContainer(
                        origin = SecondarySharedOrigin.NATIVE_ENTRY_SOURCE_SITE,
                        shape = AppShapes.Card
                    ) { titleModifier ->
                        TonalSurfaceCard(
                            contentPadding = PaddingValues(16.dp),
                            onClick = {
                                val sourceUrl = com.glassous.betterhrbust.core.network.AcademicHttpClient.INDEX_URL
                                val navigator = secondaryNavigator
                                if (navigator != null) {
                                    navigator.push(
                                        WebContainerRoute(
                                            url = sourceUrl,
                                            title = "教务源站"
                                        ),
                                        SecondarySharedOrigin.NATIVE_ENTRY_SOURCE_SITE
                                    )
                                } else {
                                    ExternalLinks.open(
                                        context,
                                        sourceUrl,
                                        failureHint = "无法打开教务系统，请检查是否安装了浏览器"
                                    )
                                }
                            }
                        ) {
                            Row(verticalAlignment = Alignment.Top) {
                                OrganicIconBadge(
                                    icon = Icons.Outlined.Public,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    shape = AppShapes.IconTile,
                                    size = 42.dp,
                                    iconSize = 20.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "完整教务源站",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = titleModifier
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        MetricPill(
                                            text = "内置引擎",
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            shape = AppShapes.BentoTag
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = "完整进入哈尔滨理工大学教务在线原站",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "应用内已登录时自动带入登录状态与 Cookie，无需重新登录",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Outlined.OpenInNew,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(start = 6.dp)
                                        .size(16.dp)
                                )
                            }
                        }
                    }
                    PortalCatalog.NATIVE_ENTRIES.forEachIndexed { index, entry ->
                        val (container, content) = badgeColors[index % badgeColors.size]
                        val icon: ImageVector = icons[entry.moduleId] ?: Icons.Outlined.OpenInNew
                        val origin = origins[entry.moduleId]
                        val cardContent: @Composable (Modifier) -> Unit = { titleModifier ->
                            TonalSurfaceCard(
                                contentPadding = PaddingValues(16.dp),
                                onClick = {
                                    val targetUrl = PortalCatalog.nativeEntryUrl(entry.moduleId)
                                    val navigator = secondaryNavigator
                                    if (navigator != null) {
                                        navigator.push(
                                            WebContainerRoute(
                                                url = ExternalLinks.absoluteUrl(targetUrl),
                                                title = entry.name
                                            ),
                                            origin
                                        )
                                    } else {
                                        ExternalLinks.open(
                                            context,
                                            targetUrl,
                                            failureHint = "无法打开教务系统，请检查是否安装了浏览器"
                                        )
                                    }
                                }
                            ) {
                                Row(verticalAlignment = Alignment.Top) {
                                    OrganicIconBadge(
                                        icon = icon,
                                        containerColor = container,
                                        contentColor = content,
                                        shape = AppShapes.IconTile,
                                        size = 42.dp,
                                        iconSize = 20.dp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = entry.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = titleModifier
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            MetricPill(
                                                text = "教务原站",
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                shape = AppShapes.BentoTag
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = entry.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = entry.note,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Outlined.OpenInNew,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .padding(start = 6.dp)
                                            .size(16.dp)
                                    )
                                }
                            }
                        }
                        if (origin != null) {
                            SharedCardOriginContainer(
                                origin = origin,
                                shape = AppShapes.Card
                            ) { titleModifier ->
                                cardContent(titleModifier)
                            }
                        } else {
                            cardContent(Modifier)
                        }
                    }
                }
            }

            item(key = "explain") {
                TonalSurfaceCard(contentPadding = PaddingValues(18.dp)) {
                    Text(
                        text = "为什么这些功能不在应用内实现",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ExplainRow("选课与报名涉及名额、冲突校验、审批流，规则由教务实时判定，客户端复制一份容易产生不一致。")
                    ExplainRow("修改密码会改变账号凭证，统一在教务原站完成，避免凭据经过额外链路。")
                    ExplainRow("入口固定跳到 accessModule.do?moduleId=…，由教务决定最终落点，避免业务页改版后链接失效。")
                }
            }

            item(key = "foot") {
                Text(
                    text = "若跳转后提示未登录，说明浏览器中还没有有效的教务会话，请在该页面重新登录。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ExplainRow(text: String) {
    Row(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(
            text = "·",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
