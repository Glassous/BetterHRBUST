package com.glassous.betterhrbust.feature.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptchaAiSolverTest {
    @Test
    fun extractCaptchaCode_parsesFourDigitsOnly() {
        assertEquals(5, CaptchaAiSolver.MAX_ATTEMPTS)
        assertEquals("0987", CaptchaAiSolver.extractCaptchaCode("0987"))
        assertEquals("1234", CaptchaAiSolver.extractCaptchaCode("`1234`"))
        assertEquals("4567", CaptchaAiSolver.extractCaptchaCode("验证码是：4567。"))
        assertNull(CaptchaAiSolver.extractCaptchaCode("aB3d"))
        assertNull(CaptchaAiSolver.extractCaptchaCode("123"))
        assertNull(CaptchaAiSolver.extractCaptchaCode("无法识别"))
    }
}
