package com.xianji.app.ui.me

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianji.app.BuildConfig
import com.xianji.app.R
import com.xianji.app.ui.components.BackHeader
import com.xianji.app.ui.components.IconBadge
import com.xianji.app.ui.components.SectionTitle
import com.xianji.app.ui.components.XCard
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons

/** 关于鲜记：版本号、一句话介绍、隐私说明。 */
@Composable
fun AboutScreen(onBack: () -> Unit, onOpenPrivacy: () -> Unit) {
    val c = Xj.colors
    Column(Modifier.fillMaxSize().background(c.ground)) {
        BackHeader(stringResource(R.string.me_about), onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AppIcon()
                Text(stringResource(R.string.app_name), Modifier.padding(top = 8.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = c.text)
                Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), fontSize = 14.sp, color = c.textMuted)
                Text(
                    stringResource(R.string.about_tagline),
                    Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp),
                    fontSize = 15.sp,
                    color = c.textSoft,
                    textAlign = TextAlign.Center,
                )
            }
            XCard(spacing = 12.dp) {
                SectionTitle(stringResource(R.string.about_privacy_title), Modifier.padding(horizontal = 0.dp))
                Point(XjIcons.User, stringResource(R.string.about_privacy_local))
                Point(XjIcons.Share, stringResource(R.string.about_privacy_sync))
                Point(XjIcons.Scan, stringResource(R.string.about_privacy_scan))
                Text(
                    stringResource(R.string.about_privacy_policy),
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onOpenPrivacy).padding(vertical = 6.dp),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.link,
                )
            }
        }
    }
}

/** 和桌面图标一样：柔白渐变底 + 鲜度色环前景图。两层都按自适应图标的规格画，可见部分是 108dp 里中间的 72dp。 */
@Composable
private fun AppIcon() {
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier.size(88.dp).clip(shape).border(0.5.dp, Xj.colors.divider, shape),
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.requiredSize(132.dp))
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(132.dp))
    }
}

@Composable
private fun Point(icon: ImageVector, text: String) {
    val c = Xj.colors
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        IconBadge(icon, background = c.tint, tint = c.accent, size = 32.dp)
        Text(text, Modifier.weight(1f).padding(top = 5.dp), fontSize = 14.sp, color = c.textSoft)
    }
}
