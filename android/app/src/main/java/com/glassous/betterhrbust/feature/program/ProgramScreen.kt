package com.glassous.betterhrbust.feature.program

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.model.CreditCategory
import com.glassous.betterhrbust.core.model.CurriculumPlanResult
import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.model.ScoreResult
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.betterhrbust.core.ui.components.EmptyView
import com.glassous.betterhrbust.core.ui.components.LoadingView
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.GpaCalculator
import com.glassous.betterhrbust.core.util.PlanCourseStatus
import com.glassous.betterhrbust.core.util.ProgramGroupPresentation
import com.glassous.betterhrbust.core.util.ProgramPresentation
import com.glassous.betterhrbust.core.util.programPresentation
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.data.sync.AcademicSyncManager
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.pageTopBarTopPadding

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgramScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val app = remember { BetterHrbustApp.instance }
    val academicRepo = remember { app.academicRepository }
    val prefsManager = remember { app.preferencesManager }
    val syncManager = remember { app.syncManager }
    val prefs by prefsManager.preferencesFlow.collectAsState(initial = prefsManager.latest)
    val account = prefs?.studentId
    val loginAt = prefs?.lastLoginAt
    val username = prefs?.username
    val isSyncing by syncManager.isSyncing.collectAsState()
    val syncReport by syncManager.report.collectAsState()
    val report = syncReport?.takeIf { it.loginAt == loginAt }

    var plan by remember(account, loginAt) { mutableStateOf<CurriculumPlanResult?>(null) }
    var scores by remember(account, loginAt) { mutableStateOf<ScoreResult?>(null) }
    var profile by remember(account, loginAt, username) { mutableStateOf<PersonalInfo?>(null) }
    var planError by remember(account, loginAt) { mutableStateOf("") }
    var scoreError by remember(account, loginAt) { mutableStateOf("") }
    var planReading by remember(account, loginAt) { mutableStateOf(true) }
    var scoreReading by remember(account, loginAt) { mutableStateOf(true) }
    var reload by remember(account, loginAt) { mutableIntStateOf(0) }

    LaunchedEffect(account, loginAt, prefs?.lastFullSyncDate, reload) {
        if (account.isNullOrBlank()) { planReading = false; return@LaunchedEffect }
        planReading = true
        try {
            academicRepo.getCurriculumPlan(account, cacheOnly = true).collect { result ->
                when (result) {
                    is Resource.Success -> { plan = result.data; planError = "" }
                    is Resource.Error -> planError = result.message
                    Resource.Loading -> Unit
                }
            }
        } catch (_: AccountSwitchedException) {
            // The next owner has independent remembered state and loading jobs.
        } finally {
            planReading = false
        }
    }
    LaunchedEffect(account, loginAt, prefs?.lastFullSyncDate, reload) {
        if (account.isNullOrBlank()) { scoreReading = false; return@LaunchedEffect }
        scoreReading = true
        try {
            academicRepo.getScores(account, cacheOnly = true).collect { result ->
                when (result) {
                    is Resource.Success -> { scores = result.data; scoreError = "" }
                    is Resource.Error -> scoreError = result.message
                    Resource.Loading -> Unit
                }
            }
        } catch (_: AccountSwitchedException) {
        } finally {
            scoreReading = false
        }
    }
    LaunchedEffect(account, loginAt, username, reload) {
        if (username.isNullOrBlank() || account.isNullOrBlank()) return@LaunchedEffect
        try {
            academicRepo.getPersonalInfo(username, cacheOnly = true).collect {
                if (it is Resource.Success) profile = it.data
            }
        } catch (_: AccountSwitchedException) {
        }
    }
    var wasSyncing by remember(account, loginAt) { mutableStateOf(false) }
    LaunchedEffect(isSyncing, account, loginAt) {
        if (wasSyncing && !isSyncing && !account.isNullOrBlank()) reload++
        wasSyncing = isSyncing
    }
    val planFailure = report?.failures?.get(AcademicSyncManager.Item.CURRICULUM)?.reason.orEmpty()
        .ifBlank { planError }
    val scoreFailure = report?.failures?.get(AcademicSyncManager.Item.SCORES)?.reason.orEmpty()
        .ifBlank { scoreError }
    val presentation = remember(plan, scores) { programPresentation(plan, scores) }
    val partialPlan = plan != null && (presentation.requiredCredits == null ||
        presentation.groups.isEmpty() ||
        presentation.groups.any { it.requiredCredits == null || it.requiredCourses == null })
    fun refresh() {
        if (isSyncing) return
        val snapshot = prefs ?: return
        if (snapshot.studentId.isBlank()) return
        val affected = buildSet {
            if (plan == null || partialPlan || planFailure.isNotBlank()) add(AcademicSyncManager.Item.CURRICULUM)
            if (scores == null || scoreFailure.isNotBlank()) add(AcademicSyncManager.Item.SCORES)
        }
        syncManager.startAfterLogin(snapshot, affected.ifEmpty {
            setOf(AcademicSyncManager.Item.CURRICULUM, AcademicSyncManager.Item.SCORES)
        })
    }

    val hasData = plan != null || scores != null
    val initialLoading = !hasData && (planReading || scoreReading || isSyncing)
    val cachedFailure = (plan != null && planFailure.isNotBlank()) ||
        (scores != null && scoreFailure.isNotBlank())
    val incomplete = plan == null || scores == null || cachedFailure || partialPlan
    val listState = key(account, loginAt) { rememberLazyListState() }
    val english = isEnglish()
    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = L("培养方案", "Academic Plan"), onBack = onBack) }
    ) {
        AppPullToRefreshBox(
            isRefreshing = isSyncing,
            onRefresh = { refresh() },
            clipIndicatorAtTopPadding = false,
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(
                    top = pageTopBarTopPadding(),
                    bottom = LocalBottomContentInset.current + 24.dp
                )
            ) {
                if (initialLoading) {
                    item { LoadingView(message = L("正在读取培养方案与成绩…", "Loading academic plan and grades…"), modifier = Modifier.fillMaxWidth().height(200.dp)) }
                } else if (!hasData) {
                    item {
                        EmptyView(
                            title = if (account.isNullOrBlank()) L("请先登录教务", "Sign in to Academic Portal") else L("培养方案待同步", "Academic plan not synced"),
                            description = listOf(planFailure, scoreFailure).filter {
                                it.isNotBlank() && !it.startsWith("本地暂无")
                            }.distinct().joinToString("；").ifBlank { L("同步培养方案与成绩后，即可查看学分要求。", "Sync your plan and grades to view credit requirements.") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (!account.isNullOrBlank()) {
                            FilledTonalButton(onClick = { refresh() }, modifier = Modifier.fillMaxWidth(), shape = AppShapes.Pill) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp)); Text(L("立即同步", "Sync Now"))
                            }
                        }
                    }
                } else {
                    if (incomplete) {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                shape = AppShapes.Card, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(
                                        if (cachedFailure) L("更新失败 · 当前为本机记录", "Update failed · Showing offline cache")
                                        else if (isSyncing || planReading || scoreReading) L("正在读取其余数据", "Loading remaining data")
                                        else if (partialPlan && scores != null) L("教务课组要求尚未返回完整", "Course group requirements incomplete")
                                        else L("培养方案与成绩尚未同步完整", "Plan and grades not fully synced"),
                                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                                    )
                                    if (plan == null) Text(L("培养方案：", "Plan: ") + sourceMessage(planFailure, english),
                                        style = MaterialTheme.typography.bodySmall)
                                    else if (planFailure.isNotBlank()) Text(L("培养方案：", "Plan: ") + planFailure,
                                        style = MaterialTheme.typography.bodySmall)
                                    if (scores == null) Text(L("成绩单：", "Grades: ") + sourceMessage(scoreFailure, english),
                                        style = MaterialTheme.typography.bodySmall)
                                    else if (scoreFailure.isNotBlank()) Text(L("成绩单：", "Grades: ") + scoreFailure,
                                        style = MaterialTheme.typography.bodySmall)
                                    if (!isSyncing && !planReading && !scoreReading) TextButton(onClick = { refresh() }) {
                                        Text(L("同步缺失数据", "Sync Missing Data"))
                                    }
                                }
                            }
                        }
                    }
                    item { ProgramSummary(presentation, profile) }
                    if (presentation.groups.isNotEmpty()) {
                        item {
                            Text(L("课组要求（${presentation.groups.size}）", "Course Groups (${presentation.groups.size})"),
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                        }
                        items(presentation.groups, key = { "group_" + it.group.id.ifBlank { it.group.name } }) {
                            CurriculumGroupCard(it)
                        }
                    } else if (plan != null) {
                        item {
                            Text(L("教务尚未返回课组明细，可重新同步。", "No course group details returned yet. Try syncing again."), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp))
                        }
                    }
                    if (presentation.extraCategories.isNotEmpty()) {
                        item {
                            Text(if (plan == null) L("成绩单课组", "Transcript Groups") else L("未归入方案课组", "Unassigned Groups"),
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 4.dp))
                        }
                        items(presentation.extraCategories, key = { "extra_${it.name}" }) {
                            ExtraCategoryCard(it)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProgramSummary(presentation: ProgramPresentation, profile: PersonalInfo?) {
    Card(
        modifier = Modifier.fillMaxWidth(), shape = AppShapes.Hero,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(L("培养方案学分", "Plan Credits"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            val major = profile?.let { listOf(it.college, it.major).filter(String::isNotBlank).joinToString(" · ") }.orEmpty()
            val grade = profile?.grade?.trim()?.replace(Regex("(?:\\s*级)+$"), "")?.takeIf { it.isNotEmpty() }?.let { L("$it 级", "Class of $it") }
            if (major.isNotBlank() || grade != null) Text(listOfNotNull(major.takeIf(String::isNotBlank), grade).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ProgramMetric(L("已获学分", "Earned Credits"), presentation.earnedCredits, Modifier.weight(1f))
                ProgramMetric(L("方案总要求", "Total Required"), presentation.requiredCredits, Modifier.weight(1f))
            }
            presentation.completionPercent?.let { percent ->
                Text(L("学分比例 $percent%", "Completion $percent%"), style = MaterialTheme.typography.titleSmall)
                LinearWavyProgressIndicator(progress = { (percent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.14f))
            }
            if (presentation.earnedCredits != null) Text(GpaCalculator.EARNED_CREDITS_NOTE, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ProgramMetric(label: String, credits: Double?, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(credits?.let(::trimCredits) ?: L("待同步", "Pending"), fontWeight = FontWeight.SemiBold,
            style = if (credits != null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CurriculumGroupCard(presentation: ProgramGroupPresentation) {
    val english = isEnglish()
    val group = presentation.group
    var expanded by remember(group.id, group.name) { mutableStateOf(false) }
    val fraction = presentation.fraction
    val expandedDesc = L("已展开", "Expanded")
    val collapsedDesc = L("已收起", "Collapsed")
    Card(modifier = Modifier.fillMaxWidth(), shape = AppShapes.Card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(group.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (group.property.isNotBlank()) ProgramBadge(AppLocale.localizedCourseProperty(group.property, english))
                        if (presentation.requiredCredits != null && presentation.earnedCredits != null) {
                            ProgramBadge(presentation.status, good = presentation.creditQualified)
                        }
                        if (group.courses.isNotEmpty()) Text(L("${group.courses.size} 门课程", "${group.courses.size} courses"),
                            modifier = Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

            }
            val requirement = listOfNotNull(
                presentation.requiredCredits?.let { L("${trimCredits(it)} 学分", "${trimCredits(it)} cr") },
                presentation.requiredCourses?.let { L("$it 门", "$it courses") }
            ).joinToString(" · ")
            Text(if (requirement.isBlank()) L("课组要求待同步", "Group requirement pending") else L("要求 $requirement", "Required: $requirement"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val earned = presentation.earnedCredits
            Text(if (earned != null) L("已获 ${trimCredits(earned)} 学分", "Earned ${trimCredits(earned)} cr") else L("已获学分待同步", "Earned credits pending"),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            if (fraction != null) {
                LinearWavyProgressIndicator(
                    progress = { fraction }, modifier = Modifier.fillMaxWidth(),
                    color = if (presentation.creditQualified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            }
            if (group.courses.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable(role = Role.Button) { expanded = !expanded }
                        .semantics { stateDescription = if (expanded) expandedDesc else collapsedDesc }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (expanded) L("收起课组内课程", "Hide Courses")
                        else L("查看课组内课程（${group.courses.size} 门）", "View Courses (${group.courses.size})"),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
                }
            }
            AnimatedVisibility(visible = expanded && group.courses.isNotEmpty()) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.courses.forEach { course ->
                        val status = presentation.courseStatuses[course] ?: PlanCourseStatus.UNKNOWN
                        Surface(shape = AppShapes.InnerCard, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(course.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                val meta = listOfNotNull(course.code.takeIf(String::isNotBlank),
                                    course.property.takeIf(String::isNotBlank)?.let { AppLocale.localizedCourseProperty(it, english) },
                                    if (course.hours > 0) L("${course.hours} 学时", "${course.hours} hrs") else null,
                                    L("${trimCredits(course.credit)} 学分", "${trimCredits(course.credit)} cr")).joinToString(" · ")
                                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                ProgramBadge(status.label, good = status == PlanCourseStatus.PASSED,
                                    bad = status == PlanCourseStatus.FAILED)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgramBadge(label: String, good: Boolean = false, bad: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = AppShapes.Pill,
        color = when { good -> colors.primaryContainer; bad -> colors.errorContainer; else -> colors.surfaceContainerHighest },
        contentColor = when { good -> colors.onPrimaryContainer; bad -> colors.onErrorContainer; else -> colors.onSurfaceVariant }) {
        Text(label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
private fun ExtraCategoryCard(category: CreditCategory) {
    Card(modifier = Modifier.fillMaxWidth(), shape = AppShapes.Card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(category.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(L("${trimCredits(category.earned)} 学分", "${trimCredits(category.earned)} cr"), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary)
        }
    }
}

private fun trimCredits(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format("%.1f", value)

private fun sourceMessage(message: String, english: Boolean): String =
    message.takeUnless { it.isBlank() || it.startsWith("本地暂无") } ?: if (english) "Pending sync" else "待同步"
