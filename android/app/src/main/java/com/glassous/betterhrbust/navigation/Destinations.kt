package com.glassous.betterhrbust.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.serialization.Serializable

@Serializable
data object AuthRoute

@Serializable
data object MainRoute

@Serializable
data object DashboardRoute

@Serializable
data object TimetableRoute

@Serializable
data object AcademicHubRoute

@Serializable
data object MineRoute

@Serializable
data object ScoresRoute

@Serializable
data object ExamsRoute

@Serializable
data object ExamHistoryRoute

@Serializable
data object ProgramRoute

@Serializable
data object ClassroomsRoute

@Serializable
data object CoursesRoute

@Serializable
data object ProfileRoute

@Serializable
data object SettingsRoute

@Serializable
data object EvaluationRoute

@Serializable
data object ElectiveRoute

@Serializable
data object ResourcesRoute

/** 教务动态（免登录：公告 / 新闻 / 成果 / 双创 / 关于教务处） */
@Serializable
data object PortalNewsRoute

/** 教务资料（免登录：资料下载 / 常用资料 / 机构与制度 / 处长信箱） */
@Serializable
data object PortalFilesRoute

/** 全部公告（三级页面，从「教务动态」的公告分区展开） */
@Serializable
data object PortalAllNoticesRoute

/** 全部教学新闻（三级页面） */
@Serializable
data object PortalAllNewsRoute

/** 课程库检索（全校开设课程，非「我的课程名录」） */
@Serializable
data object CourseLibraryRoute

/** 教务原生功能入口（选课 / 等级考试报名 / 重修报名 / 改密，跳转内置 Web 容器） */
@Serializable
data object NativeEntriesRoute

/** 内置 Web 容器页面（用于承接教务原站业务页，自动携带登录状态） */
@Serializable
data class WebContainerRoute(
    val url: String,
    val title: String = "教务原站"
)

@Serializable
data object FeedbackRoute

@Serializable
data object OpenSourceLicensesRoute

@Serializable
data object AppearanceRoute

@Serializable
data object LanguageSettingsRoute

/** 桌面小部件样式设置（二级页面） */
@Serializable
data object WidgetStyleRoute

/** 本科教学进程（二级页面，数据来自随包内置的教务处公开快照） */
@Serializable
data object TeachingProcessRoute

/** AI 通知调课 / 补课导入（二级页面，由底栏左侧独立 AI 圆形按钮或课表选项打开） */
@Serializable
data object NoticeImportRoute

/** NekoHub 校园社区独立页面（含页内学生身份验证） */
@Serializable
data object NekoHubRoute

/** 校园服务（二级页面：官网 / 网上办事大厅 / 教师主页 / 图书馆，点击进内置浏览器三级页） */
@Serializable
data object CampusServicesRoute

enum class TopLevelDestination(
    val route: Any,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val label: String,
    val labelEn: String = label
) {
    DASHBOARD(
        route = DashboardRoute,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        label = "概览",
        labelEn = "Home"
    ),
    TIMETABLE(
        route = TimetableRoute,
        selectedIcon = Icons.Filled.CalendarMonth,
        unselectedIcon = Icons.Outlined.CalendarMonth,
        label = "课表",
        labelEn = "Schedule"
    ),
    ACADEMIC(
        route = AcademicHubRoute,
        selectedIcon = Icons.Filled.School,
        unselectedIcon = Icons.Outlined.School,
        label = "学业",
        labelEn = "Academic"
    ),
    MINE(
        route = MineRoute,
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.Person,
        label = "我的",
        labelEn = "Mine"
    )
}
