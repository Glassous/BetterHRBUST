package com.glassous.betterhrbust.core.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassous.glescompose.navigation.SecondarySharedOrigin

/**
 * 次级页面共享元素来源标识：每个可展开为次级页面的入口卡片 / 列表行 / 按钮对应独立枚举项。
 *
 * 双入口页面（如教学评价、资料查找同时存在于「概览」和「我的」两页）按来源区分键，
 * 因为 `HorizontalPager(beyondViewportPageCount = 3)` 会同时保活所有一级页，
 * 独立键可避免同名共享键冲突，并保证从哪张卡片进就飞回哪张卡片。
 *
 * @param containerKey 容器共享键（卡片/按钮 ↔ 次级页面 `SecondaryPageSurface`）
 * @param titleKey 标题共享键（卡片标题 ↔ 固定顶栏标题）；为 null 表示仅共享容器
 * @param cornerRadius 入口容器的原始圆角半径，供共享裁剪参考
 */
enum class AppSharedOrigin(
    override val containerKey: String,
    override val titleKey: String?,
    override val cornerRadius: Dp,
    override val scaleOriginContent: Boolean = true,
) : SecondarySharedOrigin {
    DASHBOARD_CLASSROOMS("card_dash_classrooms", "title_dash_classrooms", 24.dp),
    DASHBOARD_PROGRAM("card_dash_program", "title_dash_program", 24.dp),
    DASHBOARD_TEACHING_PROCESS("card_dash_teaching_process", "title_dash_teaching_process", 24.dp),
    DASHBOARD_COURSES("card_dash_courses", "title_dash_courses", 16.dp),
    DASHBOARD_EVALUATION("card_dash_evaluation", "title_dash_evaluation", 16.dp),
    DASHBOARD_RESOURCES("card_dash_resources", "title_dash_resources", 16.dp),
    DASHBOARD_PORTAL("card_dash_portal", "title_dash_portal", 24.dp),
    DASHBOARD_COURSE_LIBRARY("card_dash_course_library", "title_dash_course_library", 16.dp),
    DASHBOARD_NEKOHUB("card_dash_nekohub", null, 24.dp),
    DASHBOARD_CAMPUS_SERVICES("card_dash_campus_services", "title_dash_campus_services", 24.dp),
    MINE_PROFILE("card_mine_profile", null, 32.dp),
    MINE_EVALUATION("card_mine_evaluation", "title_mine_evaluation", 16.dp),
    MINE_ELECTIVE("card_mine_elective", "title_mine_elective", 16.dp),
    MINE_RESOURCES("card_mine_resources", "title_mine_resources", 16.dp),
    MINE_PORTAL_FILES("card_mine_portal_files", "title_mine_portal_files", 16.dp),

    /** 我的页「教务通知」卡片 → 门户全部公告（与「教务动态」入口区分键，避免同一目标页共享键冲突） */
    MINE_NOTICES("card_mine_notices", "title_mine_notices", 28.dp),
    MINE_SOURCE_SITE("card_mine_source_site", "title_mine_source_site", 16.dp),
    MINE_NATIVE_ENTRIES("card_mine_native_entries", "title_mine_native_entries", 16.dp),
    MINE_FEEDBACK("card_mine_feedback", "title_mine_feedback", 16.dp),
    MINE_OPEN_SOURCE("card_mine_open_source", "title_mine_open_source", 16.dp),
    MINE_APPEARANCE("card_mine_appearance", "title_mine_appearance", 16.dp),
    MINE_LANGUAGE("card_mine_language", "title_mine_language", 16.dp),
    MINE_WIDGET_STYLE("card_mine_widget_style", "title_mine_widget_style", 16.dp),
    DOCK_NOTICE_IMPORT("card_dock_notice_import", null, 28.dp, scaleOriginContent = false),

    /** 三级页面：全部公告 / 全部教学新闻，标题与二级分区标题共享 */
    PORTAL_NOTICES_ALL("card_portal_notices_all", "title_portal_notices_all", 16.dp),
    PORTAL_NEWS_ALL("card_portal_news_all", "title_portal_news_all", 16.dp),

    /** 三级页面：教务原生功能入口 → 内置 Web 容器 */
    NATIVE_ENTRY_SOURCE_SITE("card_native_source_site", "title_native_source_site", 28.dp),
    NATIVE_ENTRY_COURSE("card_native_course", "title_native_course", 28.dp),
    NATIVE_ENTRY_EXAM("card_native_exam", "title_native_exam", 28.dp),
    NATIVE_ENTRY_RETAKE("card_native_retake", "title_native_retake", 28.dp),
    NATIVE_ENTRY_PASSWORD("card_native_password", "title_native_password", 28.dp),

    /** 三级页面：校园服务入口 → 内置 Web 容器 */
    CAMPUS_SERVICE_OFFICIAL("card_campus_official", "title_campus_official", 28.dp),
    CAMPUS_SERVICE_EHALL("card_campus_ehall", "title_campus_ehall", 28.dp),
    CAMPUS_SERVICE_FACULTY("card_campus_faculty", "title_campus_faculty", 28.dp),
    CAMPUS_SERVICE_LIB("card_campus_lib", "title_campus_lib", 28.dp),

    /** 二级页面：已结束考试与全部考试筛选 */
    EXAM_HISTORY("card_exam_history", "title_exam_history", 24.dp);

    override val id: String get() = name
}
