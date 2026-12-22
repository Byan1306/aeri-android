// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

@Composable
internal fun AeriBrandHeader(accent: Color, onSearch: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(64.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Aeri",
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.8).sp
            )
            Text("Listen with feeling", fontSize = 12.sp, color = MaterialTheme.colorScheme.secondary)
        }
        IconButton(onClick = onSearch, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Search, contentDescription = "Search")
        }
    }
}

@Composable
internal fun AeriCategoryStrip(
    accent: Color,
    categories: List<String>,
    selected: String,
    onSelected: (String) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = 18.dp)
    ) {
        items(categories) { category ->
            val active = category == selected
            Surface(
                onClick = { onSelected(category) },
                shape = RoundedCornerShape(18.dp),
                color = if (active) accent else MaterialTheme.colorScheme.surface,
                border = if (active) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                modifier = Modifier.height(36.dp)
            ) {
                Box(modifier = Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    Text(
                        category,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
internal fun AeriThemeGrid(
    themes: List<JSONObject>,
    accent: Color,
    selectedId: String,
    onSelect: (JSONObject) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.height(420.dp)
    ) {
        items(themes, key = { it.getString("id") }) { row ->
            val id = row.getString("id")
            val themeAccent = row.color("accent", 0xffff3048)
            val base = row.color("base", 0xff0c0a0e)
            val selected = id == selectedId
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = base,
                border = if (selected) BorderStroke(2.dp, accent) else BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                onClick = { onSelect(row) },
                modifier = Modifier.height(112.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(themeAccent.copy(alpha = 0.62f), base)))) {
                    Column(modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                        Text(
                            row.getString("name"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(if (selected) "Selected" else "Preview", fontSize = 11.sp, color = Color.White.copy(alpha = 0.72f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun AeriLibraryTabs(
    selected: Int,
    onSelected: (Int) -> Unit
) {
    val labels = listOf("Playlists", "Songs", "Albums", "Artists")
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(labels.indices.toList()) { index ->
            val active = selected == index
            Surface(
                onClick = { onSelected(index) },
                shape = RoundedCornerShape(18.dp),
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                modifier = Modifier.height(36.dp)
            ) {
                Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text(labels[index], fontSize = 13.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}
