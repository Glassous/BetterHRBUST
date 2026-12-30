package com.glassous.betterhrbust.feature.profile

import android.graphics.BitmapFactory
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.LoadingView
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val app = remember { BetterHrbustApp.instance }
    val academicRepo = remember { app.academicRepository }
    val authRepo = remember { app.authRepository }
    val prefsManager = remember { app.preferencesManager }
    val syncManager = remember { app.syncManager }
    val coroutineScope = rememberCoroutineScope()

    val prefs by prefsManager.preferencesFlow.collectAsState(initial = null)
    val isSyncing by syncManager.isSyncing.collectAsState()
    var isRefreshing by remember { mutableStateOf(false) }
    var profile by remember { mutableStateOf<PersonalInfo?>(null) }
    // 证件照只保留在内存中（不落库）；取不到时退回默认头像图标
    var avatar by remember { mutableStateOf<ImageBitmap?>(null) }
    var avatarLoading by remember { mutableStateOf(false) }

    /** 照片地址来自学籍页 `<img src>`；[photoUrl] 为空时由仓库层重新解析档案页 */
    fun loadAvatar(photoUrl: String = "") {
        if (avatarLoading) return
        avatarLoading = true
        coroutineScope.launch {
            try {
                academicRepo.getStudentPhoto(photoUrl).collect { res ->
                    if (res is Resource.Success) {
                        val decoded = withContext(Dispatchers.Default) {
                            BitmapFactory.decodeByteArray(res.data, 0, res.data.size)?.asImageBitmap()
                        }
                        if (decoded != null) avatar = decoded
                    }
                }
            } catch (_: AccountSwitchedException) {
            } finally {
                avatarLoading = false
            }
        }
    }

    /** 读取本地缓存（离线只读，不联网） */
    fun loadCache() {
        val currentPrefs = prefs ?: return
        coroutineScope.launch {
            try {
                academicRepo.getPersonalInfo(currentPrefs.username, cacheOnly = true).collect { res ->
                    if (res is Resource.Success) {
                        profile = res.data
                        if (avatar == null) loadAvatar(res.data.photoUrl)
                    }
                }
            } catch (switched: AccountSwitchedException) {
                // 账号已切换：旧页面缓存读取作废，新页面会自行加载
            }
        }
    }

    /** 手动全量刷新：会话失效时要求重新登录 */
    fun refreshAll() {
        coroutineScope.launch {
            isRefreshing = true
            try {
                val outcome = syncManager.syncAll(manual = true)
                if (outcome.expired) {
                    authRepo.markSessionExpired(true)
                } else {
                    loadCache()
                    loadAvatar(profile?.photoUrl.orEmpty())
                }
            } finally {
                isRefreshing = false
            }
        }
    }

    LaunchedEffect(prefs?.username, prefs?.lastFullSyncDate) {
        if (prefs != null && prefs!!.username.isNotEmpty()) {
            loadCache()
        }
    }

    var wasSyncing by remember { mutableStateOf(false) }
    LaunchedEffect(isSyncing) {
        if (wasSyncing && !isSyncing && prefs?.username?.isNotEmpty() == true) {
            loadCache()
        }
        wasSyncing = isSyncing
    }

    // 固定顶栏：标题与返回按钮不随内容滚动，列表滚起来后顶栏底色转为不透明
    val listState = rememberLazyListState()
    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = "学籍档案", onBack = onBack) }
    ) {
        AppPullToRefreshBox(
            isRefreshing = isRefreshing || isSyncing,
            onRefresh = { refreshAll() },
            clipIndicatorAtTopPadding = false,
            modifier = Modifier.fillMaxSize()
        ) {
            val p = profile
            if (p == null && (isRefreshing || isSyncing)) {
                LoadingView(message = "正在加载学籍信息...")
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
                                ProfileField("学生类别", p?.studentType ?: "本科生")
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
