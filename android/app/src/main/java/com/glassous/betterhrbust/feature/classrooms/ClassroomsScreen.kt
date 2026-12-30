package com.glassous.betterhrbust.feature.classrooms

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.model.ClassroomDaySchedule
import com.glassous.betterhrbust.core.model.ClassroomOccupancy
import com.glassous.betterhrbust.core.model.ClassroomRoom
import com.glassous.betterhrbust.core.model.NamedOption
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.feature.auth.QuickLoginDialog
import com.glassous.betterhrbust.core.parser.ClassroomFreeRange
import com.glassous.betterhrbust.core.parser.ClassroomScheduleLogic
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.components.EmptyView
import com.glassous.betterhrbust.core.ui.components.ErrorView
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.LoadingView
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

/** 教室 + 空闲时段汇总（UI 层模型） */
private data class RoomSummary(
    val room: ClassroomRoom,
    val ranges: List<ClassroomFreeRange>,
    val labels: List<String>,
    val occupiedCount: Int,
    val freeSpan: Int
)

private val WEEKDAY_TEXTS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private const val ROOM_COLUMN_WIDTH = 108

@Composable
fun ClassroomsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val app = remember { BetterHrbustApp.instance }
    val academicRepo = remember { app.academicRepository }
    val authRepo = remember { app.authRepository }
    val prefsManager = remember { app.preferencesManager }
    val prefs by prefsManager.preferencesFlow.collectAsState(initial = null)
    val coroutineScope = rememberCoroutineScope()

    val sessionExpired by authRepo.isSessionExpired.collectAsState()
    var showLoginDialog by remember { mutableStateOf(false) }

    var areas by remember { mutableStateOf<List<NamedOption>>(emptyList()) }
    var buildings by remember { mutableStateOf<List<NamedOption>>(emptyList()) }
    var weeks by remember { mutableStateOf<List<Int>>(emptyList()) }
    var days by remember { mutableStateOf<List<Int>>(emptyList()) }

    var selectedArea by remember { mutableStateOf("") }
    var selectedBuilding by remember { mutableStateOf("") }
    var selectedWeek by remember { mutableIntStateOf(0) }
    // LocalDate.dayOfWeek: 周一=1 … 周日=7，与教务 week 参数一致
    var selectedDay by remember { mutableIntStateOf(LocalDate.now().dayOfWeek.value) }

    var schedule by remember { mutableStateOf<ClassroomDaySchedule?>(null) }
    val daySchedules = remember { mutableStateMapOf<Int, ClassroomDaySchedule>() }
    var weekLoaded by remember { mutableStateOf(false) }
    var dataVersion by remember { mutableIntStateOf(0) }

    var isLoadingOptions by remember { mutableStateOf(false) }
    var isLoadingSchedule by remember { mutableStateOf(false) }
    var isWeekLoading by remember { mutableStateOf(false) }
    var weekProgress by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }

    val queryGate = remember { ClassroomQueryGate() }
    var activeDayQuery by remember { mutableStateOf<ClassroomDayQuery?>(null) }
    var displayedOwner by remember { mutableStateOf<ClassroomQueryOwner?>(null) }
    var retryTarget by remember { mutableStateOf(ClassroomRetry.OPTIONS) }
    var reloadKey by remember { mutableIntStateOf(0) }
    fun ownerOf(snapshot: AppPreferences?) = snapshot?.takeIf { it.username.isNotBlank() && it.studentId.isNotBlank() }?.let {
        ClassroomQueryOwner(it.username, it.studentId, it.lastLoginAt)
    }
    fun currentOwner() = ownerOf(prefs)
    val owner = currentOwner()
    fun currentScope() = ClassroomQueryScope(selectedArea, selectedBuilding, selectedWeek)
    fun current(ticket: ClassroomQueryGate.Ticket) =
        queryGate.isCurrentFor(ticket, currentOwner(), ownerOf(prefsManager.latest))
    suspend fun currentAfterNetwork(ticket: ClassroomQueryGate.Ticket): Boolean =
        queryGate.isCurrentFor(ticket, currentOwner(), ownerOf(prefsManager.preferencesFlow.first()))
    fun setError(message: String, retry: ClassroomRetry) {
        retryTarget = retry
        error = message
    }
    var searchQuery by remember { mutableStateOf("") }
    var onlyFree by remember { mutableStateOf(false) }
    var minSpan by remember { mutableIntStateOf(2) }
    var visibleLimit by remember { mutableIntStateOf(40) }

    fun resetDayCache() {
        queryGate.invalidate(ClassroomQueryLane.DAY, ClassroomQueryLane.WEEK)
        activeDayQuery = null
        isLoadingSchedule = false
        isWeekLoading = false
        daySchedules.clear()
        schedule = null
        weekLoaded = false
        weekProgress = 0
        visibleLimit = 40
        dataVersion++
    }

    fun resetPage() {
        queryGate.invalidate(ClassroomQueryLane.OPTIONS)
        isLoadingOptions = false
        selectedArea = ""
        selectedBuilding = ""
        selectedWeek = 0
        areas = emptyList()
        buildings = emptyList()
        weeks = emptyList()
        days = emptyList()
        resetDayCache()
        error = ""
    }

    /** A superseded request cannot show errors or session prompts for the new selection. */
    suspend fun <T> guardedCall(
        ticket: ClassroomQueryGate.Ticket,
        retry: ClassroomRetry,
        block: suspend () -> Resource<T>
    ): Resource<T>? {
        if (!currentAfterNetwork(ticket)) return null
        if (authRepo.isSessionExpired.value) {
            showLoginDialog = true
            return null
        }
        return try {
            val result = block()
            if (currentAfterNetwork(ticket)) result else null
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: AccountSwitchedException) {
            null
        } catch (expired: SessionExpiredException) {
            if (currentAfterNetwork(ticket)) {
                showLoginDialog = true
            }
            null
        } catch (e: Exception) {
            if (currentAfterNetwork(ticket)) setError(e.message ?: "查询失败，请检查网络后重试", retry)
            null
        }
    }

    suspend fun queryDay() {
        val request = ClassroomDayQuery(currentScope(), selectedDay)
        if (request.scope.building.isBlank() || request.scope.week <= 0 || currentOwner() == null) return
        if (isLoadingSchedule && activeDayQuery == request) return

        // Even a cache hit supersedes an older in-flight day request.
        val ticket = queryGate.begin(ClassroomQueryLane.DAY, currentOwner())
        activeDayQuery = request
        error = ""
        schedule = daySchedules[request.day]
        if (schedule != null) {
            isLoadingSchedule = false
            activeDayQuery = null
            dataVersion++
            return
        }

        isLoadingSchedule = true
        try {
            val result = guardedCall(ticket, ClassroomRetry.DAY) {
                academicRepo.getClassroomDaySchedule(
                    request.scope.area, request.scope.building, request.scope.week, request.day
                ).last()
            }
            if (!current(ticket) || currentScope() != request.scope || selectedDay != request.day) return
            when (result) {
                is Resource.Success -> {
                    daySchedules[request.day] = result.data
                    schedule = result.data
                    dataVersion++
                }
                is Resource.Error -> {
                    val alreadyLoaded = daySchedules[request.day]
                    if (alreadyLoaded == null) {
                        setError(result.message, ClassroomRetry.DAY)
                    } else {
                        schedule = alreadyLoaded
                        dataVersion++
                    }
                }
                else -> Unit
            }
        } finally {
            if (current(ticket)) {
                isLoadingSchedule = false
                activeDayQuery = null
            }
        }
    }

    suspend fun selectArea(aid: String) {
        if (currentOwner() == null) return
        val ticket = queryGate.begin(ClassroomQueryLane.OPTIONS, currentOwner())
        selectedArea = aid
        selectedBuilding = ""
        buildings = emptyList()
        resetDayCache()
        error = ""
        isLoadingOptions = true
        try {
            val result = guardedCall(ticket, ClassroomRetry.AREA) { academicRepo.getClassroomBuildings(aid).last() }
            if (!current(ticket) || selectedArea != aid) return
            when (result) {
                is Resource.Success -> {
                    buildings = result.data.buildings
                    val preferred = prefs
                        ?.takeIf { it.classroomDefaultAreaId == aid }
                        ?.classroomDefaultBuildingId
                    selectedBuilding = ClassroomScheduleLogic.pickBuildingId(
                        buildings.map { it.id }, preferred
                    )
                }
                is Resource.Error -> setError(result.message, ClassroomRetry.AREA)
                else -> Unit
            }
        } finally {
            if (current(ticket)) isLoadingOptions = false
        }
        if (current(ticket) && selectedArea == aid && selectedBuilding.isNotBlank()) queryDay()
    }

    suspend fun loadOptions() {
        if (isLoadingOptions || currentOwner() == null) return
        val ticket = queryGate.begin(ClassroomQueryLane.OPTIONS, currentOwner())
        isLoadingOptions = true
        error = ""
        var areaId = ""
        try {
            val result = guardedCall(ticket, ClassroomRetry.OPTIONS) { academicRepo.getClassroomQueryOptions().last() }
            if (!current(ticket)) return
            when (result) {
                is Resource.Success -> {
                    val options = result.data
                    areas = options.areas
                    weeks = options.weeks.mapNotNull { it.id.toIntOrNull() }.filter { it in 1..26 }
                        .distinct().sorted().ifEmpty { (1..26).toList() }
                    days = options.days.mapNotNull { it.id.toIntOrNull() }.filter { it in 1..7 }
                        .distinct().sorted().ifEmpty { (1..7).toList() }
                    val requestedWeek = prefs?.currentTeachingWeek ?: weeks.first()
                    selectedWeek = weeks.minByOrNull { kotlin.math.abs(it - requestedWeek) } ?: weeks.first()
                    val defaultArea = prefs?.classroomDefaultAreaId.orEmpty()
                    areaId = defaultArea.takeIf { preferred -> areas.any { it.id == preferred } }
                        ?: areas.firstOrNull()?.id.orEmpty()
                }
                is Resource.Error -> setError(result.message, ClassroomRetry.OPTIONS)
                else -> Unit
            }
        } finally {
            if (current(ticket)) isLoadingOptions = false
        }
        if (current(ticket) && areaId.isNotBlank()) selectArea(areaId)
    }

    suspend fun loadWeek() {
        val scope = currentScope()
        if (isWeekLoading || scope.building.isBlank() || scope.week <= 0 || currentOwner() == null) return
        val ticket = queryGate.begin(ClassroomQueryLane.WEEK, currentOwner())
        isWeekLoading = true
        weekProgress = 0
        error = ""
        try {
            for (day in 1..7) {
                if (!current(ticket) || currentScope() != scope) return
                if (daySchedules[day] == null) {
                    val result = guardedCall(ticket, ClassroomRetry.WEEK) {
                        academicRepo.getClassroomDaySchedule(scope.area, scope.building, scope.week, day).last()
                    }
                    if (!current(ticket) || currentScope() != scope) return
                    when (result) {
                        is Resource.Success -> {
                            daySchedules[day] = result.data
                            if (day == selectedDay) schedule = result.data
                            dataVersion++
                        }
                        is Resource.Error -> {
                            if (daySchedules[day] == null) {
                                setError(result.message, ClassroomRetry.WEEK)
                                return
                            }
                        }
                        else -> if (daySchedules[day] == null) return
                    }
                }
                weekProgress = day
            }
            if (!current(ticket) || currentScope() != scope) return
            weekLoaded = (1..7).all(daySchedules::containsKey)
            schedule = daySchedules[selectedDay]
            dataVersion++
        } finally {
            if (current(ticket)) isWeekLoading = false
        }
    }

    /** 设置 / 取消默认教学楼 */
    fun toggleDefaultBuilding() {
        val snapshot = prefs ?: return
        if (selectedArea.isBlank() || selectedBuilding.isBlank()) return
        val selection = currentScope()
        val ownerAtClick = currentOwner()
        val buildingName = buildings.firstOrNull { it.id == selection.building }?.name.orEmpty()
        coroutineScope.launch {
            if (ownerAtClick == null || ownerAtClick != currentOwner() ||
                ownerAtClick != ownerOf(prefsManager.preferencesFlow.first())) return@launch
            val isDefault = snapshot.classroomDefaultAreaId == selection.area &&
                snapshot.classroomDefaultBuildingId == selection.building
            if (isDefault) {
                prefsManager.clearClassroomDefaultBuilding(snapshot)
            } else {
                prefsManager.setClassroomDefaultBuilding(
                    selection.area,
                    selection.building,
                    buildingName,
                    snapshot
                )
            }
        }
    }

    // 进入页面先检查登录状态：已失效则不发请求，直接提供原地登录
    LaunchedEffect(owner, sessionExpired, prefs?.sessionExpired, reloadKey) {
        val snapshot = prefs ?: return@LaunchedEffect
        if (displayedOwner != owner) {
            displayedOwner = owner
            resetPage()
            showLoginDialog = false
        }
        if (sessionExpired || snapshot.sessionExpired || owner == null) {
            resetPage()
            showLoginDialog = true
        } else if (areas.isEmpty() && error.isBlank() && !showLoginDialog) {
            loadOptions()
        }
    }

    // ---------------- 派生数据 ----------------

    val summaryRooms = remember(weekLoaded, selectedDay, dataVersion) {
        val source: List<ClassroomRoom> = if (weekLoaded) {
            val merged = LinkedHashMap<String, ClassroomRoom>()
            (1..7).forEach { day ->
                daySchedules[day]?.rooms?.forEach { room ->
                    val key = room.id.ifBlank { room.name }
                    val existing = merged[key]
                    merged[key] = if (existing == null) {
                        room
                    } else {
                        existing.copy(occupancy = existing.occupancy + room.occupancy)
                    }
                }
            }
            merged.values.toList()
        } else {
            schedule?.rooms.orEmpty()
        }

        source.map { room ->
            val ranges = if (weekLoaded) {
                ClassroomScheduleLogic.weekRanges(room.occupancy)
            } else {
                ClassroomScheduleLogic.dayRanges(room.occupancy, selectedDay)
            }
            RoomSummary(
                room = room,
                ranges = ranges,
                labels = ranges.map(ClassroomScheduleLogic::formatRange),
                occupiedCount = ClassroomScheduleLogic.occupiedSections(room.occupancy),
                freeSpan = ranges.sumOf { it.span }
            )
        }.sortedWith(
            compareByDescending<RoomSummary> { it.freeSpan }
                .thenBy { it.occupiedCount }
                .thenBy { it.room.name }
        )
    }

    val filteredRooms = remember(summaryRooms, searchQuery, onlyFree, minSpan) {
        summaryRooms.mapNotNull { item ->
            val keyword = searchQuery.trim()
            if (keyword.isNotEmpty() &&
                !item.room.name.contains(keyword, ignoreCase = true) &&
                !item.room.roomType.contains(keyword, ignoreCase = true)
            ) {
                return@mapNotNull null
            }
            val visible = item.ranges.filter { it.span >= minSpan }
            if (onlyFree && visible.isEmpty()) return@mapNotNull null
            item.copy(
                ranges = visible,
                labels = visible.map(ClassroomScheduleLogic::formatRange)
            )
        }
    }

    val allDayFree = summaryRooms.count { it.occupiedCount == 0 }
    val studyable = summaryRooms.count { it.ranges.any { range -> range.span >= 2 } }

    val dayLabel = WEEKDAY_TEXTS.getOrNull(selectedDay - 1) ?: ""
    val buildingName = buildings.firstOrNull { it.id == selectedBuilding }?.name
        ?: schedule?.buildingName.orEmpty()
    val isDefaultBuilding = prefs?.let {
        it.classroomDefaultAreaId == selectedArea && it.classroomDefaultBuildingId == selectedBuilding
    } == true

    // ---------------- 页面 ----------------

    val listState = rememberLazyListState()
    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = "自习空教室", onBack = onBack) }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(
                top = pageTopBarTopPadding(),
                bottom = LocalBottomContentInset.current + 24.dp
            )
        ) {
            item {
                FilterCard(
                    areas = areas,
                    buildings = buildings,
                    weeks = weeks,
                    days = days,
                    selectedArea = selectedArea,
                    selectedBuilding = selectedBuilding,
                    selectedWeek = selectedWeek,
                    selectedDay = selectedDay,
                    isLoading = isLoadingOptions || isLoadingSchedule,
                    isWeekLoading = isWeekLoading,
                    weekLoaded = weekLoaded,
                    weekProgress = weekProgress,
                    isDefaultBuilding = isDefaultBuilding,
                    onToggleDefaultBuilding = ::toggleDefaultBuilding,
                    onAreaSelected = { aid -> coroutineScope.launch { selectArea(aid) } },
                    onBuildingSelected = { id ->
                        selectedBuilding = id
                        schedule = null
                        resetDayCache()
                        coroutineScope.launch { queryDay() }
                    },
                    onWeekSelected = { week ->
                        selectedWeek = week
                        schedule = null
                        resetDayCache()
                        coroutineScope.launch { queryDay() }
                    },
                    onDaySelected = { day ->
                        if (selectedDay != day) {
                            queryGate.invalidate(ClassroomQueryLane.DAY)
                            activeDayQuery = null
                            isLoadingSchedule = false
                            selectedDay = day
                            schedule = daySchedules[day]
                            dataVersion++
                            coroutineScope.launch { queryDay() }
                        }
                    },
                    onQuery = { coroutineScope.launch { queryDay() } },
                    onToday = {
                        val requestedWeek = prefs?.currentTeachingWeek ?: selectedWeek
                        selectedWeek = weeks.minByOrNull { kotlin.math.abs(it - requestedWeek) }
                            ?: requestedWeek.coerceIn(1, 26)
                        selectedDay = LocalDate.now().dayOfWeek.value
                        schedule = null
                        resetDayCache()
                        coroutineScope.launch { queryDay() }
                    },
                    onLoadWeek = { coroutineScope.launch { loadWeek() } }
                )
            }

            if (error.isNotBlank()) {
                item {
                    ErrorView(
                        message = error,
                        onRetry = {
                            coroutineScope.launch {
                                when (retryTarget) {
                                    ClassroomRetry.OPTIONS -> loadOptions()
                                    ClassroomRetry.AREA -> selectArea(selectedArea)
                                    ClassroomRetry.DAY -> queryDay()
                                    ClassroomRetry.WEEK -> loadWeek()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (buildingName.isNotBlank()) BadgePill(buildingName)
                    if (selectedWeek > 0) BadgePill("第 $selectedWeek 周")
                    if (dayLabel.isNotBlank()) BadgePill("$dayLabel${schedule?.date?.let { "（$it）" } ?: ""}")
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = if (summaryRooms.isEmpty()) "" else
                            "共 ${summaryRooms.size} 间 · 整天无课 $allDayFree · 可自习 $studyable",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                SectionCard(title = "教室占用矩阵") {
                    when {
                        (isLoadingSchedule || isLoadingOptions) && schedule == null -> LoadingView(
                            message = "正在读取教务排课…",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                        )
                        schedule == null -> EmptyView(
                            title = "尚未查询",
                            description = "选择教学区与教学楼后点击「查询」",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                        )
                        summaryRooms.isEmpty() -> EmptyView(
                            title = "暂无教室数据",
                            description = "该教学楼在所选周次没有返回教室",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                        )
                        else -> ClassroomMatrix(
                            rooms = summaryRooms.take(visibleLimit),
                            day = selectedDay,
                            showMoreCount = (summaryRooms.size - visibleLimit).coerceAtLeast(0),
                            onShowMore = { visibleLimit += 40 }
                        )
                    }
                }
            }

            item {
                SectionCard(title = "空闲时段") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("筛选教室（如 0303）") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .registerInputField(),
                            shape = AppTextFieldShape
                        )

                        // 横向可滚动：筛选项较多时不再压缩单个 Chip，最后一项不会被挤成多行
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            items(3) { index ->
                                val span = index + 1
                                FilterChip(
                                    selected = minSpan == span,
                                    onClick = { minSpan = span },
                                    label = {
                                        Text(
                                            text = "连续≥${span}节",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    shape = AppShapes.Pill,
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                )
                            }
                            item {
                                FilterChip(
                                    selected = onlyFree,
                                    onClick = { onlyFree = !onlyFree },
                                    label = {
                                        Text(
                                            text = "只看有空档",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    shape = AppShapes.Pill,
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                )
                            }
                        }

                        if (filteredRooms.isEmpty()) {
                            EmptyView(
                                title = "没有匹配的教室",
                                description = "换个关键字或放宽连续节次",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                            )
                        } else {
                            filteredRooms.take(30).forEach { item ->
                                RoomFreeRow(item)
                            }
                            if (filteredRooms.size > 30) {
                                Text(
                                    text = "仅显示前 30 间，请用关键字缩小范围",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Text(
                            text = if (weekLoaded) {
                                "已加载整周（周一至周日），空闲时段为连续合并结果，最少 $minSpan 节。"
                            } else {
                                "当前为单日结果（$dayLabel）。点击「加载整周」可补齐周一至周日，用于规划整周自习。"
                            } + "数据来自教务「教室时间占用」，座位数为教务登记值。",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 原地快捷登录：登录成功后关闭弹窗并重新拉取本页数据
        if (showLoginDialog) {
            QuickLoginDialog(
                subtitle = "登录状态已失效，登录后继续查询空教室",
                onDismiss = { showLoginDialog = false },
                onSuccess = {
                    showLoginDialog = false
                    resetPage()
                    reloadKey++
                }
            )
        }
    }
}

/* ------------------------------------------------------------------ *
 * 筛选区
 * ------------------------------------------------------------------ */

@Composable
private fun FilterCard(
    areas: List<NamedOption>,
    buildings: List<NamedOption>,
    weeks: List<Int>,
    days: List<Int>,
    selectedArea: String,
    selectedBuilding: String,
    selectedWeek: Int,
    selectedDay: Int,
    isLoading: Boolean,
    isWeekLoading: Boolean,
    weekLoaded: Boolean,
    weekProgress: Int,
    isDefaultBuilding: Boolean,
    onToggleDefaultBuilding: () -> Unit,
    onAreaSelected: (String) -> Unit,
    onBuildingSelected: (String) -> Unit,
    onWeekSelected: (Int) -> Unit,
    onDaySelected: (Int) -> Unit,
    onQuery: () -> Unit,
    onToday: () -> Unit,
    onLoadWeek: () -> Unit
) {
    Surface(
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilterChipRow(
                label = "教学区",
                items = areas.map { it.id to it.name },
                selected = selectedArea,
                onSelected = onAreaSelected
            )
            FilterChipRow(
                label = "教学楼",
                items = buildings.map { it.id to it.name },
                selected = selectedBuilding,
                onSelected = onBuildingSelected,
                trailing = {
                    IconButton(
                        onClick = onToggleDefaultBuilding,
                        enabled = selectedBuilding.isNotBlank(),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (isDefaultBuilding) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = if (isDefaultBuilding) "取消默认教学楼" else "设为默认教学楼",
                            tint = if (isDefaultBuilding) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            )
            FilterChipRow(
                label = "教学周",
                items = weeks.map { it.toString() to "第 $it 周" },
                selected = selectedWeek.takeIf { it > 0 }?.toString().orEmpty(),
                onSelected = { onWeekSelected(it.toIntOrNull() ?: 1) }
            )
            FilterChipRow(
                label = "星期",
                items = days.map { it.toString() to (WEEKDAY_TEXTS.getOrNull(it - 1) ?: "周$it") },
                selected = selectedDay.toString(),
                onSelected = { onDaySelected(it.toIntOrNull() ?: 1) }
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onQuery,
                    enabled = selectedBuilding.isNotBlank() && !isLoading,
                    shape = AppShapes.Pill
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("查询", style = MaterialTheme.typography.labelLarge)
                }
                TextButton(onClick = onToday, enabled = !isLoading) {
                    Text("今天", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onLoadWeek, enabled = !isWeekLoading && !weekLoaded && selectedBuilding.isNotBlank()) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = when {
                            weekLoaded -> "整周已加载"
                            isWeekLoading -> "加载中 $weekProgress/7"
                            else -> "加载整周"
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            if (isWeekLoading) {
                LinearWavyProgressIndicator(
                    progress = { weekProgress / 7f },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            }
        }
    }
}

@Composable
private fun FilterChipRow(
    label: String,
    items: List<Pair<String, String>>,
    selected: String,
    onSelected: (String) -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(52.dp)
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(items, key = { it.first }) { (value, name) ->
                FilterChip(
                    selected = value == selected,
                    onClick = { onSelected(value) },
                    label = { Text(name, style = MaterialTheme.typography.labelMedium) },
                    shape = AppShapes.Pill,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                    )
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(4.dp))
            trailing()
        }
    }
}

/* ------------------------------------------------------------------ *
 * 占用矩阵
 * ------------------------------------------------------------------ */

@Composable
private fun ClassroomMatrix(
    rooms: List<RoomSummary>,
    day: Int,
    showMoreCount: Int,
    onShowMore: () -> Unit
) {
    val occupiedColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val freeColor = MaterialTheme.colorScheme.secondaryContainer
    val borderColor = MaterialTheme.colorScheme.outlineVariant

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "占用标记：● 课程 / 考试 / 其它，浅绿为可自习",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // 宽屏（平板 / 横屏）走矩阵，窄屏改为每间教室一张卡片，二者共用同一份占用数据
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth >= 600.dp) {
                val sectionCellSize = ((maxWidth - ROOM_COLUMN_WIDTH.dp) /
                    ClassroomScheduleLogic.SECTION_COUNT).coerceIn(24.dp, 56.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    MatrixTable(
                        rooms = rooms,
                        day = day,
                        sectionCellSize = sectionCellSize,
                        occupiedColor = occupiedColor,
                        freeColor = freeColor,
                        borderColor = borderColor
                    )
                }
            } else {
                MatrixCards(
                    rooms = rooms,
                    day = day,
                    occupiedColor = occupiedColor,
                    freeColor = freeColor
                )
            }
        }

        if (showMoreCount > 0) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(onClick = onShowMore) {
                    Text(
                        "再显示 ${minOf(40, showMoreCount)} 间（共 ${rooms.size + showMoreCount} 间）",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

/** 宽屏矩阵：教室首列固定宽度，小节列按可用宽度均分 */
@Composable
private fun MatrixTable(
    rooms: List<RoomSummary>,
    day: Int,
    sectionCellSize: Dp,
    occupiedColor: Color,
    freeColor: Color,
    borderColor: Color
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.width(ROOM_COLUMN_WIDTH.dp).padding(vertical = 6.dp)
            ) {
                Text(
                    text = "教室",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            (1..ClassroomScheduleLogic.SECTION_COUNT).forEach { section ->
                Box(
                    modifier = Modifier.width(sectionCellSize).height(26.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$section",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        rooms.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier
                        .width(ROOM_COLUMN_WIDTH.dp)
                        .padding(end = 6.dp, top = 3.dp, bottom = 3.dp)
                ) {
                    Text(
                        text = item.room.name,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(item.room.roomType.ifBlank { "类型未知" })
                            if (item.room.seats > 0) append(" · ${item.room.seats}座")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                (1..ClassroomScheduleLogic.SECTION_COUNT).forEach { section ->
                    val occupancy = occupancyAt(item.room, day, section)
                    Box(
                        modifier = Modifier
                            .padding(1.dp)
                            .size(sectionCellSize)
                            .height(28.dp)
                            .background(
                                color = if (occupancy == null) freeColor else occupiedColor,
                                shape = MaterialTheme.shapes.extraSmall
                            )
                            .border(0.5.dp, borderColor, MaterialTheme.shapes.extraSmall),
                        contentAlignment = Alignment.Center
                    ) {
                        if (occupancy != null) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(occupancyColor(occupancy.type), AppShapes.Pill)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 窄屏卡片：每间教室 12 个小节铺满一行，不需要横向滚动 */
@Composable
private fun MatrixCards(
    rooms: List<RoomSummary>,
    day: Int,
    occupiedColor: Color,
    freeColor: Color
) {
    Column {
        rooms.forEachIndexed { index, item ->
            Spacer(modifier = Modifier.height(if (index == 0) 4.dp else 12.dp))
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.room.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = buildString {
                            append(item.room.roomType.ifBlank { "类型未知" })
                            if (item.room.seats > 0) append(" · ${item.room.seats}座")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    (1..ClassroomScheduleLogic.SECTION_COUNT).forEach { section ->
                        val occupancy = occupancyAt(item.room, day, section)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(18.dp)
                                .background(
                                    color = if (occupancy == null) freeColor else occupiedColor,
                                    shape = MaterialTheme.shapes.extraSmall
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (occupancy != null) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .background(occupancyColor(occupancy.type), AppShapes.Pill)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("第1节", "第6节", "第12节").forEach { label ->
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** 某间教室在某天某小节是否被占用 */
private fun occupancyAt(
    room: ClassroomRoom,
    day: Int,
    section: Int
): ClassroomOccupancy? =
    room.occupancy.firstOrNull { it.day == day && section >= it.start && section < it.start + it.span }

@Composable
private fun occupancyColor(type: String): Color = when (type) {
    "course" -> MaterialTheme.colorScheme.error
    "exam" -> MaterialTheme.colorScheme.tertiary
    "other" -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/* ------------------------------------------------------------------ *
 * 空闲时段行
 * ------------------------------------------------------------------ */

@Composable
private fun RoomFreeRow(item: RoomSummary) {
    val hasFreeSlot = item.labels.isNotEmpty()
    val containerColor = if (hasFreeSlot) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val titleColor = if (hasFreeSlot) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val metaColor = if (hasFreeSlot) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = AppShapes.InnerCard,
        color = containerColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.room.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(item.room.roomType.ifBlank { "类型未知" })
                        if (item.room.seats > 0) append(" · ${item.room.seats} 座")
                        if (item.occupiedCount > 0) append(" · 已排 ${item.occupiedCount} 节")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = metaColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (item.labels.isEmpty()) {
                    Text(
                        text = "已排满",
                        style = MaterialTheme.typography.labelMedium,
                        color = metaColor
                    )
                } else {
                    item.labels.take(2).forEach { label ->
                        FreeSlotChip(label)
                    }
                    if (item.labels.size > 2) {
                        Text(
                            text = "+${item.labels.size - 2}",
                            style = MaterialTheme.typography.labelMedium,
                            color = metaColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FreeSlotChip(label: String) {
    Surface(
        shape = AppShapes.Pill,
        color = MaterialTheme.colorScheme.surface
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun BadgePill(text: String) {
    Surface(
        shape = AppShapes.Pill,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/* ------------------------------------------------------------------ *
 * 通用卡片
 * ------------------------------------------------------------------ */

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            content()
        }
    }
}



