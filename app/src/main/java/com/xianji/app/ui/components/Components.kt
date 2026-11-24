package com.xianji.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.xianji.app.R
import com.xianji.app.data.Category
import com.xianji.app.domain.Freshness
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import com.xianji.app.ui.theme.icon
import java.io.File

/** 白色圆角卡片。 */
@Composable
fun XCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(14.dp),
    spacing: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Xj.colors.surface).padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, count: Int? = null) {
    Row(modifier.padding(horizontal = 4.dp).semantics(mergeDescendants = true) { heading() }) {
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Xj.colors.text)
        if (count != null) {
            Spacer(Modifier.width(6.dp))
            Text("$count", fontSize = 17.sp, color = Xj.colors.textMuted)
        }
    }
}

@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier, required: Boolean = false) {
    if (!required) {
        Text(text, modifier, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Xj.colors.text)
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Xj.colors.text)
            Text("*", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Xj.colors.danger)
        }
    }
}

@Composable
fun FieldError(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = 13.sp, color = Xj.colors.danger)
}

@Composable
fun XDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier, thickness = 1.dp, color = Xj.colors.divider)
}

/** 「还剩 2 天」这类状态标签，红 / 橙 / 绿分别是已过期 / 快过期 / 新鲜。 */
@Composable
fun StatusPill(text: String, freshness: Freshness, modifier: Modifier = Modifier) {
    val c = Xj.colors
    val (bg, fg) = when (freshness) {
        Freshness.EXPIRED -> c.expiredBg to c.expiredFg
        Freshness.SOON -> c.soonBg to c.soonFg
        Freshness.FRESH -> c.freshBg to c.freshFg
    }
    Text(
        text,
        modifier.clip(CircleShape).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
        color = fg,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
    )
}

/** 胶囊选择项：看起来 34dp 高，点击区域按无障碍要求放大到 48dp。 */
@Composable
fun SelectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    idle: Color = Xj.colors.field,
) {
    val c = Xj.colors
    Text(
        label,
        modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(17.dp))
            .background(if (selected) c.tint else idle)
            .selectable(selected = selected, onClick = onClick, role = Role.Button)
            .heightIn(min = 34.dp)
            .wrapContentHeight(Alignment.CenterVertically)
            .padding(horizontal = 14.dp),
        color = if (selected) c.link else c.text,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
    )
}

@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = Xj.colors.control,
    tint: Color = Xj.colors.text,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    badge: Int = 0,
    enabled: Boolean = true,
) {
    Box(modifier.size(size)) {
        Box(
            Modifier.fillMaxSize().clip(CircleShape).background(background)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription, Modifier.size(iconSize), tint = tint)
        }
        if (badge > 0) {
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp)
                    .border(2.dp, Xj.colors.surface, CircleShape).padding(2.dp)
                    .clip(CircleShape).background(Xj.colors.danger)
                    .sizeIn(minWidth = 18.dp, minHeight = 18.dp).padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (badge > 99) "99+" else "$badge", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    container: Color = Xj.colors.primary,
    content: Color = Xj.colors.onPrimary,
) {
    val c = Xj.colors
    val fg = if (enabled) content else c.textMuted
    Row(
        modifier.height(48.dp).clip(RoundedCornerShape(10.dp)).background(if (enabled) container else c.control)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp), tint = fg)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = fg, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    PrimaryButton(text, onClick, modifier, enabled, icon, container = Xj.colors.control, content = Xj.colors.text)
}

/** 物品缩略图：有照片显示照片，没有就显示分类图标。 */
@Composable
fun ItemThumb(photoPath: String?, category: Category, size: Dp, modifier: Modifier = Modifier, corner: Dp = 12.dp) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(corner)).background(Xj.colors.field),
        contentAlignment = Alignment.Center,
    ) {
        if (photoPath != null) {
            AsyncImage(model = File(photoPath), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(category.icon, null, Modifier.size(size * 0.54f), tint = Xj.colors.textSoft)
        }
    }
}

/** 圆形底色上的小图标，用在设置项、详情行前面。 */
@Composable
fun IconBadge(icon: ImageVector, modifier: Modifier = Modifier, background: Color = Xj.colors.control, tint: Color = Xj.colors.text, size: Dp = 36.dp) {
    Box(modifier.size(size).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size * 0.52f), tint = tint)
    }
}

/** 一级页面的标题栏：大标题 + 右侧圆形按钮。 */
@Composable
fun TitleHeader(title: String, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(Xj.colors.surface).statusBarsPadding().height(60.dp).padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title,
            Modifier.weight(1f).semantics { heading() },
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = Xj.colors.text,
        )
        actions()
    }
}

/** 二级页面的标题栏：返回 + 标题。 */
@Composable
fun BackHeader(title: String, onBack: () -> Unit, divider: Boolean = true, actions: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().background(Xj.colors.surface).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(XjIcons.Back, stringResource(R.string.back), onBack, background = Color.Transparent, size = 48.dp, iconSize = 24.dp)
            Text(
                title,
                Modifier.weight(1f).padding(start = 4.dp).semantics { heading() },
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Xj.colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            actions()
        }
        if (divider) XDivider()
    }
}

/** 页面底部固定的按钮栏；传 [hint] 时在按钮上方显示一行醒目提示。 */
@Composable
fun BottomActionBar(hint: String? = null, content: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Xj.colors.surface)) {
        XDivider()
        Column(
            Modifier.navigationBarsPadding().fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (hint != null) {
                Text(hint, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Xj.colors.danger)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

@Composable
fun XSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val c = Xj.colors
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedTrackColor = c.primary,
            checkedThumbColor = Color.White,
            checkedBorderColor = Color.Transparent,
            uncheckedTrackColor = c.switchOff,
            uncheckedThumbColor = Color.White,
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

/** 设置页和详情页的一行：图标 + 标题(+说明) + 右侧的值或控件。 */
@Composable
fun InfoRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    onClick: (() -> Unit)? = null,
    /** 删除数据这类操作：标题和图标用红色。 */
    danger: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    val c = Xj.colors
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (danger) IconBadge(icon, tint = c.danger) else IconBadge(icon)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = if (danger) c.danger else c.text)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = c.textMuted)
        }
        if (value != null) Text(value, fontSize = 15.sp, color = c.textMuted, textAlign = TextAlign.End)
        if (trailing != null) trailing()
        else if (onClick != null) Icon(XjIcons.Chevron, null, Modifier.size(18.dp), tint = c.textMuted)
    }
}

/** 空状态：图标 + 一句话 + 说明。 */
@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    XCard(modifier, padding = PaddingValues(horizontal = 20.dp, vertical = 32.dp), spacing = 8.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IconBadge(icon, background = Xj.colors.tint, tint = Xj.colors.accent, size = 64.dp)
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Xj.colors.text)
            Text(body, fontSize = 14.sp, color = Xj.colors.textMuted, textAlign = TextAlign.Center)
            if (action != null) {
                Spacer(Modifier.height(4.dp))
                action()
            }
        }
    }
}
