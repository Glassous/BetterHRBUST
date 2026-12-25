package com.glassous.betterhrbust.core.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.glassous.betterhrbust.core.network.AcademicHttpClient

/**
 * 学校域名统一外链入口。
 *
 * 门户附件 / 原文、课程详情「在教务查看」、等级考试原站、教务原生入口（选课、报名、改密）
 * 都只做跳转，不在应用内代提交。统一走这里是为了：
 * - 白名单校验，避免解析出的正文链接把用户带到任意站点；
 * - 跳转失败（无浏览器 / 无邮件应用）时给出明确提示，而不是静默失败。
 */
object ExternalLinks {

    /** 学校主域：`jwzx` / `news` 等子域一并放行 */
    private const val ALLOWED_HOST_SUFFIX = "hrbust.edu.cn"

    /** 教务站点 origin，例如 `http://jwzx.hrbust.edu.cn/` 或 aTrust 代理源站 */
    val academicOrigin: String
        get() = runCatching {
            com.glassous.betterhrbust.BetterHrbustApp.instance.httpClient.currentOrigin()
        }.getOrElse {
            AcademicHttpClient.BASE_URL
                .substringBefore("/academic/", missingDelimiterValue = AcademicHttpClient.BASE_URL)
                .let { if (it.endsWith("/")) it else "$it/" }
        }

    /** 相对路径补全为绝对地址；已是绝对地址则原样返回 */
    fun absoluteUrl(path: String): String {
        val value = path.trim()
        if (value.isEmpty()) return ""
        if (value.startsWith("http://", true) || value.startsWith("https://", true)) return value
        return academicOrigin + value.removePrefix("/")
    }

    /**
     * 打开学校域名下的页面。
     *
     * @return true 表示成功唤起浏览器；false 表示被校验拦截或设备无可用应用。
     */
    fun open(context: Context, path: String, failureHint: String = "无法打开链接，请检查是否安装了浏览器"): Boolean {
        val url = absoluteUrl(path)
        if (url.isEmpty()) return false
        val host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
        if (host != ALLOWED_HOST_SUFFIX && !host.endsWith(".$ALLOWED_HOST_SUFFIX")) {
            return false
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, failureHint, Toast.LENGTH_SHORT).show()
            false
        } catch (_: Exception) {
            Toast.makeText(context, failureHint, Toast.LENGTH_SHORT).show()
            false
        }
    }

    /** 发送邮件（处长信箱） */
    fun sendMail(context: Context, address: String): Boolean = try {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$address"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "未找到邮件应用，请手动复制邮箱地址", Toast.LENGTH_SHORT).show()
        false
    } catch (_: Exception) {
        Toast.makeText(context, "未找到邮件应用，请手动复制邮箱地址", Toast.LENGTH_SHORT).show()
        false
    }
}
