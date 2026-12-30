package com.glassous.betterhrbust.feature.courses

import com.glassous.betterhrbust.core.util.MyCourseFilter
import com.glassous.betterhrbust.core.util.MyCourseItem

/** A merged catalogue is not necessarily a complete catalogue. */
internal data class CourseCatalogAvailability(
    val accountPresent:Boolean,
    val currentLoaded:Boolean,
    val historyLoaded:Boolean,
    val currentError:String,
    val historyError:String,
    val syncing:Boolean
) {
    val partial:Boolean get()= !currentLoaded || !historyLoaded ||
        currentError.isNotBlank() || historyError.isNotBlank()
    val reading:Boolean get()=accountPresent && (
        !currentLoaded && currentError.isBlank() || !historyLoaded && historyError.isBlank()
    )

    fun notices():List<String> = buildList {
        if (!currentLoaded) add(if(syncing)"本学期课程同步中" else if(currentError.isBlank())"正在读取本学期课程" else "本学期课程尚未同步")
        else if(currentError.isNotBlank())add("本学期课程显示本机记录")
        if (!historyLoaded) add(if(syncing)"历史课程同步中" else if(historyError.isBlank())"正在读取历史课程" else "历史课程尚未同步")
        else if(historyError.isNotBlank())add("历史课程显示本机记录")
    }

    fun emptyTitle(filter:MyCourseFilter, hasCatalogue:Boolean, hasQuery:Boolean):String=when {
        !accountPresent -> "登录后同步课程"
        filter==MyCourseFilter.CURRENT && !currentLoaded -> if(syncing)"本学期课程同步中"
            else if(currentError.isBlank())"正在读取本学期课程" else "本学期课程尚未同步"
        filter==MyCourseFilter.CURRENT && currentLoaded && currentError.isNotBlank() && !hasQuery -> "本机暂无本学期课程"
        !hasCatalogue && syncing -> "正在同步课程名录"
        !hasCatalogue && reading -> "正在读取课程名录"
        hasCatalogue && (hasQuery || filter!=MyCourseFilter.ALL) -> "没有符合条件的课程"
        !hasCatalogue && partial -> "本机暂无完整课程名录"
        else -> "暂无课程记录"
    }

    fun countLabel(count:Int,filter:MyCourseFilter):String =
        if(filter==MyCourseFilter.CURRENT && !currentLoaded) "—" else count.toString()
}

internal object CourseCatalogPresentation {
    fun status(course:MyCourseItem):String=when {
        course.isCurrent -> "本学期"
        course.pending -> "待确定"
        course.passed==true -> "已通过"
        course.passed==false -> "未通过"
        else -> "历史课程"
    }

    fun groupCredit(course:MyCourseItem):String? {
        val amounts=course.offerings.map{it.credit}.filter{it>0}.distinct()
        if(amounts.size>1)return "学分详见课次"
        if(amounts.isEmpty() && course.isCurrent) {
            return if(course.credit>0) "历史参考 ${formatCredit(course.credit)} 学分" else null
        }
        return "${formatCredit(course.credit)} 学分"
    }

    fun formatCredit(value:Double):String =
        if(value%1.0==0.0)value.toLong().toString() else java.lang.String.format(java.util.Locale.ROOT,"%.1f",value)
}
