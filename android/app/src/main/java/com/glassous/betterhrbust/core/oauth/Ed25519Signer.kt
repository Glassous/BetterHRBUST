package com.glassous.betterhrbust.core.oauth

import java.math.BigInteger
import java.security.MessageDigest
import java.util.Base64

/**
 * 纯 Kotlin RFC 8032 Ed25519 签名实现。
 *
 * Android 原生 `java.security` 仅从 API 33 起内置 Ed25519，而本项目 `minSdk = 30`，
 * 因此提供无第三方依赖、跨 API 30+ 一致的 Ed25519 签名器，与桌面端 `core/oauth` 完全互通。
 */
object Ed25519Signer {
    private val P: BigInteger = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val L: BigInteger = BigInteger.ONE.shiftLeft(252).add(
        BigInteger("27742317777372353535851937790883648493")
    )
    private val D: BigInteger = BigInteger.valueOf(-121665)
        .multiply(BigInteger.valueOf(121666).modInverse(P))
        .mod(P)
    private val D2: BigInteger = D.shiftLeft(1).mod(P)

    private val BY: BigInteger = BigInteger.valueOf(4)
        .multiply(BigInteger.valueOf(5).modInverse(P))
        .mod(P)
    private val BX: BigInteger = BigInteger(
        "15112221349535400772501151409588531511454012693041857206046113283949847762202"
    )

    private data class ExtPoint(
        val x: BigInteger,
        val y: BigInteger,
        val z: BigInteger,
        val t: BigInteger
    )

    private val IDENTITY = ExtPoint(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)
    private val BASE = ExtPoint(BX, BY, BigInteger.ONE, BX.multiply(BY).mod(P))

    /**
     * 解析 Base64 编码的 32 字节种子或 64 字节 Ed25519 私钥，返回 32 字节种子。
     */
    fun parsePrivateKeySeedB64(raw: String): ByteArray {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "未配置身份签名私钥（BETTERHRBUST_OAUTH_PRIVATE_KEY）" }
        val decoded = runCatching { Base64.getDecoder().decode(trimmed) }
            .recoverCatching { Base64.getUrlDecoder().decode(trimmed) }
            .getOrElse { throw IllegalArgumentException("解码签名私钥失败: ${it.message}", it) }
        return when (decoded.size) {
            32 -> decoded
            64 -> decoded.copyOfRange(0, 32)
            else -> throw IllegalArgumentException("无效的 Ed25519 私钥长度: ${decoded.size}")
        }
    }

    /**
     * 使用 32 字节 Ed25519 种子对消息进行签名，返回 64 字节签名。
     */
    fun sign(seed: ByteArray, message: ByteArray): ByteArray {
        require(seed.size == 32) { "无效的 Ed25519 种子长度: ${seed.size}" }

        val h = sha512(seed)
        val aBytes = h.copyOfRange(0, 32).apply {
            this[0] = (this[0].toInt() and 0xF8).toByte()
            this[31] = (this[31].toInt() and 0x7F).toByte()
            this[31] = (this[31].toInt() or 0x40).toByte()
        }
        val a = fromLittleEndian(aBytes)
        val prefix = h.copyOfRange(32, 64)

        val pk = encodePoint(scalarMult(BASE, a))
        val r = fromLittleEndian(sha512(prefix + message)).mod(L)
        val rEnc = encodePoint(scalarMult(BASE, r))
        val k = fromLittleEndian(sha512(rEnc + pk + message)).mod(L)
        val s = r.add(k.multiply(a)).mod(L)
        val sEnc = toLittleEndian32(s)

        return rEnc + sEnc
    }

    /**
     * 从 32 字节种子派生 32 字节 Ed25519 公钥（主要用于测试校验）。
     */
    fun publicKeyFromSeed(seed: ByteArray): ByteArray {
        require(seed.size == 32) { "无效的 Ed25519 种子长度: ${seed.size}" }
        val h = sha512(seed)
        val aBytes = h.copyOfRange(0, 32).apply {
            this[0] = (this[0].toInt() and 0xF8).toByte()
            this[31] = (this[31].toInt() and 0x7F).toByte()
            this[31] = (this[31].toInt() or 0x40).toByte()
        }
        val a = fromLittleEndian(aBytes)
        return encodePoint(scalarMult(BASE, a))
    }

    private fun sha512(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-512").digest(data)

    private fun addPoints(p1: ExtPoint, p2: ExtPoint): ExtPoint {
        val a = p1.y.subtract(p1.x).multiply(p2.y.subtract(p2.x)).mod(P)
        val b = p1.y.add(p1.x).multiply(p2.y.add(p2.x)).mod(P)
        val c = D2.multiply(p1.t).mod(P).multiply(p2.t).mod(P)
        val d = p1.z.multiply(p2.z).shiftLeft(1).mod(P)
        val e = b.subtract(a).mod(P)
        val f = d.subtract(c).mod(P)
        val g = d.add(c).mod(P)
        val h = b.add(a).mod(P)
        return ExtPoint(
            x = e.multiply(f).mod(P),
            y = g.multiply(h).mod(P),
            z = f.multiply(g).mod(P),
            t = e.multiply(h).mod(P)
        )
    }

    private fun doublePoint(p: ExtPoint): ExtPoint {
        val a = p.x.multiply(p.x).mod(P)
        val b = p.y.multiply(p.y).mod(P)
        val c = p.z.multiply(p.z).shiftLeft(1).mod(P)
        val d = P.subtract(a) // -a mod P
        val xy = p.x.add(p.y).mod(P)
        val e = xy.multiply(xy).subtract(a).subtract(b).mod(P)
        val g = d.add(b).mod(P)
        val f = g.subtract(c).mod(P)
        val h = d.subtract(b).mod(P)
        return ExtPoint(
            x = e.multiply(f).mod(P),
            y = g.multiply(h).mod(P),
            z = f.multiply(g).mod(P),
            t = e.multiply(h).mod(P)
        )
    }

    private fun scalarMult(point: ExtPoint, scalar: BigInteger): ExtPoint {
        var res = IDENTITY
        var temp = point
        val bitLen = scalar.bitLength()
        for (i in 0 until bitLen) {
            if (scalar.testBit(i)) {
                res = addPoints(res, temp)
            }
            temp = doublePoint(temp)
        }
        return res
    }

    private fun encodePoint(point: ExtPoint): ByteArray {
        val zInv = point.z.modInverse(P)
        val x = point.x.multiply(zInv).mod(P)
        val y = point.y.multiply(zInv).mod(P)
        val out = toLittleEndian32(y)
        if (x.testBit(0)) {
            out[31] = (out[31].toInt() or 0x80).toByte()
        }
        return out
    }

    private fun fromLittleEndian(bytes: ByteArray): BigInteger {
        val bigEndian = ByteArray(bytes.size)
        for (i in bytes.indices) {
            bigEndian[bytes.size - 1 - i] = bytes[i]
        }
        return BigInteger(1, bigEndian)
    }

    private fun toLittleEndian32(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        val out = ByteArray(32)
        // raw 是大端序且可能带前导 0 符号字节
        val start = if (raw.isNotEmpty() && raw[0].toInt() == 0) 1 else 0
        val len = raw.size - start
        val copyLen = minOf(len, 32)
        for (i in 0 until copyLen) {
            out[i] = raw[raw.size - 1 - i]
        }
        return out
    }
}
