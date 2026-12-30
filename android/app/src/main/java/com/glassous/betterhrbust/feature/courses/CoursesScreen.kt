package com.glassous.betterhrbust.feature.courses

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.model.ScoreResult
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.betterhrbust.core.ui.components.AppPullToRefreshBox
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.MetricPill
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.GpaCalculator
import com.glassous.betterhrbust.core.util.MyCourseCatalog
import com.glassous.betterhrbust.core.util.MyCourseFilter
import com.glassous.betterhrbust.core.util.MyCourseItem
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.data.sync.AcademicSyncManager
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.pageTopBarTopPadding

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CoursesScreen(onBack:()->Unit,onOpenResources:()->Unit={},modifier:Modifier=Modifier) {
    val app=remember{BetterHrbustApp.instance}
    val academicRepo=remember{app.academicRepository}
    val prefsManager=remember{app.preferencesManager}
    val syncManager=remember{app.syncManager}
    val prefs by prefsManager.preferencesFlow.collectAsState(initial=prefsManager.latest)
    val account=prefs?.studentId
    val loginAt=prefs?.lastLoginAt
    val semester=prefs?.currentSemesterId
    var materialCourse by remember(prefs?.username,prefs?.studentId) { mutableStateOf<MyCourseItem?>(null) }
    val isSyncing by syncManager.isSyncing.collectAsState()
    var currentCourses by remember(account,loginAt,semester){mutableStateOf<List<CurrentCourseItem>>(emptyList())}
    var currentLoaded by remember(account,loginAt,semester){mutableStateOf(false)}
    var scoreResult by remember(account,loginAt){mutableStateOf<ScoreResult?>(null)}
    var currentError by remember(account,loginAt,semester){mutableStateOf("")}
    var historyError by remember(account,loginAt){mutableStateOf("")}
    var reload by remember(account,loginAt,semester){mutableIntStateOf(0)}
    val syncReport by syncManager.report.collectAsState()
    val report=syncReport?.takeIf{it.loginAt==loginAt}
    val currentFailure=currentError.ifEmpty {
        if(currentLoaded) report?.failures?.get(AcademicSyncManager.Item.COURSES)?.reason.orEmpty() else ""
    }
    val historyFailure=historyError.ifEmpty {
        if(scoreResult!=null) report?.failures?.get(AcademicSyncManager.Item.SCORES)?.reason.orEmpty() else ""
    }
    val refreshing=isSyncing
    val availability=CourseCatalogAvailability(!account.isNullOrBlank(),currentLoaded,scoreResult!=null,
        currentFailure,historyFailure,refreshing)

    var searchQuery by rememberSaveable(account,loginAt,semester){mutableStateOf("")}
    var selectedFilter by rememberSaveable(account,loginAt,semester){mutableStateOf(MyCourseFilter.ALL)}
    var selectedKey by rememberSaveable(account,loginAt,semester){mutableStateOf<String?>(null)}
    val listState=key(account,loginAt,semester){rememberLazyListState()}

    // Cache jobs have the same identity as their data. A stale callback from a
    // previous account or previous semester cannot overwrite the current UI.
    LaunchedEffect(account,loginAt,semester,prefs?.lastFullSyncDate,reload) {
        val id=account.orEmpty()
        if(id.isEmpty())return@LaunchedEffect
        try {
            academicRepo.getCurrentCourses(id,cacheOnly=true).collect{res->
                when(res) {
                    is Resource.Success -> {
                        currentCourses=res.data
                        currentLoaded=true
                        currentError=""
                    }
                    is Resource.Error -> currentError=res.message
                    else -> Unit
                }
            }
        } catch (_:AccountSwitchedException) { }
    }
    LaunchedEffect(account,loginAt,prefs?.lastFullSyncDate,reload) {
        val id=account.orEmpty()
        if(id.isEmpty())return@LaunchedEffect
        try {
            academicRepo.getScores(id,cacheOnly=true).collect{res->
                when(res) {
                    is Resource.Success -> {scoreResult=res.data;historyError=""}
                    is Resource.Error -> historyError=res.message
                    else -> Unit
                }
            }
        } catch (_:AccountSwitchedException) { }
    }
    var wasSyncing by remember(account,loginAt,semester){mutableStateOf(false)}
    LaunchedEffect(isSyncing,account,loginAt,semester){
        if(wasSyncing&&!isSyncing&&!account.isNullOrBlank())reload++
        wasSyncing=isSyncing
    }

    fun refreshAll() {
        if(refreshing)return
        val snapshot=prefs ?: return
        if(snapshot.studentId.isBlank())return
        // Retry the actual catalogue sources under the captured login,
        // including release/expiry handling. Never let a delayed UI coroutine
        // repair a subsequent account's session state.
        val affected=buildSet {
            if(!currentLoaded||currentFailure.isNotBlank())add(AcademicSyncManager.Item.COURSES)
            if(scoreResult==null||historyFailure.isNotBlank())add(AcademicSyncManager.Item.SCORES)
        }
        syncManager.startAfterLogin(snapshot,affected.ifEmpty{
            setOf(AcademicSyncManager.Item.COURSES,AcademicSyncManager.Item.SCORES)
        })
    }

    val allCourses=remember(currentCourses,scoreResult){
        MyCourseCatalog.build(currentCourses,scoreResult?.scores.orEmpty())
    }
    val filteredCourses=remember(allCourses,searchQuery,selectedFilter){
        MyCourseCatalog.filter(allCourses,searchQuery,selectedFilter)
    }
    val selected=allCourses.find{MyCourseCatalog.key(it)==selectedKey}
    LaunchedEffect(currentLoaded,scoreResult,allCourses) {
        if(currentLoaded&&scoreResult!=null&&selected==null)selectedKey=null
    }
    if(allCourses.isNotEmpty()){
        LaunchedEffect(searchQuery,selectedFilter){listState.scrollToItem(0)}
    }
    fun clearFilters(){searchQuery="";selectedFilter=MyCourseFilter.ALL}

    materialCourse?.let { course ->
        CourseMaterialsSheet(
            course,
            allCourses.any { it.name == course.name && it.id != course.id },
            onDismiss = { materialCourse = null },
            onDirectory = { materialCourse = null; onOpenResources() }
        )
    }
    val english=isEnglish()
    PageBackdropBox(modifier=modifier.fillMaxSize(),
        topBar={FixedPageTopBar(title=L("我的课程名录", "My Courses"),onBack=onBack)}) {
        AppPullToRefreshBox(isRefreshing=refreshing,onRefresh={refreshAll()},
            clipIndicatorAtTopPadding=false,modifier=Modifier.fillMaxSize()) {
            LazyColumn(
                state=listState,modifier=Modifier.fillMaxSize().padding(horizontal=16.dp),
                verticalArrangement=Arrangement.spacedBy(10.dp),
                contentPadding=PaddingValues(top=pageTopBarTopPadding(),bottom=LocalBottomContentInset.current+24.dp)
            ) {
                if(allCourses.isNotEmpty()&&availability.partial) {
                    item {
                        CourseStatusCard(
                            title=L("课程名录尚未同步完整", "Course list not fully synced"),
                            messages=availability.notices()+listOf(currentFailure,historyFailure)
                                .filter{it.isNotBlank()&&!it.startsWith("本地暂无")}.distinct(),
                            busy=refreshing,
                            action=if(!refreshing && (currentFailure.isNotBlank()||historyFailure.isNotBlank())) L("重试同步", "Retry Sync") else null,
                            onAction={refreshAll()}
                        )
                    }
                }
                if(allCourses.isEmpty()) {
                    item {
                        val title=availability.emptyTitle(MyCourseFilter.ALL,false,false)
                        CourseStatusCard(
                            title=title,
                            messages=listOf(currentFailure,historyFailure).filter{it.isNotBlank()}.distinct(),
                            busy=refreshing||availability.reading,
                            action=if(!refreshing&&!account.isNullOrBlank()&&(currentFailure.isNotBlank()||historyFailure.isNotBlank())) L("同步课程", "Sync Courses") else null,
                            onAction={refreshAll()}
                        )
                    }
                } else {
                    item {
                        Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value=searchQuery,onValueChange={searchQuery=it},
                                placeholder={Text(L("搜索课程 / 教师 / 地点", "Search course / teacher / room"))},
                                leadingIcon={Icon(Icons.Default.Search,contentDescription=L("搜索课程名、教师、地点或课号", "Search course, teacher, room, or code"))},
                                trailingIcon={if(searchQuery.isNotEmpty())IconButton(onClick={searchQuery=""}){
                                    Icon(Icons.Default.Close,contentDescription=L("清除搜索", "Clear search"))
                                }},singleLine=true,modifier=Modifier.fillMaxWidth().registerInputField(),shape=AppTextFieldShape)
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(MyCourseFilter.entries, key = { it.name }) { filter ->
                                    val count=allCourses.count{MyCourseCatalog.matchesCategory(it,filter)}
                                    val fLabel = if (english) when (filter) {
                                        MyCourseFilter.ALL -> "All"
                                        MyCourseFilter.CURRENT -> "Current"
                                        MyCourseFilter.REQUIRED -> "Required"
                                        MyCourseFilter.ELECTIVE -> "Elective"
                                    } else filter.label
                                    FilterChip(selected=selectedFilter==filter,onClick={selectedFilter=filter},
                                        label={Text("$fLabel ${availability.countLabel(count,filter)}")},
                                        shape=AppShapes.Pill)
                                }
                            }
                            Text(
                                if(searchQuery.isNotBlank()||selectedFilter!=MyCourseFilter.ALL) L("找到 ${filteredCourses.size} 门课程", "${filteredCourses.size} courses found")
                                else if(availability.partial) L("本机 ${allCourses.size} 门课程", "${allCourses.size} cached courses") else L("${allCourses.size} 门课程", "${allCourses.size} courses"),
                                style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if(filteredCourses.isEmpty()) {
                        item {
                            val notLoaded=selectedFilter==MyCourseFilter.CURRENT&&!currentLoaded
                            CourseStatusCard(
                                title=availability.emptyTitle(selectedFilter,true,searchQuery.isNotBlank()),
                                messages=if(notLoaded)listOf(currentFailure).filter{it.isNotBlank()}else emptyList(),
                                busy=notLoaded&&(refreshing||currentFailure.isBlank()),
                                action=if(notLoaded&&!refreshing&&currentFailure.isNotBlank()) L("同步本学期", "Sync Term")
                                    else if(!notLoaded) L("清除筛选", "Clear Filters") else null,
                                onAction={if(notLoaded)refreshAll()else clearFilters()}
                            )
                        }
                    } else items(filteredCourses,key={MyCourseCatalog.key(it)}) { course ->
                        MyCourseCard(course){selectedKey=MyCourseCatalog.key(course)}
                    }
                }
            }
        }
    }
    if(selected!=null) {
        FloatingBottomSheet(onDismissRequest={selectedKey=null},containerColor=MaterialTheme.colorScheme.surfaceContainerLowest) {
            CourseDetails(
                selected,
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal=20.dp).padding(top=handleTopInset,bottom=20.dp),
                onMaterials = { materialCourse = selected }
            )
        }
    }
}

@Composable
private fun CourseStatusCard(title:String,messages:List<String>,busy:Boolean,action:String?,onAction:()->Unit) {
    TonalSurfaceCard(modifier=Modifier.fillMaxWidth(),contentPadding=PaddingValues(14.dp)) {
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                if(busy)CircularProgressIndicator(modifier=Modifier.size(18.dp),strokeWidth=2.dp)
                Text(title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
            }
            messages.forEach{Text(it,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
            if(action!=null&&!busy)TextButton(onClick=onAction){Text(action)}
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MyCourseCard(course:MyCourseItem,onClick:()->Unit) {
    val english=isEnglish()
    val colors=MaterialTheme.colorScheme
    TonalSurfaceCard(modifier=Modifier.fillMaxWidth(),contentPadding=PaddingValues(14.dp),onClick=onClick) {
        Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.Top){
                Text(MyCourseCatalog.displayName(course),modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,
                    fontWeight=FontWeight.SemiBold)
                if(!course.isCurrent&&course.latestScore.isNotBlank())Text(AppLocale.localizedScoreText(course.latestScore, english),style=MaterialTheme.typography.titleLarge,
                    fontWeight=FontWeight.SemiBold,color=if(course.pending)colors.onSurfaceVariant
                        else if(course.passed==false)colors.error else colors.primary,modifier=Modifier.widthIn(max=104.dp))
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                val status=CourseCatalogPresentation.status(course)
                if(course.isCurrent||course.pending||course.passed!=null)MetricPill(status,
                    if(!course.isCurrent&&!course.pending&&course.passed==false)colors.errorContainer else colors.secondaryContainer,
                    if(!course.isCurrent&&!course.pending&&course.passed==false)colors.onErrorContainer else colors.onSecondaryContainer)
                if(course.property.isNotBlank())Text(AppLocale.localizedCourseProperty(course.property, english),style=MaterialTheme.typography.bodySmall,
                    color=colors.onSurfaceVariant,modifier=Modifier.align(Alignment.CenterVertically))
                if(course.id.isNotBlank())Text(course.id,style=MaterialTheme.typography.bodySmall,
                    color=colors.onSurfaceVariant,modifier=Modifier.align(Alignment.CenterVertically))
            }
            val meta=listOfNotNull(course.semester.takeIf{it.isNotBlank()},CourseCatalogPresentation.groupCredit(course),
                if(course.hours>0) (if(course.isCurrent) L("历史参考 ", "Ref ") else "")+L("${course.hours} 学时", "${course.hours} hrs") else null)
            if(meta.isNotEmpty())Text(meta.joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
            if(course.isCurrent) {
                if(course.teacher.isNotBlank())Text(course.teacher,style=MaterialTheme.typography.bodyMedium,
                    color=colors.onSurface,maxLines=2,overflow=TextOverflow.Ellipsis)
                if(course.timeAndPlace.isNotBlank())Text(course.timeAndPlace,style=MaterialTheme.typography.bodySmall,
                    color=colors.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
            } else if(course.group.isNotBlank()) {
                Text(course.group,style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically){
                val details=listOfNotNull(course.offerings.size.takeIf{it>0}?.let{L("${it} 条排课", "${it} sessions")},
                    course.attempts.size.takeIf{it>0}?.let{L("${it} 条成绩记录", "${it} grades")})
                Text(details.joinToString(" · "),modifier=Modifier.weight(1f),
                    style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
                Text(L("详情", "Details"),style=MaterialTheme.typography.labelLarge,color=colors.primary)
                Icon(Icons.AutoMirrored.Filled.ArrowForward,contentDescription=null,modifier=Modifier.size(14.dp),tint=colors.primary)
            }
        }
    }
}

@Composable
internal fun CourseDetails(course:MyCourseItem,modifier:Modifier=Modifier,onMaterials:(()->Unit)?=null) {
    val english=isEnglish()
    val colors=MaterialTheme.colorScheme
    Column(modifier,verticalArrangement=Arrangement.spacedBy(12.dp)){
        Text(MyCourseCatalog.displayName(course),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
        val meta=listOfNotNull(course.id.takeIf{it.isNotBlank()},CourseCatalogPresentation.groupCredit(course),
            course.group.takeIf{it.isNotEmpty()}?.let{if(course.isCurrent) L("历史课组 $it", "Group $it") else it})
        if(meta.isNotEmpty())Text(meta.joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
        if(!course.isCurrent&&course.latestScore.isNotBlank()) {
            Text((if(course.attempts.size>1) L("汇总成绩：", "Merged grade: ") else L("总评：", "Final grade: "))+AppLocale.localizedScoreText(course.latestScore, english),
                style=MaterialTheme.typography.bodyMedium,color=colors.onSurfaceVariant)
        }
        if(onMaterials!=null) {
            TextButton(onClick=onMaterials) { Text(L("课程资料", "Course Materials")) }
        }
        if(course.offerings.isNotEmpty()){
            Text(L("本学期排课（${course.offerings.size}）", "Current Sessions (${course.offerings.size})"),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
            course.offerings.forEach{row->OfferingDetails(row,MyCourseCatalog.displayName(course))}
        }
        if(course.attempts.isNotEmpty()){
            Text(L("历史成绩（${course.attempts.size}）", "Grade History (${course.attempts.size})"),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
            course.attempts.forEach{attempt->HistoricalAttemptDetails(attempt,MyCourseCatalog.displayName(course))}
        }
    }
}

@Composable
private fun OfferingDetails(row:CurrentCourseItem,catalogName:String) {
    val english=isEnglish()
    TonalSurfaceCard(contentPadding=PaddingValues(14.dp)){
        Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(if(row.courseSeq.isNotBlank()) L("课序 ${row.courseSeq}", "Section ${row.courseSeq}") else L("课程序号待核对", "Section TBD"),
                fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.titleMedium)
            if(row.courseName.isNotBlank()&&row.courseName!=catalogName)CourseInfo(L("课程名称", "Course Name"),row.courseName)
            CourseInfo(L("任课教师", "Instructor"),row.teacher.ifBlank{L("待公布", "TBD")})
            CourseInfo(L("时间与地点", "Time & Room"),row.timeAndPlace.ifBlank{L("待公布", "TBD")})
            CourseInfo(L("课程性质", "Course Type"),AppLocale.localizedCourseProperty(row.property.ifBlank{L("待核对", "TBD")}, english))
            CourseInfo(L("学分", "Credits"),if(row.credit>0)CourseCatalogPresentation.formatCredit(row.credit)else L("待核对", "TBD"))
            CourseInfo(L("考试方式", "Assessment"),row.examWay)
            CourseInfo(L("考试性质", "Exam Type"),row.examType)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoricalAttemptDetails(attempt:ScoreItem,catalogName:String) {
    val english=isEnglish()
    val colors=MaterialTheme.colorScheme
    TonalSurfaceCard(contentPadding=PaddingValues(14.dp)){
        Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text(GpaCalculator.semesterLabel(attempt.year,attempt.term).ifBlank{L("学期待核对", "Term TBD")},
                    style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold,
                    modifier=Modifier.align(Alignment.CenterVertically))
                Text(AppLocale.localizedScoreText(attempt.score.ifBlank{"—"}, english),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold,
                    color=if(attempt.pending)colors.onSurfaceVariant else if(!attempt.passed)colors.error else colors.primary)
                MetricPill(if(attempt.pending) L("待确定", "Pending") else if(attempt.passed) L("已通过", "Passed") else L("未通过", "Failed"),
                    if(!attempt.pending&&!attempt.passed)colors.errorContainer else colors.secondaryContainer,
                    if(!attempt.pending&&!attempt.passed)colors.onErrorContainer else colors.onSecondaryContainer,
                    modifier=Modifier.align(Alignment.CenterVertically))
            }
            if(attempt.courseName.isNotBlank()&&attempt.courseName!=catalogName)CourseInfo(L("课程名称", "Course Name"),attempt.courseName)
            CourseInfo(L("课序", "Section"),attempt.courseSeq)
            CourseInfo(L("课程性质", "Course Type"),AppLocale.localizedCourseProperty(attempt.property, english))
            CourseInfo(L("考试性质", "Exam Type"),attempt.examType)
            CourseInfo(L("学分", "Credits"),CourseCatalogPresentation.formatCredit(attempt.credit))
            if(attempt.hours>0)CourseInfo(L("学时", "Hours"),attempt.hours.toString())
            CourseInfo(L("课组", "Group"),attempt.courseGroup)
            CourseInfo(L("备注", "Note"),attempt.remark)
        }
    }
}

@Composable
private fun CourseInfo(label:String,value:String) {
    if(value.isBlank())return
    Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
        Text(label,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurface)
    }
}
