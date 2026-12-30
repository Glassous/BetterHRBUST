package com.glassous.betterhrbust.feature.evaluation

import com.glassous.betterhrbust.feature.onboarding.GuideHint
import com.glassous.betterhrbust.feature.onboarding.GuidePage
import com.glassous.betterhrbust.feature.onboarding.guideHighlight
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.isEnglish
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.betterhrbust.feature.auth.QuickLoginDialog
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.dialog.LocalLiquidGlassDialogDismiss
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.data.repository.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun EvaluationScreen(onBack: () -> Unit) {
    val repository = remember { EvaluationRepository(BetterHrbustApp.instance.httpClient) }
    val authRepo = remember { BetterHrbustApp.instance.authRepository }
    val scope = rememberCoroutineScope()
    var showLoginDialog by remember { mutableStateOf(false) }
    var tasks by remember { mutableStateOf(emptyList<EvaluationTask>()) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var template by remember { mutableStateOf<EvaluationForm?>(null) }
    var ratings by remember { mutableStateOf(emptyList<Int>()) }
    var comments by remember { mutableStateOf(emptyList<String>()) }
    var loading by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var stopped by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var resultTask by remember { mutableStateOf<EvaluationTask?>(null) }
    var resultTable by remember { mutableStateOf<EvaluationResultTable?>(null) }
    var resultLoading by remember { mutableStateOf(false) }
    var resultError by remember { mutableStateOf("") }
    val english = isEnglish()
    val stopMsg = if (english) "Stopping after current course before going back" else "处理完当前课程后停止，再返回上一页"
    val chosen = tasks.filter { it.key in selected && it.pending && it.url.isNotBlank() }
    val back = { if (running) { stopped = true; message = stopMsg } else onBack() }
    // 仅在批处理进行中拦截返回以先停止任务；其余情况交给 NavHost 的原生预测性返回
    BackHandler(enabled = running) { stopped = true; message = stopMsg }
    DisposableEffect(Unit) { onDispose { stopped = true } }
    fun refresh() {
        if (loading || running) return
        if (authRepo.isSessionExpired.value) {
            showLoginDialog = true
            return
        }
        loading = true; error = ""
        scope.launch {
            try { tasks = repository.tasks(); selected = tasks.filter { it.pending && it.url.isNotBlank() }.map { it.key }.toSet() }
            catch (failure: CancellationException) { throw failure }
            catch (failure: com.glassous.betterhrbust.core.network.VpnExpiredException) {
                error = failure.message ?: "校外 aTrust 会话已过期，请先重新连接 aTrust 后重试"
            }
            catch (_: SessionExpiredException) { authRepo.markSessionExpired(true); showLoginDialog = true }
            catch (failure: Exception) { error = failure.message ?: "评价列表读取失败" }
            finally { loading = false }
        }
    }
    fun loadForm(quick: Boolean) {
        val task = chosen.firstOrNull() ?: return
        if (loading || running) return
        if (authRepo.isSessionExpired.value) {
            showLoginDialog = true
            return
        }
        loading = true
        error = ""
        scope.launch {
            try {
                val form = repository.form(task)
                template = form
                ratings = form.questions.map { -1 }
                comments = form.comments.map { "" }
                if (quick) {
                    val (presetRatings, presetComments) = form.quickSettings()
                    ratings = presetRatings
                    comments = presetComments
                    confirming = true
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: com.glassous.betterhrbust.core.network.VpnExpiredException) {
                error = failure.message ?: "校外 aTrust 会话已过期，请先重新连接 aTrust 后重试"
            } catch (_: SessionExpiredException) {
                authRepo.markSessionExpired(true)
                showLoginDialog = true
            } catch (failure: Exception) {
                error = failure.message ?: "问卷读取失败"
            } finally {
                loading = false
            }
        }
    }

    /** 已评估课程的评教结果：参数由列表页给出，原样回传 */
    fun openResult(task: EvaluationTask) {
        if (authRepo.isSessionExpired.value) {
            showLoginDialog = true
            return
        }
        resultTask = task
        resultTable = null
        resultError = ""
        resultLoading = true
        scope.launch {
            try {
                resultTable = repository.result(task)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: com.glassous.betterhrbust.core.network.VpnExpiredException) {
                resultError = failure.message ?: "校外 aTrust 会话已过期，请先重新连接 aTrust 后重试"
            } catch (_: SessionExpiredException) {
                resultTask = null
                authRepo.markSessionExpired(true)
                showLoginDialog = true
            } catch (failure: Exception) {
                resultError = failure.message ?: "评教结果读取失败"
            } finally {
                resultLoading = false
            }
        }
    }
    GuideHint(GuidePage.EVALUATION, L("点「刷新列表」查看待评课程。填写和提交都由你决定。", "Tap \"Refresh\" to load pending courses. You control every rating and submission."))
    LaunchedEffect(Unit) { refresh() }
    // 固定顶栏：标题与返回按钮不随内容滚动，列表滚起来后顶栏底色转为不透明
    val listState = rememberLazyListState()
    PageBackdropBox(
        modifier = Modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = L("教学评价助手", "Course Evaluation"), onBack = back) }
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = pageTopBarTopPadding(),
                bottom = LocalBottomContentInset.current + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    shape = AppShapes.Card,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            L("按你设置的评分与评语处理所选课程，每门课提交后核对学校返回的完成状态。", "Submit your chosen ratings and comments for selected courses. Completion status is verified after each submission."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilledTonalButton(
                                onClick = { refresh() },
                                modifier = Modifier.guideHighlight(GuidePage.EVALUATION),
                                enabled = !loading && !running,
                                shape = AppShapes.Pill
                            ) { Text(L("刷新列表", "Refresh")) }
                            FilledTonalButton(
                                enabled = chosen.isNotEmpty() && !loading && !running,
                                shape = AppShapes.Pill,
                                onClick = { loadForm(quick = false) }
                            ) { Text(L("读取问卷", "Load Form")) }
                        }
                        Button(
                            onClick = { loadForm(quick = true) },
                            enabled = chosen.isNotEmpty() && !loading && !running,
                            shape = AppShapes.Pill,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(L("一键评教", "Quick Evaluate")) }
                        if (loading) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                        if (message.isNotBlank()) {
                            Text(
                                message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (error.isNotBlank()) {
                            Text(
                                error,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        if (!loading && tasks.isEmpty()) {
                            Text(
                                L("学校当前未返回评价记录，请确认评价是否开放。", "No evaluation records returned. Check if evaluation is open."),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            items(tasks, key = { it.key }) { task ->
                val checked = task.key in selected
                Card(
                    Modifier.fillMaxWidth(),
                    shape = AppShapes.InnerCard,
                    colors = CardDefaults.cardColors(
                        containerColor = if (checked) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checked, enabled = !running && !loading && task.pending && task.url.isNotBlank(),
                            onCheckedChange = { isChecked -> selected = if (isChecked) selected + task.key else selected - task.key })
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(start = 8.dp, top = 10.dp, bottom = 10.dp)
                        ) {
                            Text(
                                "${task.course} · ${task.teacher}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                task.status,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (task.completed && task.resultUrl.isNotBlank()) {
                            TextButton(
                                onClick = { openResult(task) },
                                enabled = !running && !loading
                            ) {
                                Text(L("查看结果", "View Result"), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
            template?.let { form ->
                item {
                    Text(
                        L("统一评价配置", "Batch Evaluation Setup"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                items(form.questions.indices.toList()) { index ->
                    Card(
                        Modifier.fillMaxWidth(),
                        shape = AppShapes.Card,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(Modifier.padding(20.dp)) {
                            Text(
                                form.questions[index].title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(10.dp))
                            form.questions[index].options.forEachIndexed { optionIndex, option ->
                                val optionSelected = ratings[index] == optionIndex
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(AppShapes.Pill)
                                        .padding(end = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = optionSelected,
                                        enabled = !running && !loading,
                                        onClick = { ratings = ratings.toMutableList().also { it[index] = optionIndex } }
                                    )
                                    Text(
                                        option.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (optionSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.padding(vertical = 12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                items(form.comments.indices.toList()) { index ->
                    OutlinedTextField(value = comments[index], onValueChange = { value -> comments = comments.toMutableList().also { it[index] = value } },
                        label = { Text(form.comments[index].title) }, enabled = !running && !loading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .registerInputField(), shape = AppTextFieldShape)
                }
                item {
                    Button(
                        enabled = !loading && !running && chosen.isNotEmpty(),
                        shape = AppShapes.Pill,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        onClick = {
                            try { form.body(ratings, comments); error = ""; confirming = true }
                            catch (failure: Exception) { error = failure.message ?: "请检查评价配置" }
                        }
                    ) { Text(L("检查配置并批量提交", "Review & Submit Batch"), fontWeight = FontWeight.SemiBold) }
                }
            }
            if (running) {
                item {
                    OutlinedButton(
                        onClick = { stopped = true },
                        shape = AppShapes.Pill,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(L("当前课程结束后停止", "Stop After Current Course")) }
                }
            }
        }
    }
    if (confirming) template?.let { form ->
        LiquidGlassAlertDialog(onDismissRequest = { confirming = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(L("确认批量教学评价", "Confirm Batch Evaluation")) },
            text = { Column {
                Text(L("将向学校提交 ${chosen.size} 门课程的评价，使用以下配置：", "Submitting evaluations for ${chosen.size} courses with:"))
                Spacer(Modifier.height(8.dp))
                form.questions.forEachIndexed { index, question -> Text("${question.title}: ${question.options.getOrNull(ratings[index])?.label.orEmpty()}", style = MaterialTheme.typography.bodyMedium) }
                form.comments.forEachIndexed { index, comment -> Text("${comment.title}: ${comments[index]}", style = MaterialTheme.typography.bodyMedium) }
            } }, dismissButton = { TextButton(onClick = LocalLiquidGlassDialogDismiss.current) { Text(L("返回修改", "Edit")) } },
            confirmButton = { TextButton(enabled = !running && !loading, onClick = {
                if (running || loading) return@TextButton
                val batch = chosen.toList(); val choices = ratings.toList(); val text = comments.toList()
                confirming = false; running = true; stopped = false; error = ""
                scope.launch {
                    try {
                        val count = repository.submit(batch, form, choices, text, { stopped }, { message = it })
                        message = if (english) "Verified $count completed courses.${if (stopped) " Remaining stopped." else ""}" else "已核对完成 $count 门课程。${if (stopped) "其余课程已停止。" else ""}"
                    } catch (failure: CancellationException) { throw failure }
                    catch (failure: com.glassous.betterhrbust.core.network.VpnExpiredException) {
                        error = failure.message ?: if (english) "aTrust VPN session expired. Reconnect and retry." else "校外 aTrust 会话已过期，请先重新连接 aTrust 后重试"
                    }
                    catch (_: SessionExpiredException) {
                        authRepo.markSessionExpired(true)
                        showLoginDialog = true
                    }
                    catch (failure: Exception) { error = failure.message ?: if (english) "Submission unconfirmed. Refresh to verify before retrying." else "提交未确认，请刷新列表核对，勿重复提交" }
                    finally { running = false }
                    try { tasks = repository.tasks(); selected = tasks.filter { it.pending && it.url.isNotBlank() }.map { it.key }.toSet() }
                    catch (failure: CancellationException) { throw failure }
                    catch (_: Exception) { /* 保留原提交结果，用户可手动刷新。 */ }
                }
            }) { Text(L("确认使用以上配置提交", "Confirm & Submit")) } })
    }

    // 已评估课程的评教结果浮层
    resultTask?.let { task ->
        val resultSheetState = rememberFloatingBottomSheetState(skipPartiallyExpanded = true)
        FloatingBottomSheet(
            onDismissRequest = { resultTask = null },
            sheetState = resultSheetState,
            containerColor = defaultTonalCardColor()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = handleTopInset, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    L("评教结果", "Evaluation Result"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "${task.course} · ${task.teacher}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                when {
                    resultLoading -> Text(
                        L("正在读取评教结果…", "Loading evaluation result…"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 18.dp)
                    )

                    resultError.isNotBlank() -> Column {
                        Text(
                            resultError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        TextButton(onClick = { openResult(task) }) { Text(L("重试", "Retry")) }
                    }

                    else -> {
                        val table = resultTable
                        val firstRow = table?.rows?.firstOrNull().orEmpty()
                        val headers = table?.headers.orEmpty()
                        val columnCount = maxOf(headers.size, firstRow.size)
                        val pairs = (0 until columnCount).map { index ->
                            val label = headers.getOrNull(index)?.takeIf { it.isNotBlank() }
                                ?: "项目 ${index + 1}"
                            label to firstRow.getOrNull(index).orEmpty()
                        }
                        if (pairs.isEmpty()) {
                            Text(
                                L("该课程暂无结果数据。", "No result data available."),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            pairs.chunked(2).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    row.forEach { (label, value) ->
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                value.ifBlank { "—" },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    if (row.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                TextButton(onClick = { dismiss() }) { Text(L("关闭", "Close")) }
            }
        }
    }
    if (showLoginDialog) {
        QuickLoginDialog(
            subtitle = L("登录状态已失效，登录后继续教学评价", "Session expired. Sign in to continue course evaluation"),
            onDismiss = { showLoginDialog = false },
            onSuccess = {
                showLoginDialog = false
                error = ""
                refresh()
            }
        )
    }
}
