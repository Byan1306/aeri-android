// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.junit.Test
import org.junit.Assert.*

class ListeningRulesTest {
    @Test fun thresholds(){
        assertFalse(ListeningRules.counts(29999,29999))
        assertFalse(ListeningRules.counts(14999,30000))
        assertTrue(ListeningRules.counts(15000,30000))
        assertTrue(ListeningRules.counts(240000,600000))
        assertFalse(ListeningRules.counts(239999,null))
        assertTrue(ListeningRules.counts(240000,null))
    }
}
