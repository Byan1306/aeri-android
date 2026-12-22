// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.junit.Assert.*
import org.junit.Test

class RetryScheduleTest {
    @Test fun retryRecoversOnceAndDoesNotBypassProviderDenial() = kotlinx.coroutines.runBlocking {
        var attempts=0
        val waits=mutableListOf<Long>()
        val result=retryMusicRequest(wait={waits.add(it); Unit}) {
            if(++attempts==1)throw MusicSearch.HttpError(503,"3")
            "ok"
        }
        assertEquals("ok",result)
        assertEquals(listOf(3000L),waits)
        val error=runCatching{retryMusicRequest(wait={error("Must not retry")}){throw MusicSearch.HttpError(403)}}.exceptionOrNull()
        assertTrue(error is MusicSearch.HttpError && error.status==403)
    }

    @Test fun backoffStopsAndHonorsRateLimits() {
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L, null), (1..5).map { retryDelay(it, null, null) })
        assertEquals(6000L, retryDelay(1, 429, "6"))
        assertEquals(4000L, retryDelay(3, 503, "2"))
        assertNull(retryDelay(1, 503, "120"))
        assertNull(retryDelay(1, 429, "invalid"))
        for (code in listOf(301, 400, 401, 403, 404, 410, 416)) assertNull(retryDelay(1, code, null))
    }
}
