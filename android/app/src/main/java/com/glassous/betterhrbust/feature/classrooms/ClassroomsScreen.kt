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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.model.ClassroomDaySchedule
import com.glassous.betterhrbust.core.model.ClassroomOccupancy
import com.glassous.betterhrbust.core.model.ClassroomRoom
import com.glassous.betterhrbust.core.model.NamedOption
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.feature.auth.QuickLoginDialog
import com.glassous.betterhrbust.core.parser.ClassroomScheduleLogic
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.glescompose.layout.LocalBottomContentInset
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

private val WEEKDAY_TEXTS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private const val ROOM_COLUMN_WIDTH = 108

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClassroomsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val english = isEnglish()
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
    var freeVisibleLimit by remember { mutableIntStateOf(30) }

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
            if (currentAfterNetwork(ticket)) setError(e.message ?: if (english) "Query failed. Check your network and retry." else "查询失败，请检查网络后重试", retry)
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

    // Scope and date-header verification belong to the query/repository. The
    // display consumes only actual cached day rows, rather than assuming all
    // rooms occur on every day of a downloaded week.
    val returnedSchedules = daySchedules.toMap()
    val selectedSchedule = returnedSchedules[selectedDay]
    val completeWeek = weekLoaded && ClassroomAvailability.WeekDays.all(returnedSchedules::containsKey)
    val dayRooms = remember(selectedSchedule,selectedDay) {
        ClassroomAvailability.summarize(
            selectedSchedule?.let { mapOf(selectedDay to it) }.orEmpty(),setOf(selectedDay),selectedDay)
    }
    val summaryRooms = remember(returnedSchedules,completeWeek,selectedDay,dayRooms) {
        if (completeWeek) ClassroomAvailability.summarize(returnedSchedules,ClassroomAvailability.WeekDays,
            selectedDay) else dayRooms
    }
    val filteredRooms = remember(summaryRooms,searchQuery,onlyFree,minSpan) {
        ClassroomAvailability.filter(summaryRooms,searchQuery,minSpan,onlyFree)
    }
    val allDayFree = dayRooms.count { it.complete && it.occupiedCount == 0 }
    val studyable = dayRooms.count { item -> item.allRanges.any { it.span >= minSpan } }
    val uncertainDayRooms = dayRooms.count { !it.complete }
    val incompleteWeekRooms = if (completeWeek) summaryRooms.count { !it.complete } else 0
    LaunchedEffect(selectedArea,selectedBuilding,selectedWeek,selectedDay) {
        visibleLimit = 40; freeVisibleLimit = 30
    }
    LaunchedEffect(searchQuery,onlyFree,minSpan) { freeVisibleLimit = 30 }

    val dayLabel = AppLocale.weekdayShort(selectedDay, english)
    val buildingName = buildings.firstOrNull { it.id == selectedBuilding }?.name
        ?: selectedSchedule?.buildingName.orEmpty()
    val isDefaultBuilding = prefs?.let {
        it.classroomDefaultAreaId == selectedArea && it.classroomDefaultBuildingId == selectedBuilding
    } == true

    // ---------------- 页面 ----------------

    val listState = rememberLazyListState()
    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = L("自习空教室", "Available Classrooms"), onBack = onBack) }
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
                    weekLoaded = completeWeek,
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
                Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),
                        verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        if (buildingName.isNotBlank()) BadgePill(buildingName)
                        if (selectedWeek > 0) BadgePill(AppLocale.weekLabel(selectedWeek, english))
                        if (dayLabel.isNotBlank()) BadgePill("$dayLabel${selectedSchedule?.date?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()}")
                    }
                    if (selectedSchedule != null && dayRooms.isNotEmpty()) {
                        Text(L("当日共 ${dayRooms.size} 间 · 整日未占用 $allDayFree 间 · 连续≥${minSpan}节 $studyable 间", "${dayRooms.size} rooms · $allDayFree free all day · $studyable with ≥$minSpan consecutive"),
                            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        if (uncertainDayRooms > 0) Text(L("其中 $uncertainDayRooms 间占用信息待确认", "$uncertainDayRooms rooms have unconfirmed status"),
                            style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.error)
                    }
                    if (completeWeek) {
                        Text(L("整周已加载 · 共 ${summaryRooms.size} 间教室", "Full week loaded · ${summaryRooms.size} rooms"),
                            style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                        if (incompleteWeekRooms > 0) Text(L("$incompleteWeekRooms 间并非每天都返回完整记录，只统计已知日期。", "$incompleteWeekRooms rooms lack full daily data; showing known days only."),
                            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                SectionCard(title = L("${dayLabel.ifBlank { "当日" }}教室占用", "${dayLabel.ifBlank { "Daily" }} Occupancy")) {
                    when {
                        (isLoadingSchedule || isLoadingOptions || isWeekLoading) && selectedSchedule == null -> LoadingView(
                            message = L("正在读取教务排课…", "Loading room schedule…"),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                        )
                        selectedSchedule == null -> ClassroomEmptyState(
                            title = if (error.isNotBlank()) L("未取得当日数据", "No data for this day") else L("尚未查询", "Not queried yet"),
                            description = if (error.isNotBlank()) L("请先重试上方查询", "Retry the query above") else L("选择教学区、教学楼和日期", "Select area, building, and date")
                        )
                        dayRooms.isEmpty() -> ClassroomEmptyState(
                            title = L("暂无教室数据", "No classrooms found"),
                            description = L("该教学楼在所选日期没有返回教室", "No rooms returned for this building and date")
                        )
                        else -> ClassroomMatrix(
                            rooms = dayRooms.take(visibleLimit),
                            day = selectedDay,
                            showMoreCount = (dayRooms.size - visibleLimit).coerceAtLeast(0),
                            onShowMore = { visibleLimit = ClassroomAvailability.nextLimit(visibleLimit,dayRooms.size,40) }
                        )
                    }
                }
            }

            item {
                SectionCard(title = L("空闲时段", "Available Slots")) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(L("筛选教室（如 0303）", "Filter room (e.g. 0303)")) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .registerInputField(),
                            shape = AppTextFieldShape
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(1, 2, 3)) { span ->
                                FilterChip(
                                    selected = minSpan == span, onClick = { minSpan = span },
                                    label = { Text(L("连续≥${span}节", "≥${span} periods")) },
                                    shape = AppShapes.Pill
                                )
                            }
                            item {
                                FilterChip(
                                    selected = onlyFree, onClick = { onlyFree = !onlyFree },
                                    label = { Text(L("只看满足条件", "Matching only")) },
                                    shape = AppShapes.Pill
                                )
                            }
                        }

                        when {
                            !completeWeek && selectedSchedule == null -> ClassroomEmptyState(
                                title = if (isLoadingOptions || isLoadingSchedule || isWeekLoading) L("等待当日数据", "Waiting for data") else L("尚无可查询结果", "No results yet"),
                                description = L("取得教务记录后，再计算有空档的教室", "Available rooms are calculated once schedule data loads"))
                            summaryRooms.isEmpty() -> ClassroomEmptyState(
                                title=L("没有返回教室", "No rooms returned"),description=L("请选择另一栋教学楼或日期", "Try another building or date"))
                            filteredRooms.isEmpty() -> ClassroomEmptyState(
                                title=L("没有匹配的教室", "No matching rooms"),description=L("换个关键字或放宽连续节次", "Try another keyword or fewer periods"))
                            else -> {
                                Text(L("显示 ${minOf(freeVisibleLimit,filteredRooms.size)} / ${filteredRooms.size} 间", "Showing ${minOf(freeVisibleLimit,filteredRooms.size)} / ${filteredRooms.size} rooms"),
                                    style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                filteredRooms.take(freeVisibleLimit).forEach { item ->
                                    key(item.key) { RoomFreeRow(item,minSpan) }
                                }
                                val remaining=(filteredRooms.size-freeVisibleLimit).coerceAtLeast(0)
                                if (remaining>0) {
                                    TextButton(onClick={ freeVisibleLimit=ClassroomAvailability.nextLimit(freeVisibleLimit,filteredRooms.size) },
                                        modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                                        Text(L("再显示 ${minOf(remaining,30)} 间 · 还剩 $remaining 间", "Show ${minOf(remaining,30)} more · $remaining left"))
                                    }
                                }
                            }
                        }

                        Text(
                            text = if (completeWeek) {
                                L("仅统计每间教室实际返回的日期，未返回的日期不推定为空闲。", "Only days with returned data are counted; missing days are not assumed free.")
                            } else if (selectedSchedule != null) {
                                L("空闲时段来自 $dayLabel 的教务记录。加载整周后可按已知日期规划。", "Slots reflect $dayLabel's schedule. Load the full week to plan across days.")
                            } else L("当前尚无有效的教务占用记录。", "No valid occupancy records yet."),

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
                subtitle = L("登录状态已失效，登录后继续查询空教室", "Session expired. Sign in to check available classrooms"),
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

@OptIn(ExperimentalLayoutApi::class)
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
    val english = isEnglish()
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
                label = L("教学区", "Area"),
                items = areas.map { it.id to it.name },
                selected = selectedArea,
                onSelected = onAreaSelected
            )
            FilterChipRow(
                label = L("教学楼", "Building"),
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
                            contentDescription = if (isDefaultBuilding) L("取消默认教学楼", "Remove default building") else L("设为默认教学楼", "Set as default building"),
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
                label = L("教学周", "Week"),
                items = weeks.map { it.toString() to AppLocale.weekLabel(it, english) },
                selected = selectedWeek.takeIf { it > 0 }?.toString().orEmpty(),
                onSelected = { onWeekSelected(it.toIntOrNull() ?: 1) }
            )
            FilterChipRow(
                label = L("星期", "Day"),
                items = days.map { it.toString() to AppLocale.weekdayShort(it, english) },
                selected = selectedDay.toString(),
                onSelected = { onDaySelected(it.toIntOrNull() ?: 1) }
            )

            FlowRow(modifier=Modifier.fillMaxWidth(),
                horizontalArrangement=Arrangement.spacedBy(8.dp),
                verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Button(
                    onClick = onQuery,
                    enabled = selectedBuilding.isNotBlank() && !isLoading,
                    shape = AppShapes.Pill,
                    modifier = Modifier.heightIn(min=48.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(L("查询", "Search"), style = MaterialTheme.typography.labelLarge)
                }
                TextButton(onClick = onToday, enabled = !isLoading, modifier=Modifier.heightIn(min=48.dp)) {
                    Text(L("今天", "Today"), style = MaterialTheme.typography.labelLarge)
                }
                TextButton(onClick = onLoadWeek, enabled = !isWeekLoading && !weekLoaded && selectedBuilding.isNotBlank(), modifier=Modifier.heightIn(min=48.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = when {
                            weekLoaded -> L("整周已加载", "Week Loaded")
                            isWeekLoading -> L("加载中 $weekProgress/7", "Loading $weekProgress/7")
                            else -> L("加载整周", "Load Week")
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
        val rowState=rememberLazyListState()
        LaunchedEffect(selected,items) {
            val i=items.indexOfFirst { it.first==selected }
            val layout=rowState.layoutInfo
            val item=layout.visibleItemsInfo.firstOrNull{it.index==i}
            if(i>=0 && (item==null || item.offset<layout.viewportStartOffset ||
                    item.offset+item.size>layout.viewportEndOffset)) rowState.scrollToItem(i)
        }
        LazyRow(
            state=rowState,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(items, key = { it.first }) { (value, name) ->
                FilterChip(
                    selected = value == selected,
                    onClick = { onSelected(value) },
                    label = { Text(name, style = MaterialTheme.typography.labelMedium) },
                    shape = AppShapes.Pill,
                    modifier = Modifier.heightIn(min = 48.dp),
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

@OptIn(ExperimentalLayoutApi::class)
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
        FlowRow(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            LegendItem(L("未占用", "Free"),freeColor)
            LegendItem(L("课程", "Class"),occupancyColor("course"))
            LegendItem(L("考试", "Exam"),occupancyColor("exam"))
            LegendItem(L("其它占用", "Other"),occupancyColor("other"))
            LegendItem(L("待确认", "TBD"),MaterialTheme.colorScheme.outlineVariant)
        }

        // 宽屏（平板 / 横屏）走矩阵，窄屏改为每间教室一张卡片，二者共用同一份占用数据
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth >= 600.dp && LocalDensity.current.fontScale < 1.3f) {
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
                        L("再显示 ${minOf(40, showMoreCount)} 间（共 ${rooms.size + showMoreCount} 间）", "Show ${minOf(40, showMoreCount)} more (${rooms.size + showMoreCount} total)"),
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
                    text = L("教室", "Room"),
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
            Row(Modifier.semantics(mergeDescendants=true) { contentDescription = roomDayDescription(item,day) },
                verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier
                        .width(ROOM_COLUMN_WIDTH.dp)
                        .padding(end = 6.dp, top = 3.dp, bottom = 3.dp)
                ) {
                    Text(
                        text = item.room.name,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = buildString {
                            append(item.room.roomType.ifBlank { "类型未知" })
                            if (item.room.seats > 0) append(" · ${item.room.seats}座")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                (1..ClassroomScheduleLogic.SECTION_COUNT).forEach { section ->
                    val occupancy = occupancyAt(item.room, day, section)
                    Box(
                        modifier = Modifier
                            .width(sectionCellSize)
                            .height(28.dp)
                            .padding(1.dp)
                            .background(
                                color = if (day !in item.knownDays) MaterialTheme.colorScheme.outlineVariant
                                    else if (occupancy == null) freeColor else occupiedColor,
                                shape = MaterialTheme.shapes.extraSmall
                            )
                            .border(0.5.dp, borderColor, MaterialTheme.shapes.extraSmall),
                        contentAlignment = Alignment.Center
                    ) {
                        if (day !in item.knownDays) {
                            Text("?",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        } else if (occupancy != null) {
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
            Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants=true) {
                contentDescription = roomDayDescription(item,day)
            }) {
                Text(item.room.name,style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.SemiBold)
                Text(buildString {
                    append(item.room.roomType.ifBlank { "类型未知" })
                    if (item.room.seats>0) append(" · ${item.room.seats}座")
                    if(day !in item.knownDays) append(" · 当日记录待确认")
                },style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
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
                                    color = if (day !in item.knownDays) MaterialTheme.colorScheme.outlineVariant
                                    else if (occupancy == null) freeColor else occupiedColor,
                                    shape = MaterialTheme.shapes.extraSmall
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (day !in item.knownDays) {
                                Box(Modifier.size(6.dp).border(1.dp,MaterialTheme.colorScheme.onSurfaceVariant,AppShapes.Pill))
                            } else if (occupancy != null) {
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
                    listOf(L("第1节", "P1"), L("第6节", "P6"), L("第12节", "P12")).forEach { label ->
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

private fun roomDayDescription(item: RoomSummary,day: Int): String {
    val weekday=WEEKDAY_TEXTS.getOrNull(day-1).orEmpty()
    if(day !in item.knownDays) return "${item.room.name}，$weekday，占用信息待确认"
    val ranges=item.allRanges.filter{it.day==day}
    val detail=if(ranges.isEmpty()) "所有已查节次均占用" else
        ranges.joinToString("，") { range -> if(range.start==range.end) "第${range.start}节空闲"
            else "第${range.start}至${range.end}节空闲" }
    return "${item.room.name}，$weekday，$detail"
}

@Composable
private fun LegendItem(label: String,color: Color) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(10.dp).background(color,AppShapes.Pill)
            .border(.5.dp,MaterialTheme.colorScheme.outlineVariant,AppShapes.Pill))
        Text(label,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomFreeRow(item: RoomSummary,threshold: Int) {
    val matching=item.status==RoomAvailabilityStatus.MATCHING
    val colors=MaterialTheme.colorScheme
    val container=if(matching) colors.secondaryContainer else colors.surfaceContainerHigh
    val title=if(matching) colors.onSecondaryContainer else colors.onSurface
    val meta=if(matching) colors.onSecondaryContainer else colors.onSurfaceVariant
    val labels=item.labels
    var expanded by remember(item.key,labels){mutableStateOf(false)}
    Surface(shape=AppShapes.InnerCard,color=container,contentColor=title,modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp),
            verticalArrangement=Arrangement.spacedBy(5.dp)) {
            val metadata = buildList {
                add(item.room.roomType.ifBlank { L("类型未知", "Unknown type") })
                if (item.room.seats > 0) add(L("${item.room.seats} 座", "${item.room.seats} seats"))
                if (item.expectedDays.size > 1 && !item.complete) {
                    add(L("已知 ${item.knownDays.size}/${item.expectedDays.size} 天",
                        "${item.knownDays.size}/${item.expectedDays.size} days confirmed"))
                }
                if (item.occupiedCount > 0) add(L("已知占用 ${item.occupiedCount} 节", "${item.occupiedCount} occupied periods"))
            }.joinToString(" · ")
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(item.room.name, style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold, color = title)
                    Text(metadata, style = MaterialTheme.typography.labelMedium, color = meta)
                }
                if (labels.isEmpty()) {
                    Text(ClassroomAvailability.statusLabel(item.status, threshold),
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.labelMedium, color = meta)
                } else {
                    FlowRow(
                        modifier = Modifier.weight(1f, fill = false),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        labels.take(2).forEach { FreeSlotChip(it) }
                    }
                }
            }
            if (labels.size > 2) {
                if (expanded) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        labels.drop(2).forEach { FreeSlotChip(it) }
                    }
                }
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (expanded) L("收起其余空档", "Hide extra slots")
                        else L("展开其余 ${labels.size - 2} 个空档", "Show ${labels.size - 2} more slots"), color = title)
                }
            }
        }
    }
}

@Composable
private fun FreeSlotChip(label: String) {
    Surface(shape=AppShapes.Pill,color=MaterialTheme.colorScheme.surface,contentColor=MaterialTheme.colorScheme.onSurface) {
        Text(label,style=MaterialTheme.typography.labelMedium,modifier=Modifier.padding(horizontal=8.dp,vertical=5.dp))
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

/** Natural height keeps the explanatory text visible on a narrow screen or with large text. */
@Composable
private fun ClassroomEmptyState(title: String, description: String) {
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = 112.dp).padding(vertical = 18.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(description, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}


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



