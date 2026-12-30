package com.glassous.betterhrbust.feature.program

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.util.PlanCourseHit

@Composable
internal fun PlanSearchField(query: String, change: (String) -> Unit) {
    OutlinedTextField(value = query, onValueChange = change, singleLine = true,
        label = { Text("搜索课组、课程名或课程号") }, modifier = Modifier.fillMaxWidth(),
        trailingIcon = if (query.isEmpty()) null else { { TextButton(onClick = {change("")}) { Text("清除") } } })
}

internal fun LazyListScope.planSearchResults(hits: List<PlanCourseHit>) {
    item(key = "plan_search_summary") {
        Text(if (hits.isEmpty()) "没有匹配的课组或课程" else "找到 ${hits.size} 个课组", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    hits.forEachIndexed { i, hit ->
        item(key = "plan_search_group_$i") {
            Text(hit.group.name.ifBlank { "未命名课组" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        if (hit.courses.isEmpty()) item(key = "plan_search_empty_$i") { Text("课组未列课程", style = MaterialTheme.typography.bodyMedium) }
        itemsIndexed(hit.courses, key = { j, _ -> "plan_search_${i}_$j" }) { _, course ->
            ListItem(headlineContent = { Text(course.name.ifBlank { "未命名课程" }) },
                supportingContent = { Text(course.code.ifBlank { "未列课程号" }) })
        }
    }
}
