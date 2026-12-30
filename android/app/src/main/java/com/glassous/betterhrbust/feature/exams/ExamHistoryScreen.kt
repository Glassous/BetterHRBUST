package com.glassous.betterhrbust.feature.exams

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.betterhrbust.core.ui.components.LoadingView
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource

private enum class ExamStatusFilter(val labelZh: String, val labelEn: String) {
    ALL("全部", "All"),
    UPCOMING("未结束", "Upcoming"),
    FINISHED("已结束", "Finished")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExamHistoryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val app = remember { BetterHrbustApp.instance }
    val academicRepo = remember { app.academicRepository }
    val prefsManager = remember { app.preferencesManager }
    val syncManager = remember { app.syncManager }
    val isSyncing by syncManager.isSyncing.collectAsState()
    val prefs by prefsManager.preferencesFlow.collectAsState(initial = null)
    val account = prefs?.studentId
    val loginAt = prefs?.lastLoginAt

    var examList by remember(account, loginAt) { mutableStateOf<List<ExamItem>>(emptyList()) }
    var isLoading by remember(account, loginAt) { mutableStateOf(true) }
    var cacheError by remember(account, loginAt) { mutableStateOf("") }
    var reload by remember(account, loginAt) { mutableIntStateOf(0) }
    var statusFilter by rememberSaveable(account, loginAt) { mutableStateOf(ExamStatusFilter.ALL) }
    var selectedProperty by rememberSaveable(account, loginAt) { mutableStateOf<String?>(null) }
    var searchQuery by rememberSaveable(account, loginAt) { mutableStateOf("") }

    LaunchedEffect(account, loginAt, prefs?.lastFullSyncDate, reload) {
        val studentId = account.orEmpty()
        if (studentId.isEmpty()) {
            isLoading = prefs == null
            return@LaunchedEffect
        }
        try {
            academicRepo.getExams(studentId, cacheOnly = true).collect { res ->
                when (res) {
                    is Resource.Success -> {
                        examList = res.data
                        isLoading = false
                        cacheError = ""
                    }
                    is Resource.Error -> {
                        isLoading = false
                        cacheError = res.message
                    }
                    else -> Unit
                }
            }
        } catch (_: AccountSwitchedException) {
            // Account-scoped state is invalidated by the new preference key.
        }
    }

    var wasSyncing by remember(account, loginAt) { mutableStateOf(false) }
    LaunchedEffect(isSyncing, account, loginAt) {
        if (wasSyncing && !isSyncing && !account.isNullOrBlank()) reload++
        wasSyncing = isSyncing
    }

    val agenda = rememberExamAgenda(examList)
    val properties = remember(agenda) {
        agenda.map { it.exam.property.trim() }.filter { it.isNotEmpty() }.distinct()
    }
    val filtered = remember(agenda, statusFilter, selectedProperty, searchQuery) {
        val q = searchQuery.trim()
        agenda.filter { item ->
            val exam = item.exam
            val matchStatus = when (statusFilter) {
                ExamStatusFilter.ALL -> true
                ExamStatusFilter.UPCOMING -> !item.finished
                ExamStatusFilter.FINISHED -> item.finished
            }
            val matchProp = selectedProperty == null || exam.property.trim() == selectedProperty
            val matchQuery = q.isEmpty() || exam.courseName.contains(q, ignoreCase = true) ||
                exam.location.contains(q, ignoreCase = true) || exam.courseId.contains(q, ignoreCase = true)
            matchStatus && matchProp && matchQuery
        }
    }

    val english = isEnglish()
    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = L("全部考试", "All Exams"), onBack = onBack) }
    ) {
        when {
            isLoading && agenda.isEmpty() -> LoadingView(message = L("正在读取考试记录…", "Loading exam records…"))
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(
                    top = pageTopBarTopPadding() + 8.dp,
                    bottom = LocalBottomContentInset.current + 24.dp
                )
            ) {
                if (cacheError.isNotBlank()) {
                    item(key = "error") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                if (agenda.isEmpty()) L("考试记录读取失败", "Failed to load exam records") else L("显示本机记录", "Showing offline cache"),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(cacheError, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = onBack) { Text(L("返回考试日程", "Back to Exams")) }
                        }
                    }
                }
                if (agenda.isEmpty() && cacheError.isBlank()) {
                    item(key = "empty") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (account.isNullOrBlank()) L("登录后查看考试记录", "Sign in to view exam records") else L("暂无考试记录", "No exam records"),
                                style = MaterialTheme.typography.titleMedium)
                            if (!account.isNullOrBlank()) Text(L("教务暂未公布考试安排", "No exam schedule published yet"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (agenda.isNotEmpty()) {
                    item(key = "search") {
                        OutlinedTextField(
                            value = searchQuery, onValueChange = { searchQuery = it },
                            placeholder = { Text(L("搜索课程、考场或课程号", "Search course, room, or code")) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            singleLine = true,
                            shape = AppShapes.Pill,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item(key = "filters") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(ExamStatusFilter.entries, key = { it.name }) { filter ->
                                    val count = when (filter) {
                                        ExamStatusFilter.ALL -> agenda.size
                                        ExamStatusFilter.UPCOMING -> agenda.count { !it.finished }
                                        ExamStatusFilter.FINISHED -> agenda.count { it.finished }
                                    }
                                    FilterChip(
                                        selected = statusFilter == filter,
                                        onClick = { statusFilter = filter },
                                        label = { Text("${if (english) filter.labelEn else filter.labelZh} ($count)") }
                                    )
                                }
                            }
                            if (properties.size > 1) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    items(properties, key = { it }) { prop ->
                                        FilterChip(
                                            selected = selectedProperty == prop,
                                            onClick = { selectedProperty = if (selectedProperty == prop) null else prop },
                                            label = { Text(AppLocale.localizedCourseProperty(prop, english)) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (filtered.isEmpty()) {
                        item(key = "filtered-empty") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(L("没有匹配的考试", "No matching exams"), style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = {
                                    searchQuery = ""
                                    statusFilter = ExamStatusFilter.ALL
                                    selectedProperty = null
                                }) { Text(L("清空筛选", "Clear filters")) }
                            }
                        }
                    } else {
                        items(filtered, key = { it.stableKey }) { item ->
                            ExamAgendaCard(item, showHistoryDetails = true)
                        }
                    }
                }
            }
        }
    }
}
