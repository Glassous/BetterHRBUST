package com.glassous.betterhrbust.feature.courses

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.util.CourseMaterialLinks
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.core.util.MyCourseItem
import com.glassous.glescompose.sheet.FloatingBottomSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
internal fun CourseMaterialsSheet(course:MyCourseItem, sameName:Boolean, onDismiss:()->Unit, onDirectory:()->Unit) {
    val ctx=LocalContext.current
    val opener=LocalUriHandler.current
    val links=remember(course.name) { CourseMaterialLinks.community(course.name) }
    val results by produceState<Result<Pair<String,List<CourseMaterialLinks.Article>>>?>(null,ctx,course.id,course.name) {
        value=withContext(Dispatchers.IO) { runCatching {
            val root=JSONObject(ctx.assets.open("resources.json").bufferedReader().use {it.readText()})
            val rows=root.getJSONArray("items")
            val source=(0 until rows.length()).map { i ->
                val row=rows.getJSONObject(i)
                val files=row.optJSONArray("attachments")
                CourseMaterialLinks.Article(row.getString("title"), row.getString("url"),
                    (0 until (files?.length() ?: 0)).map { files!!.getJSONObject(it).optString("title") })
            }
            root.optString("updatedAt").take(10) to CourseMaterialLinks.school(course.id,course.name,source)
        } }
    }
    FloatingBottomSheet(onDismissRequest=onDismiss,containerColor=defaultTonalCardColor()) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=20.dp)
            .padding(top=handleTopInset,bottom=22.dp), verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(course.name.ifBlank {"课程资料"},style=MaterialTheme.typography.titleLarge)
            if(course.id.isNotBlank()) Text("课程号 ${course.id}",style=MaterialTheme.typography.labelMedium)
            Text("理工猫咖 · 同学分享",style=MaterialTheme.typography.titleMedium)
            Text(if(sameName)"名录里有同名课程；到猫咖后请核对班级。" else "按课名查找，在浏览器打开。",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            links.chunked(2).forEach { pair -> Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                pair.forEach { link ->
                    val action:()->Unit={ runCatching {opener.openUri(link.url)}.onFailure {
                        Toast.makeText(ctx,"打不开浏览器",Toast.LENGTH_SHORT).show()
                    }; Unit }
                    if(link.label=="历年真题") FilledTonalButton(onClick=action,modifier=Modifier.weight(1f)) {Text(link.label)}
                    else OutlinedButton(onClick=action,modifier=Modifier.weight(1f)) {Text(link.label)}
                }
            } }
            if(links.isEmpty()) Text("缺少课名，无法按课程搜索猫咖。")
            HorizontalDivider()
            Text("教务处 · 公开目录",style=MaterialTheme.typography.titleMedium)
            val result=results
            when {
                result==null -> Text("正在读本地索引…",style=MaterialTheme.typography.bodySmall)
                result.isFailure -> Text("公开索引未能读取。",style=MaterialTheme.typography.bodySmall)
                else -> {
                    val (date, matches)=result.getOrThrow()
                    Text("本地索引 · $date",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    if(matches.isEmpty()) Text("没有与完整课名或课程号匹配的资料。",style=MaterialTheme.typography.bodySmall)
                    matches.forEach { item -> TextButton(onClick={ExternalLinks.open(ctx,item.url)}) {Text(item.title)} }
                }
            }
            TextButton(onClick=onDirectory) {Text("浏览教务处全部资料")}
        }
    }
}
