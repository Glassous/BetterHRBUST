package com.glassous.betterhrbust.core.model

import kotlinx.serialization.Serializable

/**
 * 教务处门户模型（/homepage 公开站）。
 *
 * 与教务业务模型刻意分开：门户是 TRS 内容管理系统，没有 JSON 接口，数据全部来自 HTML 解析。
 * 正文不保留原始 HTML，而是解析成 [PortalBlock] 结构，交给 Compose 直接渲染——
 * 既避免引入 HTML-in-Compose 依赖与白名单清洗器，也不会把脚本 / 内联样式带进界面。
 */

/** 信息流条目（公告 / 新闻 / 成果 / 双创 / 搜索结果共用） */
@Serializable
data class PortalListItem(
    val articleId: String = "",
    val columnId: String = "",
    val title: String = "",
    val date: String = "",
    /** 已归一化的站内路径（不含 ;jsessionid），外链保持绝对地址 */
    val href: String = "",
    /** 发布在校级新闻网等外部站点，门户只收录标题与日期 */
    val external: Boolean = false,
    /** 搜索结果里的所属栏目名 */
    val column: String = ""
)

@Serializable
data class PortalPager(
    val total: Int = 0,
    val page: Int = 1,
    val pageCount: Int = 1
)

/** 栏目查询结果；[article] 仅单篇栏目（info.do）有值 */
@Serializable
data class PortalColumnResult(
    val columnId: Int = 0,
    /** 服务端下发的栏目名（`subColumnBar`），本地配置可能过期 */
    val title: String = "",
    val items: List<PortalListItem> = emptyList(),
    val pager: PortalPager? = null,
    val nextOn: Boolean = false,
    val article: PortalArticle? = null,
    /** true 表示 infoArticleList 为空、回退到 info.do 取得的单篇栏目 */
    val fromSingleColumn: Boolean = false
)

/**
 * 资料下载分组。
 *
 * 门户的 344 是「聚合栏目」：`infoArticleList` 下没有直属文章（共 0 条），
 * 必须按子栏目逐个拉取再分组，名称以服务端 `subColumnBar` 为准（本地配置可能过期）。
 */
@Serializable
data class PortalDownloadGroup(
    val columnId: Int = 0,
    val name: String = "",
    val items: List<PortalListItem> = emptyList()
)

/** The public download page distinguishes an empty successful column from an unavailable one. */
@Serializable
data class PortalDownloadsResult(
    val groups: List<PortalDownloadGroup> = emptyList(),
    val failedGroups: List<String> = emptyList()
)

@Serializable
data class PortalAttachment(
    val name: String = "",
    val href: String = ""
)

@Serializable
data class PortalArticle(
    val title: String = "",
    val date: String = "",
    val views: String = "",
    val blocks: List<PortalBlock> = emptyList(),
    val attachments: List<PortalAttachment> = emptyList(),
    val external: Boolean = false,
    /** 占位说明（例如内容在校级新闻网、栏目暂无独立文章） */
    val note: String = "",
    /** 原文地址，供「在浏览器打开原文」 */
    val sourceUrl: String = ""
)

/** 门户正文行内片段：粗体与链接按 span 粒度保留 */
@Serializable
data class PortalSpan(
    val text: String = "",
    val bold: Boolean = false,
    val link: String = ""
)

/** 门户正文块级结构（段落 / 标题 / 列表 / 表格 / 图片 / 分割线） */
@Serializable
sealed interface PortalBlock {
    @Serializable
    data class Heading(
        val level: Int = 2,
        val spans: List<PortalSpan> = emptyList()
    ) : PortalBlock

    @Serializable
    data class Paragraph(
        val spans: List<PortalSpan> = emptyList()
    ) : PortalBlock

    @Serializable
    data class BulletList(
        val items: List<List<PortalSpan>> = emptyList()
    ) : PortalBlock

    @Serializable
    data class Table(
        val header: List<String> = emptyList(),
        val rows: List<List<String>> = emptyList()
    ) : PortalBlock

    @Serializable
    data class Image(
        val src: String = "",
        val alt: String = ""
    ) : PortalBlock

    @Serializable
    data object Divider : PortalBlock
}



