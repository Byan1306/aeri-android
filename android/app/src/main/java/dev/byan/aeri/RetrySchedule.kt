// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

/** Retry transport failures with four bounded delays per load.
 * Never loop on access denials or invalid media. Respect a longer Retry-After
 * by stopping and returning control to the user. */
internal fun retryDelay(attempt: Int, status: Int?, retryAfter: String?): Long? {
    if (attempt !in 1..4) return null
    if (status != null && status !in listOf(408, 429, 500, 502, 503, 504)) return null
    val delay = 1000L shl (attempt - 1)
    if (retryAfter == null) return delay
    val seconds = retryAfter.trim().toLongOrNull() ?: return null
    if (seconds !in 0..8) return null
    return maxOf(delay, seconds * 1000)
}

/** Reuse the PR #1 retry approach for both catalog and source resolution.
 * HTTP authorization failures, malformed payloads and cancelled requests are
 * terminal. Preserve Retry-After instead of retrying prematurely. */
internal suspend fun <T> retryMusicRequest(
    wait: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
    operation: suspend () -> T
): T {
    var attempt = 1
    while (true) {
        try { return operation() }
        catch (error: MusicSearch.HttpError) {
            wait(retryDelay(attempt++, error.status, error.retryAfter) ?: throw error)
        } catch (error: java.io.IOException) {
            // Certificate errors and rejected DNS are not transient.
            if (error is javax.net.ssl.SSLException || error is java.net.UnknownHostException) throw error
            wait(retryDelay(attempt++, null, null) ?: throw error)
        }
    }
}
