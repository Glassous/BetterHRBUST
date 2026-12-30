package com.glassous.betterhrbust.feature.elective

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.data.repository.*
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ElectiveScreen(
    onBack: () -> Unit,
    onOpenWeb: (url: String, title: String) -> Unit = { _, _ -> }
) {
    val english = isEnglish()
    val repo = remember { ElectiveRepository(BetterHrbustApp.instance.httpClient) }
    val scope = rememberCoroutineScope()
    val cardColor = defaultTonalCardColor()

    var loading by remember { mutableStateOf(false) }
    var overview by remember { mutableStateOf<ElectiveOverview?>(null) }
    var dataset by remember { mutableStateOf<ElectiveDataset?>(null) }
    var capMap by remember { mutableStateOf<Map<String, ElectiveCapacity>>(emptyMap()) }
    var error by remember { mutableStateOf("") }
    var banner by remember { mutableStateOf("") }

    var selectedTab by remember { mutableIntStateOf(0) } // 0=待选, 1=已选, 2=课组, 3=全校
    var query by remember { mutableStateOf("") }
    var groupFilter by remember { mutableStateOf("全部") }
    var openOnly by remember { mutableStateOf(false) }

    var staged by remember { mutableStateOf<List<ElectiveCourse>>(emptyList()) }
    var showSubmitDialog by remember { mutableStateOf(false) }
    var captchaBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var captchaInput by remember { mutableStateOf("") }
    var dialogError by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var pendingDrop by remember { mutableStateOf<ElectiveFinishedCourse?>(null) }

    var catalog by remember { mutableStateOf<ElectiveCatalogResult?>(null) }
    var catalogQuery by remember { mutableStateOf("") }

    val meta = overview?.meta
    val candidates = remember(overview, dataset) {
        val ov = overview ?: return@remember emptyList()
        val ds = dataset ?: return@remember emptyList()
        if (ov.meta.state != ElectiveState.OPEN) return@remember emptyList()
        val tab = ov.meta.openTabs.firstOrNull()
        ElectiveRepository.filterCourses(ds, ov.meta, tab?.prop ?: 2, tab?.sgid.orEmpty(), ov.selectedCids)
    }

    val filtered = remember(candidates, capMap, query, groupFilter, openOnly) {
        val kw = query.trim().lowercase()
        candidates.filter { c ->
            if (groupFilter != "全部" && ElectiveRepository.groupLetterOf(c.scheduleGroup) != groupFilter) return@filter false
            if (openOnly) {
                val cap = capMap[c.epid]
                if (cap == null || cap.remainCapability <= 0) return@filter false
            }
            if (kw.isNotEmpty()) {
                val hay = "${c.courseName} ${c.pcourseId} ${c.teacherNames} ${c.teachers.joinToString(" ")}".lowercase()
                if (kw !in hay) return@filter false
            }
            true
        }
    }

    fun loadAll(viaModule: Boolean = true) {
        scope.launch {
            loading = true
            error = ""
            runCatching {
                val ov = repo.loadOverview(viaModule = viaModule)
                overview = ov
                if (ov.meta.state == ElectiveState.OPEN) {
                    val ds = repo.loadDataset(ov.meta)
                    dataset = ds
                    val tab = ov.meta.openTabs.firstOrNull()
                    val list = ElectiveRepository.filterCourses(ds, ov.meta, tab?.prop ?: 2, tab?.sgid.orEmpty(), ov.selectedCids)
                    capMap = repo.refreshCapacities(list.map { it.epid })
                } else if (ov.meta.state == ElectiveState.CLOSED) {
                    selectedTab = 3
                    catalog = repo.searchCatalog()
                }
            }.onFailure {
                error = it.message ?: "加载选课失败"
            }
            loading = false
        }
    }

    fun reloadCaptcha() {
        scope.launch {
            dialogError = ""
            runCatching {
                val bytes = repo.fetchCaptchaBytes()
                withContext(Dispatchers.Default) {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        ?: error("验证码图片解码失败（${bytes.size}B）")
                }
            }.onSuccess { captchaBitmap = it }
                .onFailure {
                    dialogError = "验证码加载失败：${it.message ?: "请重试"}"
                }
        }
    }

    LaunchedEffect(Unit) { loadAll() }

    if (showSubmitDialog) {
        LiquidGlassAlertDialog(
            onDismissRequest = { if (!submitting) showSubmitDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text(L("确认提交选课", "Confirm Course Registration")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    staged.forEach { Text(L("· ${it.courseName}（${it.credit} 学分）", "· ${it.courseName} (${it.credit} cr)"), style = MaterialTheme.typography.bodySmall) }
                    if (meta?.captchaRequired == true) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (captchaBitmap != null) {
                                Image(
                                    bitmap = captchaBitmap!!,
                                    contentDescription = L("选课验证码", "Captcha"),
                                    modifier = Modifier.height(42.dp).widthIn(min = 100.dp).clickable { reloadCaptcha() }
                                )
                            } else {
                                Text(L("加载验证码中...", "Loading captcha..."), style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { reloadCaptcha() }) { Text(L("换一张", "Refresh")) }
                        }
                        OutlinedTextField(
                            value = captchaInput,
                            onValueChange = {
                                captchaInput = it
                                if (dialogError.isNotEmpty()) dialogError = ""
                            },
                            label = { Text(L("请输入图中验证码", "Enter captcha")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (dialogError.isNotBlank()) {
                        Text(dialogError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !submitting,
                    onClick = {
                        if (meta?.captchaRequired == true && captchaInput.trim().isEmpty()) {
                            dialogError = if (english) "Please enter the captcha" else "请先输入验证码"
                            return@Button
                        }
                        scope.launch {
                            submitting = true
                            dialogError = ""
                            runCatching {
                                repo.submitAdd(staged.map { it.epid }, captchaInput, meta?.captchaRequired == true)
                            }.onSuccess { res ->
                                val summary = res.message.ifBlank { if (res.status == 0) (if (english) "Submitted" else "提交成功") else (if (english) "Failed" else "提交失败") }
                                if (res.captchaInvalid) {
                                    dialogError = summary
                                    captchaInput = ""
                                    reloadCaptcha()
                                } else {
                                    banner = summary
                                    showSubmitDialog = false
                                    if (res.status == 0) {
                                        staged = emptyList()
                                        loadAll()
                                    } else {
                                        error = summary
                                    }
                                }
                            }.onFailure {
                                dialogError = it.message ?: if (english) "Submission failed. Retry." else "提交失败，请重试"
                            }
                            submitting = false
                        }
                    }
                ) { Text(if (submitting) L("提交中...", "Submitting...") else L("单次提交", "Submit")) }
            },
            dismissButton = {
                TextButton(enabled = !submitting, onClick = { showSubmitDialog = false }) { Text(L("取消", "Cancel")) }
            }
        )
    }

    pendingDrop?.let { item ->
        LiquidGlassAlertDialog(
            onDismissRequest = { pendingDrop = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text(L("确认退课", "Confirm Drop")) },
            text = { Text(L("确定退选「${item.courseName}」吗？该操作将修改教务选课记录。", "Drop \"${item.courseName}\"? This modifies your official registration.")) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDrop = null
                    scope.launch {
                        runCatching { repo.submitDrop(item.epid, item.scoreId) }
                            .onSuccess {
                                banner = it.message.ifBlank { if (it.status == 0) (if (english) "Dropped" else "退课成功") else (if (english) "Drop failed" else "退课失败") }
                                if (it.status == 0) loadAll()
                            }
                            .onFailure {
                                error = it.message ?: if (english) "Drop failed. Retry." else "退课失败，请重试"
                            }
                    }
                }) { Text(L("确认退课", "Drop"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDrop = null }) { Text(L("取消", "Cancel")) } }
        )
    }

    fun openNativeElective() {
        val targetUrl = meta?.entryUrl?.ifBlank { null }
            ?: "${BetterHrbustApp.instance.httpClient.currentBaseUrl()}manager/electcourse/elective.do"
        scope.launch {
            runCatching { repo.ensureModuleSession() }
            onOpenWeb(targetUrl, if (english) "Course Registration" else "教务选课原站")
        }
    }

    PageBackdropBox(
        topBar = {
            FixedPageTopBar(
                title = L("选课中心", "Course Registration"),
                onBack = onBack,
                actions = {
                    IconButton(onClick = { openNativeElective() }) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = L("原站打开", "Open Portal"))
                    }
                    IconButton(enabled = !loading, onClick = { loadAll() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = L("刷新", "Refresh"))
                    }
                }
            )
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(
                    top = pageTopBarTopPadding() + 12.dp,
                    bottom = LocalBottomContentInset.current + if (staged.isNotEmpty()) 96.dp else 24.dp
                )
            ) {
                item {
                    TonalSurfaceCard(shape = AppShapes.Card, containerColor = cardColor, contentPadding = PaddingValues(16.dp)) {
                        when (meta?.state) {
                            ElectiveState.TIMEOUT -> {
                                Text(L("选课通道暂不可用（超时或并发上限）", "Registration unavailable (timeout or full)"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.height(4.dp))
                                Text(meta.message.ifBlank { L("选课超时或者达到最大在线人数！", "Request timed out or server is at capacity.") }, style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(enabled = !loading, onClick = { loadAll(viaModule = true) }) {
                                        Text(L("重试", "Retry"))
                                    }
                                    OutlinedButton(onClick = { openNativeElective() }) {
                                        Text(L("打开原站", "Open Portal"))
                                    }
                                }
                            }
                            ElectiveState.CLOSED -> {
                                Text(L("当前选课未开放", "Registration closed"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(4.dp))
                                Text(meta.message.ifBlank { L("现在不能选课！", "Course registration is not open right now.") }, style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.height(4.dp))
                                Text(L("你仍可在「全校开课」浏览开课目录。", "You can still browse the catalog tab."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            ElectiveState.OPEN -> {
                                Text(
                                    text = if (meta.canAdd) L("选课开放中", "Registration open") else L("选课开放中（当前不可加选）", "Open (adding disabled)"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val win = overview?.messages
                                if (win != null && win.startTime.isNotBlank()) {
                                    Text("${win.startTime} ~ ${win.endTime}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (win?.ruleMemo?.isNotBlank() == true) {
                                    Text(win.ruleMemo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            ElectiveState.SESSION_EXPIRED -> {
                                Text(L("教务会话已失效：${meta.message}", "Session expired: ${meta.message}"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                            }
                            null -> Text(if (loading) L("正在检测选课窗口...", "Checking registration window...") else L("点击右上角刷新选课状态", "Tap refresh to check status"))
                        }
                        if (banner.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(banner, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        if (error.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                item {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val labels = if (english) listOf("Available", "Enrolled", "Groups", "Catalog") else listOf("待选", "已选", "课组", "全校")
                        labels.forEachIndexed { idx, label ->
                            SegmentedButton(
                                selected = selectedTab == idx,
                                onClick = {
                                    selectedTab = idx
                                    if (idx == 3 && catalog == null) {
                                        scope.launch {
                                            runCatching { repo.searchCatalog() }.onSuccess { catalog = it }
                                        }
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(idx, labels.size)
                            ) { Text(label) }
                        }
                    }
                }

                when (selectedTab) {
                    0 -> {
                        item {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                label = { Text(L("搜索课程名/教师/课程号", "Search course / teacher / code")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        item {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf("全部", "A", "B", "C", "D", "E").forEach { g ->
                                    FilterChip(
                                        selected = groupFilter == g,
                                        onClick = { groupFilter = g },
                                        label = { Text(if (g == "全部") L("全部", "All") else g) }
                                    )
                                }
                            }
                        }
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                FilterChip(selected = openOnly, onClick = { openOnly = !openOnly }, label = { Text(L("仅看有余量", "Open seats only")) })
                                Text("${filtered.size} / ${candidates.size}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        items(filtered, key = { it.epid }) { course ->
                            val cap = capMap[course.epid]
                            val isStaged = staged.any { it.epid == course.epid }
                            TonalSurfaceCard(shape = AppShapes.InnerCard, containerColor = cardColor, contentPadding = PaddingValues(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(course.courseName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${course.pcourseId} · ${course.credit}" + L("学分", " cr") + " · ${course.teachers.joinToString(", ").ifBlank { course.teacherNames.ifBlank { L("教师待定", "TBA") } }}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (course.arrangements.isNotEmpty()) {
                                            Text(
                                                course.arrangements.joinToString(" / ") {
                                                    listOf(it.hourDist, it.weeks, it.sectionName, it.roomName).filter { s -> s.isNotBlank() }.joinToString(" ")
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = if (cap != null) L("余 ${cap.remainCapability}/${cap.courseCapability}", "${cap.remainCapability}/${cap.courseCapability} left") else L("未排课/未开", "Closed"),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if ((cap?.remainCapability ?: 0) > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        FilledTonalButton(
                                            enabled = meta?.canAdd == true && !course.alreadyTaken,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            onClick = {
                                                staged = if (isStaged) {
                                                    staged.filterNot { it.epid == course.epid }
                                                } else {
                                                    val maxN = meta?.batchMaxNum ?: 1
                                                    if (staged.size >= maxN) {
                                                        error = if (english) "Batch limit reached (max $maxN)" else "超过单次批量上限（最多 $maxN 门）"
                                                        staged
                                                    } else staged + course
                                                }
                                            }
                                        ) { Text(if (isStaged) L("已暂存", "Staged") else L("暂存", "Stage")) }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        val list = overview?.finished.orEmpty()
                        if (list.isEmpty()) {
                            item { Text(L("暂无已选课程记录", "No enrolled courses"), style = MaterialTheme.typography.bodyMedium) }
                        } else {
                            items(list, key = { it.epid }) { item ->
                                TonalSurfaceCard(shape = AppShapes.InnerCard, containerColor = cardColor, contentPadding = PaddingValues(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.courseName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                            Text("${item.pcourseId} · ${AppLocale.localizedCourseProperty(item.courseProp, english)} · ${item.credit}" + L("学分", " cr"), style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (item.canDrop) {
                                            TextButton(onClick = { pendingDrop = item }) {
                                                Text(L("退课", "Drop"), color = MaterialTheme.colorScheme.error)
                                            }
                                        } else {
                                            Text(item.dropLockReason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        val stats = overview?.courseStats.orEmpty()
                        if (stats.isEmpty()) {
                            item { Text(L("暂无课组统计数据", "No group stats available"), style = MaterialTheme.typography.bodyMedium) }
                        } else {
                            items(stats, key = { it.groupId }) { s ->
                                TonalSurfaceCard(shape = AppShapes.InnerCard, containerColor = cardColor, contentPadding = PaddingValues(14.dp)) {
                                    Text(s.groupName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        L("已过 ${s.passedCredit} 学分 / ${s.passedAmount} 门 · 要求 ${s.reqCredit} 学分 / ${s.reqAmount} 门", "Passed ${s.passedCredit} cr / ${s.passedAmount} · Req ${s.reqCredit} cr / ${s.reqAmount}"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    3 -> {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = catalogQuery,
                                    onValueChange = { catalogQuery = it },
                                    label = { Text(L("课程号或课程名", "Course code or name")) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(onClick = {
                                    scope.launch {
                                        runCatching { repo.searchCatalog(depId = "1", keyword = catalogQuery) }
                                            .onSuccess { catalog = it }
                                            .onFailure { error = it.message ?: if (english) "Search failed" else "检索失败" }
                                    }
                                }) { Text(L("查", "Go")) }
                            }
                        }
                        items(catalog?.items.orEmpty()) { it ->
                            TonalSurfaceCard(shape = AppShapes.InnerCard, containerColor = cardColor, contentPadding = PaddingValues(12.dp)) {
                                Text("${it.courseName} (${it.courseCode}·#${it.seq})", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${it.department} · ${it.campus} · ${AppLocale.localizedCourseProperty(it.property, english)} · ${it.credit}" + L("学分", " cr") + " · ${it.amount}/${it.capacity}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (staged.isNotEmpty()) {
                Surface(
                    shape = AppShapes.Card,
                    color = MaterialTheme.colorScheme.inverseSurface,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = LocalBottomContentInset.current + 12.dp, start = 16.dp, end = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            L("已暂存 ${staged.size}/${meta?.batchMaxNum ?: 1} 门", "Staged ${staged.size}/${meta?.batchMaxNum ?: 1}"),
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Button(onClick = {
                            captchaInput = ""
                            dialogError = ""
                            showSubmitDialog = true
                            if (meta?.captchaRequired == true) reloadCaptcha()
                        }) { Text(L("核对提交", "Review & Submit")) }
                    }
                }
            }
        }
    }
}
