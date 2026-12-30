package com.glassous.betterhrbust.data.repository

import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.core.parser.AcademicParsers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.net.URI

internal const val MaxStudentPhotoBytes = 8 * 1024 * 1024

private class StudentPhotoSourceException(message: String) : Exception(message)

private fun requirePhoto(condition: Boolean, message: String) {
    if (!condition) throw StudentPhotoSourceException(message)
}

internal data class StudentProfileIdentity(val username: String, val studentId: String, val loginAt: Long) {
    fun owns(profile: PersonalInfo): Boolean =
        username.isNotBlank() && studentId.isNotBlank() && profile.studentNumber.trim() == username.trim()
}

/** Only image endpoints from the actual academic profile are permitted. The HTTP client also checks the origin. */
internal fun isStudentPhotoEndpoint(raw: String): Boolean {
    val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return false
    if (uri.isOpaque || uri.userInfo != null || uri.fragment != null) return false
    if (uri.scheme != null && uri.scheme.lowercase() !in listOf("http", "https")) return false
    val endpoint = uri.path?.substringAfterLast('/')?.lowercase().orEmpty()
    return endpoint in setOf("loadphoto_added.jsdo", "showstudentimage.jsp")
}

/** Each step checks the same explicitly supplied owner. No public or persistent photo cache. */
internal fun studentPhotoRequest(
    owner: StudentProfileIdentity,
    source: PersonalInfo,
    requireSession: suspend () -> Unit,
    getProfileHtml: suspend () -> String,
    getPhotoBytes: suspend (String) -> ByteArray
): Flow<Resource<ByteArray>> = flow {
    requireSession()
    emit(Resource.Loading)
    val result: Resource<ByteArray> = try {
        requirePhoto(owner.owns(source), "证件照所属档案与当前登录账号不一致")
        var path = source.photoUrl.trim()
        if (path.isBlank()) {
            requireSession()
            val html = getProfileHtml()
            requireSession()
            if (AcademicParsers.isLoginPage(html)) throw SessionExpiredException()
            AcademicParsers.parseUrupErrorMessage(html)?.let { throw java.io.IOException(it) }
            val actual = AcademicParsers.parsePersonalInfo(html)
            requirePhoto(owner.owns(actual), "教务返回的档案账号不一致")
            path = actual.photoUrl.trim()
        }
        requirePhoto(path.isNotBlank(), "学籍档案页未提供照片地址")
        requirePhoto(isStudentPhotoEndpoint(path), "学籍档案页返回的照片地址无效")
        requireSession()
        val bytes = getPhotoBytes(path)
        requireSession()
        requirePhoto(bytes.isNotEmpty(), "未取得证件照")
        requirePhoto(bytes.size <= MaxStudentPhotoBytes, "证件照文件过大")
        Resource.Success(bytes)
    } catch (switched: AccountSwitchedException) {
        throw switched
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        requireSession()
        // Do not expose server paths or encrypted person identifiers in UI errors.
        Resource.Error(
            when (e) {
                is StudentPhotoSourceException -> e.message ?: "证件照暂不可用"
                is SessionExpiredException -> "登录状态已失效"
                else -> "证件照暂未取得，请稍后重试"
            }, e
        )
    }
    requireSession()
    emit(result)
}

/** Decode only at a useful avatar resolution, avoiding arbitrarily large image allocation. */
internal fun studentPhotoSampleSize(width: Int, height: Int, maxEdge: Int = 512): Int? {
    if (width <= 0 || height <= 0 || maxEdge <= 0) return null
    val max = maxOf(width, height).toLong()
    var sample = 1
    while ((max + sample - 1L) / sample > maxEdge) {
        if (sample > Int.MAX_VALUE / 2) return null
        sample *= 2
    }
    return sample
}
