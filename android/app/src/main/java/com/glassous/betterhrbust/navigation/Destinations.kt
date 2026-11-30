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
data object ResourcesRoute

@Serializable
data object FeedbackRoute

/** 本科教学进程（二级页面，数据来自随包内置的教务处公开快照） */
@Serializable
data object TeachingProcessRoute

/** AI 通知调课 / 补课导入（二级页面，由底栏左侧独立 AI 圆形按钮或课表选项打开） */
@Serializable
data object NoticeImportRoute

enum class TopLevelDestination(
    val route: Any,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val label: String
) {
    DASHBOARD(
        route = DashboardRoute,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        label = "概览"
    ),
    TIMETABLE(
        route = TimetableRoute,
        selectedIcon = Icons.Filled.CalendarMonth,
        unselectedIcon = Icons.Outlined.CalendarMonth,
        label = "课表"
    ),
    ACADEMIC(
        route = AcademicHubRoute,
        selectedIcon = Icons.Filled.School,
        unselectedIcon = Icons.Outlined.School,
        label = "学业"
    ),
    MINE(
        route = MineRoute,
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.Person,
        label = "我的"
    )
}
