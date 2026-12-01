package com.glassous.betterhrbust.core.parser

import com.glassous.betterhrbust.core.model.PortalArticle
import com.glassous.betterhrbust.core.model.PortalAttachment
import com.glassous.betterhrbust.core.model.PortalBlock
import com.glassous.betterhrbust.core.model.PortalColumnResult
import com.glassous.betterhrbust.core.model.PortalListItem
import com.glassous.betterhrbust.core.model.PortalPager
import com.glassous.betterhrbust.core.model.PortalSpan
import com.glassous.betterhrbust.core.model.SkillTestResult
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import java.net.URL

/**
 * 教务处门户（/homepage）HTML 解析。
 *
 * 门户是 TRS 内容管理系统，没有 JSON 接口：
 * - 列表行结构不统一（有的带外层 div/span，有的没有），按 `<li>` 取块更稳；
 * - 搜索结果是 `tr.classicLookN` 表格，与列表页不同；
 * - 详情正文是 Word 粘贴的 HTML，含内联样式与危险标签。
 *
 * 与 web 端 `services/portal/parser.js` 语义对齐，但正文不走「清洗 HTML 字符串」，
 * 而是直接提取成 [PortalBlock] 结构：只取文本、链接、图片地址与表格单元格，
 * 天然免疫脚本 / 内联样式 / 事件属性，也让 Compose 侧零依赖渲染。
 */
object PortalParsers {

    /** 门户站内相对地址解析基准（与教务同 host，不同 path） */
    const val BASE_FOR_URL = "http://jwzx.hrbust.edu.cn/homepage/"

    private val SESSION_ID_REGEX = Regex(";jsessionid=[^?&#]*", RegexOption.IGNORE_CASE)
    private val BLOCK_TAGS = setOf(
        "p", "div", "section", "article", "center", "blockquote", "pre",
        "table", "ul", "ol", "img", "hr",
        "h1", "h2", "h3", "h4", "h5", "h6"
    )
    private val SKIP_TAGS = setOf(
        "script", "style", "iframe", "object", "embed", "form", "input",
        "button", "textarea", "select", "noscript", "meta", "link"
    )
    private val ATTACHMENT_EXT_REGEX =
        Regex(""".*\.(pdf|docx?|xlsx?|pptx?|zip|rar)(\?.*)?$""", RegexOption.IGNORE_CASE)

    // ---------------------------------------------------------------- 路径

    /** 去掉实体与 `;jsessionid=`，得到可再次请求的地址 */
    fun cleanHref(href: String): String =
        Parser.unescapeEntities(href, false).replace(SESSION_ID_REGEX, "").trim()

    /** 文本化：解实体、去不换行空格、压缩空白 */
    fun normalizeText(raw: String): String =
        Parser.unescapeEntities(raw, false)
            .replace('\u00A0', ' ')
            .replace('\u3000', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()

    /** 相对地址 → 绝对地址；非法地址返回空串 */
    fun absoluteUrl(raw: String, base: String = BASE_FOR_URL): String {
        val value = cleanHref(raw)
        if (value.isEmpty()) return ""
        if (value.startsWith("#")) return ""
        if (value.startsWith("javascript:", true) ||
            value.startsWith("data:", true) ||
            value.startsWith("mailto:", true)
        ) return ""
        if (value.startsWith("http://", true) || value.startsWith("https://", true)) return value
        return try {
            URL(URL(base), value).toString()
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * 绝对地址 → 客户端可请求的路径：
     * 站内门户地址收敛为 `homepage/…`（[com.glassous.betterhrbust.core.network.AcademicHttpClient] 认可的前缀），
     * 校外地址原样返回，交给系统浏览器。
     */
    fun toRequestPath(absolute: String): String {
        if (absolute.isEmpty()) return ""
        val path: String
        val query: String?
        try {
            val uri = java.net.URI(absolute)
            path = uri.rawPath ?: return absolute
            query = uri.rawQuery
        } catch (_: Exception) {
            return absolute
        }
        if (!path.startsWith("/homepage/")) return absolute
        val suffix = path.removePrefix("/homepage/")
        return "homepage/$suffix" + (query?.let { "?$it" } ?: "")
    }

    private fun requestPath(el: Element, attr: String): String =
        toRequestPath(absoluteUrl(el.attr(attr), BASE_FOR_URL))

    // ---------------------------------------------------------------- 列表

    /** 解析列表页：条目 + 分页信息 */
    fun parseList(html: String): PortalColumnResult {
        val doc = Jsoup.parse(html, BASE_FOR_URL)
        val items = mutableListOf<PortalListItem>()

        for (li in doc.select("li")) {
            // 嵌套列表只取叶子 li，避免父级重复收录子项（Jsoup 的 select 会包含元素自身）
            if (li.select("li").any { it !== li }) continue
            val anchor = li.selectFirst("a[href]") ?: continue
            val absolute = absoluteUrl(anchor.attr("href"), BASE_FOR_URL)
            if (absolute.isEmpty()) continue
            val isArticle = Regex("articleId=\\d+").containsMatchIn(absolute)
            val isNews = Regex("^https?://news\\.hrbust\\.edu\\.cn/", RegexOption.IGNORE_CASE)
                .containsMatchIn(absolute)
            if (!isArticle && !isNews) continue

            val date = Regex("\\d{4}-\\d{2}-\\d{2}").find(normalizeText(li.text()))?.value ?: continue
            val title = normalizeText(anchor.text())
            if (title.isEmpty()) continue

            items.add(
                PortalListItem(
                    articleId = Regex("articleId=(\\d+)").find(absolute)?.groupValues?.get(1).orEmpty(),
                    columnId = Regex("columnId=(\\d+)").find(absolute)?.groupValues?.get(1).orEmpty(),
                    title = title,
                    date = date,
                    href = toRequestPath(absolute),
                    external = isNews
                )
            )
        }

        val text = normalizeText(doc.text())
        val summary = Regex(
            """共\s*([\d,]+)\s*条[\s\S]{0,60}?(\d+)\s*/\s*(\d+)\s*页"""
        ).find(text)
        val pager = summary?.let {
            PortalPager(
                total = it.groupValues[1].replace(",", "").toIntOrNull() ?: 0,
                page = it.groupValues[2].toIntOrNull() ?: 1,
                pageCount = it.groupValues[3].toIntOrNull() ?: 1
            )
        }

        return PortalColumnResult(
            items = items,
            pager = pager,
            nextOn = Regex("forward\\(on\\)\\.gif", RegexOption.IGNORE_CASE).containsMatchIn(html)
        )
    }

    /** 解析搜索结果（tr.classicLookN：标题 | 栏目 | 日期 | 浏览次数） */
    fun parseSearch(html: String): List<PortalListItem> {
        val doc = Jsoup.parse(html, BASE_FOR_URL)
        val dateRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")
        val items = mutableListOf<PortalListItem>()

        for (row in doc.select("tr")) {
            if (!row.className().startsWith("classicLook")) continue
            val anchor = row.selectFirst("a[href]") ?: continue
            val absolute = absoluteUrl(anchor.attr("href"), BASE_FOR_URL)
            if (!Regex("articleId=\\d+").containsMatchIn(absolute)) continue
            val title = normalizeText(anchor.text())
            if (title.isEmpty()) continue

            val cells = row.select("td").map { normalizeText(it.text()) }
            items.add(
                PortalListItem(
                    articleId = Regex("articleId=(\\d+)").find(absolute)?.groupValues?.get(1).orEmpty(),
                    columnId = Regex("columnId=(\\d+)").find(absolute)?.groupValues?.get(1).orEmpty(),
                    title = title,
                    date = cells.firstOrNull { dateRegex.matches(it) }.orEmpty(),
                    href = toRequestPath(absolute),
                    column = cells.getOrNull(1).orEmpty()
                )
            )
        }
        return items
    }

    // ---------------------------------------------------------------- 详情

    /** 解析文章详情；外链文章只有标题与日期，由页面提供「打开原文」 */
    fun parseArticle(
        html: String,
        sourceUrl: String = "",
        external: Boolean = false,
        note: String = ""
    ): PortalArticle {
        val doc = Jsoup.parse(html, BASE_FOR_URL)
        val plain = normalizeText(doc.text())
        val title = normalizeText(doc.title())
        val date = Regex("发布日期[：:]\\s*([\\d-]+)").find(plain)?.groupValues?.get(1).orEmpty()
        val views = Regex("浏览次数[：:]\\s*(\\d+)").find(plain)?.groupValues?.get(1).orEmpty()

        val container = doc.getElementById("thirdcontent")
        if (container == null) {
            return PortalArticle(
                title = title,
                date = date,
                views = views,
                external = external,
                note = note.ifBlank { "该文章正文不在门户开放，请打开原文查看。" },
                sourceUrl = sourceUrl
            )
        }

        stripChrome(container, title)
        val attachments = collectAttachments(container)
        return PortalArticle(
            title = title,
            date = date,
            views = views,
            blocks = collectBlocks(container),
            attachments = attachments,
            external = external,
            note = note,
            sourceUrl = sourceUrl
        )
    }

    /**
     * 解析单篇栏目（`info.do?columnId=…`）。
     *
     * 这类栏目没有文章列表，正文在 `#article` 里；「组织机构 / 工作职责 / 工作流程 /
     * 专业设置 / 管理文件」都是这个结构。专业设置只有一张表格图片，因此判空时
     * 不能只看文本，还要看是否存在图片 / 表格。
     */
    fun parseColumnArticle(html: String): PortalArticle? {
        val doc = Jsoup.parse(html, BASE_FOR_URL)
        val article = doc.getElementById("article") ?: return null

        val title = normalizeText(article.selectFirst("h2")?.text().orEmpty())
        val info = doc.getElementById("articleInfo")
        val infoText = normalizeText(info?.text().orEmpty())
        val articleText = normalizeText(article.text())
        val date = Regex("发布日期[：:]\\s*([\\d-]+)")
            .find(infoText.ifBlank { articleText })?.groupValues?.get(1).orEmpty()
        val views = Regex("浏览次数[：:]\\s*(\\d+)")
            .find(infoText.ifBlank { articleText })?.groupValues?.get(1).orEmpty()

        article.selectFirst("h2")?.remove()
        info?.remove()
        article.select("hr").forEach { it.remove() }

        // 部分栏目正文首段重复一次标题，浮层头部已展示，去掉
        val firstParagraph = article.selectFirst("p")
        if (firstParagraph != null && title.isNotEmpty() &&
            normalizeText(firstParagraph.text()) == title
        ) {
            firstParagraph.remove()
        }

        val hasContent = normalizeText(article.text()).isNotEmpty() ||
            article.selectFirst("img, table, iframe") != null
        if (!hasContent) return null

        return PortalArticle(
            title = title,
            date = date,
            views = views,
            blocks = collectBlocks(article),
            attachments = collectAttachments(article)
        )
    }

    /** 去掉正文里重复的页面装饰：面包屑、发布/浏览元信息、编辑器装饰图标 */
    private fun stripChrome(container: Element, title: String) {
        val removable = mutableListOf<Element>()
        for (el in container.select("div, p, li")) {
            // 正文容器自身也是 div，必须跳过；只处理无块级子元素的叶子块
            if (el === container) continue
            if (el.children().any { it.tagName().lowercase() in BLOCK_TAGS }) continue
            val text = normalizeText(el.text())
            if (text.isEmpty() || text.length > 300) continue
            val isChrome = text.contains("您当前的位置") ||
                (title.isNotEmpty() && text == title) ||
                (Regex("发布日期[：:]").containsMatchIn(text) && text.length < 80) ||
                (Regex("浏览次数[：:]").containsMatchIn(text) && text.length < 80)
            if (isChrome) removable.add(el)
        }
        removable.forEach { it.remove() }
        container.select("img").forEach { image ->
            val src = image.attr("src")
            if (src.contains("fckeditor", true) && src.contains(".gif", true)) image.remove()
        }
    }

    private fun collectAttachments(container: Element): List<PortalAttachment> {
        val result = mutableListOf<PortalAttachment>()
        val seen = mutableSetOf<String>()
        for (anchor in container.select("a[href]")) {
            val raw = cleanHref(anchor.attr("href"))
            if (raw.isEmpty()) continue
            val isFile = raw.contains("downloadTheolFile", true) ||
                ATTACHMENT_EXT_REGEX.matches(raw)
            if (!isFile) continue
            val path = toRequestPath(absoluteUrl(raw, BASE_FOR_URL))
            if (path.isEmpty() || !seen.add(path)) continue
            result.add(
                PortalAttachment(
                    name = normalizeText(anchor.text()).ifEmpty { "附件" },
                    href = path
                )
            )
        }
        return result
    }

    // ---------------------------------------------------------------- 正文块

    /** 把正文容器拆成块级结构，交给 Compose 渲染 */
    fun collectBlocks(container: Element): List<PortalBlock> {
        val blocks = mutableListOf<PortalBlock>()
        val pending = mutableListOf<PortalSpan>()

        fun flush() {
            if (pending.isEmpty()) return
            blocks.add(PortalBlock.Paragraph(pending.toList()))
            pending.clear()
        }

        fun walk(element: Element) {
            for (node in element.childNodes()) {
                when (node) {
                    is TextNode -> {
                        val text = normalizeText(node.text())
                        if (text.isNotEmpty()) pending.add(PortalSpan(text))
                    }

                    is Element -> {
                        when (val tag = node.tagName().lowercase()) {
                            "br" -> flush()

                            "h1", "h2", "h3", "h4", "h5", "h6" -> {
                                flush()
                                val spans = inlineSpans(node)
                                if (spans.isNotEmpty()) {
                                    blocks.add(PortalBlock.Heading(tag[1].digitToIntOrNull() ?: 3, spans))
                                }
                            }

                            "ul", "ol" -> {
                                flush()
                                val items = node.children()
                                    .filter { it.tagName().equals("li", true) }
                                    .map { inlineSpans(it) }
                                    .filter { it.isNotEmpty() }
                                if (items.isNotEmpty()) blocks.add(PortalBlock.BulletList(items))
                            }

                            "table" -> {
                                flush()
                                val table = parseTable(node)
                                if (table.header.isNotEmpty() || table.rows.isNotEmpty()) {
                                    blocks.add(table)
                                }
                            }

                            "img" -> {
                                flush()
                                val src = requestPath(node, "src")
                                if (src.isNotEmpty()) {
                                    blocks.add(PortalBlock.Image(src, node.attr("alt")))
                                }
                            }

                            "hr" -> {
                                flush()
                                blocks.add(PortalBlock.Divider)
                            }

                            in SKIP_TAGS -> Unit

                            // p/div/section 可能直接嵌入块级子元素（表格、图片、列表）
                            "p", "div", "section", "article", "center", "blockquote", "pre" -> {
                                if (node.children().any { it.tagName().lowercase() in BLOCK_TAGS }) {
                                    flush()
                                    walk(node)
                                } else {
                                    val spans = inlineSpans(node)
                                    if (spans.isNotEmpty()) {
                                        flush()
                                        blocks.add(PortalBlock.Paragraph(spans))
                                    }
                                }
                            }

                            else -> pending.addAll(inlineSpans(node))
                        }
                    }
                }
            }
        }

        walk(container)
        flush()
        return blocks
    }

    private fun inlineSpans(element: Element): List<PortalSpan> {
        val out = mutableListOf<PortalSpan>()
        appendInline(element, bold = false, link = "", out = out)
        return out
    }

    private fun appendInline(
        element: Element,
        bold: Boolean,
        link: String,
        out: MutableList<PortalSpan>
    ) {
        for (node in element.childNodes()) {
            when (node) {
                is TextNode -> {
                    val text = node.text().replace('\u00A0', ' ').replace('\u3000', ' ')
                    if (text.isNotEmpty()) out.add(PortalSpan(text = text, bold = bold, link = link))
                }

                is Element -> when (node.tagName().lowercase()) {
                    "br" -> out.add(PortalSpan(text = "\n", bold = bold, link = link))
                    "strong", "b" -> appendInline(node, true, link, out)
                    "a" -> {
                        val href = requestPath(node, "href")
                        appendInline(node, bold, href, out)
                    }
                    in SKIP_TAGS -> Unit
                    else -> appendInline(node, bold, link, out)
                }
            }
        }
    }

    private fun parseTable(table: Element): PortalBlock.Table {
        var header: List<String> = emptyList()
        val rows = mutableListOf<List<String>>()
        for (tr in tableRows(table)) {
            val th = tr.select("th").map { normalizeText(it.text()) }
            val td = tr.select("td").map { normalizeText(it.text()) }
            if (th.isNotEmpty() && header.isEmpty()) {
                header = th
                continue
            }
            if (td.isEmpty()) continue
            if (td.all { it.isEmpty() }) continue
            rows.add(td)
        }
        return PortalBlock.Table(header = header, rows = rows)
    }

    /** 只取本层表格行，避免嵌套表格的 tr 被重复收录 */
    private fun tableRows(table: Element): List<Element> {
        val rows = mutableListOf<Element>()
        for (child in table.children()) {
            when (child.tagName().lowercase()) {
                "tr" -> rows.add(child)
                "thead", "tbody", "tfoot" ->
                    rows.addAll(child.children().filter { it.tagName().equals("tr", true) })
            }
        }
        return rows
    }

    // ---------------------------------------------------------------- 等级考试

    /** 等级考试成绩：教务返回普通表格，取第一张带表头（th ≥ 2）的表 */
    fun parseSkillTestScores(html: String): SkillTestResult {
        val doc: Document = Jsoup.parse(html)
        for (table in doc.select("table")) {
            val headers = table.select("th").map { normalizeText(it.text()) }.filter { it.isNotEmpty() }
            if (headers.size < 2) continue
            val rows = table.select("tr")
                .map { tr -> tr.select("td").map { normalizeText(it.text()) } }
                .filter { cells -> cells.size >= 2 && cells.any { it.isNotEmpty() } }
            if (rows.isNotEmpty()) return SkillTestResult(headers = headers, rows = rows)
        }
        return SkillTestResult()
    }
}
