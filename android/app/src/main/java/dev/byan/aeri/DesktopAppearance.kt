// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.content.res.AssetManager
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.json.JSONObject

internal class DesktopAppearance(locale: String) {
    private val data = if (!NativeCore.loaded) JSONObject() else NativeCore.page(
        NativeCore.Format.THEMES, JSONObject().put("locale", locale).toString().toByteArray()
    )
    val themes = data.optJSONArray("themes")?.let { rows ->
        List(rows.length()) { rows.getJSONObject(it) }
    }.orEmpty()
    fun label(id: String, fallback: String) = data.optJSONObject("labels")?.optString(id, fallback) ?: fallback
    fun icon(index: Int) = data.optJSONArray("icons")?.optString(index)
    fun selected(id: String) = themes.find { it.getString("id") == id } ?: themes.firstOrNull() ?: JSONObject()
}

internal fun JSONObject.color(key: String, fallback: Long) = Color(optLong(key, fallback).toInt())

internal fun desktopTypography(assets: AssetManager, key: String): Typography {
    val name = when (key) {
        "dmsans" -> "DMSans"
        "googlesansflex" -> "GoogleSansFlex"
        "figtree" -> "Figtree"
        "instrumentsans" -> "InstrumentSans"
        else -> "Inter"
    }
    val family = FontFamily(
        Font("$name-Regular.ttf", assets, FontWeight.Normal),
        Font("$name-Medium.ttf", assets, FontWeight.Medium),
        Font("$name-SemiBold.ttf", assets, FontWeight.SemiBold)
    )
    val base = Typography()
    return Typography(
        bodyLarge=base.bodyLarge.copy(fontFamily=family),
        bodyMedium=base.bodyMedium.copy(fontFamily=family),
        bodySmall=base.bodySmall.copy(fontFamily=family),
        labelLarge=base.labelLarge.copy(fontFamily=family),
        labelMedium=base.labelMedium.copy(fontFamily=family),
        labelSmall=base.labelSmall.copy(fontFamily=family),
        titleLarge=base.titleLarge.copy(fontFamily=family),
        titleMedium=base.titleMedium.copy(fontFamily=family),
        titleSmall=base.titleSmall.copy(fontFamily=family),
        headlineSmall=base.headlineSmall.copy(fontFamily=family)
    )
}
