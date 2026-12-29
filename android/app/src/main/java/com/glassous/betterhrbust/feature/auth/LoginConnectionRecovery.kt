package com.glassous.betterhrbust.feature.auth

/** Only the two official routes can be discovered automatically, once per login session. */
internal object LoginConnectionRecovery {
    fun alternate(
        mode: String?,
        routeApplied: Boolean,
        gatewayReady: Boolean,
        challengeFailed: Boolean,
        busy: Boolean,
        explicitlySelected: Boolean,
        attempted: Boolean,
    ): String? {
        if (!routeApplied || busy || explicitlySelected || attempted) return null
        return when (mode) {
            "direct" -> "atrust".takeIf { challengeFailed && gatewayReady }
            "atrust" -> "direct".takeIf { !gatewayReady || challengeFailed }
            else -> null
        }
    }

    /** A gateway sign-in page, HTTP error or invalid image is not an accessible academic route. */
    fun verifiedProbe(statusCode: Int, mediaType: String?, width: Int, height: Int): Boolean =
        statusCode in 200..299 && mediaType == "image" && width in 1..2048 && height in 1..2048

    enum class Presentation { PREPARING, CONNECTING, READY, NEED_GATEWAY, RETRY, CUSTOM_DRAFT }
    fun presentation(
        mode: String?, applied: Boolean, gatewayReady: Boolean,
        captchaReady: Boolean, captchaLoading: Boolean, failed: Boolean, investigating: Boolean,
    ): Presentation = when {
        investigating -> Presentation.CONNECTING
        mode == "custom" && !applied -> Presentation.CUSTOM_DRAFT
        !applied -> Presentation.PREPARING
        captchaReady -> Presentation.READY
        mode == "atrust" && !gatewayReady -> Presentation.NEED_GATEWAY
        captchaLoading -> Presentation.CONNECTING
        failed -> Presentation.RETRY
        else -> Presentation.CONNECTING
    }
}
