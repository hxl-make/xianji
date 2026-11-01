package com.xianji.app.ui.family

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianji.app.ui.theme.Xj
import kotlin.math.absoluteValue

private val AVATAR_COLORS = listOf(
    Color(0xFFFCE4EF) to Color(0xFFA3195B),
    Color(0xFFDDF4F4) to Color(0xFF0B6E6E),
    Color(0xFFEDE4FF) to Color(0xFF5B2BB5),
    Color(0xFFFFF3E0) to Color(0xFFA15C00),
    Color(0xFFE6F4EA) to Color(0xFF1E7B34),
)

/** 成员头像：称呼的第一个字，自己用蓝色，家人按 id 固定一个颜色。 */
@Composable
fun MemberAvatar(name: String, id: String, isMe: Boolean, size: Dp = 44.dp, ring: Boolean = false) {
    val c = Xj.colors
    val (bg, fg) = if (isMe) c.primary to c.onPrimary else AVATAR_COLORS[id.hashCode().absoluteValue % AVATAR_COLORS.size]
    Box(
        Modifier.size(size)
            .then(if (ring) Modifier.border(3.dp, c.surface, CircleShape) else Modifier)
            .clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.take(1).ifEmpty { "?" }, color = fg, fontSize = (size.value * 0.38f).sp, fontWeight = FontWeight.Bold)
    }
}

/** 叠在一起的一排头像。 */
@Composable
fun AvatarStack(people: List<Triple<String, String, Boolean>>, size: Dp = 36.dp) {
    Row {
        people.take(5).forEachIndexed { index, (name, id, isMe) ->
            Box(Modifier.offset(x = (-10 * index).dp)) { MemberAvatar(name, id, isMe, size, ring = true) }
        }
    }
}

/** 6 位邀请码，一格一个数字。 */
@Composable
fun CodeBoxes(code: String) {
    val c = Xj.colors
    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        code.padEnd(6).take(6).forEach { digit ->
            Box(
                Modifier.size(width = 44.dp, height = 56.dp).clip(RoundedCornerShape(10.dp)).background(c.field),
                contentAlignment = Alignment.Center,
            ) {
                Text(digit.toString(), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.text)
            }
        }
    }
}
