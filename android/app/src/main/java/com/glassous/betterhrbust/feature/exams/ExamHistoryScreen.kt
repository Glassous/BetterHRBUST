package com.glassous.betterhrbust.feature.exams

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.EmptyView
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.betterhrbust.core.ui.components.LoadingView
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import kotlinx.coroutines.launch

private enum class ExamStatusFilter(val label: String) {
    ALL("全部"),
    UPCOMING("未开考"),
    FINISHED("已结束")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamHistoryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val app = remember { BetterHrbustApp.instance }
    val academicRepo = remember { app.academicRepository }
    val prefsManager = remember { app.preferencesManager }
    val coroutineScope = rememberCoroutineScope()

    val prefs by prefsManager.preferencesFlow.collectAsState(initial = null)
    var examList by remember(prefs?.studentId, prefs?.lastLoginAt) { mutableStateOf<List<ExamItem>>(emptyList()) }
    var isLoading by remember(prefs?.studentId, prefs?.lastLoginAt) { mutableStateOf(true) }
    var cacheError by remember(prefs?.studentId, prefs?.lastLoginAt) { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf(ExamStatusFilter.ALL) }
    var selectedProperty by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(prefs?.studentId, prefs?.lastLoginAt, prefs?.lastFullSyncDate) {
        val studentId = prefs?.studentId.orEmpty()
        if (studentId.isEmpty()) {
            isLoading = false
            return@LaunchedEffect
        }
        coroutineScope.launch {
            try {
                academicRepo.getExams(studentId, cacheOnly = true).collect { res ->
                    when (res) {
                        is Resource.Success -> {
                            examList = res.data
                            isLoading = false
                            cacheError = res.refreshError?.message.orEmpty()
                        }
                        is Resource.Error -> {
                            isLoading = false
                            cacheError = res.message
                        }
                        else -> Unit
                    }
                }
            } catch (_: AccountSwitchedException) {
                isLoading = false
            }
        }
    }

    val properties = remember(examList) {
        examList.map { it.property.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    val filteredExams = remember(examList, statusFilter, selectedProperty, searchQuery) {
        val q = searchQuery.trim().lowercase()
        examList.filter { exam ->
            val matchStatus = when (statusFilter) {
                ExamStatusFilter.ALL -> true
                ExamStatusFilter.UPCOMING -> exam.isUpcoming
                ExamStatusFilter.FINISHED -> !exam.isUpcoming
            }
            val matchProp = selectedProperty == null || exam.property.trim() == selectedProperty
            val matchQuery = q.isEmpty() ||
                exam.courseName.lowercase().contains(q) ||
                exam.location.lowercase().contains(q) ||
                exam.courseId.lowercase().contains(q)
            matchStatus && matchProp && matchQuery
        }
    }

    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = "全部考试", onBack = onBack) }
    ) {
        when {
            isLoading -> LoadingView(message = "正在加载考试记录...")
            examList.isEmpty() -> EmptyView(
                title = if (cacheError.isBlank()) "暂无考试记录" else "考试记录未完全同步",
                description = cacheError.ifBlank { "教务系统目前未公布您的考试日程" }
            )
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(
                        top = pageTopBarTopPadding() + 8.dp,
                        bottom = LocalBottomContentInset.current + 24.dp
                    )
                ) {
                    if (cacheError.isNotBlank()) {
                        item(key = "exam-coverage") {
                            Text("显示本机记录：$cacheError",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("搜索课程名、考场或课程号") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            singleLine = true,
                            shape = AppShapes.Pill,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(ExamStatusFilter.entries) { filter ->
                                val count = when (filter) {
                                    ExamStatusFilter.ALL -> examList.size
                                    ExamStatusFilter.UPCOMING -> examList.count { it.isUpcoming }
                                    ExamStatusFilter.FINISHED -> examList.count { !it.isUpcoming }
                                }
                                FilterChip(
                                    selected = statusFilter == filter,
                                    onClick = { statusFilter = filter },
                                    label = { Text("${filter.label} ($count)") }
                                )
                            }
                            if (properties.size > 1) {
                                items(properties) { prop ->
                                    FilterChip(
                                        selected = selectedProperty == prop,
                                        onClick = {
                                            selectedProperty = if (selectedProperty == prop) null else prop
                                        },
                                        label = { Text(prop) }
                                    )
                                }
                            }
                        }
                    }

                    if (filteredExams.isEmpty()) {
                        item {
                            EmptyView(
                                title = "没有匹配的考试",
                                description = "尝试切换筛选条件或清空搜索关键词",
                                modifier = Modifier.padding(vertical = 32.dp)
                            )
                        }
                    } else {
                        itemsIndexed(filteredExams, key = { index, exam ->
                            "${exam.courseId}_${exam.courseName}_${exam.time}_${exam.location}_${exam.property}_$index"
                        }) { _, exam ->
                            val isFinished = !exam.isUpcoming
                            val days = exam.countdownDays
                            val isUrgent = !isFinished && (days ?: 99) <= 3
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = AppShapes.BentoCard,
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isFinished) {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    } else {
                                        defaultTonalCardColor()
                                    }
                                )
                            ) {
                                Column(modifier = Modifier.padding(18.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = exam.courseName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Surface(
                                            shape = AppShapes.Pill,
                                            color = when {
                                                isFinished -> MaterialTheme.colorScheme.surfaceContainerHighest
                                                isUrgent -> MaterialTheme.colorScheme.errorContainer
                                                else -> MaterialTheme.colorScheme.secondaryContainer
                                            }
                                        ) {
                                            Text(
                                                text = when {
                                                    isFinished -> "已结束"
                                                    days == 0 -> "今日开考"
                                                    days != null -> "还有 $days 天"
                                                    else -> exam.property
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = when {
                                                    isFinished -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    isUrgent -> MaterialTheme.colorScheme.onErrorContainer
                                                    else -> MaterialTheme.colorScheme.onSecondaryContainer
                                                },
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.CalendarMonth,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(text = exam.time.ifEmpty { "时间待定" }, style = MaterialTheme.typography.bodyMedium)
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.Place,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(text = exam.location.ifEmpty { "考场待定" }, style = MaterialTheme.typography.bodyMedium)
                                    }

                                    if (exam.property.isNotEmpty() || exam.courseId.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = listOf(exam.property, exam.courseId).filter { it.isNotEmpty() }.joinToString(" · "),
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
    }
}
