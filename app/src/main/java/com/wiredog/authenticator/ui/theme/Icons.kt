package com.wiredog.authenticator.ui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The design's line icons, on a 24 by 24 grid. */
enum class Icon(private val path: String) {
    SEARCH("M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14z M16 16l4.5 4.5"),
    PLUS("M12 5v14 M5 12h14"),
    GEAR("M12 8.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7z M10.3 3h3.4l.5 2.4 1.7 1 2.3-.8 1.7 3-1.8 1.6v2l1.8 1.6-1.7 3-2.3-.8-1.7 1-.5 2.4h-3.4l-.5-2.4-1.7-1-2.3.8-1.7-3 1.8-1.6v-2L4.1 8.6l1.7-3 2.3.8 1.7-1z"),
    CLOSE("M6 6l12 12 M18 6L6 18"),
    CHECK("M5 12.5l4.5 4.5L19 7.5"),
    CHECK_CIRCLE("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M8 12.5l3 3 5-6"),
    CHEVRON_RIGHT("M9 5l7 7-7 7"),
    CHEVRON_DOWN("M5 9l7 7 7-7"),
    /** Android's own back arrow. */
    BACK("M20 12H5 M11 6l-6 6 6 6"),
    ARROW_UP_RIGHT("M7 17L17 7 M8 7h9v9"),
    PIN("M9 4h6l-1 6 3 3H7l3-3z M12 13v7"),
    COPY("M9 9h10a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1V10a1 1 0 0 1 1-1z M16 9V5a1 1 0 0 0-1-1H5a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h3"),
    TIMER("M12 5a8 8 0 1 0 0 16 8 8 0 0 0 0-16z M12 9v4l2.5 2 M9.5 2.5h5"),
    EDIT("M4 20l1-4L16.5 4.5a2 2 0 0 1 3 3L8 19z M14.5 6.5l3 3"),
    QR("M4 4h6v6H4z M14 4h6v6h-6z M4 14h6v6H4z M14 14h2v2h-2z M18 14h2v2 M14 18h2 M18 18h2v2h-4"),
    TRASH("M4 7h16 M9 7V4h6v3 M6 7l1 13h10l1-13 M10 11v6 M14 11v6"),
    RETRY("M20 12a8 8 0 1 1-2.5-5.8 M20 4v5h-5"),
    UNDO("M10 6L4 12l6 6 M4 12h10a6 6 0 0 1 6 6"),
    WARNING("M12 4l9 16H3z M12 10v4 M12 17v.01"),
    INFO("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M12 11v6 M12 7.5v.01"),
    HELP("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M9.5 9.5a2.5 2.5 0 1 1 3.5 2.3c-.7.4-1 1-1 1.7 M12 17v.01"),
    SHIELD("M12 3l8 3v6c0 4.5-3.2 7.8-8 9-4.8-1.2-8-4.5-8-9V6z"),
    LOCK("M6 11h12a1 1 0 0 1 1 1v7a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1v-7a1 1 0 0 1 1-1z M8 11V8a4 4 0 0 1 8 0v3"),
    FINGERPRINT("M5 8.5a8 8 0 0 1 14 0 M4.5 14c-.3-4.5 2.8-8 7.5-8s7.6 3.3 7.6 7 M7.5 18.5c-1-2-1.5-3.8-1.3-6 .3-2.7 2.8-4.5 5.8-4.5s5.8 2.3 5.8 5c0 1.6-1.1 2.6-2.6 2.6s-2.6-1-2.6-2.6c0-1.400-1.2-2-2.200-1.5 M10 20.5c-1.200-2-1.700-4.5-1-6.5 M13 20.8c-1.500-1-2.400-2.600-2.600-4.300 M16.500 19.5c-1 .2-2-.1-2.700-.7"),
    PASSCODE("M6 6v.01 M12 6v.01 M18 6v.01 M6 12v.01 M12 12v.01 M18 12v.01 M6 18v.01 M12 18v.01 M18 18v.01"),
    EYE("M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12z M12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z"),
    EYE_OFF("M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12z M12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z M4 4l16 16"),
    CLOUD("M7 18a4 4 0 0 1-.6-8A5.5 5.5 0 0 1 17 8.5 4.8 4.8 0 0 1 17 18z M12 11v6 M9.5 13.5L12 11l2.5 2.5"),
    PHONE("M6 3h12a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z M11 18h2"),
    DEVICES("M3 6a1 1 0 0 1 1-1h12a1 1 0 0 1 1 1v9H3z M1 18h16 M19 9h2a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-2a1 1 0 0 1-1-1v-9a1 1 0 0 1 1-1z"),
    DOWNLOAD("M12 4v11 M7 11l5 5 5-5 M5 20h14"),
    SHARE("M12 15V4 M8 8l4-4 4 4 M6 11H5a1 1 0 0 0-1 1v7a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-7a1 1 0 0 0-1-1h-1"),
    KEY("M8.5 4a4.5 4.5 0 1 0 0 9 4.5 4.5 0 0 0 0-9z M11.7 11.7L20 20 M16.5 16.5l2.5-2.5"),
    CAMERA("M4 8h3l1.5-2.5h7L17 8h3a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z M12 10a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7z"),
    IMAGE("M4 5h16a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z M3 17l5-5 4 4 3-3 6 5 M8.5 9.5v.01"),
    FILE("M6 3h8l5 5v12a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z M14 3v5h5"),
    PASTE("M9 4h6v3H9z M9 5.500H6a1 1 0 0 0-1 1V20a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1V6.500a1 1 0 0 0-1-1h-3"),
    KEYBOARD("M3 6h18a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1z M6 10v.01 M10 10v.01 M14 10v.01 M18 10v.01 M7 14h10"),
    STAR("M12 3.500l2.6 5.4 5.900.8-4.300 4.100 1.100 5.800-5.300-2.900-5.300 2.900 1.100-5.800L3.500 9.700l5.900-.8z"),
    INVITE("M9 4a4 4 0 1 0 0 8 4 4 0 0 0 0-8z M2 20a7 7 0 0 1 14 0 M19 8v6 M16 11h6");

    val vector: ImageVector by lazy { build(1.8f) }
    val bold: ImageVector by lazy { build(2.6f) }

    private fun build(width: Float): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            addPath(
                pathData = PathParser().parsePathString(path).toNodes(),
                stroke = SolidColor(Color.Black), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
}

/** `size` is in text units, so icons grow with the text size setting. */
@Composable
fun WDIcon(icon: Icon, size: Float = 20f, color: Color = Color.White, bold: Boolean = false, modifier: Modifier = Modifier) {
    val side = with(LocalDensity.current) { size.sp.toDp() }
    Image(
        rememberVectorPainter(if (bold) icon.bold else icon.vector), null, modifier.size(side),
        colorFilter = ColorFilter.tint(color),
    )
}
