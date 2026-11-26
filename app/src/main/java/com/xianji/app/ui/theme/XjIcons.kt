package com.xianji.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.xianji.app.data.Category

/** 和原型同一套线性图标（24×24，圆头描边），用 Icon(tint=…) 上色。 */
object XjIcons {
    val Home = stroke("M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z")
    val Bell = stroke("M6 8a6 6 0 1 1 12 0c0 7 3 9 3 9H3s3-2 3-9M10.3 21a1.94 1.94 0 0 0 3.4 0")
    val Users = stroke("M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M22 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75", circle(9f, 7f, 4f))
    val UserPlus = stroke("M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M19 8v6M22 11h-6", circle(9f, 7f, 4f))
    val User = stroke(circle(12f, 8f, 4f), "M4 21a8 8 0 0 1 16 0")
    val Camera = stroke("M3 8a2 2 0 0 1 2-2h2l2-3h6l2 3h2a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z", circle(12f, 13f, 3.5f))
    val Search = stroke(circle(11f, 11f, 7f), "M20 20l-3.5-3.5")
    val Back = stroke("M15 18l-6-6 6-6")
    val Chevron = stroke("M9 18l6-6-6-6")
    val Close = stroke("M18 6 6 18M6 6l12 12")
    val Check = stroke("M20 6 9 17l-5-5")
    val Trash = stroke("M3 6h18M8 6V4h8v2M19 6l-1 14H6L5 6")
    val Bolt = stroke("M13 2 3 14h9l-1 8 10-12h-9z")
    val Image = stroke("M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z", circle(9f, 9f, 2f), "M21 15l-5-5L5 21")
    val Edit = stroke("M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z")
    val Scan = stroke("M3 7V5a2 2 0 0 1 2-2h2M17 3h2a2 2 0 0 1 2 2v2M21 17v2a2 2 0 0 1-2 2h-2M7 21H5a2 2 0 0 1-2-2v-2M7 12h10")
    val Clock = stroke(circle(12f, 12f, 9f), "M12 7v5l3 2")
    val Calendar = stroke("M5 4h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM16 2v4M8 2v4M3 10h18")
    val Box = stroke("M4 7l8-4 8 4v10l-8 4-8-4zM4 7l8 4 8-4M12 11v10")
    val Sliders = stroke("M4 21v-7M4 10V3M12 21v-9M12 8V3M20 21v-5M20 12V3M1 14h6M9 8h6M17 16h6")
    val Alert = stroke("M12 9v4M12 17h.01M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z")
    val Chart = stroke("M3 3v18h18M7 15l4-4 3 3 5-6")
    val Info = stroke(circle(12f, 12f, 9f), "M12 11v5M12 8h.01")
    val Unlock = stroke("M7 11V7a5 5 0 0 1 9.9-1M5 11h14a1 1 0 0 1 1 1v8a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1v-8a1 1 0 0 1 1-1z")
    val Plus = stroke("M12 5v14M5 12h14")
    val Minus = stroke("M5 12h14")
    val Battery = stroke("M3 7h15a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H3a1 1 0 0 1-1-1V8a1 1 0 0 1 1-1zM22 11v2M6 10v4M10 10v4")
    val Fridge = stroke("M7 2h10a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2zM5 10h14M9 6v1M9 13v3")
    val Share = stroke("M4 12v8a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8M16 6l-4-4-4 4M12 2v13")
    val More = fill(circle(5f, 12f, 2f), circle(12f, 12f, 2f), circle(19f, 12f, 2f))
    val Shake = stroke("M9 5h6a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM2 8l2 2-2 2 2 2-2 2M22 8l-2 2 2 2-2 2 2 2")
    val Chat = stroke("M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z")
    val Send = stroke("M22 2 11 13M22 2l-7 20-4-9-9-4z")
    val Globe = stroke(circle(12f, 12f, 10f), "M2 12h20M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z")
    val Mail = stroke("M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM22 6l-10 7L2 6")
    val At = stroke(circle(12f, 12f, 4f), "M16 8v5a3 3 0 0 0 6 0v-1a10 10 0 1 0-3.92 7.94")
    val Download = stroke("M12 3v12M7 10l5 5 5-5M5 21h14")
    val Copy = stroke("M11 9h9a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-9a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2zM5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1")
    val QrCode = stroke("M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h3v3h-3zM18 18h3v3h-3zM18 14h3M14 18v3")

    val Food = stroke("M4 2v7a3 3 0 0 0 6 0V2M7 2v20M17 2c-2 2-3 5-3 8h6c0-3-1-6-3-8zM17 10v12")
    val Drink = stroke("M8 2h8v3l2 3v13a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V8l2-3zM6 8h12")
    val Pill = stroke("M10.5 20.5l10-10a4.95 4.95 0 1 0-7-7l-10 10a4.95 4.95 0 1 0 7 7zM8.5 8.5l7 7")
    val Jar = stroke("M5 10h14v9a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2zM4 6h16v4H4zM8 15h8")
    val Heart = stroke(HEART)
    val HeartFilled = fill(HEART)
}

val Category.icon: ImageVector
    get() = when (this) {
        Category.FOOD -> XjIcons.Food
        Category.DRINK -> XjIcons.Drink
        Category.MEDICINE -> XjIcons.Pill
        Category.COSMETIC -> XjIcons.Jar
        Category.OTHER -> XjIcons.Box
    }

private const val HEART = "M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7z"

private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

private fun builder() = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)

private fun stroke(vararg paths: String): ImageVector = builder().apply {
    for (p in paths) {
        addPath(
            pathData = addPathNodes(p),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
}.build()

private fun fill(vararg paths: String): ImageVector = builder().apply {
    for (p in paths) addPath(pathData = addPathNodes(p), fill = SolidColor(Color.Black))
}.build()
