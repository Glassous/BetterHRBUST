package com.glassous.betterhrbust.feature.resources

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.ui.AppTextFieldShape
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.registerInputField
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import org.json.JSONObject

@Composable
fun ResourcesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val catalog = remember { runCatching {
        JSONObject(context.assets.open("resources.json").bufferedReader().use { it.readText() })
    } }
    val items = remember(catalog) { catalog.getOrNull()?.getJSONArray("items")?.let { array ->
        (0 until array.length()).map { index -> val row = array.getJSONObject(index); val files = row.getJSONArray("attachments")
            ResourceItem(row.getString("id"), row.getString("title"), row.getString("category"), row.getString("date"), row.getString("url"),
                (0 until files.length()).map { file -> val attachment = files.getJSONObject(file); ResourceFile(attachment.getString("title"), attachment.getString("url")) })
        }
    }.orEmpty() }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val filtered = remember(items, query, category) { searchPublicCatalog(items, query, category) }
    fun open(url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme !in listOf("http", "https") || uri.host?.endsWith(".hrbust.edu.cn") != true) { error = AppLocale.tr(context, "资料地址不属于学校网站", "URL is not a university website"); return }
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.onFailure { error = AppLocale.tr(context, "无法打开浏览器：${it.message}", "Failed to open browser: ${it.message}") }
    }
    // 固定顶栏：标题与返回按钮不随内容滚动，列表滚起来后顶栏底色转为不透明
    val listState = rememberLazyListState()
    PageBackdropBox(
        modifier = Modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = L("资料查找", "Resources"), onBack = onBack) }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = pageTopBarTopPadding(),
                bottom = LocalBottomContentInset.current + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    shape = AppShapes.Card,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            L("教务处公开资料目录，原文与附件在学校网站打开。", "Public resources from Academic Affairs. Originals and attachments open on the university site."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text(L("搜索标题或附件名：学生证、缓考…", "Search title or attachment…")) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .registerInputField(),
                            shape = AppTextFieldShape
                        )
                        Text(
                            L("${filtered.size} 条结果 · 索引更新 ${catalog.getOrNull()?.optString("updatedAt")?.take(10).orEmpty()}", "${filtered.size} results · Updated ${catalog.getOrNull()?.optString("updatedAt")?.take(10).orEmpty()}"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (catalog.isFailure) {
                            Text(L("资料索引读取失败", "Failed to load resource index"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        }
                        if (error.isNotBlank()) {
                            Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            item { LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(selected = category.isBlank(), onClick = { category = "" }, label = { Text(L("全部", "All")) }, shape = AppShapes.Pill) }
                items(items.map { it.category }.distinct()) { name -> FilterChip(selected = category == name, onClick = { category = name }, label = { Text(name) }, shape = AppShapes.Pill) }
            } }
            items(filtered, key = { it.category + it.id }) { row ->
                Card(
                    Modifier.fillMaxWidth(),
                    shape = AppShapes.Card,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        row.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "${row.category} · ${row.date}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = { open(row.url) }, shape = AppShapes.Pill) { Text(L("查看学校原文", "View Original")) }
                    row.files.forEach { file -> TextButton(onClick = { open(file.url) }, shape = AppShapes.Pill) { Text("↓ ${file.title.ifBlank { L("附件", "Attachment") }}") } }
                } }
            }
            if (filtered.isEmpty() && catalog.isSuccess) {
                item {
                    Text(
                        L("未找到匹配资料，请尝试其他关键词或分类。", "No matching resources. Try another keyword or category."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item {
                TextButton(
                    onClick = {
                        open("${com.glassous.betterhrbust.BetterHrbustApp.instance.httpClient.currentHomepageBaseUrl()}info.do?columnId=344")
                    },
                    shape = AppShapes.Pill
                ) { Text(L("打开教务处资料下载原站", "Open Downloads Page")) }
            }
        }
    }
}
