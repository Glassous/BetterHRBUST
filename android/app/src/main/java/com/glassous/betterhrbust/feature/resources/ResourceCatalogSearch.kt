package com.glassous.betterhrbust.feature.resources

import java.text.Normalizer
import java.util.Locale

internal data class ResourceFile(val title: String, val url: String)
internal data class ResourceItem(val id: String, val title: String, val category: String, val date: String, val url: String, val files: List<ResourceFile>)

private fun searchKey(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC)
    .trim().lowercase(Locale.ROOT)

internal fun searchPublicCatalog(items: List<ResourceItem>, query: String, category: String): List<ResourceItem> {
    val term = searchKey(query)
    return items.mapNotNull { row ->
        when {
            category.isNotBlank() && row.category != category -> null
            term.isEmpty() || term in searchKey(row.title) -> row
            else -> row.files.filter { term in searchKey(it.title) }
                .takeIf { it.isNotEmpty() }?.let { row.copy(files = it) }
        }
    }
}
