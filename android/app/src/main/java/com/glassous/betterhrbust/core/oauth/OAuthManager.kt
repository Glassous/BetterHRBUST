package com.glassous.betterhrbust.core.oauth

import com.glassous.betterhrbust.BuildConfig
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.network.CharsetDecoderHelper
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.data.repository.FeedbackRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Android 端学生身份 OAuth 管理器：
 * 1. 强制绕过本地缓存，在线实时向教务系统校验会话并拉取非敏感学籍信息；
 * 2. 从管理服务端拉取可信回调域名列表（失败时回退至默认可信域名 `https://hrbustnekohub.vodyanitsa.top`）；
 * 3. 使用编译期注入的 Ed25519 私钥签发短效 JWT `sso_token`。
 */
class OAuthManager(
    private val academicClient: AcademicHttpClient
) {
    companion object {
        const val NEKOHUB_URL = "https://hrbustnekohub.vodyanitsa.top"
        val DEFAULT_TRUSTED_ORIGINS = listOf(NEKOHUB_URL)
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val originClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .build()

    @Serializable
    private data class TrustedOriginsResponse(
        val code: Int = -1,
        val data: TrustedOriginsData? = null
    )

    @Serializable
    private data class TrustedOriginsData(
        val origins: List<String> = emptyList()
    )

    sealed class CheckOutcome {
        data class Ready(
            val request: OAuthProtocol.AuthRequest,
            val identity: OAuthProtocol.StudentIdentity
        ) : CheckOutcome()

        data class Unauthenticated(
            val request: OAuthProtocol.AuthRequest,
            val detail: String = ""
        ) : CheckOutcome()

        data class UntrustedOrigin(
            val host: String
        ) : CheckOutcome()
    }

    /**
     * 对授权请求执行完整实时核验：
     * - 绝不读取 Room / DataStore 离线缓存；
     * - 实时向教务在线请求 `showPersonalInfo.do` 验证会话与学籍；
     * - 若携带 `redirect_uri`，向管理服务端校验其是否位于可信来源列表。
     */
    suspend fun verifyRequestLive(request: OAuthProtocol.AuthRequest): CheckOutcome =
        withContext(Dispatchers.IO) {
            val identityResult = fetchLiveStudentIdentity()
            val identity = identityResult.getOrElse { err ->
                val detail = if (err is SessionExpiredException) "" else (err.message ?: "无法连接教务系统")
                return@withContext CheckOutcome.Unauthenticated(request, detail)
            }

            if (request.redirectUri.isNotEmpty()) {
                val origins = fetchTrustedOrigins()
                if (!OAuthProtocol.isTrustedRedirectUri(request.redirectUri, origins)) {
                    return@withContext CheckOutcome.UntrustedOrigin(
                        OAuthProtocol.redirectHost(request.redirectUri)
                    )
                }
            }

            CheckOutcome.Ready(request = request, identity = identity)
        }

    /**
     * 强制绕过本地缓存，在线实时拉取非敏感学籍身份。
     */
    suspend fun fetchLiveStudentIdentity(): Result<OAuthProtocol.StudentIdentity> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!academicClient.cookieJar.hasSession()) {
                    throw SessionExpiredException("尚未登录教务系统")
                }
                val html = academicClient.get(
                    "showPersonalInfo.do",
                    preferredCharset = CharsetDecoderHelper.UTF_8
                )
                val profile = AcademicParsers.parsePersonalInfo(html)
                val studentNumber = profile.studentNumber.trim()
                if (studentNumber.isEmpty()) {
                    throw SessionExpiredException("教务会话已失效，请重新登录")
                }
                OAuthProtocol.StudentIdentity(
                    studentNumber = studentNumber,
                    college = profile.college.trim(),
                    major = profile.major.trim(),
                    grade = profile.grade.trim(),
                    className = profile.className.trim(),
                    studentType = profile.studentType.trim(),
                    status = profile.status.trim()
                )
            }
        }

    /**
     * 签发短效 Ed25519 JWT 身份凭证。
     */
    fun signToken(
        request: OAuthProtocol.AuthRequest,
        identity: OAuthProtocol.StudentIdentity
    ): Result<String> = runCatching {
        val seed = Ed25519Signer.parsePrivateKeySeedB64(BuildConfig.OAUTH_PRIVATE_KEY)
        OAuthProtocol.signIdentityToken(request, identity, seed)
    }

    /**
     * 签发客户端已登录学号声明 JWT（仅依赖本地已登录学号，用于 NekoHub 账号探测或快捷登录）。
     */
    fun signClientAssertion(
        studentId: String,
        purpose: String,
        audience: String = "hrbust-nekohub"
    ): Result<String> = runCatching {
        val seed = Ed25519Signer.parsePrivateKeySeedB64(BuildConfig.OAUTH_PRIVATE_KEY)
        OAuthProtocol.signClientAssertion(
            studentId = studentId,
            audience = audience,
            purpose = purpose,
            privateKeySeed = seed
        )
    }

    private fun fetchTrustedOrigins(): List<String> {
        val endpoint = FeedbackRepository.BASE_URL.trimEnd('/') + "/api/oauth/trusted-origins"
        return runCatching {
            val req = Request.Builder().url(endpoint).get().build()
            originClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return DEFAULT_TRUSTED_ORIGINS
                val body = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<TrustedOriginsResponse>(body)
                val origins = parsed.data?.origins
                if (parsed.code == 0 && !origins.isNullOrEmpty()) {
                    origins
                } else {
                    DEFAULT_TRUSTED_ORIGINS
                }
            }
        }.getOrDefault(DEFAULT_TRUSTED_ORIGINS)
    }
}
