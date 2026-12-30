package com.glassous.betterhrbust.feature.program

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.util.PlanCourseHit

@Composable
internal fun PlanSearchField(query: String, change: (String) -> Unit) {
    OutlinedTextField(value = query, onValueChange = change, singleLine = true,
        label = { Text(L("搜索课组、课程名或课程号", "Search group, course, or code")) }, modifier = Modifier.fillMaxWidth(),
        trailingIcon = if (query.isEmpty()) null else { { TextButton(onClick = {change("")}) { Text(L("清除", "Clear")) } } })
}

internal fun LazyListScope.planSearchResults(hits: List<PlanCourseHit>) {
    item(key = "plan_search_summary") {
        Text(if (hits.isEmpty()) L("没有匹配的课组或课程", "No matching groups or courses") else L("找到 ${hits.size} 个课组", "${hits.size} groups found"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    hits.forEachIndexed { i, hit ->
        item(key = "plan_search_group_$i") {
            Text(hit.group.name.ifBlank { L("未命名课组", "Untitled Group") }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        if (hit.courses.isEmpty()) item(key = "plan_search_empty_$i") { Text(L("课组未列课程", "No courses listed"), style = MaterialTheme.typography.bodyMedium) }
        itemsIndexed(hit.courses, key = { j, _ -> "plan_search_${i}_$j" }) { _, course ->
            ListItem(headlineContent = { Text(course.name.ifBlank { L("未命名课程", "Untitled Course") }) },
                supportingContent = { Text(course.code.ifBlank { L("未列课程号", "No code") }) })
        }
    }
}
