package com.glassous.betterhrbust.widget

data class WidgetCourse(
    val name: String,
    val location: String,
    val time: String,
    val ongoing: Boolean,
    val colorKey: String = name,
    val tag: String = "",
    /** 本教学周已停课：不再计入「今日剩余 / 已上进度」，仅在完整日列表中以「停课」标签保留。 */
    val cancelled: Boolean = false
)

/** 数据与布局解耦；只读已验证账号的离线课表，不在桌面后台请求教务。 */
data class WidgetDayProgress(val remaining: List<WidgetCourse>,val completed: Int,val total: Int)
