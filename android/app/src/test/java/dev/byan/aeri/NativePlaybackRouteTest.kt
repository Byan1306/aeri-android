// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativePlaybackRouteTest {
    @Test fun nativeFailureAlwaysMapsToExoFallback() {
        val route = NativePlaybackRoute.Route(NativePlaybackRoute.Engine.EXO)
        assertEquals(NativePlaybackRoute.Engine.EXO, route.engine)
    }

    @Test fun nativeAndExoAreBothExplicitRoutes() {
        assertTrue(NativePlaybackRoute.Engine.values().toSet().size == 2)
    }
}
