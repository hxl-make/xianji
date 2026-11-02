package com.xianji.app.ui.privacy

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xianji.app.R
import com.xianji.app.XianjiApp
import com.xianji.app.data.PRIVACY_POLICY_VERSION
import com.xianji.app.ui.components.BackHeader
import com.xianji.app.ui.components.BottomActionBar
import com.xianji.app.ui.components.PrimaryButton
import com.xianji.app.ui.components.SecondaryButton
import com.xianji.app.ui.theme.Xj
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 第一次打开（或隐私政策更新后）先请用户阅读并同意隐私政策，同意前不显示 App 内容，也不开始和家人同步。
 * 不同意就退出 App。
 */
@Composable
fun PrivacyGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as XianjiApp).container
    val accepted by remember { container.settings.settings.map { it.privacyAccepted >= PRIVACY_POLICY_VERSION } }
        .collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    when (accepted) {
        null -> Box(Modifier.fillMaxSize().background(Xj.colors.ground))
        true -> content()
        false -> ConsentScreen(
            onAgree = {
                scope.launch {
                    container.settings.setPrivacyAccepted(PRIVACY_POLICY_VERSION)
                    container.sync.start()
                }
            },
            onDisagree = { (context as? Activity)?.finishAffinity() },
        )
    }
}

@Composable
private fun ConsentScreen(onAgree: () -> Unit, onDisagree: () -> Unit) {
    val c = Xj.colors
    var reading by rememberSaveable { mutableStateOf(false) }
    if (reading) {
        BackHandler { reading = false }
        PrivacyPolicyScreen(onBack = { reading = false })
        return
    }
    Column(Modifier.fillMaxSize().background(c.ground).statusBarsPadding()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.consent_title), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(stringResource(R.string.consent_body), fontSize = 15.sp, lineHeight = 24.sp, color = c.textSoft)
            Text(
                stringResource(R.string.consent_read_policy),
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { reading = true }.padding(vertical = 8.dp),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = c.link,
            )
        }
        BottomActionBar {
            SecondaryButton(stringResource(R.string.consent_disagree), onDisagree, Modifier.weight(1f))
            PrimaryButton(stringResource(R.string.consent_agree), onAgree, Modifier.weight(1f))
        }
    }
}

/** 隐私政策全文。 */
@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    val c = Xj.colors
    Column(Modifier.fillMaxSize().background(c.ground)) {
        BackHeader(stringResource(R.string.privacy_policy_title), onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp).navigationBarsPadding().fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.privacy_policy_updated), fontSize = 13.sp, color = c.textMuted)
            Text(stringResource(R.string.privacy_policy_body), fontSize = 15.sp, lineHeight = 24.sp, color = c.text)
        }
    }
}
