package com.nuvio.app.bestcine

import com.nuvio.app.core.build.AppVersionConfig
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.watchprogress.WatchProgressClock
import kotlin.concurrent.Volatile
import kotlin.math.abs

internal object BestCineHmacSigner {
    private const val DRIFT_TOLERANCE_MS = 30_000L

    @Volatile
    private var serverClockOffsetMs: Long = 0L

    fun shouldSignUrl(url: String): Boolean {
        val bcIdx = url.indexOf("/bc_")
        if (bcIdx < 0) return false
        return url.contains("/bestcine-tv/") || url.contains("/bestcine-vod/")
    }

    internal fun currentClockOffsetMs(): Long = serverClockOffsetMs

    internal fun resetClockOffsetForTest() {
        serverClockOffsetMs = 0L
    }

    /**
     * Calibra o offset do relógio usando apenas o header `Date:` de respostas HTTPS
     * do próprio servidor BestCine, evitando 403 quando o relógio do dispositivo está errado.
     */
    fun observeServerDateHeader(
        url: String,
        dateHeader: String?,
        nowMs: Long = WatchProgressClock.nowEpochMs(),
        trustedHostOverride: String? = null,
    ): Boolean {
        if (!isTrustedBestCineOrigin(url, trustedHostOverride)) return false
        val serverMs = parseHttpDateEpochMs(dateHeader) ?: return false
        val newOffset = serverMs - nowMs
        val targetOffset = if (abs(newOffset) <= DRIFT_TOLERANCE_MS) 0L else newOffset
        val prevOffset = serverClockOffsetMs
        if (targetOffset == prevOffset) return false
        serverClockOffsetMs = targetOffset
        return abs(targetOffset - prevOffset) > 15_000L
    }

    internal fun isTrustedBestCineOrigin(url: String, trustedHostOverride: String? = null): Boolean {
        if (!url.startsWith("https://", ignoreCase = true)) return false
        val host = extractHttpsHost(url) ?: return false
        if (host.equals(trustedHostOverride?.trim(), ignoreCase = true)) return true
        val prodHost = BestCineBranding.PRODUCTION_HOST
        if (prodHost.isNotBlank() && host.equals(prodHost, ignoreCase = true)) return true
        val sessionHost = runCatching {
            BestCineAccountRepository.state.value.session?.normalizedBaseUrl
        }.getOrNull()?.let(::extractHttpsHost)
        return sessionHost != null && host.equals(sessionHost, ignoreCase = true)
    }

    private fun extractHttpsHost(url: String): String? {
        if (!url.startsWith("https://", ignoreCase = true)) return null
        val authority = url.substring(8).substringBefore('/').substringBefore('?').trim()
        if (authority.isEmpty()) return null
        val host = if (authority.startsWith("[")) {
            authority.substringBefore(']') + "]"
        } else {
            authority.substringBefore(':')
        }
        return host.lowercase().takeIf { it.isNotEmpty() }
    }

    internal fun parseHttpDateEpochMs(dateHeader: String?): Long? {
        val raw = dateHeader?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // IMF-fixdate / RFC 1123: "Thu, 03 Dec 2026 03:27:29 GMT"
        val afterComma = raw.substringAfter(',', raw).trim()
        val parts = afterComma.split(' ').filter { it.isNotEmpty() }
        if (parts.size < 4) return null
        val day = parts[0].toIntOrNull() ?: return null
        val month = when (parts[1].lowercase()) {
            "jan" -> 1; "feb" -> 2; "mar" -> 3; "apr" -> 4; "may" -> 5; "jun" -> 6
            "jul" -> 7; "aug" -> 8; "sep" -> 9; "oct" -> 10; "nov" -> 11; "dec" -> 12
            else -> return null
        }
        val year = parts[2].toIntOrNull() ?: return null
        val timeParts = parts[3].split(':')
        if (timeParts.size != 3) return null
        val hour = timeParts[0].toIntOrNull() ?: return null
        val minute = timeParts[1].toIntOrNull() ?: return null
        val second = timeParts[2].toIntOrNull() ?: return null
        if (year < 1970 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..60) return null
        val sec = utcEpochSeconds(year, month, day, hour, minute, second)
        return sec * 1_000L
    }

    private fun utcEpochSeconds(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int): Long {
        val y = year - if (month <= 2) 1 else 0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val mAdj = month + if (month > 2) -3 else 9
        val doy = (153 * mAdj + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        val days = era.toLong() * 146097L + doe - 719468L
        return days * 86400L + hour * 3600L + minute * 60L + second
    }

    fun buildHeadersForUrl(
        url: String,
        nowMs: Long = WatchProgressClock.nowEpochMs(),
    ): Map<String, String> {
        val bcIdx = url.indexOf("/bc_")
        if (bcIdx < 0) return emptyMap()
        val isSignedRoute = url.contains("/bestcine-tv/") || url.contains("/bestcine-vod/")
        val isAddonCatalogRoute = url.contains("/manifest.json") || url.contains("/catalog/") || url.contains("/stream/")
        if (!isSignedRoute && !isAddonCatalogRoute) return emptyMap()

        val tokEnd = url.indexOf('/', bcIdx + 1)
        if (tokEnd <= bcIdx + 1) return emptyMap()
        val token = url.substring(bcIdx + 1, tokEnd)

        val queryIdx = url.indexOf('?', bcIdx)
        val pathOnly = if (queryIdx >= 0) url.substring(bcIdx, queryIdx) else url.substring(bcIdx)
        if (pathOnly.isEmpty()) return emptyMap()

        val version = AppVersionConfig.VERSION_NAME.ifBlank {
            AppVersionConfig.DESKTOP_VERSION_NAME
        }.ifBlank { "1.1.15" }

        val activeProfileId = runCatching {
            ProfileRepository.activeProfileId.coerceIn(1, 6)
        }.getOrDefault(1)

        val headers = linkedMapOf(
            "X-BestCine-Client" to "BestCine/$version",
            "X-BestCine-Profile" to activeProfileId.toString(),
        )
        val secret = BestCineClientConfig.CLIENT_SECRET
        if (secret.isNotBlank()) {
            val ts = ((nowMs + serverClockOffsetMs) / 1000L).toString()
            val message = "$token|$pathOnly|$ts"
            headers["X-BestCine-Ts"] = ts
            headers["X-BestCine-Sig"] = hmacSha256Hex(secret, message)
        }
        return headers
    }

    internal fun hmacSha256Hex(key: String, message: String): String {
        val blockSize = 64
        val rawKey = key.encodeToByteArray()
        val keyBlock = ByteArray(blockSize)
        if (rawKey.size > blockSize) {
            val hashed = sha256(rawKey)
            hashed.copyInto(keyBlock, 0, 0, hashed.size)
        } else {
            rawKey.copyInto(keyBlock, 0, 0, rawKey.size)
        }

        val ipad = ByteArray(blockSize) { i -> (keyBlock[i].toInt() xor 0x36).toByte() }
        val opad = ByteArray(blockSize) { i -> (keyBlock[i].toInt() xor 0x5c).toByte() }

        val msgBytes = message.encodeToByteArray()
        val innerInput = ByteArray(blockSize + msgBytes.size)
        ipad.copyInto(innerInput, 0)
        msgBytes.copyInto(innerInput, blockSize)
        val innerHash = sha256(innerInput)

        val outerInput = ByteArray(blockSize + innerHash.size)
        opad.copyInto(outerInput, 0)
        innerHash.copyInto(outerInput, blockSize)
        val outerHash = sha256(outerInput)

        return toLowerHex(outerHash)
    }

    private val SHA256_K = intArrayOf(
        0x428a2f98, 0x71374491, 0xb5c0fbcf.toInt(), 0xe9b5dba5.toInt(),
        0x3956c25b, 0x59f111f1, 0x923f82a4.toInt(), 0xab1c5ed5.toInt(),
        0xd807aa98.toInt(), 0x12835b01, 0x243185be, 0x550c7dc3,
        0x72be5d74, 0x80deb1fe.toInt(), 0x9bdc06a7.toInt(), 0xc19bf174.toInt(),
        0xe49b69c1.toInt(), 0xefbe4786.toInt(), 0x0fc19dc6, 0x240ca1cc,
        0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152.toInt(), 0xa831c66d.toInt(), 0xb00327c8.toInt(), 0xbf597fc7.toInt(),
        0xc6e00bf3.toInt(), 0xd5a79147.toInt(), 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13,
        0x650a7354, 0x766a0abb, 0x81c2c92e.toInt(), 0x92722c85.toInt(),
        0xa2bfe8a1.toInt(), 0xa81a664b.toInt(), 0xc24b8b70.toInt(), 0xc76c51a3.toInt(),
        0xd192e819.toInt(), 0xd6990624.toInt(), 0xf40e3585.toInt(), 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5,
        0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814.toInt(), 0x8cc70208.toInt(),
        0x90befffa.toInt(), 0xa4506ceb.toInt(), 0xbef9a3f7.toInt(), 0xc67178f2.toInt(),
    )

    private fun rotr(x: Int, n: Int): Int = (x ushr n) or (x shl (32 - n))

    private fun sha256(data: ByteArray): ByteArray {
        val bitLen = data.size.toLong() * 8L
        val padZeros = (56 - (data.size + 1) % 64 + 64) % 64
        val totalLen = data.size + 1 + padZeros + 8
        val padded = ByteArray(totalLen)
        data.copyInto(padded, 0)
        padded[data.size] = 0x80.toByte()
        for (i in 0 until 8) {
            padded[totalLen - 8 + i] = ((bitLen ushr (56 - i * 8)) and 0xffL).toByte()
        }

        var h0 = 0x6a09e667
        var h1 = 0xbb67ae85.toInt()
        var h2 = 0x3c6ef372
        var h3 = 0xa54ff53a.toInt()
        var h4 = 0x510e527f
        var h5 = 0x9b05688c.toInt()
        var h6 = 0x1f83d9ab
        var h7 = 0x5be0cd19

        val w = IntArray(64)
        var offset = 0
        while (offset < totalLen) {
            for (i in 0 until 16) {
                val base = offset + i * 4
                w[i] = ((padded[base].toInt() and 0xff) shl 24) or
                    ((padded[base + 1].toInt() and 0xff) shl 16) or
                    ((padded[base + 2].toInt() and 0xff) shl 8) or
                    (padded[base + 3].toInt() and 0xff)
            }
            for (i in 16 until 64) {
                val s0 = rotr(w[i - 15], 7) xor rotr(w[i - 15], 18) xor (w[i - 15] ushr 3)
                val s1 = rotr(w[i - 2], 17) xor rotr(w[i - 2], 19) xor (w[i - 2] ushr 10)
                w[i] = w[i - 16] + s0 + w[i - 7] + s1
            }

            var a = h0
            var b = h1
            var c = h2
            var d = h3
            var e = h4
            var f = h5
            var g = h6
            var h = h7

            for (i in 0 until 64) {
                val s1 = rotr(e, 6) xor rotr(e, 11) xor rotr(e, 25)
                val ch = (e and f) xor (e.inv() and g)
                val temp1 = h + s1 + ch + SHA256_K[i] + w[i]
                val s0 = rotr(a, 2) xor rotr(a, 13) xor rotr(a, 22)
                val maj = (a and b) xor (a and c) xor (b and c)
                val temp2 = s0 + maj

                h = g
                g = f
                f = e
                e = d + temp1
                d = c
                c = b
                b = a
                a = temp1 + temp2
            }

            h0 += a
            h1 += b
            h2 += c
            h3 += d
            h4 += e
            h5 += f
            h6 += g
            h7 += h
            offset += 64
        }

        val out = ByteArray(32)
        val hs = intArrayOf(h0, h1, h2, h3, h4, h5, h6, h7)
        for (i in 0 until 8) {
            val v = hs[i]
            out[i * 4] = (v ushr 24).toByte()
            out[i * 4 + 1] = (v ushr 16).toByte()
            out[i * 4 + 2] = (v ushr 8).toByte()
            out[i * 4 + 3] = v.toByte()
        }
        return out
    }

    private fun toLowerHex(bytes: ByteArray): String {
        val hexChars = "0123456789abcdef"
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xff
            sb.append(hexChars[v ushr 4])
            sb.append(hexChars[v and 0x0f])
        }
        return sb.toString()
    }
}
