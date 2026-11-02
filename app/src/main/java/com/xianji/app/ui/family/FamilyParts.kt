package com.xianji.app.ui.family

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.xianji.app.XianjiApp
import com.xianji.app.data.Member
import com.xianji.app.ui.theme.Xj
import java.io.File
import kotlin.math.absoluteValue

private val AVATAR_COLORS = listOf(
    Color(0xFFFCE4EF) to Color(0xFFA3195B),
    Color(0xFFDDF4F4) to Color(0xFF0B6E6E),
    Color(0xFFEDE4FF) to Color(0xFF5B2BB5),
    Color(0xFFFFF3E0) to Color(0xFFA15C00),
    Color(0xFFE6F4EA) to Color(0xFF1E7B34),
)

/**
 * 成员头像：换过照片的显示照片，否则显示称呼的第一个字（自己用蓝色，家人按 id 固定一个颜色）。
 * [avatar] 是 PhotoStore 里的文件名；家人的头像照片还没传过来时先显示首字。
 */
@Composable
fun MemberAvatar(name: String, id: String, isMe: Boolean, size: Dp = 44.dp, ring: Boolean = false, avatar: String? = null) {
    val c = Xj.colors
    val (bg, fg) = if (isMe) c.primary to c.onPrimary else AVATAR_COLORS[id.hashCode().absoluteValue % AVATAR_COLORS.size]
    val photo = avatarFile(avatar)
    Box(
        Modifier.size(size)
            .then(if (ring) Modifier.border(3.dp, c.surface, CircleShape) else Modifier)
            .clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            AsyncImage(model = photo, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(name.take(1).ifEmpty { "?" }, color = fg, fontSize = (size.value * 0.38f).sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** 头像文件名 → 本机的照片文件；还没有这张照片时为空，照片传到后自动刷新。 */
@Composable
private fun avatarFile(avatar: String?): File? {
    if (avatar == null) return null
    val photos = (LocalContext.current.applicationContext as XianjiApp).container.photos
    val version by photos.changes.collectAsState()
    return remember(avatar, version) { photos.fileFor(avatar).takeIf { it.isFile } }
}

/** 头像叠成一排时用的一个人。 */
data class AvatarPerson(val name: String, val id: String, val isMe: Boolean, val avatar: String?)

fun Member.toAvatarPerson(myId: String) = AvatarPerson(name, id, id == myId, avatar)

/** 叠在一起的一排头像。 */
@Composable
fun AvatarStack(people: List<AvatarPerson>, size: Dp = 36.dp) {
    Row {
        people.take(5).forEachIndexed { index, p ->
            Box(Modifier.offset(x = (-10 * index).dp)) { MemberAvatar(p.name, p.id, p.isMe, size, ring = true, avatar = p.avatar) }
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
