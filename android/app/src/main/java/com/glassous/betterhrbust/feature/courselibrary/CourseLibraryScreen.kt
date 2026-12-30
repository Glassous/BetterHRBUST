package com.glassous.betterhrbust.feature.courselibrary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.core.model.CourseSearchItem
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.feature.auth.QuickLoginDialog
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.clearFocusOnTapOutside
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.navigation.LocalSecondaryPageNavigator
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.betterhrbust.navigation.WebContainerRoute
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.glass.LiquidGlassSegmentedControl
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.glescompose.motion.pressClickable
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import kotlinx.coroutines.CancellationException

/**
 * 课程库检索（`manager/querycourse/course_list.jsdo`）。
 *
 * 与「我的课程名录」不同：这里查的是全校开设课程库，结果含学分 / 学时 / 开课院系，
 * 点击可看课程详情并跳教务原站查看教学班与任课教师。
 */
@Composable
fun CourseLibraryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val secondaryNavigator = LocalSecondaryPageNavigator.current
    val app = remember { BetterHrbustApp.instance }
    val repository = remember { app.academicRepository }
    val authRepo = remember { app.authRepository }
    val prefsManager = remember { app.preferencesManager }
    val prefs by prefsManager.preferencesFlow.collectAsState(initial = prefsManager.latest)
    val expired by authRepo.isSessionExpired.collectAsState()
    val owner = prefs.lookupOwner()

    var fieldIndex by remember(owner?.username, owner?.studentId) { mutableStateOf(0) }
    var keyword by remember(owner?.username, owner?.studentId) { mutableStateOf("") }
    var lookup by remember(owner) { mutableStateOf(CourseLookupState()) }
    var selected by remember(owner, lookup.ticket) { mutableStateOf<CourseSearchItem?>(null) }
    var showLoginDialog by remember { mutableStateOf(false) }
    var pendingLogin by remember { mutableStateOf<PendingCourseLookup?>(null) }
    var blankError by remember(owner?.studentId) { mutableStateOf(false) }

    fun start(query: CourseLookupQuery, openLoginOnFailure: Boolean = true): Boolean {
        val currentOwner = prefsManager.latest.lookupOwner()
        // Ignore a tap on the old composition while account preferences change.
        if (currentOwner != owner) return false
        if (currentOwner == null || authRepo.isSessionExpired.value || prefs?.sessionExpired == true) {
            if (openLoginOnFailure) {
                if (currentOwner != null) lookup = lookup.waitForLogin(currentOwner, query)
                pendingLogin = PendingCourseLookup(currentOwner, query)
                showLoginDialog = true
            }
            return false
        }
        lookup = lookup.begin(currentOwner, query)
        return true
    }

    fun submit() {
        val query = CourseLookupQuery.fromDraft(keyword, fieldIndex == 1)
        blankError = query == null
        if (query != null) start(query)
    }

    LaunchedEffect(Unit) {
        if (authRepo.isSessionExpired.value) showLoginDialog = true
    }

    // Always resume the actual failed query after a same-account login, once
    // the new login epoch is observable. Never replay another account's draft.
    LaunchedEffect(owner, expired, prefs?.sessionExpired, pendingLogin) {
        val pending = pendingLogin ?: return@LaunchedEffect
        when (pending.decision(owner, expired || prefs?.sessionExpired == true)) {
            ResumeLookup.RESUME -> {
                if (start(pending.query, openLoginOnFailure = false)) pendingLogin = null
            }
            ResumeLookup.DROP -> pendingLogin = null
            ResumeLookup.WAIT -> Unit
        }
    }

    // Changing a query or leaving the page cancels the collection. The ticket
    // check also discards results from a transport that finishes after cancel.
    LaunchedEffect(owner, lookup.ticket) {
        val ticket = lookup.ticket ?: return@LaunchedEffect
        val snapshot = prefs ?: return@LaunchedEffect
        if (ticket.owner != snapshot.lookupOwner() || lookup.resource != Resource.Loading) return@LaunchedEffect
        fun accept(result: Resource<List<CourseSearchItem>>): Boolean {
            if (lookup.ticket != ticket || prefsManager.latest.lookupOwner() != ticket.owner) return false
            lookup = lookup.accept(ticket, ticket.owner, result)
            return true
        }
        try {
            repository.searchCourses(ticket.query.text, ticket.query.byCourseCode, expectedLogin = snapshot)
                .collect { accept(it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: AccountSwitchedException) {
            accept(Resource.Error("登录状态已变化，请重新查询"))
        } catch (_: SessionExpiredException) {
            if (accept(Resource.Error("登录状态已失效，请重新登录"))) {
                pendingLogin = PendingCourseLookup(ticket.owner, ticket.query)
                showLoginDialog = true
            }
        } catch (e: Exception) {
            accept(Resource.Error(e.message ?: "课程库查询失败"))
        }
    }

    PageBackdropBox(
        modifier = modifier
            .fillMaxSize()
            .clearFocusOnTapOutside(),
        topBar = { FixedPageTopBar(title = "课程库检索", onBack = onBack) }
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = pageTopBarTopPadding(),
                bottom = LocalBottomContentInset.current + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "query") {
                TonalSurfaceCard(contentPadding = PaddingValues(18.dp)) {
                    LiquidGlassSegmentedControl(
                        options = listOf(0 to "按课程名", 1 to "按课程号"),
                        selected = fieldIndex,
                        onSelect = { fieldIndex = it },
                        modifier = Modifier.fillMaxWidth(),
                        liquidGlass = false
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = keyword,
                        onValueChange = { keyword = it; blankError = false },
                        isError = blankError,
                        supportingText = if (blankError) ({ Text("请输入课程名或课程号") }) else null,
                        placeholder = {
                            Text(if (fieldIndex == 1) "输入课程号，例如 A01" else "输入课程名，例如 高等数学")
                        },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        shape = AppTextFieldShape,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .registerInputField()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { submit() },
                        shape = AppShapes.Pill,
                        enabled = lookup.resource != Resource.Loading ||
                            lookup.ticket?.query != CourseLookupQuery.fromDraft(keyword, fieldIndex == 1),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "查询")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "结果来自教务课程库",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                val nav = secondaryNavigator
                                val url = ExternalLinks.absoluteUrl("academic/manager/querycourse/index.jsdo")
                                if (nav != null) {
                                    nav.push(WebContainerRoute(url = url, title = "全校开课查询"), null)
                                } else {
                                    ExternalLinks.open(context, "academic/manager/querycourse/index.jsdo")
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .size(14.dp)
                            )
                            Text(text = "教务原站", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            val ticket = lookup.ticket
            if (ticket != null) {
                val current = lookup.resource
                item(key = "result-heading") {
                    Text(
                        text = ticket.query.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    when (current) {
                        null, Resource.Loading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp)
                            ) {
                                CircularWavyProgressIndicator(modifier = Modifier.size(20.dp))
                                Text("正在查询课程库…", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        is Resource.Error -> TonalSurfaceCard(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Text(
                                current.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                            TextButton(onClick = { start(ticket.query) }) { Text("重试此查询") }
                        }
                        is Resource.Success -> Text(
                            text = if (current.data.isEmpty()) "没有匹配的课程，试试更短的关键词。"
                                else "本次返回 ${current.data.size} 门课程",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, top = 5.dp, end = 4.dp)
                        )
                    }
                }
                if (current is Resource.Success) {
                    itemsIndexed(current.data, key = { index, _ -> "result-${ticket.sequence}-$index" }) { _, course ->
                        TonalSurfaceCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)) {
                            CourseRow(item = course, onClick = { selected = course })
                        }
                    }
                }
            }

        }

        selected?.let { course ->
            CourseInfoSheet(
                course = course,
                onDismiss = { selected = null },
                onOpenOfficial = {
                    val nav = secondaryNavigator
                    val url = ExternalLinks.absoluteUrl("academic/manager/querycourse/index.jsdo")
                    if (nav != null) {
                        selected = null
                        nav.push(WebContainerRoute(url = url, title = "全校开课查询"), null)
                    } else {
                        ExternalLinks.open(context, "academic/manager/querycourse/index.jsdo")
                    }
                }
            )
        }
        if (showLoginDialog) {
            QuickLoginDialog(
                subtitle = "登录教务后即可继续查询课程库",
                onDismiss = {
                    showLoginDialog = false
                    pendingLogin = null
                },
                onSuccess = {
                    showLoginDialog = false
                    pendingLogin = pendingLogin?.copy(loginSucceeded = true)
                }
            )
        }
    }
}

@Composable
private fun CourseRow(item: CourseSearchItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressClickable(pressedScale = 0.985f, onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.courseName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = item.courseId,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.primary
            )
            val details = listOfNotNull(
                if (item.creditKnown) "${formatCredit(item.credit)} 学分" else null,
                if (item.hours > 0) "${item.hours} 学时" else null,
                item.department.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (details.isNotEmpty()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun CourseInfoSheet(
    course: CourseSearchItem,
    onDismiss: () -> Unit,
    onOpenOfficial: () -> Unit
) {
    FloatingBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = handleTopInset, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text(
                    text = course.courseName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = course.courseId,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val fields = listOf(
                "学分" to if (course.creditKnown) formatCredit(course.credit) else "—",
                "总学时" to if (course.hours > 0) course.hours.toString() else "—",
                "开课院系" to course.department.ifBlank { "—" },
                "考核方式" to course.examWay.ifBlank { "—" },
                "任课教师" to course.teacher.ifBlank { "—" }
            )
            fields.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (label, value) ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 10.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }

            Text(
                text = "课程库只提供基础信息；任课教师与教学班以教务原站为准。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onOpenOfficial,
                    shape = AppShapes.Pill,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(15.dp)
                    )
                    Text(text = "在教务查看")
                }
                TextButton(onClick = { dismiss() }, modifier = Modifier.weight(1f)) {
                    Text(text = "关闭")
                }
            }
        }
    }
}

private fun formatCredit(credit: Double): String =
    if (credit % 1.0 == 0.0) credit.toInt().toString() else String.format("%.1f", credit)


private fun AppPreferences?.lookupOwner(): CourseLookupOwner? =
    this?.takeIf { it.studentId.isNotBlank() }
        ?.let { CourseLookupOwner(it.username, it.studentId, it.lastLoginAt) }
