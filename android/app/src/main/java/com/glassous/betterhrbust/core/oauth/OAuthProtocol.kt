package com.glassous.betterhrbust.core.oauth

import com.glassous.betterhrbust.core.model.PersonalInfo
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64

/**
 * 与桌面端 `core/oauth/oauth.go` 完全对齐的学生身份 OAuth 协议实现。
 */
object OAuthProtocol {
    const val SCHEME = "betterhrbust"
    const val ISSUER = "betterhrbust-android"
    const val DEFAULT_TOKEN_TTL_SECONDS = 180L
    const val DEFAULT_CLIENT_ASSERTION_TTL_SECONDS = 600L

    const val PURPOSE_CAMPUS_VERIFY = "campus_verify"
    const val PURPOSE_CLIENT_DETECT = "nekohub_client_detect"
    const val PURPOSE_QUICK_LOGIN = "nekohub_quick_login"

    const val SCOPE_STUDENT_ID = "student_id"
    const val SCOPE_COLLEGE = "college"
    const val SCOPE_MAJOR = "major"
    const val SCOPE_GRADE = "grade"
    const val SCOPE_CLASS_NAME = "class_name"
    const val SCOPE_STUDENT_TYPE = "student_type"
    const val SCOPE_STATUS = "status"

    private val allowedScopes = setOf(
        SCOPE_STUDENT_ID,
        SCOPE_COLLEGE,
        SCOPE_MAJOR,
        SCOPE_GRADE,
        SCOPE_CLASS_NAME,
        SCOPE_STUDENT_TYPE,
        SCOPE_STATUS
    )

    private val json = Json {
        encodeDefaults = false
        ignoreUnknownKeys = true
    }

    private val secureRandom = SecureRandom()

    data class AuthRequest(
        val clientId: String,
        val redirectUri: String,
        val state: String,
        val nonce: String,
        val scopes: List<String>,
        val rawUrl: String
    )

    data class StudentIdentity(
        val studentNumber: String,
        val college: String = "",
        val major: String = "",
        val grade: String = "",
        val className: String = "",
        val studentType: String = "",
        val status: String = ""
    )

    /** An old cached default or an absent academic status is not an identity claim. */
    internal fun identityFromProfile(profile: PersonalInfo): StudentIdentity = StudentIdentity(
        studentNumber = profile.studentNumber.trim(),
        college = profile.college.trim(),
        major = profile.major.trim(),
        grade = profile.grade.trim(),
        className = profile.className.trim(),
        studentType = profile.studentType.trim(),
        status = profile.verifiedStatus.orEmpty()
    )

    @Serializable
    private data class JwtHeader(
        val alg: String,
        val typ: String
    )

    @Serializable
    data class Claims(
        @SerialName("iss") val issuer: String,
        @SerialName("sub") val subject: String,
        @SerialName("aud") val audience: String,
        @SerialName("iat") val issuedAt: Long,
        @SerialName("exp") val expiresAt: Long,
        @SerialName("jti") val jwtId: String,
        val purpose: String? = null,
        val nonce: String? = null,
        @SerialName("student_id") val studentId: String,
        val college: String? = null,
        val major: String? = null,
        val grade: String? = null,
        @SerialName("class_name") val className: String? = null,
        @SerialName("student_type") val studentType: String? = null,
        val status: String? = null
    )

    /**
     * 解析 `betterhrbust://oauth/authorize?...`（兼容 `betterhrbust://authorize?...` 与 `betterhrbust://verify?...`）。
     */
    fun parseAuthUrl(raw: String): Result<AuthRequest> = runCatching {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "唤起链接为空" }
        val uri = URI(trimmed)
        require(uri.scheme.equals(SCHEME, ignoreCase = true)) { "不支持的唤起协议" }

        val host = (uri.host ?: "").trim().lowercase()
        val path = (uri.path ?: "").trim().trim('/').lowercase()
        val supported = when {
            host == "oauth" && (path.isEmpty() || path == "authorize") -> true
            host == "authorize" && path.isEmpty() -> true
            host == "verify" && path.isEmpty() -> true
            else -> false
        }
        require(supported) { "不支持的授权操作" }

        val queryParams = parseQuery(uri.rawQuery)
        val clientId = queryParams["client_id"].orEmpty().trim()
        require(clientId.isNotEmpty()) { "缺少 client_id 参数" }

        val redirectUri = queryParams["redirect_uri"].orEmpty().trim()
        if (redirectUri.isNotEmpty()) {
            require(validateRedirectUriFormat(redirectUri)) { "回调地址格式无效或不安全" }
        }

        val scopes = normalizeScopes(queryParams["scope"])

        AuthRequest(
            clientId = clientId,
            redirectUri = redirectUri,
            state = queryParams["state"].orEmpty().trim(),
            nonce = queryParams["nonce"].orEmpty().trim(),
            scopes = scopes,
            rawUrl = trimmed
        )
    }

    /**
     * 过滤并去重 scope，始终保证包含 `student_id`，且绝不放行任何敏感字段。
     */
    fun normalizeScopes(raw: String?): List<String> {
        val out = mutableListOf(SCOPE_STUDENT_ID)
        val seen = mutableSetOf(SCOPE_STUDENT_ID)
        raw.orEmpty()
            .split(',', ' ', ';')
            .asSequence()
            .map { it.trim().lowercase() }
            .filter { it in allowedScopes && seen.add(it) }
            .forEach { out.add(it) }
        return out
    }

    /**
     * 校验回调地址的基本协议安全性：仅放行 `https://`。
     */
    fun validateRedirectUriFormat(rawUri: String): Boolean {
        val trimmed = rawUri.trim()
        if (trimmed.isEmpty()) return false
        return runCatching {
            val uri = URI(trimmed)
            uri.isAbsolute &&
                uri.scheme.equals("https", ignoreCase = true) &&
                !uri.host.isNullOrBlank() &&
                uri.rawUserInfo == null
        }.getOrDefault(false)
    }

    /**
     * 将输入的 origin/URL 归一化为 `https://host[:port]`（小写）。
     */
    fun normalizeOrigin(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase().orEmpty()
            val authority = uri.rawAuthority.orEmpty()
            if (scheme != "https" || uri.host.isNullOrBlank() || uri.rawUserInfo != null) {
                ""
            } else {
                "$scheme://${authority.lowercase()}"
            }
        }.getOrDefault("")
    }

    /**
     * 判断回调地址是否属于可信来源列表。
     */
    fun isTrustedRedirectUri(rawUri: String, trustedOrigins: List<String>): Boolean {
        if (!validateRedirectUriFormat(rawUri)) return false
        val uri = runCatching { URI(rawUri.trim()) }.getOrNull() ?: return false
        val origin = "${uri.scheme.lowercase()}://${uri.rawAuthority.lowercase()}"
        return trustedOrigins.any { item ->
            val norm = normalizeOrigin(item)
            norm.isNotEmpty() && norm == origin
        }
    }

    /**
     * 返回回调地址的展示用 host（含端口）。
     */
    fun redirectHost(rawUri: String): String =
        runCatching { URI(rawUri.trim()).rawAuthority.orEmpty() }.getOrDefault("")

    /**
     * 将 `sso_token` 与 `state` 附加到回调 URL；兼容带 Hash 路由的 URL（如 `/#/profile?section=verify`）。
     */
    fun buildCallbackUrl(redirectUri: String, token: String, state: String): String {
        require(validateRedirectUriFormat(redirectUri)) { "回调地址格式无效或不安全" }
        val trimmed = redirectUri.trim()
        val encodedParams = buildString {
            append("sso_token=").append(urlEncode(token))
            if (state.isNotEmpty()) {
                append("&state=").append(urlEncode(state))
            }
        }

        val hashIdx = trimmed.indexOf('#')
        if (hashIdx >= 0) {
            val beforeHash = trimmed.substring(0, hashIdx)
            val fragment = trimmed.substring(hashIdx + 1)
            val sep = if ('?' in fragment) "&" else "?"
            return "$beforeHash#$fragment$sep$encodedParams"
        }

        val sep = if ('?' in trimmed) "&" else "?"
        return "$trimmed$sep$encodedParams"
    }

    /**
     * 按请求的 scope 签发短效 EdDSA (Ed25519) JWT。
     */
    fun signIdentityToken(
        req: AuthRequest,
        identity: StudentIdentity,
        privateKeySeed: ByteArray,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
        ttlSec: Long = DEFAULT_TOKEN_TTL_SECONDS
    ): String {
        val studentId = identity.studentNumber.trim()
        require(studentId.isNotEmpty()) { "缺少学号" }
        val effectiveTtl = if (ttlSec > 0) ttlSec else DEFAULT_TOKEN_TTL_SECONDS

        val jtiBytes = ByteArray(16).also { secureRandom.nextBytes(it) }
        val jtiHex = jtiBytes.joinToString("") { "%02x".format(it) }
        val scopeSet = req.scopes.toSet()

        val claims = Claims(
            issuer = ISSUER,
            subject = studentId,
            audience = req.clientId.trim(),
            issuedAt = nowEpochSec,
            expiresAt = nowEpochSec + effectiveTtl,
            jwtId = jtiHex,
            purpose = PURPOSE_CAMPUS_VERIFY,
            nonce = req.nonce.takeIf { it.isNotEmpty() },
            studentId = studentId,
            college = identity.college.takeIf { SCOPE_COLLEGE in scopeSet && it.isNotEmpty() },
            major = identity.major.takeIf { SCOPE_MAJOR in scopeSet && it.isNotEmpty() },
            grade = identity.grade.takeIf { SCOPE_GRADE in scopeSet && it.isNotEmpty() },
            className = identity.className.takeIf { SCOPE_CLASS_NAME in scopeSet && it.isNotEmpty() },
            studentType = identity.studentType.takeIf { SCOPE_STUDENT_TYPE in scopeSet && it.isNotEmpty() },
            status = identity.status.takeIf { SCOPE_STATUS in scopeSet && it.isNotEmpty() }
        )

        val encoder = Base64.getUrlEncoder().withoutPadding()
        val headerB64 = encoder.encodeToString(json.encodeToString(JwtHeader("EdDSA", "JWT")).toByteArray(StandardCharsets.UTF_8))
        val claimsB64 = encoder.encodeToString(json.encodeToString(claims).toByteArray(StandardCharsets.UTF_8))
        val signingInput = "$headerB64.$claimsB64"
        val signature = Ed25519Signer.sign(privateKeySeed, signingInput.toByteArray(StandardCharsets.UTF_8))
        val sigB64 = encoder.encodeToString(signature)
        return "$signingInput.$sigB64"
    }

    /**
     * 签发客户端已登录学号声明 JWT（用于 NekoHub 账号哈希识别或快捷登录），与校园认证隔离 purpose。
     */
    fun signClientAssertion(
        studentId: String,
        audience: String = "hrbust-nekohub",
        purpose: String,
        privateKeySeed: ByteArray,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
        ttlSec: Long = DEFAULT_CLIENT_ASSERTION_TTL_SECONDS
    ): String {
        val normId = studentId.trim()
        require(normId.isNotEmpty()) { "缺少学号" }
        val aud = audience.trim()
        require(aud.isNotEmpty()) { "缺少 audience 参数" }
        val purp = purpose.trim()
        require(purp.isNotEmpty()) { "缺少 purpose 参数" }
        val effectiveTtl = if (ttlSec > 0) ttlSec else DEFAULT_CLIENT_ASSERTION_TTL_SECONDS

        val jtiBytes = ByteArray(16).also { secureRandom.nextBytes(it) }
        val jtiHex = jtiBytes.joinToString("") { "%02x".format(it) }

        val claims = Claims(
            issuer = ISSUER,
            subject = normId,
            audience = aud,
            issuedAt = nowEpochSec,
            expiresAt = nowEpochSec + effectiveTtl,
            jwtId = jtiHex,
            purpose = purp,
            studentId = normId
        )

        val encoder = Base64.getUrlEncoder().withoutPadding()
        val headerB64 = encoder.encodeToString(json.encodeToString(JwtHeader("EdDSA", "JWT")).toByteArray(StandardCharsets.UTF_8))
        val claimsB64 = encoder.encodeToString(json.encodeToString(claims).toByteArray(StandardCharsets.UTF_8))
        val signingInput = "$headerB64.$claimsB64"
        val signature = Ed25519Signer.sign(privateKeySeed, signingInput.toByteArray(StandardCharsets.UTF_8))
        val sigB64 = encoder.encodeToString(signature)
        return "$signingInput.$sigB64"
    }

    /**
     * 返回 scope 对应的中文标签与预览值。
     */
    fun scopePreview(scope: String, identity: StudentIdentity?): Pair<String, String> {
        if (identity == null) return scope to ""
        return when (scope) {
            SCOPE_STUDENT_ID -> "学号" to identity.studentNumber
            SCOPE_COLLEGE -> "学院" to identity.college
            SCOPE_MAJOR -> "专业" to identity.major
            SCOPE_GRADE -> "年级" to identity.grade
            SCOPE_CLASS_NAME -> "班级" to identity.className
            SCOPE_STUDENT_TYPE -> "学生类别" to identity.studentType
            SCOPE_STATUS -> "学籍状态" to identity.status
            else -> scope to ""
        }
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrEmpty()) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eqIdx = pair.indexOf('=')
            val key = if (eqIdx >= 0) urlDecode(pair.substring(0, eqIdx)) else urlDecode(pair)
            val value = if (eqIdx >= 0) urlDecode(pair.substring(eqIdx + 1)) else ""
            if (key.isNotEmpty() && key !in result) {
                result[key] = value
            }
        }
        return result
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun urlDecode(value: String): String =
        java.net.URLDecoder.decode(value, StandardCharsets.UTF_8.name())
}
