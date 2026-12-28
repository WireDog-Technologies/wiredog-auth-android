package com.wiredog.authenticator.ui.components

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.core.Entry
import com.wiredog.authenticator.core.SiteDirectory
import com.wiredog.authenticator.core.autoFillSites
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.wdStyle

/** Logos from Simple Icons, CC0, as path data. The logos are their owners' trademarks. */
private object Brands {
    private var data: Map<String, String>? = null
    private val paths = HashMap<String, Path>()

    fun path(context: Context, slug: String): Path? {
        val all = data ?: context.assets.open("brands.tsv").bufferedReader().useLines { lines ->
            lines.associate { it.substringBefore('\t') to it.substringAfter('\t') }
        }.also { data = it }
        val source = all[slug] ?: return null
        return paths.getOrPut(slug) { PathParser().parsePathString(source).toPath() }
    }
}

/** A built-in logo on its brand color, or the first letter on a tile color. */
@Composable
fun SiteIcon(entry: Entry, size: Dp = 36.dp) {
    val context = LocalContext.current
    val name = entry.title
    val websites = entry.autoFillSites
    val logo = remember(name, websites) { SiteDirectory.shared.logo(websites, name) }
    val path = logo?.let { Brands.path(context, it.slug) }
    val brand = logo?.color?.toLongOrNull(16)
    if (logo != null && path != null && brand != null) {
        Box(
            Modifier.size(size).background(Color(0xFF000000 or brand), CircleShape)
                // A ring, so dark brand colors don't vanish into the card.
                .then(if (isDark(brand)) Modifier.border(1.dp, WD.outline, CircleShape) else Modifier)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(size * 0.52f)) {
                scale(this.size.width / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                    drawPath(path, if (logo.ink) WD.ink else Color.White)
                }
            }
        }
    } else {
        Box(Modifier.size(size).background(tileColor(name), CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            val letter = if (name.isEmpty()) "" else String(Character.toChars(name.codePointAt(0))).uppercase()
            // The letter stays in proportion to its circle at every text size.
            val textSize = with(LocalDensity.current) { (size * 0.42f).toSp() }
            BasicText(letter, style = wdStyle(17f, FontWeight.Bold).copy(fontSize = textSize, lineHeight = textSize))
        }
    }
}

private fun tileColor(name: String): Color {
    var sum = 0
    name.lowercase().codePoints().forEach { sum += it }
    return WD.tiles[Math.floorMod(sum, WD.tiles.size)]
}

private fun isDark(hex: Long): Boolean {
    val r = (hex shr 16) and 0xFF
    val g = (hex shr 8) and 0xFF
    val b = hex and 0xFF
    return r * 3 + g * 6 + b < 600
}
