package com.glassous.betterhrbust.feature.auth

import android.graphics.BitmapFactory
import androidx.compose.runtime.*
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Verify only a known official route by a short, credentials-free CAPTCHA image request.
 * The separate read-only jar never writes the active session or sends its academic cookies.
 * Gateway cookies, when already present, are restricted by the existing jar's host/path rules.
 */
private suspend fun probeOfficialLoginRoute(app: BetterHrbustApp, mode: String): Boolean =
    withContext(Dispatchers.IO) {
        val route = when (mode) {
            "direct" -> AcademicHttpClient.OFFICIAL_BASE_URL
            "atrust" -> AcademicHttpClient.ATRUST_BASE_URL
            else -> return@withContext false
        }
        val client = OkHttpClient.Builder()
            .callTimeout(4, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .followRedirects(false)
            .followSslRedirects(false)
            .cookieJar(if (mode != "atrust") CookieJar.NO_COOKIES else object : CookieJar {
                override fun loadForRequest(url: HttpUrl): List<Cookie> = app.atrustCookieJar.loadForRequest(url)
                override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
            })
            .build()
        try {
            val req = Request.Builder().url("${route}getCaptcha.do?_t=${System.currentTimeMillis()}")
                .header("Referer", "${route}common/security/login.jsp")
                .header("Accept", "image/*")
                .build()
            client.newCall(req).execute().use { response ->
                val mediaType = response.body?.contentType()?.type
                if (!response.isSuccessful || mediaType != "image") return@use false
                val bytes = response.peekBody(256L * 1024).bytes()
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                LoginConnectionRecovery.verifiedProbe(response.code, mediaType, opts.outWidth, opts.outHeight)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: java.io.IOException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } finally {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }

/** An actual successful image probe is required before changing the official route. */
@Composable
internal fun rememberAutomaticConnectionRecovery(
    app: BetterHrbustApp,
    journey: LoginAccessJourney,
    gatewayReady: Boolean,
    challengeFailed: Boolean,
    busy: Boolean,
    explicitlySelected: Boolean,
    onVerifiedRoute: (String) -> Unit,
): Boolean {
    var attempted by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    val latestOnVerifiedRoute by rememberUpdatedState(onVerifiedRoute)
    val alternate = LoginConnectionRecovery.alternate(
        journey.mode, journey.route != null, gatewayReady,
        challengeFailed, busy, explicitlySelected, attempted,
    )
    // Do not key on attempted: setting it during the probe must not cancel that same probe.
    LaunchedEffect(journey, gatewayReady, challengeFailed, busy, explicitlySelected) {
        val mode = alternate ?: return@LaunchedEffect
        attempted = true
        checking = true
        try {
            if (probeOfficialLoginRoute(app, mode)) latestOnVerifiedRoute(mode)
        } finally {
            checking = false
        }
    }
    return checking
}

/** Commit only an explicit official choice or an already verified automatic recovery. */
internal suspend fun applyOfficialLoginRoute(app: BetterHrbustApp, mode: String) {
    val route = when (mode) {
        "direct" -> ""
        "atrust" -> AcademicHttpClient.ATRUST_BASE_URL
        else -> error("Unsupported official route")
    }
    app.preferencesManager.setAcademicBaseUrl(route)
    app.httpClient.setBaseUrl(route)
    app.portalRepository.clearCache()
}
