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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.core.model.CourseSearchItem
import com.glassous.betterhrbust.feature.auth.QuickLoginDialog
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.betterhrbust.core.ui.LocalBottomContentInset
import com.glassous.betterhrbust.core.ui.clearFocusOnTapOutside
import com.glassous.betterhrbust.core.ui.components.FixedPageTopBar
import com.glassous.betterhrbust.core.ui.components.LocalSecondaryPageNavigator
import com.glassous.betterhrbust.core.ui.components.PageBackdropBox
import com.glassous.betterhrbust.navigation.WebContainerRoute
import com.glassous.betterhrbust.core.ui.components.FloatingBottomSheet
import com.glassous.betterhrbust.core.ui.components.SegmentedControl
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.ui.theme.pressClickable
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.data.repository.Resource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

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
    val repository = remember { BetterHrbustApp.instance.academicRepository }
    val authRepo = remember { BetterHrbustApp.instance.authRepository }
    val scope = rememberCoroutineScope()

    var fieldIndex by remember { mutableStateOf(0) }
    var keyword by remember { mutableStateOf("") }
    var resource by remember { mutableStateOf<Resource<List<CourseSearchItem>>?>(null) }
    var searched by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<CourseSearchItem?>(null) }
    var showLoginDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (authRepo.isSessionExpired.value) {
            showLoginDialog = true
        }
    }

    fun submit() {
        val text = keyword.trim()
        if (text.isEmpty()) {
            resource = Resource.Error("请输入课程名或课程号")
            searched = true
            return
        }
        if (authRepo.isSessionExpired.value) {
            showLoginDialog = true
            return
        }
        searched = true
        scope.launch {
            try {
                repository.searchCourses(text, byCourseCode = fieldIndex == 1).collect { resource = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SessionExpiredException) {
                authRepo.markSessionExpired(true)
                showLoginDialog = true
            } catch (e: Exception) {
                resource = Resource.Error(e.message ?: "课程库查询失败")
            }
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "query") {
                TonalSurfaceCard(contentPadding = PaddingValues(18.dp)) {
                    Text(
                        text = "课程库检索",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "查询全校开设课程：课程号、课程名、学分、学时与开课院系",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    SegmentedControl(
                        options = listOf(0 to "按课程名", 1 to "按课程号"),
                        selected = fieldIndex,
                        onSelect = { fieldIndex = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = keyword,
                        onValueChange = { keyword = it },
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
                        enabled = resource !is Resource.Loading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (resource is Resource.Loading) {
                            CircularWavyProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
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

            if (searched) {
                item(key = "result") {
                    TonalSurfaceCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
                        Text(
                            text = "检索结果",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        when (val current = resource) {
                            null, Resource.Loading -> Text(
                                text = "正在查询课程库…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 14.dp)
                            )

                            is Resource.Error -> Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                Text(
                                    text = current.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                TextButton(onClick = { submit() }) {
                                    Text(text = "重试", style = MaterialTheme.typography.labelLarge)
                                }
                            }

                            is Resource.Success -> {
                                val items = current.data
                                if (items.isEmpty()) {
                                    Text(
                                        text = "没有匹配的课程，试试课程号或更短的关键词。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 14.dp)
                                    )
                                } else {
                                    Text(
                                        text = "共 ${items.size} 门课程",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    items.forEachIndexed { index, item ->
                                        if (index > 0) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                                thickness = 0.5.dp
                                            )
                                        }
                                        CourseRow(item = item, onClick = { selected = item })
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "foot") {
                Text(
                    text = "课程库只提供基础信息；任课教师、教学班与教学记录以教务原站为准。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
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
                subtitle = "登录状态已失效，登录后继续检索全校课程库",
                onDismiss = { showLoginDialog = false },
                onSuccess = {
                    showLoginDialog = false
                    if (keyword.isNotBlank()) submit()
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.courseId,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = item.courseName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = buildString {
                    append("${formatCredit(item.credit)} 学分")
                    if (item.hours > 0) append(" · ${item.hours} 学时")
                    if (item.department.isNotBlank()) append(" · ${item.department}")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
            Text(
                text = "课程信息",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Column {
                Text(
                    text = course.courseName,
                    style = MaterialTheme.typography.titleMedium,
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
                "学分" to formatCredit(course.credit),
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
                TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(text = "关闭")
                }
            }
        }
    }
}

private fun formatCredit(credit: Double): String =
    if (credit % 1.0 == 0.0) credit.toInt().toString() else String.format("%.1f", credit)
