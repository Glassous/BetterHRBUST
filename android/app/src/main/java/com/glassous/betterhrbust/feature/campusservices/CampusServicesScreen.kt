package com.glassous.betterhrbust.feature.campusservices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.FixedPageTopBar
import com.glassous.betterhrbust.core.ui.components.LocalSecondaryPageNavigator
import com.glassous.betterhrbust.core.ui.components.MetricPill
import com.glassous.betterhrbust.core.ui.components.OrganicIconBadge
import com.glassous.betterhrbust.core.ui.components.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.SecondarySharedOrigin
import com.glassous.betterhrbust.core.ui.components.SharedCardOriginContainer
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.navigation.WebContainerRoute

data class CampusWebService(
    val id: String,
    val name: String,
    val url: String,
    val description: String,
    val tag: String,
    val icon: ImageVector,
    val sharedOrigin: SecondarySharedOrigin
)

val CAMPUS_WEB_SERVICES: List<CampusWebService> = listOf(
    CampusWebService(
        id = "official",
        name = "哈尔滨理工大学官网",
        url = "https://www.hrbust.edu.cn/",
        description = "学校主页、新闻公告与院系部门导航",
        tag = "学校官网",
        icon = Icons.Outlined.Public,
        sharedOrigin = SecondarySharedOrigin.CAMPUS_SERVICE_OFFICIAL
    ),
    CampusWebService(
        id = "ehall",
        name = "网上办事大厅",
        url = "https://ehall.hrbust.edu.cn/",
        description = "一站式校内办事服务与统一身份认证（持久化保存登录状态）",
        tag = "办事大厅",
        icon = Icons.Outlined.Apps,
        sharedOrigin = SecondarySharedOrigin.CAMPUS_SERVICE_EHALL
    ),
    CampusWebService(
        id = "faculty",
        name = "教师个人主页",
        url = "https://faculty.hrbust.edu.cn/",
        description = "全校教师简介、研究方向与联系方式检索",
        tag = "师资主页",
        icon = Icons.Outlined.Person,
        sharedOrigin = SecondarySharedOrigin.CAMPUS_SERVICE_FACULTY
    ),
    CampusWebService(
        id = "lib",
        name = "图书馆",
        url = "https://lib.hrbust.edu.cn/",
        description = "馆藏检索、电子资源与座位预约服务",
        tag = "图书资源",
        icon = Icons.AutoMirrored.Outlined.MenuBook,
        sharedOrigin = SecondarySharedOrigin.CAMPUS_SERVICE_LIB
    )
)

/**
 * 校园服务（二级页面）：校内常用网页入口，点击进入内置 WebView（三级页面），
 * 支持持久化保存 Cookie，并在页内跳转命中预设站点时自动硬切路由。
 */
@Composable
fun CampusServicesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val secondaryNavigator = LocalSecondaryPageNavigator.current
    val badgeColors = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.primary
    )

    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = "校园服务", onBack = onBack) }
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = pageTopBarTopPadding(),
                bottom = LocalBottomContentInset.current + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "intro") {
                TonalSurfaceCard(contentPadding = PaddingValues(18.dp)) {
                    Text(
                        text = "校内网页服务",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "网上办事大厅等校内现代网页的登录状态会持久化保存，不随应用关闭而消失；在网页内点击跳转至其他校内预设站点时会自动切换路由并保持登录状态。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(CAMPUS_WEB_SERVICES.size, key = { CAMPUS_WEB_SERVICES[it].id }) { index ->
                val site = CAMPUS_WEB_SERVICES[index]
                val (container, content) = badgeColors[index % badgeColors.size]
                SharedCardOriginContainer(
                    origin = site.sharedOrigin,
                    shape = AppShapes.Card
                ) { titleModifier ->
                    TonalSurfaceCard(
                        contentPadding = PaddingValues(16.dp),
                        onClick = {
                            val navigator = secondaryNavigator
                            if (navigator != null) {
                                navigator.push(
                                    WebContainerRoute(url = site.url, title = site.name),
                                    site.sharedOrigin
                                )
                            } else {
                                ExternalLinks.open(context, site.url)
                            }
                        }
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            OrganicIconBadge(
                                icon = site.icon,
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
                                        text = site.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = titleModifier
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    MetricPill(
                                        text = site.tag,
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        shape = AppShapes.BentoTag
                                    )
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = site.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = site.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
