// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.junit.Assert.*
import org.junit.Test

class RetryScheduleTest {
    @Test fun backoffStopsAndHonorsRateLimits() {
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L, null), (1..5).map { retryDelay(it, null, null) })
        assertEquals(6000L, retryDelay(1, 429, "6"))
        assertEquals(4000L, retryDelay(3, 503, "2"))
        assertNull(retryDelay(1, 503, "120"))
        assertNull(retryDelay(1, 429, "invalid"))
        assertEquals(1000L, retryDelay(1, 408, null))
        assertEquals(2000L, retryDelay(2, 500, null))
        assertEquals(4000L, retryDelay(3, 502, null))
        assertEquals(8000L, retryDelay(4, 504, null))
        for (code in listOf(301, 400, 401, 403, 404, 410, 416)) assertNull(retryDelay(1, code, null))
    }
}
