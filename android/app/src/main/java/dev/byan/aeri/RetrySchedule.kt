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
