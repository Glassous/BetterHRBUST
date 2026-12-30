package com.glassous.betterhrbust.feature.portal

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.model.PortalArticle
import com.glassous.betterhrbust.core.ui.components.AdaptiveDetailLayout
import com.glassous.betterhrbust.core.util.ExternalLinks
import com.glassous.betterhrbust.data.repository.PortalCatalog
import com.glassous.betterhrbust.data.repository.Resource

/** Keep the source list interactive. Changing the selection cancels the previous request. */
@Composable
internal fun PortalReaderLayout(
    modifier: Modifier,
    articleId: String?,
    onDismiss: () -> Unit,
    page: PortalCatalog.StaticPage? = null,
    main: @Composable BoxScope.() -> Unit
) {
    val context = LocalContext.current
    val repository = remember { BetterHrbustApp.instance.portalRepository }
    var retry by remember { mutableIntStateOf(0) }
    var result by remember(articleId, page) { mutableStateOf<Resource<PortalArticle>>(Resource.Loading) }
    LaunchedEffect(articleId, page, retry) {
        result = Resource.Loading
        if (articleId != null) {
            repository.article(articleId).collect { result = it }
        } else if (page != null) {
            repository.columnPage(page.columnId).collect { response ->
                when (response) {
                    Resource.Loading -> result = Resource.Loading
                    is Resource.Error -> result = Resource.Error(response.message)
                    is Resource.Success -> {
                        val inline = response.data.article
                        val firstId = response.data.items.firstOrNull()?.articleId.orEmpty()
                        when {
                            inline != null -> result = Resource.Success(inline)
                            firstId.isNotBlank() -> repository.article(firstId).collect { result = it }
                            else -> result = Resource.Success(PortalArticle(
                                title = page.name,
                                note = AppLocale.tr(context, "该栏目暂无独立文章，内容以教务处官网为准。", "No standalone article for this section. Refer to the official website."),
                                sourceUrl = "homepage/info.do?columnId=${page.columnId}"
                            ))
                        }
                    }
                }
            }
        }
    }
    AdaptiveDetailLayout(
        selection = if (articleId != null || page != null) (articleId ?: page?.key) to result else null,
        modifier = modifier,
        detail = { (_, snapshot), inPane ->
            PortalArticleSheet(
                inPane = inPane,
                article = (snapshot as? Resource.Success)?.data,
                loading = snapshot is Resource.Loading,
                error = (snapshot as? Resource.Error)?.message.orEmpty(),
                onRetry = { retry++ },
                onDismiss = onDismiss,
                onOpenExternal = { url -> ExternalLinks.open(context, url) }
            )
        }
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 1120.dp).fillMaxSize(), content = main)
        }
    }
}
