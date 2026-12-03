package com.nuvio.app.features.addons

import com.nuvio.app.bestcine.BestCineAccountRepository
import com.nuvio.app.bestcine.BestCineHmacSigner

internal suspend fun fetchAddonResponseText(
    url: String,
    forceRefresh: Boolean = false,
): String {
    suspend fun executeOnce(): String {
        val bestCineHeaders = BestCineHmacSigner.buildHeadersForUrl(url)
        val headers = buildMap {
            if (forceRefresh) put("Cache-Control", "no-cache")
            putAll(bestCineHeaders)
        }
        return if (headers.isNotEmpty()) {
            httpGetTextWithHeaders(
                url = url,
                headers = headers,
            )
        } else {
            httpGetText(url)
        }
    }

    val signedRoute = BestCineHmacSigner.shouldSignUrl(url)
    val offsetBefore = BestCineHmacSigner.currentClockOffsetMs()
    val payload = try {
        executeOnce()
    } catch (firstError: Throwable) {
        val isHttp403 = firstError.message?.contains("403") == true
        val offsetAfter = BestCineHmacSigner.currentClockOffsetMs()
        if (signedRoute && isHttp403 && offsetAfter != offsetBefore) {
            try {
                executeOnce()
            } catch (retryError: Throwable) {
                BestCineAccountRepository.inspectAddonExceptionForBan(url, retryError)
                throw retryError
            }
        } else {
            BestCineAccountRepository.inspectAddonExceptionForBan(url, firstError)
            throw firstError
        }
    }
    BestCineAccountRepository.inspectAddonResponseForBan(url, payload)
    return payload
}
