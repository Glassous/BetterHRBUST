package com.glassous.betterhrbust.feature.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.LoadingView
import com.glassous.betterhrbust.core.ui.components.EmptyView
import com.glassous.betterhrbust.data.sync.AcademicSyncManager
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.AppShapes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val app = remember { BetterHrbustApp.instance }
    val prefsManager = remember { app.preferencesManager }
    val syncManager = remember { app.syncManager }
    val prefs by prefsManager.preferencesFlow.collectAsState(initial = prefsManager.latest)
    val owner = prefs.studentProfileIdentity()
    val isSyncing by syncManager.isSyncing.collectAsState()
    val profileUi = rememberStudentProfileUi(prefs)
    val profile = profileUi.profile
    val avatar = profileUi.avatar

    fun refreshAll() {
        val snapshot = prefs ?: return
        if (owner == null || isSyncing) return
        syncManager.startAfterLogin(snapshot, setOf(AcademicSyncManager.Item.PROFILE))
    }

    // 固定顶栏：标题与返回按钮不随内容滚动，列表滚起来后顶栏底色转为不透明
    val listState = key(owner) { rememberLazyListState() }
    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = "学籍档案", onBack = onBack) }
    ) {
        AppPullToRefreshBox(
            isRefreshing = isSyncing,
            onRefresh = { refreshAll() },
            clipIndicatorAtTopPadding = false,
            modifier = Modifier.fillMaxSize()
        ) {
            val p = profile
            if (p == null && (profileUi.profileLoading || isSyncing)) {
                LoadingView(message = "正在加载学籍信息...")
            } else if (p == null) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp)
                        .padding(top = pageTopBarTopPadding(), bottom = LocalBottomContentInset.current),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    EmptyView(
                        title = if (owner == null) "请先登录教务" else "学籍档案待同步",
                        description = profileUi.profileError.takeUnless { it.isBlank() || it.startsWith("本地暂无") }
                            ?: "同步后即可查看学籍信息。",
                        modifier = Modifier.weight(1f)
                    )
                    if (owner != null) TextButton(onClick = { refreshAll() }) { Text("同步学籍档案") }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(
                        top = pageTopBarTopPadding(),
                        bottom = LocalBottomContentInset.current + 24.dp
                    )
                ) {
                    if (profileUi.profileError.isNotBlank()) {
                        item {
                            Text("更新失败，当前为本机档案", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    // Profile Header Card
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = AppShapes.Hero,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(22.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = AppShapes.Pill,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(72.dp)
                                ) {
                                    val photo = avatar
                                    if (photo != null) {
                                        Image(
                                            bitmap = photo,
                                            contentDescription = "学生照片",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.AccountCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(52.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(18.dp))
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = p?.realName?.ifEmpty { "哈理工同学" } ?: "哈理工同学",
                                            style = MaterialTheme.typography.headlineMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        p?.verifiedStatus?.let { status ->
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Surface(
                                                shape = AppShapes.Pill,
                                                color = MaterialTheme.colorScheme.primary
                                            ) {
                                                Text(
                                                    text = status,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "学号: ${p?.studentNumber?.ifEmpty { prefs?.username } ?: prefs?.username ?: "未知"}",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }
                    }

                    if (avatar == null && profileUi.photoError.isNotBlank() && profileUi.canLoadPhoto) {
                        item {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(profileUi.photoError, modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = profileUi.retryPhoto) { Text("重试照片") }
                            }
                        }
                    }
                    // Academic Info Card
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = AppShapes.Card,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                        ) {
                            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text(text = "学业学籍信息", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                                ProfileField("所在院系", p?.college ?: "")
                                ProfileField("专业名称", p?.major ?: "")
                                if (!p?.direction.isNullOrBlank()) {
                                    ProfileField("专业方向", p.direction)
                                }
                                ProfileField("行政班级", p?.className ?: "")
                                ProfileField("入学年级", p?.grade ?: "")
                                ProfileField("学生类别", p?.studentType ?: "")
                            }
                        }
                    }

                    // Contact Info Card
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = AppShapes.Card,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                        ) {
                            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text(text = "个人联络资料", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                                ProfileField("联系电话", p?.phone ?: "未填")
                                ProfileField("电子邮箱", p?.email ?: "未填")
                                ProfileField("通讯地址", p?.address ?: "未填")
                                ProfileField("邮政编码", p?.postalCode ?: "未填")
                            }
                        }
                    }

                    // Status changes
                    val changes = p?.changes ?: emptyList()
                    if (changes.isNotEmpty()) {
                        item {
                            Text(text = "学籍异动记录 (${changes.size} 条)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        }

                        items(changes) { ch ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = AppShapes.Card,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                            ) {
                                Column(modifier = Modifier.padding(18.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(text = ch.type, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Text(text = ch.date, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (ch.reason.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(text = "原因: ${ch.reason}", style = MaterialTheme.typography.bodyMedium)
                                    }
                                    if (ch.remark.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(text = "备注: ${ch.remark}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable
private fun ProfileField(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value.ifEmpty { "未登记" }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    }
}
