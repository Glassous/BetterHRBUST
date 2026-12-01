package com.glassous.betterhrbust.data.repository

/**
 * 教务处门户（/homepage）栏目常量。
 *
 * 门户导航是 `javascript:showColumn(...)`，没有真实 href，栏目只能按 columnId 维护。
 * 集中放在这里，避免散落到页面与解析器里；数值与 web 端保持完全一致。
 */
object PortalCatalog {

    /** 信息流栏目（带分页） */
    data class Column(val id: Int, val name: String, val per: Int)

    val NOTICES = Column(id = 354, name = "教务公告", per = 8)
    val NEWS = Column(id = 355, name = "教学新闻", per = 6)
    val HOT = Column(id = 353, name = "热点新闻", per = 4)
    val ACHIEVEMENTS = Column(id = 3981, name = "教学成果", per = 4)
    val INNOVATION = Column(id = 4055, name = "创新创业", per = 6)

    /** 资料下载聚合栏目：其下没有直属文章，按子栏目分组展示 */
    const val DOWNLOADS_COLUMN_ID = 344

    /** 资料下载子栏目（顺序即页面展示顺序） */
    data class DownloadGroup(val id: Int, val name: String)

    val DOWNLOAD_GROUPS: List<DownloadGroup> = listOf(
        DownloadGroup(442, "教学大纲模板"),
        DownloadGroup(445, "竞赛与期刊"),
        DownloadGroup(3508, "多媒体教室"),
        DownloadGroup(3519, "实验室"),
        DownloadGroup(443, "出国与四六级"),
        DownloadGroup(3271, "网络教学平台"),
        DownloadGroup(444, "学生证与缓考"),
        DownloadGroup(2730, "成果奖励"),
        DownloadGroup(2334, "毕业证明"),
        DownloadGroup(2106, "调课动画"),
        DownloadGroup(354, "考风通知")
    )

    /** 机构与制度：单篇栏目，用 info.do 取正文 */
    data class StaticPage(
        val key: String,
        val columnId: Int,
        val name: String,
        val summary: String
    )

    val PAGES: List<StaticPage> = listOf(
        StaticPage("org", 339, "组织机构", "教务处科室设置与人员分工"),
        StaticPage("duties", 340, "工作职责", "各科室职责范围"),
        StaticPage("flows", 341, "工作流程", "常用业务办理流程"),
        StaticPage("majors", 342, "专业设置", "本科专业与学院分布"),
        StaticPage("docs", 343, "管理文件", "教学管理规章制度")
    )

    const val MAJORS_PAGE_KEY = "majors"

    /** 常用资料：固定文章，点击时按需加载正文 */
    data class UsefulArticle(val id: String, val title: String, val tag: String)

    val USEFUL_ARTICLES: List<UsefulArticle> = listOf(
        UsefulArticle("416", "校历及节假日安排", "校历"),
        UsefulArticle("3354", "新作息时间表", "作息"),
        UsefulArticle("3451", "教学工作要点（一）", "要点"),
        UsefulArticle("3452", "教学工作要点（二）", "要点"),
        UsefulArticle("3453", "教学工作要点（三）", "要点")
    )

    /** 教务处处长信箱（门户 346 栏目公开的部门邮箱，页面里用 % 代替 @） */
    const val MAILBOX = "jwccz@hrbust.edu.cn"

    /** 教务原生入口：只跳转，不代提交 */
    data class NativeEntry(
        val moduleId: Int,
        val name: String,
        val description: String,
        val note: String
    )

    val NATIVE_ENTRIES: List<NativeEntry> = listOf(
        NativeEntry(
            moduleId = 2050,
            name = "学生选课",
            description = "选课、退课与课节分组",
            note = "非选课期进入会提示「现在不能选课」"
        ),
        NativeEntry(
            moduleId = 2090,
            name = "等级考试报名",
            description = "四六级等等级考试报名与取消",
            note = "报名条件与时间由考试通知决定"
        ),
        NativeEntry(
            moduleId = 2010,
            name = "重修重考报名",
            description = "重修、重考、补考与缓考申请",
            note = "管理员同意后不可自行取消"
        ),
        NativeEntry(
            moduleId = 155,
            name = "修改密码",
            description = "教务在线登录密码修改",
            note = "会真实修改账号密码，请谨慎操作"
        )
    )

    /** 教务模块调度地址：由教务自己决定落到哪个业务页 */
    fun nativeEntryUrl(moduleId: Int): String = "academic/accessModule.do?moduleId=$moduleId"

    /** 等级考试成绩页（登录后） */
    const val SKILL_TEST_PATH = "student/queryscore/skilltestscore.jsdo"
}
