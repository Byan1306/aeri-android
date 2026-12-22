// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class DesktopAppearanceTest {
    @Test fun originalCatalogAndFontsArePackaged() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        val catalog = DesktopAppearance("es-CR")
        assertEquals("Biblioteca", catalog.label("nav-library", "missing"))
        assertEquals(30, catalog.themes.map { it.getString("id") }.distinct().size)
        assertEquals("aeri", catalog.selected("missing").getString("id"))
        assertEquals(0xff0c0a0eL, catalog.selected("aeri").getLong("base"))
        assertEquals(0xffff3048L, catalog.selected("aeri").getLong("accent"))
        for (i in 0..3) assertTrue(requireNotNull(catalog.icon(i)).isNotEmpty())
        for (font in listOf("Inter", "Figtree", "DMSans", "GoogleSansFlex", "InstrumentSans")) {
            for (weight in listOf("Regular", "Medium", "SemiBold")) {
                assets.open("$font-$weight.ttf").use { assertTrue(it.read() >= 0) }
            }
        }
        assets.open("lucide.ttf").use { assertTrue(it.read() >= 0) }
    }
}
