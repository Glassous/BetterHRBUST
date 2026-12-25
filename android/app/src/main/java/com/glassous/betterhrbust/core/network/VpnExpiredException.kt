package com.glassous.betterhrbust.core.network

import java.io.IOException

/**
 * 校外 aTrust 网关会话已过期或未建立。
 *
 * 与 [SessionExpiredException]（教务 `JSESSIONID` 过期）保持独立，
 * 避免 VPN 网关未连通时误触发教务会话过期横幅或消耗 AI 验证码识别次数。
 */
class VpnExpiredException(
    message: String = "校外 aTrust 会话已过期，请重新连接 aTrust"
) : IOException(message)
