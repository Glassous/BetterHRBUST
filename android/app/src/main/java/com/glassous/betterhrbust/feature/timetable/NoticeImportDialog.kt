package com.glassous.betterhrbust.feature.timetable

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import androidx.core.graphics.scale
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.withTransaction
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.notify.ClassReminderTicker
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.dialog.LocalLiquidGlassDialogDismiss
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.betterhrbust.core.util.SchoolCalendar
import com.glassous.betterhrbust.core.util.TeachingWeek
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.widget.TimetableWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * DeepSeek API Key 本机配置弹窗：
 * - 密钥由本机 Android Keystore 加密后保存至 noBackupFilesDir；
 * - 绝不输出至日志，支持替换与删除。
 */
@Composable
internal fun NoticeKeyDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = remember { NoticeKeyStore(context) }
    var value by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    LiquidGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("DeepSeek API Key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "密钥使用 Android Keystore 加密保存在本机（不参与云备份）。识别通知产生的 API 费用计入你的 DeepSeek 账户。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (store.needsLegacyReentry && !store.configured) {
                    Text("旧版密钥未记录所属接口，请重新填写官方 DeepSeek 密钥。",
                        style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = {
                        value = it
                        if (error.isNotEmpty()) error = ""
                    },
                    singleLine = true,
                    label = {
                        Text(if (store.configured) "输入新密钥以替换" else "输入 DeepSeek API Key")
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                if (store.configured) {
                    TextButton(
                        onClick = {
                            store.clear()
                            onDismiss()
                        }
                    ) {
                        Text("删除已保存的密钥", color = MaterialTheme.colorScheme.error)
                    }
                }
                if (error.isNotBlank()) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = value.isNotBlank(),
                onClick = {
                    try {
                        store.save(value.trim())
                        onDismiss()
                    } catch (e: Exception) {
                        error = e.message ?: "密钥保存失败，请检查格式后重试"
                    }
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = LocalLiquidGlassDialogDismiss.current) { Text("取消") }
        }
    )
}

/**
 * 内存态 ViewModel：跨配置变更（旋转、深浅色切换、选图返回）保留用户输入与草稿，
 * 退出页面时通过 [onCleared] 自动回收 Bitmap 内存，不将通知正文或图片落盘。
 */
internal class NoticeImportViewModel : ViewModel() {
    var publishDate by mutableStateOf(LocalDate.now().toString())
    var noticeText by mutableStateOf("")
    var sourceBitmap by mutableStateOf<Bitmap?>(null)
        private set
    var cropRange by mutableStateOf(0f..1f)
    var draft by mutableStateOf<NoticeDraft?>(null)
    var resolution by mutableStateOf<NoticeResolution?>(null)
    var selectedSourceCellId by mutableStateOf<String?>(null)
    var classConfirmed by mutableStateOf(false)
    var isDecodingImage by mutableStateOf(false)
    var isRecognizing by mutableStateOf(false)
    var isSaving by mutableStateOf(false)
    var isCalibrating by mutableStateOf(false)
    var errorMessage by mutableStateOf("")
    var needsCalendarCalibration by mutableStateOf(false)
    var boundStudentId by mutableStateOf<String?>(null)

    fun replaceBitmap(next: Bitmap?) {
        val old = sourceBitmap
        sourceBitmap = next
        if (old != null && old !== next && !old.isRecycled) {
            old.recycle()
        }
        cropRange = 0f..1f
    }

    fun clearReview() {
        draft = null
        resolution = null
        selectedSourceCellId = null
        classConfirmed = false
        errorMessage = ""
        needsCalendarCalibration = false
    }

    fun resetForAccount(studentId: String) {
        if (boundStudentId != null && boundStudentId != studentId) {
            clearReview()
            errorMessage = "检测到账号已切换，请重新核对并识别通知"
        }
        boundStudentId = studentId
    }

    override fun onCleared() {
        val old = sourceBitmap
        sourceBitmap = null
        if (old != null && !old.isRecycled) {
            old.recycle()
        }
    }
}

/** 仅在点击「识别」时一次性裁剪并压缩为 JPEG Base64，随后立即回收临时裁剪图，避免拖动期间重复分配内存。 */
private fun encodeCroppedNoticeJpeg(source: Bitmap, range: ClosedFloatingPointRange<Float>): String {
    require(!source.isRecycled && source.width > 0 && source.height > 0) { "截图无效，请重新选图" }
    val bounds = noticeCropPixelBounds(range, source.height)

    var cropped: Bitmap? = null
    var scaled: Bitmap? = null
    try {
        val cut = Bitmap.createBitmap(source, 0, bounds.firstY, source.width, bounds.height)
        cropped = cut
        val maxDim = 1600
        val longest = maxOf(cut.width, cut.height)
        val toEncode = if (longest > maxDim) {
            val factor = maxDim.toFloat() / longest
            val targetW = (cut.width * factor).roundToInt().coerceAtLeast(1)
            val targetH = (cut.height * factor).roundToInt().coerceAtLeast(1)
            cut.scale(targetW, targetH).also { scaled = it }
        } else {
            cut
        }
        val bytes = ByteArrayOutputStream()
        check(toEncode.compress(Bitmap.CompressFormat.JPEG, 88, bytes)) { "截图编码失败，请重新选图" }
        return Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
    } finally {
        scaled?.let { s ->
            if (s !== cropped && !s.isRecycled) s.recycle()
        }
        cropped?.let { c ->
            if (c !== source && !c.isRecycled) c.recycle()
        }
    }
}

private fun resolveSemesterFirstMonday(
    today: LocalDate,
    currentWeek: Int,
    referenceDate: String,
    maxTeachingWeek: Int
): LocalDate? {
    SchoolCalendar.semesterOn(today)?.start?.let { return it }
    return TeachingWeek.mondayForWeek(
        referenceWeek = currentWeek,
        referenceDate = referenceDate,
        selectedWeek = 1,
        maxWeeks = maxTeachingWeek
    )
}

/**
 * 独立 AI 通知导入页面：
 * - 由底栏左侧独立 AI 圆形按钮（任意一级页面）或课表选项菜单打开；
 * - 独立路由承载，避免复合页预加载引起重复弹窗、错误页弹窗或状态丢失；
 * - 适配浅色/深色、窄屏手机、大字体、平板与键盘弹出/收起。
 */
@Composable
fun NoticeImportScreen(
    onBack: () -> Unit,
    onSaved: (targetWeek: Int, targetDay: Int, feedbackMessage: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val app = remember { BetterHrbustApp.instance }
    val academicRepo = remember { app.academicRepository }
    val prefsManager = remember { app.preferencesManager }
    val coroutineScope = rememberCoroutineScope()
    val vm: NoticeImportViewModel = viewModel()

    val prefs by prefsManager.preferencesFlow.collectAsState(initial = null)
    val studentId = prefs?.studentId.orEmpty()
    val username = prefs?.username.orEmpty()
    val maxTeachingWeek = prefs?.semesterTeachingWeeks ?: 20
    val today = remember { LocalDate.now() }
    val firstMonday = remember(prefs?.currentWeek, prefs?.currentWeekReferenceDate, maxTeachingWeek, today) {
        val p = prefs ?: return@remember null
        resolveSemesterFirstMonday(today, p.currentWeek, p.currentWeekReferenceDate, maxTeachingWeek)
    }

    val keyStore = remember { NoticeKeyStore(context) }
    var keyConfigured by remember { mutableStateOf(keyStore.configured) }
    var showKeyDialog by remember { mutableStateOf(false) }

    var cachedCells by remember(studentId) { mutableStateOf<List<TimetableCell>?>(null) }
    var studentClass by remember(username) { mutableStateOf("") }
    val timetableOverrides by remember(studentId) {
        academicRepo.observeTimetableOverrides(studentId)
    }.collectAsState(initial = TimetableOverridesPayload())

    LaunchedEffect(studentId) {
        if (studentId.isNotBlank()) {
            vm.resetForAccount(studentId)
            cachedCells = withContext(Dispatchers.IO) {
                academicRepo.getCachedTimetableOnce(studentId)?.cells
            }
        } else {
            cachedCells = null
        }
    }
    LaunchedEffect(username) {
        if (username.isNotBlank()) {
            studentClass = withContext(Dispatchers.IO) {
                academicRepo.getCachedProfileOnce(username)?.className.orEmpty()
            }
        } else {
            studentClass = ""
        }
    }

    fun evaluateDraft(
        draft: NoticeDraft,
        cells: List<TimetableCell>?,
        overrides: TimetableOverridesPayload,
        className: String,
        selectedCellId: String?
    ): NoticeResolution {
        if (studentId.isBlank()) {
            return NoticeResolution.Failure("请先登录教务账号后再导入课表通知")
        }
        val monday = firstMonday
            ?: return NoticeResolution.Failure(
                "当前学期教学周尚未校准，请先点击下方「刷新教务教学周」后再识别",
                needsCalendarCalibration = true
            )
        if (cells == null) {
            return NoticeResolution.Failure("本地尚无本学期课表缓存，请先在课表页下拉同步课表")
        }
        return draft.resolvePreview(
            firstMonday = monday,
            weeks = maxTeachingWeek,
            cells = cells,
            overrides = overrides,
            studentClass = className,
            selectedSourceCellId = selectedCellId
        )
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            vm.isDecodingImage = true
            vm.errorMessage = ""
            try {
                val decoded = withContext(Dispatchers.IO) {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val longest = maxOf(info.size.width, info.size.height).coerceAtLeast(1)
                        val ratio = (2048.0 / longest).coerceAtMost(1.0)
                        decoder.setTargetSize(
                            (ratio * info.size.width).roundToInt().coerceAtLeast(1),
                            (ratio * info.size.height).roundToInt().coerceAtLeast(1)
                        )
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                }
                vm.replaceBitmap(decoded)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                vm.errorMessage = "读取截图失败，请重新选图或改为粘贴通知文字"
            } finally {
                vm.isDecodingImage = false
            }
        }
    }

    // 保存事务进行中阻止误触返回；普通状态下返回/取消不落盘
    BackHandler(enabled = vm.isSaving) { }

    val busy = vm.isDecodingImage || vm.isRecognizing || vm.isSaving || vm.isCalibrating
    val surfaceCardColor = defaultTonalCardColor()
    val currentResolution = vm.resolution
    val readyPreview = (currentResolution as? NoticeResolution.Ready)?.preview
    val selectionState = currentResolution as? NoticeResolution.NeedsSourceSelection

    fun calibrateTeachingWeek() {
        if (busy) return
        coroutineScope.launch {
            vm.isCalibrating = true
            vm.errorMessage = ""
            try {
                var calibrated = false
                academicRepo.getTeachingWeek().collect { res ->
                    if (res is Resource.Success) calibrated = true
                }
                if (calibrated) {
                    vm.needsCalendarCalibration = false
                    val existingDraft = vm.draft
                    if (existingDraft != null) {
                        val latestPrefs = prefsManager.preferencesFlow.first()
                        val latestMonday = resolveSemesterFirstMonday(
                            today,
                            latestPrefs.currentWeek,
                            latestPrefs.currentWeekReferenceDate,
                            latestPrefs.semesterTeachingWeeks
                        )
                        if (latestMonday != null && cachedCells != null) {
                            val rechecked = existingDraft.resolvePreview(
                                firstMonday = latestMonday,
                                weeks = latestPrefs.semesterTeachingWeeks,
                                cells = cachedCells!!,
                                overrides = timetableOverrides,
                                studentClass = studentClass,
                                selectedSourceCellId = vm.selectedSourceCellId
                            )
                            vm.resolution = rechecked
                            if (rechecked is NoticeResolution.Failure) {
                                vm.errorMessage = rechecked.message
                                vm.needsCalendarCalibration = rechecked.needsCalendarCalibration
                            }
                        }
                    }
                } else {
                    vm.errorMessage = "刷新教学周未成功，请确认已连接校园网或先在课表页下拉同步"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: AccountSwitchedException) {
                vm.errorMessage = "账号已切换，请返回后重新打开"
            } catch (_: Exception) {
                vm.errorMessage = "刷新教学周失败，请检查网络连接后重试"
            } finally {
                vm.isCalibrating = false
            }
        }
    }

    fun recognizeNotice() {
        if (busy) return
        if (!keyConfigured) {
            showKeyDialog = true
            return
        }
        val anchorDate = runCatching { LocalDate.parse(vm.publishDate.trim()) }.getOrNull()
        if (anchorDate == null) {
            vm.errorMessage = "请输入有效的通知发布日期，例如 2026-12-01"
            return
        }
        if (vm.noticeText.isBlank() && vm.sourceBitmap == null) {
            vm.errorMessage = "请先粘贴通知文字或选择一张通知截图"
            return
        }
        coroutineScope.launch {
            vm.isRecognizing = true
            vm.errorMessage = ""
            vm.needsCalendarCalibration = false
            vm.selectedSourceCellId = null
            vm.classConfirmed = false
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val key = keyStore.read()
                    val encoded = vm.sourceBitmap?.let { bmp ->
                        encodeCroppedNoticeJpeg(bmp, vm.cropRange)
                    }
                    DeepSeekNotices().parse(key, anchorDate, vm.noticeText, encoded)
                }
                vm.draft = parsed
                val latestCells = cachedCells ?: withContext(Dispatchers.IO) {
                    academicRepo.getCachedTimetableOnce(studentId)?.cells
                }.also { cachedCells = it }
                val res = evaluateDraft(parsed, latestCells, timetableOverrides, studentClass, null)
                vm.resolution = res
                when (res) {
                    is NoticeResolution.Failure -> {
                        vm.errorMessage = res.message
                        vm.needsCalendarCalibration = res.needsCalendarCalibration
                    }
                    else -> {
                        vm.errorMessage = ""
                        vm.needsCalendarCalibration = false
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.resolution = null
                vm.errorMessage = e.message ?: "识别失败，请核对通知内容后重试"
            } finally {
                vm.isRecognizing = false
            }
        }
    }

    fun saveReviewedNotice() {
        if (vm.isSaving) return
        val draftSnapshot = vm.draft ?: return
        val reviewed = readyPreview ?: return
        if (reviewed.needsClassConfirmation && !vm.classConfirmed) {
            vm.errorMessage = "请先勾选确认本通知适用于你的班级"
            return
        }
        val expectedPrefs = prefs ?: run {
            vm.errorMessage = "当前账号状态未就绪，请稍后重试"
            return
        }
        val chosenId = vm.selectedSourceCellId ?: reviewed.match?.id

        coroutineScope.launch {
            vm.isSaving = true
            vm.errorMessage = ""
            var committed = false
            try {
                val activeBefore = prefsManager.preferencesFlow.first()
                check(
                    activeBefore.studentId.isNotBlank() &&
                        activeBefore.studentId == expectedPrefs.studentId &&
                        activeBefore.username == expectedPrefs.username &&
                        activeBefore.year == expectedPrefs.year &&
                        activeBefore.term == expectedPrefs.term &&
                        activeBefore.lastLoginAt == expectedPrefs.lastLoginAt
                ) { "账号或学期已变化，请返回课表页后重新识别" }

                val latestMonday = resolveSemesterFirstMonday(
                    today,
                    activeBefore.currentWeek,
                    activeBefore.currentWeekReferenceDate,
                    activeBefore.semesterTeachingWeeks
                ) ?: error("当前学期教学周尚未校准，请先刷新教学周")

                // 事务内仅使用直接 suspend DAO 查询，避免在 withTransaction 内收集 Room Flow 导致阻塞/死锁
                app.database.withTransaction {
                    val latestTable = academicRepo.getCachedTimetableOnce(activeBefore.studentId)
                        ?: error("本地课表缓存不存在，请先同步本学期课表")
                    val latestOverrides = academicRepo.getTimetableOverridesSnapshot(activeBefore.studentId)
                    val latestProfileClass = academicRepo.getCachedProfileOnce(activeBefore.username)?.className.orEmpty()
                    val rechecked = draftSnapshot.preview(
                        firstMonday = latestMonday,
                        weeks = activeBefore.semesterTeachingWeeks,
                        cells = latestTable.cells,
                        overrides = latestOverrides,
                        studentClass = latestProfileClass,
                        selectedSourceCellId = chosenId
                    )
                    check(
                        rechecked.course == reviewed.course &&
                            rechecked.from == reviewed.from &&
                            rechecked.to == reviewed.to &&
                            rechecked.room == reviewed.room &&
                            rechecked.match?.id == reviewed.match?.id
                    ) { "本地课表刚刚发生变化，请返回重新核对变更预览" }
                    if (rechecked.from != null) {
                        academicRepo.upsertTimetableReschedule(activeBefore.studentId, rechecked.moveEntry())
                    } else {
                        academicRepo.upsertCustomCourse(activeBefore.studentId, rechecked.addedEntry())
                    }
                }
                committed = true

                // 课表已落盘：单独刷新小组件与提醒，失败时明确提示已保存状态，防止用户重试导致重复导入
                val widgetResult = runCatching { TimetableWidgetUpdater.refreshAllWidgets(app) }
                val reminderResult = runCatching { ClassReminderTicker.evaluateOnce(app, forceReschedule = true) }
                val feedback = if (widgetResult.isSuccess && reminderResult.isSuccess) {
                    "已保存到第 ${reviewed.to.week} 周课表，小组件与上课提醒已更新"
                } else {
                    "已保存到第 ${reviewed.to.week} 周课表，但刷新小组件或提醒失败，可稍后手动刷新"
                }
                onSaved(reviewed.to.week, reviewed.to.day, feedback)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (committed) {
                    onSaved(
                        reviewed.to.week,
                        reviewed.to.day,
                        "已保存到第 ${reviewed.to.week} 周课表，但后续刷新异常，请手动检查小组件"
                    )
                } else {
                    vm.errorMessage = e.message ?: "保存失败，请重试"
                }
            } finally {
                vm.isSaving = false
            }
        }
    }

    PageBackdropBox(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
        topBar = {
            FixedPageTopBar(
                title = "AI 通知导入",
                onBack = { if (!vm.isSaving) onBack() },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        top = pageTopBarTopPadding(extra = 8.dp),
                        bottom = 16.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                // 1. DeepSeek API Key 状态条（随时可配置/更换）
                TonalSurfaceCard(
                    shape = AppShapes.Card,
                    containerColor = surfaceCardColor,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (keyConfigured) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Key,
                                    contentDescription = null,
                                    tint = if (keyConfigured) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (keyConfigured) "DeepSeek API Key 已就绪" else "尚未设置 DeepSeek API Key",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "仅点击「识别」时发送所选文本与裁剪图，绝不上传课表、成绩或密码",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            enabled = !busy,
                            onClick = { showKeyDialog = true }
                        ) {
                            Text(if (keyConfigured) "管理" else "去设置")
                        }
                    }
                }

                if (readyPreview == null && selectionState == null) {
                    // 2. 输入阶段：发布日期 + 通知文本 + 通知截图（零重复分配裁剪）
                    TonalSurfaceCard(
                        shape = AppShapes.Card,
                        containerColor = surfaceCardColor,
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "通知内容",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            OutlinedTextField(
                                value = vm.publishDate,
                                onValueChange = {
                                    vm.publishDate = it.take(16)
                                    vm.errorMessage = ""
                                },
                                enabled = !busy,
                                singleLine = true,
                                label = { Text("通知发布日期（YYYY-MM-DD）") },
                                supportingText = { Text("用于换算通知中的“本周 / 下周”，旧通知请改为发通知当天") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = vm.noticeText,
                                onValueChange = {
                                    vm.noticeText = it.take(8000)
                                    vm.errorMessage = ""
                                },
                                enabled = !busy,
                                label = { Text("粘贴调课、补课或实验通知（可与截图二选一）") },
                                minLines = 3,
                                maxLines = 7,
                                modifier = Modifier.fillMaxWidth()
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "通知截图（可选）",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (vm.sourceBitmap == null) {
                                        OutlinedButton(
                                            enabled = !busy,
                                            onClick = {
                                                imagePicker.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Image,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("选择截图", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }

                                if (vm.sourceBitmap != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            enabled = !busy,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            onClick = {
                                                imagePicker.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Image,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("更换截图", maxLines = 1, softWrap = false)
                                        }
                                        TextButton(
                                            enabled = !busy,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            onClick = { vm.cropRange = 0f..1f }
                                        ) {
                                            Text("全图", maxLines = 1, softWrap = false)
                                        }
                                        TextButton(
                                            enabled = !busy,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            onClick = { vm.replaceBitmap(null) }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Text("移除", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }

                            vm.sourceBitmap?.let { bitmap ->
                                if (!bitmap.isRecycled) {
                                    NoticeImageCropPreview(
                                        bitmap = bitmap,
                                        cropRange = vm.cropRange,
                                        enabled = !busy,
                                        onCropChange = { vm.cropRange = it }
                                    )
                                }
                            }
                        }
                    }
                } else if (selectionState != null) {
                    // 2B. 候选原课手动确认阶段（同名多门或括号/简称差异）
                    TonalSurfaceCard(
                        shape = AppShapes.Card,
                        containerColor = surfaceCardColor,
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "请选择对应的原课",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = selectionState.reason,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "原时段：${selectionState.from.label}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            selectionState.candidates.forEach { cell ->
                                val selected = vm.selectedSourceCellId == cell.id
                                Surface(
                                    shape = AppShapes.InnerCard,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLowest
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(AppShapes.InnerCard)
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                            },
                                            shape = AppShapes.InnerCard
                                        )
                                        .clickable(enabled = !busy, role = Role.RadioButton) {
                                            vm.selectedSourceCellId = cell.id
                                            val currentDraft = vm.draft ?: return@clickable
                                            val rechecked = evaluateDraft(
                                                currentDraft,
                                                cachedCells,
                                                timetableOverrides,
                                                studentClass,
                                                cell.id
                                            )
                                            vm.resolution = rechecked
                                            vm.errorMessage = (rechecked as? NoticeResolution.Failure)?.message.orEmpty()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        RadioButton(selected = selected, onClick = null)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = cell.courseName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            val meta = listOf(
                                                cell.location.ifBlank { "地点待定" },
                                                cell.teacher,
                                                cell.weeks
                                            ).filter { it.isNotBlank() }.joinToString(" · ")
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            TextButton(
                                enabled = !busy,
                                onClick = { vm.clearReview() }
                            ) {
                                Text("返回修改通知内容")
                            }
                        }
                    }
                } else if (readyPreview != null) {
                    // 3. 明确变更预览与保存确认阶段
                    NoticePreviewCard(
                        preview = readyPreview,
                        studentClass = studentClass,
                        classConfirmed = vm.classConfirmed,
                        enabled = !busy,
                        onClassConfirmedChange = {
                            vm.classConfirmed = it
                            if (it) vm.errorMessage = ""
                        },
                        onEditNotice = { vm.clearReview() }
                    )
                }

                if (vm.isDecodingImage || vm.isRecognizing || vm.isCalibrating) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = when {
                                vm.isDecodingImage -> "正在读取截图..."
                                vm.isCalibrating -> "正在从教务同步教学周..."
                                else -> "正在调用 DeepSeek 识别通知..."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (vm.errorMessage.isNotBlank()) {
                    Surface(
                        shape = AppShapes.InnerCard,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = vm.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (vm.needsCalendarCalibration) {
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = { calibrateTeachingWeek() }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("刷新教务教学周")
                                }
                            }
                        }
                    }
                }

                }
            }

            // 4. 固定吸底主操作栏（加载长截图或大字体时依然始终触手可及）
            Surface(
                color = MaterialTheme.colorScheme.background,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 720.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            enabled = !vm.isSaving,
                            onClick = onBack,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("取消", maxLines = 1, softWrap = false)
                        }
                        if (readyPreview != null) {
                            Button(
                                enabled = !busy && (!readyPreview.needsClassConfirmation || vm.classConfirmed),
                                onClick = { saveReviewedNotice() },
                                modifier = Modifier.weight(1.6f)
                            ) {
                                if (vm.isSaving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("保存中...", maxLines = 1, softWrap = false)
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("确认保存到课表", maxLines = 1, softWrap = false)
                                }
                            }
                        } else {
                            Button(
                                enabled = !busy && keyConfigured && (vm.noticeText.isNotBlank() || vm.sourceBitmap != null),
                                onClick = { recognizeNotice() },
                                modifier = Modifier.weight(1.6f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (vm.isRecognizing) "识别中..." else "开始识别", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showKeyDialog) {
        NoticeKeyDialog(
            onDismiss = {
                showKeyDialog = false
                keyConfigured = keyStore.configured
            }
        )
    }
}

/**
 * 零重复分配的截图上下范围选择预览：
 * 始终渲染同一份解码图，使用覆盖层遮罩高亮将要发送的矩形范围，仅在点击识别时真正裁剪一次。
 */
@Composable
private fun NoticeImageCropPreview(
    bitmap: Bitmap,
    cropRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onCropChange: (ClosedFloatingPointRange<Float>) -> Unit
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val aspect = (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)).coerceIn(0.45f, 2.2f)
    val bounds = noticeCropPixelBounds(cropRange, bitmap.height)
    val startFraction = bounds.firstY.toFloat() / bitmap.height
    val endFraction = bounds.endYExclusive.toFloat() / bitmap.height
    val startPercent = (startFraction * 100).roundToInt()
    val endPercent = (endFraction * 100).roundToInt()
    val frameColor = MaterialTheme.colorScheme.primary

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 160.dp, max = 340.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .heightIn(max = 340.dp)
                    .aspectRatio(aspect, matchHeightConstraintsFirst = false)
            ) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = "已选通知截图，高亮框内为将发送的范围",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val topY = size.height * startFraction
                    val bottomY = size.height * endFraction
                    val scrim = Color.Black.copy(alpha = 0.56f)
                    if (topY > 0f) {
                        drawRect(
                            color = scrim,
                            topLeft = Offset.Zero,
                            size = Size(size.width, topY)
                        )
                    }
                    if (bottomY < size.height) {
                        drawRect(
                            color = scrim,
                            topLeft = Offset(0f, bottomY),
                            size = Size(size.width, size.height - bottomY)
                        )
                    }
                    val strokePx = 2.dp.toPx()
                    drawLine(frameColor, Offset(0f, topY), Offset(size.width, topY), strokeWidth = strokePx)
                    drawLine(frameColor, Offset(0f, bottomY), Offset(size.width, bottomY), strokeWidth = strokePx)
                    drawLine(frameColor, Offset(strokePx / 2, topY), Offset(strokePx / 2, bottomY), strokeWidth = strokePx)
                    drawLine(
                        frameColor,
                        Offset(size.width - strokePx / 2, topY),
                        Offset(size.width - strokePx / 2, bottomY),
                        strokeWidth = strokePx
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = L("拖动滑块框选通知区域（仅高亮部分会发送）", "Select the notice using the slider. Only the highlighted area is sent."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(8.dp))
            Text("$startPercent% – $endPercent%", style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        }
        RangeSlider(
            value = cropRange,
            onValueChange = { next ->
                val constrained = constrainNoticeCrop(cropRange, next)
                if (constrained != cropRange) onCropChange(constrained)
            },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun NoticePreviewCard(
    preview: NoticePreview,
    studentClass: String,
    classConfirmed: Boolean,
    enabled: Boolean,
    onClassConfirmedChange: (Boolean) -> Unit,
    onEditNotice: () -> Unit
) {
    TonalSurfaceCard(
        shape = AppShapes.Card,
        containerColor = defaultTonalCardColor(),
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = AppShapes.Pill,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = when {
                            preview.isRoomOnlyChange -> "更换教室"
                            preview.from != null && preview.from.week != preview.to.week -> "跨周调课"
                            preview.from != null -> "单次调课"
                            else -> "新增补课 / 实验"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                TextButton(enabled = enabled, onClick = onEditNotice) {
                    Text("返回修改")
                }
            }

            Text(
                text = preview.course,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold
            )

            Surface(
                shape = AppShapes.InnerCard,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (preview.classes.isNotEmpty()) {
                        PreviewInfoRow(
                            label = "适用班级",
                            value = preview.classes.joinToString("、") +
                                if (studentClass.isNotBlank()) "（已核对：$studentClass）" else ""
                        )
                    }
                    preview.from?.let { origin ->
                        PreviewInfoRow(
                            label = "原课安排",
                            value = "${origin.label}${preview.match?.location?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}"
                        )
                    }
                    PreviewInfoRow(
                        label = when {
                            preview.isRoomOnlyChange -> "变更后"
                            preview.from != null -> "调整至"
                            else -> "新增时段"
                        },
                        value = preview.to.label
                    )
                    PreviewInfoRow(
                        label = "上课教室",
                        value = if (preview.isRoomOnlyChange && preview.match?.location?.isNotBlank() == true) {
                            "${preview.match.location} → ${preview.room.ifBlank { "待定" }}"
                        } else {
                            preview.room.ifBlank { "待定" }
                        }
                    )
                    preview.match?.teacher?.takeIf { it.isNotBlank() }?.let { teacher ->
                        PreviewInfoRow(label = "任课教师", value = teacher)
                    }
                }
            }

            Text(
                text = if (preview.from != null) {
                    "仅调整这一次排课，教务原始课表和其他教学周不受影响；保存后可在课程详情中修改或一键还原。"
                } else {
                    "将作为本地新增课程加入第 ${preview.to.week} 周课表，不修改教务原始课表；保存后可在课程详情中编辑或删除。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (preview.needsClassConfirmation) {
                Surface(
                    shape = AppShapes.InnerCard,
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = enabled, role = Role.Checkbox) {
                                onClassConfirmedChange(!classConfirmed)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = classConfirmed,
                            onCheckedChange = null,
                            enabled = enabled
                        )
                        Text(
                            text = "当前未读取到你的学籍班级，我已核对本通知适用于我的班级（${preview.classes.joinToString("、")}）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 64.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}
