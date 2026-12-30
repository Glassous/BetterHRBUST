package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.oauth.Ed25519Signer
import com.glassous.betterhrbust.core.oauth.OAuthProtocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64

class OAuthTest {
    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.replace(" ", "").trim()
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    @Test
    fun ed25519_rfc8032_testVectors() {
        // RFC 8032 Section 7.1 TEST 1 (empty message)
        val seed1 = hexToBytes("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")
        val expectedPk1 = "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a"
        val expectedSig1 =
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155" +
                "5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b"

        assertEquals(expectedPk1, bytesToHex(Ed25519Signer.publicKeyFromSeed(seed1)))
        assertEquals(expectedSig1, bytesToHex(Ed25519Signer.sign(seed1, ByteArray(0))))

        // RFC 8032 Section 7.1 TEST 2 (1-byte message 0x72)
        val seed2 = hexToBytes("4ccd089b28ff96da9db6c346ec114e0f5b8a319f35aba624da8cf6ed4fb8a6fb")
        val expectedPk2 = "3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c"
        val expectedSig2 =
            "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da" +
                "085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00"

        assertEquals(expectedPk2, bytesToHex(Ed25519Signer.publicKeyFromSeed(seed2)))
        assertEquals(expectedSig2, bytesToHex(Ed25519Signer.sign(seed2, byteArrayOf(0x72))))
    }

    @Test
    fun parseAuthUrl_and_scopes() {
        val url =
            "betterhrbust://oauth/authorize?client_id=nekohub&redirect_uri=https%3A%2F%2Fhrbustnekohub.vodyanitsa.top%2F%23%2Fprofile%3Fsection%3Dverify&scope=student_id%2Ccollege%2Creal_name%2Cmajor&state=abc123&nonce=n1"
        val req = OAuthProtocol.parseAuthUrl(url).getOrThrow()
        assertEquals("nekohub", req.clientId)
        assertEquals("https://hrbustnekohub.vodyanitsa.top/#/profile?section=verify", req.redirectUri)
        assertEquals("abc123", req.state)
        assertEquals("n1", req.nonce)
        assertEquals(listOf("student_id", "college", "major"), req.scopes)
        assertFalse(req.scopes.contains("real_name"))

        // Reject http redirect_uri
        val badUrl = "betterhrbust://authorize?client_id=nekohub&redirect_uri=http://localhost:8080/cb"
        assertTrue(OAuthProtocol.parseAuthUrl(badUrl).isFailure)
    }

    @Test
    fun buildCallbackUrl_hashAndQueryModes() {
        val hashRedirect = "https://hrbustnekohub.vodyanitsa.top/#/profile?section=verify"
        val hashResult = OAuthProtocol.buildCallbackUrl(hashRedirect, "tok.123.sig", "st1")
        assertEquals(
            "https://hrbustnekohub.vodyanitsa.top/#/profile?section=verify&sso_token=tok.123.sig&state=st1",
            hashResult
        )

        val normalRedirect = "https://hrbustnekohub.vodyanitsa.top/callback"
        val normalResult = OAuthProtocol.buildCallbackUrl(normalRedirect, "tok.123.sig", "st2")
        assertEquals(
            "https://hrbustnekohub.vodyanitsa.top/callback?sso_token=tok.123.sig&state=st2",
            normalResult
        )
    }

    @Test
    fun trustedOrigins_httpsOnly() {
        val trusted = listOf("https://hrbustnekohub.vodyanitsa.top")
        assertTrue(
            OAuthProtocol.isTrustedRedirectUri(
                "https://hrbustnekohub.vodyanitsa.top/#/profile",
                trusted
            )
        )
        assertFalse(
            OAuthProtocol.isTrustedRedirectUri(
                "https://evil.example.com/cb",
                trusted
            )
        )
        assertFalse(
            OAuthProtocol.isTrustedRedirectUri(
                "http://hrbustnekohub.vodyanitsa.top/",
                trusted
            )
        )
    }

    @Test fun legacyStatusWithoutSourceDoesNotBecomeSignedClaim() {
        val legacy=Json.decodeFromString<PersonalInfo>(
            """{"studentNumber":"synthetic","status":"在籍（注册）"}"""
        )
        assertFalse(legacy.statusKnown)
        assertNull(legacy.verifiedStatus)
        val identity=OAuthProtocol.identityFromProfile(legacy)
        assertEquals("", identity.status)
        val req=OAuthProtocol.AuthRequest("synthetic-test","https://example.invalid/callback","s","n",
            listOf(OAuthProtocol.SCOPE_STUDENT_ID,OAuthProtocol.SCOPE_STATUS),"")
        val seed=hexToBytes("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")
        val token=OAuthProtocol.signIdentityToken(req,identity,seed,nowEpochSec=1700000000L)
        val claims=Json.parseToJsonElement(String(Base64.getUrlDecoder().decode(token.split('.')[1]),StandardCharsets.UTF_8)).jsonObject
        assertEquals("synthetic",claims["student_id"]?.jsonPrimitive?.content)
        assertFalse(claims.containsKey("status"))
    }

    @Test fun sourceStudentStatusIsSignedOnlyWhenRequested() {
        val explicit=AcademicParsers.parsePersonalInfo(
            "<table class='form'><tr><th>用户名</th><td>synthetic</td><th>学籍状态</th><td>休学</td></tr></table>"
        )
        assertTrue(explicit.statusKnown)
        assertEquals("休学",explicit.verifiedStatus)
        val identity=OAuthProtocol.identityFromProfile(explicit)
        val req=OAuthProtocol.AuthRequest("synthetic-test","https://example.invalid/callback","s","n",
            listOf(OAuthProtocol.SCOPE_STATUS),"")
        val seed=hexToBytes("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")
        fun claims(request:OAuthProtocol.AuthRequest)=Json.parseToJsonElement(String(Base64.getUrlDecoder().decode(
            OAuthProtocol.signIdentityToken(request,identity,seed,nowEpochSec=1700000000L).split('.')[1]),StandardCharsets.UTF_8)).jsonObject
        assertEquals("休学",claims(req)["status"]?.jsonPrimitive?.content)
        assertFalse(claims(req.copy(scopes=listOf(OAuthProtocol.SCOPE_STUDENT_ID))).containsKey("status"))
    }

    @Test
    fun signIdentityToken_producesValidJwtStructure() {
        val seed = hexToBytes("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")
        val req = OAuthProtocol.AuthRequest(
            clientId = "nekohub",
            redirectUri = "https://hrbustnekohub.vodyanitsa.top/#/profile",
            state = "s1",
            nonce = "n1",
            scopes = listOf("student_id", "college", "major"),
            rawUrl = "betterhrbust://oauth/authorize?client_id=nekohub"
        )
        val identity = OAuthProtocol.StudentIdentity(
            studentNumber = "20230001",
            college = "计算机科学与技术学院",
            major = "软件工程"
        )
        val jwt = OAuthProtocol.signIdentityToken(req, identity, seed, nowEpochSec = 1700000000L, ttlSec = 180L)
        val parts = jwt.split('.')
        assertEquals(3, parts.size)

        val decoder = Base64.getUrlDecoder()
        val header = Json.parseToJsonElement(String(decoder.decode(parts[0]), StandardCharsets.UTF_8)).jsonObject
        assertEquals("EdDSA", header["alg"]?.jsonPrimitive?.content)
        assertEquals("JWT", header["typ"]?.jsonPrimitive?.content)

        val claims = Json.parseToJsonElement(String(decoder.decode(parts[1]), StandardCharsets.UTF_8)).jsonObject
        assertEquals("20230001", claims["student_id"]?.jsonPrimitive?.content)
        assertEquals("nekohub", claims["aud"]?.jsonPrimitive?.content)
        assertEquals("计算机科学与技术学院", claims["college"]?.jsonPrimitive?.content)
        assertEquals("软件工程", claims["major"]?.jsonPrimitive?.content)
        assertEquals(OAuthProtocol.PURPOSE_CAMPUS_VERIFY, claims["purpose"]?.jsonPrimitive?.content)
    }

    @Test
    fun signClientAssertion_containsPurposeAndStudentId() {
        val seed = hexToBytes("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")
        val jwt = OAuthProtocol.signClientAssertion(
            studentId = "20230001",
            audience = "hrbust-nekohub",
            purpose = OAuthProtocol.PURPOSE_CLIENT_DETECT,
            privateKeySeed = seed,
            nowEpochSec = 1700000000L,
            ttlSec = 120L
        )
        val parts = jwt.split('.')
        assertEquals(3, parts.size)
        val decoder = Base64.getUrlDecoder()
        val claims = Json.parseToJsonElement(String(decoder.decode(parts[1]), StandardCharsets.UTF_8)).jsonObject
        assertEquals("20230001", claims["student_id"]?.jsonPrimitive?.content)
        assertEquals("hrbust-nekohub", claims["aud"]?.jsonPrimitive?.content)
        assertEquals(OAuthProtocol.PURPOSE_CLIENT_DETECT, claims["purpose"]?.jsonPrimitive?.content)
        assertEquals("1700000120", claims["exp"]?.jsonPrimitive?.content)
    }

    @Test
    fun parsePrivateKeySeedB64_supports32ByteSeedAnd64ByteGoPrivateKey() {
        val seed = hexToBytes("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")
        val pk = Ed25519Signer.publicKeyFromSeed(seed)
        val combined64 = seed + pk
        val b64Seed = Base64.getEncoder().encodeToString(seed)
        val b64Combined = Base64.getEncoder().encodeToString(combined64)

        assertEquals(bytesToHex(seed), bytesToHex(Ed25519Signer.parsePrivateKeySeedB64(b64Seed)))
        assertEquals(bytesToHex(seed), bytesToHex(Ed25519Signer.parsePrivateKeySeedB64(b64Combined)))
    }
}
