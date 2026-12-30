package com.glassous.betterhrbust.feature.exams

import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.util.ExamCalendarExport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Explicit share action: create an ICS file, without writing to any calendar account. */
@Composable
internal fun ExamCalendarShareButton(exams: List<ExamItem>, label: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val records = remember(exams) { exams.map { ExamCalendarExport.Exam(it.courseName, it.time, it.location, it.property) } }
    val valid = remember(records) { records.count { ExamCalendarExport.event(it) != null } }
    var busy by remember { mutableStateOf(false) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            enabled = valid > 0 && !busy,
            onClick = {
                busy = true
                scope.launch {
                    try {
                        val file = withContext(Dispatchers.IO) {
                            val directory = File(context.cacheDir, "exam-calendar-exports")
                            if (!directory.isDirectory && !directory.mkdirs()) error("无法创建日历文件目录")
                            // Only our own old cached exports are removed, not files in Downloads.
                            val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
                            directory.listFiles()?.filter { it.name.startsWith("bth-exam-") && it.name.endsWith(".ics") && it.lastModified() < cutoff }
                                ?.forEach { it.delete() }
                            val output = ExamCalendarExport.build(records)
                            check(output.exported > 0)
                            File.createTempFile("bth-exam-", ".ics", directory).apply { writeText(output.calendar, Charsets.UTF_8) }
                        }
                        val uri = FileProvider.getUriForFile(context, context.packageName + ".examcalendar.files", file)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/calendar"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            clipData = ClipData.newUri(context.contentResolver, "考试日历", uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(send, "分享考试日历").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        Toast.makeText(context, "未能导出日历文件，请稍后重试", Toast.LENGTH_SHORT).show()
                    } finally {
                        busy = false
                    }
                }
            }
        ) {
            Text(if (busy) "正在准备日历…" else "$label · ${valid} 场")
        }
        if (valid < records.size) {
            Text(
                "${records.size - valid} 场缺少有效考试日期或时间，暂不导出",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
