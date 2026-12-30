package com.glassous.betterhrbust.data.repository

import com.glassous.betterhrbust.core.model.CourseSearchItem
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.core.parser.AcademicParsers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Exact URP request, guarded on both sides of the network boundary. */
internal fun courseLibraryRequest(
    keyword: String,
    byCourseCode: Boolean,
    requireSession: suspend () -> Unit,
    post: suspend (Map<String, String>) -> String
): Flow<Resource<List<CourseSearchItem>>> = flow {
    requireSession()
    emit(Resource.Loading)
    val result: Resource<List<CourseSearchItem>> = try {
        require(keyword.isNotBlank()) { "请输入课程名或课程号" }
        val form = mapOf(
            "depid" to "1",
            "depname" to "哈尔滨理工大学",
            "trgroup" to "-2",
            "trgroupname" to "全部",
            "keyword" to if (byCourseCode) "pcourseid" else "coursename",
            "keywordname" to if (byCourseCode) "课程号" else "课程名",
            "keyvalue" to keyword,
            "roomsort" to "-2",
            "roomsortname" to "全部",
            "emanner" to "-2",
            "emannername" to "全部",
            "emode" to "-2",
            "emodename" to "全部",
            "status" to "-2",
            "statusname" to "全部",
            "orderby" to "0",
            "orderseq" to "0"
        )
        requireSession()
        val html = post(form)
        requireSession()
        if (AcademicParsers.isLoginPage(html)) throw SessionExpiredException()
        AcademicParsers.parseUrupErrorMessage(html)?.let { Resource.Error(it) }
            ?: Resource.Success(AcademicParsers.parseCourseList(html))
    } catch (switched: AccountSwitchedException) {
        throw switched
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (expired: SessionExpiredException) {
        requireSession()
        throw expired
    } catch (e: Exception) {
        requireSession()
        Resource.Error(e.message ?: "课程检索失败", e)
    }
    requireSession()
    emit(result)
}
