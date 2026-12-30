package com.glassous.betterhrbust.feature.teachingprocess

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.model.PatternGroup
import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.model.ProcessClass
import com.glassous.betterhrbust.core.model.ProcessSemester
import com.glassous.betterhrbust.core.model.StageInsights
import com.glassous.betterhrbust.core.model.StageSegment
import com.glassous.betterhrbust.core.model.StageStatus
import com.glassous.betterhrbust.core.model.TeachingProcessData
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.EmptyView
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.LocalFloatingSheetTopInset
import com.glassous.betterhrbust.core.ui.components.LoadingView
import com.glassous.glescompose.glass.LiquidGlassSegmentedControl
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.LocalDarkTheme
import com.glassous.betterhrbust.core.util.ClassNameMatcher
import com.glassous.betterhrbust.core.util.TeachingProcessCalculator
import com.glassous.betterhrbust.core.util.ProcessSemesterPhase
import com.glassous.betterhrbust.core.util.ProcessSemesterState
import com.glassous.betterhrbust.core.util.defaultProcessSemester
import com.glassous.betterhrbust.core.util.processSemesterState
import com.glassous.betterhrbust.core.util.resolveProcessClass
import com.glassous.betterhrbust.core.util.processClassCandidates
import com.glassous.betterhrbust.core.util.matchesProcessClassQuery
import com.glassous.betterhrbust.core.util.TeachingProcessSymbols
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 主视觉里「我的班级 / 推测的班级」的统一载体。 */
private data class HeroClass(
    val item: ProcessClass,
    val campus: String,
    val guessed: Boolean,
    val relocatedFrom: String? = null
)

/**
 * 本科教学进程与阶段（对齐 Web 端 TeachingProcessView）：
 * 学期 / 校区切换、我的班级（含档案推测）、本周阶段与剩余周数、整学期色带与阶段明细、
 * 全部班级按进程分组对照、符号说明。数据是随包内置的教务处公开快照，离线可用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeachingProcessScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val app = remember { BetterHrbustApp.instance }
    var data by remember { mutableStateOf<TeachingProcessData?>(null) }
    var loading by remember { mutableStateOf(true) }

    // 200KB+ 快照的读取与解析放到 IO 线程，避免首次进入页面卡住首帧
    LaunchedEffect(Unit) {
        data = withContext(Dispatchers.IO) { app.teachingProcessRepository.load() }
        loading = false
    }

    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = L("教学进程", "Academic Calendar"), onBack = onBack) }
    ) {
        val loaded = data
        when {
            loading -> LoadingView(message = L("正在读取教学进程…", "Loading academic calendar…"))
            loaded == null || loaded.semesters.isEmpty() -> EmptyView(
                title = L("教学进程数据缺失", "Calendar data unavailable"),
                description = L("安装包内未包含进程表快照，请更新应用后重试", "No calendar snapshot bundled. Update the app and retry.")
            )

            else -> TeachingProcessContent(loaded)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TeachingProcessContent(data: TeachingProcessData) {
    val app = remember { BetterHrbustApp.instance }
    val academicRepo = remember { app.academicRepository }
    val prefsManager = remember { app.preferencesManager }
    val coroutineScope = rememberCoroutineScope()

    val prefs by prefsManager.preferencesFlow.collectAsState(initial = prefsManager.latest)
    val account = prefs?.studentId
    val username = prefs?.username
    val loginAt = prefs?.lastLoginAt
    val zone = remember { ZoneId.of("Asia/Shanghai") }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val today by produceState(initialValue = LocalDate.now(zone), key1 = lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                value = LocalDate.now(zone)
                delay(30_000)
            }
        }
    }

    val semesters = data.semestersDesc
    val defaultSemester = remember(semesters, today) { defaultProcessSemester(semesters, today) }
    val defaultState = remember(defaultSemester, today) { processSemesterState(defaultSemester, today) }
    // Null follows the actual current/nearest snapshot; manual browsing stays put.
    var semesterId by rememberSaveable { mutableStateOf<String?>(null) }
    val semester = semesters.firstOrNull { it.id == semesterId } ?: defaultSemester
    val semesterState = remember(semester, today) { processSemesterState(semester, today) }
    var campusName by rememberSaveable(semester?.id) { mutableStateOf("") }

    val campuses = semester?.campuses.orEmpty()
    val campus = campuses.firstOrNull { it.name == campusName } ?: campuses.firstOrNull()
    val classes = campus?.classes.orEmpty()
    val weekCount = semester?.weekCount ?: 0
    val currentWeek = semesterState.week ?: 0

    var myClassName by remember(account, loginAt, username) { mutableStateOf(prefs?.teachingProcessClass.orEmpty()) }
    var myClassCampus by remember(account, loginAt, username) { mutableStateOf(prefs?.teachingProcessCampus.orEmpty()) }
    LaunchedEffect(account, loginAt, username, prefs?.teachingProcessClass, prefs?.teachingProcessCampus) {
        myClassName = prefs?.teachingProcessClass.orEmpty()
        myClassCampus = prefs?.teachingProcessCampus.orEmpty()
    }

    val isSyncing by app.syncManager.isSyncing.collectAsState()
    var profile by remember(account, loginAt, username) { mutableStateOf<PersonalInfo?>(null) }
    LaunchedEffect(account, loginAt, username, prefs?.lastFullSyncDate, isSyncing) {
        val id = username.orEmpty()
        if (id.isEmpty() || account.isNullOrBlank()) return@LaunchedEffect
        try {
            academicRepo.getPersonalInfo(id, cacheOnly = true).collect { res ->
                if (res is Resource.Success) profile = res.data
            }
        } catch (_: AccountSwitchedException) {
        }
    }

    // Do not prompt another account with the previous user's suggestion.
    var guessDismissed by remember(account, username) { mutableStateOf(false) }
    val myEntry = remember(myClassName, myClassCampus, campuses) {
        resolveProcessClass(campuses, myClassName, myClassCampus, allowRelocation = true)?.let {
            HeroClass(it.item, it.campus, false, myClassCampus.takeIf { saved -> saved.isNotBlank() && saved != it.campus })
        }
    }
    val guess = remember(profile, campuses, myClassName, guessDismissed) {
        val current = profile
        if (current == null || myClassName.isNotEmpty() || guessDismissed) {
            null
        } else if (current.className.isBlank() && current.major.isBlank()) {
            null
        } else {
            ClassNameMatcher.pickBestClass(
                current,
                campuses.flatMap { item -> item.classes.map { it.name to item.name } }
            )?.takeIf { it.confident }
        }
    }
    val guessEntry = remember(guess, campuses) {
        guess?.let { match ->
            resolveProcessClass(campuses, match.name, match.campus)?.let { HeroClass(it.item, it.campus, true) }
        }
    }
    val hero = myEntry ?: guessEntry

    val heroSegments = remember(hero, data.patterns) {
        hero?.let {
            TeachingProcessCalculator.buildSegments(
                TeachingProcessCalculator.decodePattern(data.patterns.getOrNull(it.item.patternIndex))
            )
        }.orEmpty()
    }
    val insights = remember(heroSegments, currentWeek, weekCount) {
        TeachingProcessCalculator.stageInsights(heroSegments, currentWeek, weekCount)
    }
    val heroActiveParts = remember(hero, currentWeek, data.patterns) {
        if (hero == null || currentWeek <= 0) {
            emptyList()
        } else {
            val cells = TeachingProcessCalculator.decodePattern(data.patterns.getOrNull(hero.item.patternIndex))
            cells.getOrNull(currentWeek - 1)?.let(TeachingProcessSymbols::cellParts).orEmpty()
        }
    }

    // 全部班级：默认收起，需要横向比较时再展开
    var allOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var groupView by rememberSaveable { mutableStateOf(0) } // 0 = 按进程，1 = 按班级
    var expandedGroup by rememberSaveable(semester?.id, campus?.name) { mutableStateOf(-1) }
    var legendOpen by rememberSaveable { mutableStateOf(false) }

    val normalizedQuery = query.trim().lowercase()
    val visibleMine = myEntry?.takeIf { it.campus == campus?.name }?.item?.name.orEmpty()
    val filteredClasses = remember(classes, normalizedQuery) {
        classes.filter { matchesProcessClassQuery(it.name, normalizedQuery) }
    }
    val groups = remember(filteredClasses, visibleMine, data.patterns) {
        TeachingProcessCalculator.groupByPattern(filteredClasses, data.patterns, visibleMine)
    }

    // 选班弹窗
    var pickerOpen by remember(account, loginAt) { mutableStateOf(false) }
    var pickerQuery by remember(account, loginAt) { mutableStateOf("") }
    var pickerCampusName by remember(account, loginAt) { mutableStateOf("") }
    val sheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true)

    fun setMyClass(name: String, campusValue: String) {
        val snapshot = prefs ?: return
        myClassName = name
        myClassCampus = campusValue
        coroutineScope.launch { prefsManager.setTeachingProcessClass(name, campusValue, expected = snapshot) }
    }

    fun clearMyClass() {
        val snapshot = prefs ?: return
        myClassName = ""
        myClassCampus = ""
        guessDismissed = true
        coroutineScope.launch { prefsManager.setTeachingProcessClass("", "", expected = snapshot) }
    }

    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = pageTopBarTopPadding(),
            bottom = LocalBottomContentInset.current + 16.dp
        )
    ) {
        // ---------------- 学期 / 校区 ----------------
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = AppShapes.Card,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    SemesterSelector(
                        semesters = semesters,
                        semester = semester,
                        isDefaultSemester = semester?.id == defaultSemester?.id,
                        defaultLabel = if (defaultState.phase == ProcessSemesterPhase.ACTIVE) L("回到本学期", "Current Term") else L("查看近期学期", "Recent Term"),
                        onSelect = { semesterId = it.takeUnless { id -> id == defaultSemester?.id } },
                        onBackToDefault = { semesterId = null }
                    )

                    if (campuses.size > 1) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(campuses, key = { it.name }) { item ->
                                FilterChip(
                                    selected = item.name == campus?.name,
                                    onClick = { campusName = item.name },
                                    shape = AppShapes.Pill,
                                    label = { Text(item.name) }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    val span = remember(semester) { semesterSpan(semester) }
                    Text(
                        text = "${semesterState.phase.label} · $span · " + L("$weekCount 周", "$weekCount wks"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = L("原站更新 ${data.sourceUpdatedAt.ifBlank { "未标注" }} · 本页整理 ${data.updatedAt.ifBlank { "未标注" }}", "Source ${data.sourceUpdatedAt.ifBlank { "—" }} · Compiled ${data.updatedAt.ifBlank { "—" }}"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // ---------------- 主视觉：我这个班现在处于什么阶段 ----------------
        item {
            when {
                hero != null -> HeroCard(
                    hero = hero,
                    heroSegments = heroSegments,
                    insights = insights,
                    activeParts = heroActiveParts.map { it.label },
                    currentWeek = currentWeek,
                    weekCount = weekCount,
                    semester = semester,
                    semesterState = semesterState,
                    onConfirmGuess = { setMyClass(hero.item.name, hero.campus) },
                    onOpenPicker = {
                        pickerQuery = ""
                        pickerCampusName = hero.campus
                        pickerOpen = true
                    }
                )

                myClassName.isNotEmpty() -> Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppShapes.Hero,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(L("我的班级", "My Class"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = L("所选学期未在${myClassCampus.ifBlank { "已知校区" }}找到唯一的「$myClassName」班级，请重新选择。", "Could not find a unique match for \"$myClassName\" in this term. Please pick again."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                pickerQuery = ""
                                pickerCampusName = myClassCampus.ifEmpty { campus?.name.orEmpty() }
                                pickerOpen = true
                            }, shape = AppShapes.Pill) { Text(L("换一个班级", "Change Class")) }
                            TextButton(onClick = { clearMyClass() }) { Text(L("清除", "Clear")) }
                        }
                    }
                }

                else -> CampusStageCard(
                    campusName = campus?.name.orEmpty(),
                    semesterLabel = semester?.label.orEmpty(),
                    semesterState = semesterState,
                    currentWeek = currentWeek,
                    weekCount = weekCount,
                    classes = classes,
                    patterns = data.patterns,
                    onOpenPicker = {
                        pickerQuery = ""
                        pickerCampusName = ""
                        pickerOpen = true
                    }
                )
            }
        }

        // ---------------- 全部班级 ----------------
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = AppShapes.Card,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { allOpen = !allOpen }
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(L("全部班级的进程", "All Classes"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${campus?.name.orEmpty()} · " + L("${classes.size} 个班", "${classes.size} classes"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (allOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = allOpen) {
                        Column(
                            modifier = Modifier.padding(
                                start = 20.dp,
                                end = 20.dp,
                                top = 2.dp,
                                bottom = 20.dp
                            )
                        ) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                label = { Text(L("搜索班级，例如：材型、软件、电气", "Search class name…")) },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .registerInputField(),
                                shape = AppTextFieldShape
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            SegmentedOptions(
                                options = listOf(L("按进程", "By Schedule"), L("按班级", "By Class")),
                                selected = groupView,
                                onSelect = { groupView = it }
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = L("${groups.size} 组 · ${filteredClasses.size} 个班", "${groups.size} groups · ${filteredClasses.size} classes"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (allOpen) {
            if (filteredClasses.isEmpty()) {
                item {
                    Surface(
                        shape = AppShapes.InnerCard,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = L("没有匹配的班级，试试年级数字（如 26）或专业缩写（如 材型）。", "No matching classes. Try a cohort year (e.g. 26) or major abbreviation."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    }
                }
            } else if (groupView == 0) {
                items(groups, key = { "group-${it.patternIndex}" }) { group ->
                    PatternGroupCard(
                        group = group,
                        weekCount = weekCount,
                        currentWeek = currentWeek,
                        myClassName = visibleMine,
                        semesterState = semesterState,
                        expanded = expandedGroup == group.patternIndex,
                        onToggle = {
                            expandedGroup = if (expandedGroup == group.patternIndex) -1 else group.patternIndex
                        }
                    )
                }
            } else {
                items(filteredClasses, key = { "class-${it.name}" }) { item ->
                    ClassRow(
                        item = item,
                        patterns = data.patterns,
                        weekCount = weekCount,
                        currentWeek = currentWeek,
                        isMine = item.name == visibleMine
                    )
                }
            }
        }

        // ---------------- 符号与阶段 ----------------
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = AppShapes.Card,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { legendOpen = !legendOpen }
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(L("符号与阶段", "Legend & Phases"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = L("原表用单个字形表示整周安排，这里按含义分组并配色", "Color-coded breakdown of the single-character symbols used in the official chart"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (legendOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = legendOpen) {
                        Column(
                            modifier = Modifier.padding(
                                start = 20.dp,
                                end = 20.dp,
                                bottom = 20.dp
                            )
                        ) {
                            LegendGroups()
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "原表只标注军训、实习、考试、假期等特殊安排，其余周次留空并按「常规教学」显示，表示按课表正常上课；" +
                                    "未收录字形（${TeachingProcessSymbols.undocumented.joinToString(" ")}）以中性虚线提示，含义以原表图例为准。",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val legend = semester?.legend.orEmpty()
                            if (legend.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = L("原表图例", "Original Legend"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                legend.forEach { line ->
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            val warnings = data.warnings
                            if (warnings.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "整理时发现 ${warnings.size} 处对不上的地方：",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                                warnings.take(5).forEach { warning ->
                                    Text(
                                        text = "· $warning",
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

    if (pickerOpen) {
        FloatingBottomSheet(
            onDismissRequest = { pickerOpen = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            ClassPickerSheet(
                campuses = campuses,
                initialCampus = pickerCampusName,
                query = pickerQuery,
                onQueryChange = { pickerQuery = it },
                onCampusChange = { pickerCampusName = it },
                onPick = { name, campusValue ->
                    setMyClass(name, campusValue)
                    dismiss()
                },
                onClear = {
                    clearMyClass()
                    dismiss()
                }
            )
        }
    }
}

/* ---------------- 学期选择 ---------------- */

@Composable
private fun SemesterSelector(
    semesters: List<ProcessSemester>,
    semester: ProcessSemester?,
    isDefaultSemester: Boolean,
    defaultLabel: String,
    onSelect: (String) -> Unit,
    onBackToDefault: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val index = semesters.indexOfFirst { it.id == semester?.id }

    Column {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { semesters.getOrNull(index + 1)?.let { onSelect(it.id) } },
                enabled = index in 0 until semesters.lastIndex
            ) {
                Icon(Icons.Default.ChevronLeft, contentDescription = L("更早的学期", "Previous term"))
            }
            Box(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .clip(AppShapes.Pill)
                        .clickable { menuOpen = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = semester?.label.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        Icons.Default.ExpandMore,
                        contentDescription = L("选择学期", "Select term"),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    semesters.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(item.label) },
                            onClick = {
                                onSelect(item.id)
                                menuOpen = false
                            }
                        )
                    }
                }
            }
            IconButton(
                onClick = { semesters.getOrNull(index - 1)?.let { onSelect(it.id) } },
                enabled = index > 0
            ) {
                Icon(Icons.Default.ChevronRight, contentDescription = L("更新的学期", "Next term"))
            }
        }
        if (!isDefaultSemester) {
            TextButton(onClick = onBackToDefault) { Text(defaultLabel) }
        }
    }
}

private fun semesterSpan(semester: ProcessSemester?): String {
    val weeks = semester?.weeks.orEmpty()
    if (weeks.isEmpty()) return "—"
    return "${TeachingProcessCalculator.shortDate(weeks.first().monday)} – " +
        TeachingProcessCalculator.shortDate(weeks.last().sunday)
}

/* ---------------- 主视觉卡片 ---------------- */

@Composable
private fun HeroCard(
    hero: HeroClass,
    heroSegments: List<StageSegment>,
    insights: StageInsights,
    activeParts: List<String>,
    currentWeek: Int,
    weekCount: Int,
    semester: ProcessSemester?,
    semesterState: ProcessSemesterState,
    onConfirmGuess: () -> Unit,
    onOpenPicker: () -> Unit
) {
    val title = when {
        semesterState.phase != ProcessSemesterPhase.ACTIVE -> semesterState.phase.label
        activeParts.isNotEmpty() -> activeParts.joinToString(" / ")
        else -> "本周安排未取得"
    }
    val detail = when (semesterState.phase) {
        ProcessSemesterPhase.UPCOMING -> semesterState.firstDay?.let { "原表从 $it 开始，可查看完整阶段安排。" }
            ?: "可查看已公布的阶段安排。"
        ProcessSemesterPhase.FINISHED -> "可查看该学期完整阶段安排。"
        ProcessSemesterPhase.GAP -> "原表没有当前日期对应的教学周。"
        ProcessSemesterPhase.UNKNOWN -> "原表日期尚无法确认。"
        ProcessSemesterPhase.ACTIVE -> when {
            activeParts.isEmpty() -> "原表未提供这一周的安排。"
            activeParts.size > 1 -> "本周包含多种阶段，具体日期以原表安排为准。"
            insights.current == null -> "这一周原表没有标注安排。"
            insights.current.group == TeachingProcessSymbols.IDLE_KEY ->
                "${TeachingProcessCalculator.formatWeekRange(insights.current)} · 按课表正常上课"
            else -> "${TeachingProcessCalculator.formatWeekRange(insights.current)} · ${TeachingProcessCalculator.weekText(insights.current)}"
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.Hero,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column {
            if (hero.guessed) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "根据学籍档案推测你是 ${hero.item.name}（${hero.campus}）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onConfirmGuess,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) { Text(L("是我的班级", "Confirm")) }
                }
            }

            Column(modifier = Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = hero.item.name,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = AppShapes.Pill,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = hero.campus,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "周学时 ${if (hero.item.hours > 0) hero.item.hours.toString() else "—"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (hero.relocatedFrom != null) {
                            Text("该学期原表校区与保存的${hero.relocatedFrom}不同",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    TextButton(onClick = onOpenPicker) { Text(L("换一个", "Change")) }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (currentWeek > 0) {
                        Surface(
                            shape = AppShapes.Pill,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = L("第 $currentWeek / $weekCount 周", "Week $currentWeek / $weekCount"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                    Text(
                        text = semester?.label.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (currentWeek > 0) {
                    Spacer(modifier = Modifier.height(14.dp))
                    val metrics = listOf(
                        if (activeParts.size > 1) Triple("本周阶段", "${activeParts.size} 段", "按原表查看")
                        else Triple("本阶段", insights.current?.let { "至第 ${it.endWeek} 周" } ?: "待确认",
                            insights.current?.let(TeachingProcessCalculator::weekText).orEmpty()),
                        Triple("后续阶段", insights.next?.short ?: "暂无",
                            insights.next?.let { "第 ${it.startWeek} 周起" }.orEmpty()),
                        Triple("放假安排", insights.vacation?.let {
                            when {
                                insights.vacationIn > 0 -> "第 ${it.startWeek} 周起"
                                activeParts.size > 1 -> "本周含假期"
                                else -> "假期中"
                            }
                        } ?: "未标注", "")
                    )
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
                        if (maxWidth < 320.dp || largeText) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                metrics.forEach { metric -> MetricTile(metric.first, metric.second, metric.third, Modifier.fillMaxWidth()) }
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                metrics.forEach { metric -> MetricTile(metric.first, metric.second, metric.third, Modifier.weight(1f)) }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                StageTimeline(
                    segments = heroSegments,
                    weekCount = weekCount,
                    currentWeek = currentWeek,
                    showDates = true,
                    firstDate = semester?.weeks?.firstOrNull()?.let {
                        TeachingProcessCalculator.shortDate(it.monday)
                    }.orEmpty(),
                    lastDate = semester?.weeks?.lastOrNull()?.let {
                        TeachingProcessCalculator.shortDate(it.sunday)
                    }.orEmpty()
                )

                if (heroSegments.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = L("我这学期的阶段", "My Term Phases"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = L("${heroSegments.size} 段 · 共 $weekCount 周", "${heroSegments.size} phases · $weekCount wks"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    StageList(
                        segments = heroSegments,
                        weeks = semester?.weeks.orEmpty(),
                        currentWeek = currentWeek,
                        semesterState = semesterState
                    )
                }
            }
        }
    }
}

@Composable
private fun CampusStageCard(
    campusName: String,
    semesterLabel: String,
    semesterState: ProcessSemesterState,
    currentWeek: Int,
    weekCount: Int,
    classes: List<ProcessClass>,
    patterns: List<String>,
    onOpenPicker: () -> Unit
) {
    val snapshot = remember(classes, patterns, currentWeek) {
        if (currentWeek <= 0) emptyList() else TeachingProcessCalculator.snapshotAt(classes, patterns, currentWeek)
    }
    val top = snapshot.firstOrNull { it.group != TeachingProcessSymbols.IDLE_KEY } ?: snapshot.firstOrNull()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.Hero,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(L("现在处于什么阶段？", "What phase is it now?"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))
            if (currentWeek > 0) {
                Text(
                    text = L("第 $currentWeek / $weekCount 周", "Week $currentWeek / $weekCount") + " · $campusName · $semesterLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
            Text(
                text = if (currentWeek > 0) top?.label ?: L("本周安排未取得", "This week unavailable") else semesterState.phase.label,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (top != null && currentWeek > 0) {
                    L("$campusName 有 ${top.count} 个班处于这个安排。选择班级查看自己的进程。", "${top.count} classes at $campusName are in this phase. Pick your class for details.")
                } else {
                    L("选择班级查看该学期公布的阶段安排。", "Pick your class to view the published phase schedule.")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (snapshot.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(snapshot.take(5), key = { it.key }) { entry ->
                        Row(
                            modifier = Modifier
                                .clip(AppShapes.Pill)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StageDot(group = entry.group, key = entry.key, size = 8.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${entry.label} ${entry.count}",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onOpenPicker, shape = AppShapes.Pill) { Text(L("指定我的班级", "Select My Class")) }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    hint: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = AppShapes.InnerCard,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (hint.isNotEmpty()) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/* ---------------- 色带与阶段列表 ---------------- */

/**
 * 整学期色带：阶段宽度按周数比例，斜杠周的前后半周也能对上；
 * 周分隔线与当前周高亮叠加在色块之上。
 */
@Composable
private fun StageTimeline(
    segments: List<StageSegment>,
    weekCount: Int,
    currentWeek: Int,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    showDates: Boolean = false,
    firstDate: String = "",
    lastDate: String = ""
) {
    val dark = LocalDarkTheme.current
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val divider = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val accent = MaterialTheme.colorScheme.primary
    val colors = remember(segments, dark) {
        segments.map { stageColor(it.group, it.key, dark) }
    }
    val height = if (compact) 10.dp else 22.dp

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(AppShapes.Pill)
                .background(track)
        ) {
            if (weekCount <= 0) return@Canvas
            val width = size.width
            segments.forEachIndexed { index, segment ->
                val left = segment.startValue / weekCount * width
                val right = segment.endValue / weekCount * width
                drawRect(
                    color = colors[index],
                    topLeft = Offset(left, 0f),
                    size = Size((right - left).coerceAtLeast(1.5.dp.toPx()), size.height)
                )
            }
            if (!compact) {
                for (week in 1 until weekCount) {
                    val x = width / weekCount * week
                    drawLine(divider, Offset(x, 0f), Offset(x, size.height), 0.5.dp.toPx())
                }
            }
            if (currentWeek in 1..weekCount) {
                val left = width / weekCount * (currentWeek - 1)
                drawRect(
                    color = accent.copy(alpha = 0.18f),
                    topLeft = Offset(left, 0f),
                    size = Size(width / weekCount, size.height)
                )
                drawLine(accent, Offset(left, 0f), Offset(left, size.height), 2.dp.toPx())
            }
        }
        if (showDates) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = if (firstDate.isNotEmpty()) "第 1 周 $firstDate" else "第 1 周",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (currentWeek > 0) {
                    Text(
                        text = "当前第 $currentWeek / $weekCount 周",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                }
                Text(
                    text = if (lastDate.isNotEmpty()) "第 $weekCount 周 $lastDate" else "第 $weekCount 周",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StageList(
    segments: List<StageSegment>,
    weeks: List<com.glassous.betterhrbust.core.model.ProcessWeek>,
    currentWeek: Int,
    semesterState: ProcessSemesterState
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        segments.forEach { segment ->
            StageRow(segment = segment, weeks = weeks, currentWeek = currentWeek, semesterState = semesterState)
        }
    }
}

@Composable
private fun StageRow(
    segment: StageSegment,
    weeks: List<com.glassous.betterhrbust.core.model.ProcessWeek>,
    currentWeek: Int,
    semesterState: ProcessSemesterState
) {
    val status = semesterState.stageStatus(segment)
    val dark = LocalDarkTheme.current
    val color = stageColor(segment.group, segment.key, dark)
    val container = if (status == StageStatus.CURRENT) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.InnerCard)
            .background(container)
            .height(IntrinsicSize.Min)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = segment.short,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (status == StageStatus.CURRENT) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (status == StageStatus.PAST) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                Spacer(modifier = Modifier.width(6.dp))
                when (status) {
                    StageStatus.CURRENT -> Text(
                        text = L("进行中", "Current"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    StageStatus.PAST -> Text(
                        text = L("已结束", "Ended"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    StageStatus.UPCOMING -> Text(
                        text = if (currentWeek > 0) L("${segment.startWeek - currentWeek} 周后开始", "In ${segment.startWeek - currentWeek} wks") else L("尚未开始", "Upcoming"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    StageStatus.UNKNOWN -> Unit
                }
            }
            val range = TeachingProcessCalculator.formatWeekRange(segment)
            val dates = TeachingProcessCalculator.dateRange(segment, weeks)
            val weekText = TeachingProcessCalculator.weekText(segment)
            Text(
                text = listOfNotNull(
                    range,
                    dates.ifEmpty { null },
                    weekText.ifEmpty { null },
                    segment.note.ifEmpty { null }
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StageDot(group: String, key: String, size: androidx.compose.ui.unit.Dp) {
    val dark = LocalDarkTheme.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(stageColor(group, key, dark))
    )
}

/** 阶段配色：分组色相 + 细分色相；中性组（假期 / 常规教学 / 未收录）单独处理。 */
private fun stageColor(group: String, key: String, dark: Boolean): Color {
    if (group == TeachingProcessSymbols.UNKNOWN_KEY) {
        return if (dark) Color(0xFFCF6679) else Color(0xFFB3261E)
    }
    val hue = TeachingProcessSymbols.hueOf(group, key)
    if (hue == null) {
        return when (group) {
            "break" -> if (dark) Color(0xFF9AA0A6) else Color(0xFF8A8F98)
            TeachingProcessSymbols.IDLE_KEY -> if (dark) Color(0xFF3C4043) else Color(0xFFD7DAE0)
            else -> if (dark) Color(0xFF9AA0A6) else Color(0xFF8A8F98)
        }
    }
    return Color.hsl(hue.toFloat(), 0.55f, if (dark) 0.62f else 0.48f)
}

/* ---------------- 全部班级 ---------------- */

@Composable
private fun PatternGroupCard(
    group: PatternGroup,
    weekCount: Int,
    currentWeek: Int,
    myClassName: String,
    semesterState: ProcessSemesterState,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                StageTimeline(
                    segments = group.segments,
                    weekCount = weekCount,
                    currentWeek = currentWeek,
                    compact = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = group.summary,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${group.classes.size} 个班",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
                    StageList(segments = group.segments, weeks = emptyList(), currentWeek = currentWeek, semesterState = semesterState)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "同进度的班级",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    group.classes.chunked(3).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rowItems.forEach { item ->
                                val mine = item.name == myClassName && myClassName.isNotEmpty()
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = AppShapes.Pill,
                                    color = if (mine) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    }
                                ) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (mine) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (mine) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassRow(
    item: ProcessClass,
    patterns: List<String>,
    weekCount: Int,
    currentWeek: Int,
    isMine: Boolean
) {
    val segments = remember(item, patterns) {
        TeachingProcessCalculator.buildSegments(
            TeachingProcessCalculator.decodePattern(patterns.getOrNull(item.patternIndex))
        )
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.InnerCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isMine) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isMine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (item.hours > 0) "${item.hours} 学时" else "— 学时",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            StageTimeline(
                segments = segments,
                weekCount = weekCount,
                currentWeek = currentWeek,
                compact = true
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = TeachingProcessCalculator.summaryOf(segments),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/* ---------------- 图例 ---------------- */

@Composable
private fun LegendGroups() {
    val dark = LocalDarkTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TeachingProcessSymbols.legendGroups().forEach { group ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StageDot(group = group.group, key = "", size = 10.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = group.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                group.symbols.chunked(2).forEach { rowSymbols ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowSymbols.forEach { symbol ->
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(AppShapes.Pill)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(stageColor(group.group, symbol.key, dark))
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = symbol.glyph,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = symbol.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }
}

/* ---------------- 选班弹窗 ---------------- */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClassPickerSheet(
    campuses: List<com.glassous.betterhrbust.core.model.ProcessCampus>,
    initialCampus: String,
    query: String,
    onQueryChange: (String) -> Unit,
    onCampusChange: (String) -> Unit,
    onPick: (String, String) -> Unit,
    onClear: () -> Unit
) {
    var pickerCampus by remember(initialCampus, campuses) {
        mutableStateOf(initialCampus.takeIf { name -> campuses.any { it.name == name } }.orEmpty())
    }
    val results = remember(campuses, pickerCampus, query) {
        processClassCandidates(campuses, pickerCampus, query)
    }
    val topInset = LocalFloatingSheetTopInset.current
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp).padding(horizontal = 20.dp)
            .padding(top = topInset, bottom = 20.dp)
    ) {
        Text(L("指定我的班级", "Select My Class"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            label = { Text(L("搜索班级，如 软件24-4", "Search class name…")) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            modifier = Modifier.fillMaxWidth().registerInputField(),
            shape = AppTextFieldShape
        )
        if (campuses.size > 1) {
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf("" to L("全部校区", "All Campuses")) + campuses.map { it.name to it.name }).forEach { (value,label) ->
                    FilterChip(selected = pickerCampus == value,
                        onClick = { pickerCampus = value; onCampusChange(value) },
                        shape = AppShapes.Pill, label = { Text(label) })
                }
            }
        }
        Text(L("找到 ${results.size} 个班级", "${results.size} classes found"), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
        LazyColumn(modifier = Modifier.weight(1f, fill = false).heightIn(max = 560.dp)) {
            itemsIndexed(results, key = { index, entry -> "${entry.campus}/${entry.item.name}/$index" }) { _, entry ->
                val item = entry.item
                Row(modifier = Modifier.fillMaxWidth().clip(AppShapes.InnerCard)
                    .clickable { onPick(item.name, entry.campus) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.bodyLarge)
                        Text(entry.campus, style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (item.hours > 0) Text("${item.hours} 学时", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (results.isEmpty()) {
                item {
                    Text(L("没有匹配的班级", "No matching classes"), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 14.dp))
                }
            }
        }
        TextButton(onClick = onClear) { Text(L("清除我的班级", "Clear My Class")) }
    }
}

/* ---------------- 轻量分段切换 ---------------- */

@Composable
private fun SegmentedOptions(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    LiquidGlassSegmentedControl(
        options = options.mapIndexed { index, label -> index to label },
        selected = selected,
        onSelect = onSelect,
        liquidGlass = false
    )
}
