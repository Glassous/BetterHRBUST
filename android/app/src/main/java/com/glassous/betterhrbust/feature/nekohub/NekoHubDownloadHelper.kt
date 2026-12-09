package com.glassous.betterhrbust.feature.nekohub

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.widget.Toast
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

internal fun isNekoHubDownloadUrl(rawUrl: String): Boolean {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed.lowercase(Locale.ROOT).startsWith("blob:")) return true

    val query = runCatching { URI(trimmed).rawQuery }.getOrNull().orEmpty()
    if (query.isEmpty()) return false

    for (pair in query.split('&')) {
        val idx = pair.indexOf('=')
        if (idx <= 0) continue
        val key = urlDecodeSafe(pair.substring(0, idx)).trim().lowercase(Locale.ROOT)
        if (key == "response-content-disposition" || key == "content-disposition") {
            val value = urlDecodeSafe(pair.substring(idx + 1)).lowercase(Locale.ROOT)
            if (value.contains("attachment")) {
                return true
            }
        }
    }
    return false
}

internal fun resolveDownloadFileName(
    rawUrl: String,
    contentDisposition: String? = null,
    mimeType: String? = null
): String {
    val disposition = contentDisposition?.takeIf { it.isNotBlank() }
        ?: extractDispositionFromUrl(rawUrl)
    val fromDisposition = disposition?.let { parseFileNameFromDisposition(it) }
    val fromPath = runCatching {
        val path = URI(rawUrl.trim()).path.orEmpty()
        val last = path.substringAfterLast('/')
        urlDecodeSafe(last).takeIf { it.isNotBlank() }
    }.getOrNull()

    var fileName = sanitizeFileName(fromDisposition ?: fromPath ?: "")
    if (fileName.isBlank()) {
        fileName = "nekohub-download"
    }

    if (!fileName.contains('.') && !mimeType.isNullOrBlank()) {
        val ext = guessExtensionFromMime(mimeType)
        if (!ext.isNullOrBlank()) {
            fileName = "$fileName.$ext"
        }
    }
    return fileName
}

internal fun enqueueNekoHubDownload(
    context: Context,
    url: String,
    userAgent: String? = null,
    contentDisposition: String? = null,
    mimeType: String? = null
) {
    val trimmed = url.trim()
    val lower = trimmed.lowercase(Locale.ROOT)
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
        Toast.makeText(context, "暂不支持该链接格式下载", Toast.LENGTH_SHORT).show()
        return
    }

    val fileName = resolveDownloadFileName(trimmed, contentDisposition, mimeType)
    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val resolvedMime = mimeType
        ?.takeIf { it.isNotBlank() && !it.equals("application/octet-stream", ignoreCase = true) }
        ?: ext.takeIf { it.isNotEmpty() }?.let {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(it)
        }

    runCatching {
        val request = DownloadManager.Request(Uri.parse(trimmed)).apply {
            setTitle(fileName)
            setDescription("正在下载到系统下载目录")
            if (!resolvedMime.isNullOrBlank()) {
                setMimeType(resolvedMime)
            }
            if (!userAgent.isNullOrBlank()) {
                addRequestHeader("User-Agent", userAgent)
            }
            val cookie = runCatching { CookieManager.getInstance().getCookie(trimmed) }.getOrNull()
            if (!cookie.isNullOrBlank()) {
                addRequestHeader("Cookie", cookie)
            }
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        }
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            ?: error("无法访问系统下载服务")
        manager.enqueue(request)
    }.onSuccess {
        Toast.makeText(context, "开始下载：$fileName", Toast.LENGTH_SHORT).show()
    }.onFailure { err ->
        Toast.makeText(
            context,
            "下载失败：${err.message ?: "未知错误"}",
            Toast.LENGTH_SHORT
        ).show()
    }
}

private fun extractDispositionFromUrl(rawUrl: String): String? {
    val query = runCatching { URI(rawUrl.trim()).rawQuery }.getOrNull().orEmpty()
    if (query.isEmpty()) return null
    for (pair in query.split('&')) {
        val idx = pair.indexOf('=')
        if (idx <= 0) continue
        val key = urlDecodeSafe(pair.substring(0, idx)).trim().lowercase(Locale.ROOT)
        if (key == "response-content-disposition" || key == "content-disposition") {
            return urlDecodeSafe(pair.substring(idx + 1))
        }
    }
    return null
}

private fun parseFileNameFromDisposition(disposition: String): String? {
    val utf8Match = Regex("""filename\*\s*=\s*(?:UTF-8|utf-8)''([^;]+)""")
        .find(disposition)
    if (utf8Match != null) {
        val decoded = urlDecodeSafe(utf8Match.groupValues[1].trim().trim('"', '\''))
        if (decoded.isNotBlank()) return decoded
    }

    val quotedMatch = Regex("""filename\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
        .find(disposition)
    if (quotedMatch != null) {
        val decoded = urlDecodeSafe(quotedMatch.groupValues[1].trim())
        if (decoded.isNotBlank()) return decoded
    }

    val plainMatch = Regex("""filename\s*=\s*([^;]+)""", RegexOption.IGNORE_CASE)
        .find(disposition)
    if (plainMatch != null) {
        val decoded = urlDecodeSafe(plainMatch.groupValues[1].trim().trim('"', '\''))
        if (decoded.isNotBlank()) return decoded
    }
    return null
}

private fun sanitizeFileName(name: String): String {
    val cleaned = name
        .replace('\\', '_')
        .replace('/', '_')
        .replace(Regex("""[\r\n\t\u0000-\u001F]"""), "")
        .trim()
    return if (cleaned == "." || cleaned == "..") "" else cleaned
}

private fun urlDecodeSafe(raw: String): String {
    return runCatching {
        URLDecoder.decode(raw, StandardCharsets.UTF_8.name())
    }.getOrDefault(raw)
}

private fun guessExtensionFromMime(mimeType: String): String? {
    return when (mimeType.lowercase(Locale.ROOT).substringBefore(';').trim()) {
        "application/pdf" -> "pdf"
        "application/zip" -> "zip"
        "application/msword" -> "doc"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
        "application/vnd.ms-powerpoint" -> "ppt"
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
        "application/vnd.ms-excel" -> "xls"
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
        "text/plain" -> "txt"
        "text/markdown" -> "md"
        "image/png" -> "png"
        "image/jpeg" -> "jpg"
        "image/webp" -> "webp"
        else -> null
    }
}
