package com.xianji.app.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.xianji.app.AppLanguage
import com.xianji.app.R
import com.xianji.app.data.FamilyPrefs
import com.xianji.app.domain.DateSource
import com.xianji.app.domain.ParsedDates
import com.xianji.app.domain.ShelfLife
import com.xianji.app.domain.ShelfUnit

/** 当前界面语言的资源，给 Fmt、daysBadge 这些需要 Resources 的函数用。 */
@Composable
fun res(): Resources = LocalContext.current.resources

/** 自己的称呼；没设置时显示「我」/「Me」。 */
@Composable
fun FamilyPrefs.shownName(): String = myName.ifBlank { stringResource(R.string.me) }

/** 物品的添加人／处理人：是自己就显示「我」/「Me」，家人显示称呼。 */
@Composable
fun FamilyPrefs.personName(name: String): String = if (isMe(name)) stringResource(R.string.me) else name

/** 同一条文字在所有支持的语言里的说法。家人可能用另一种语言，比如别人发的「@所有人」在英文界面也要认得出来。 */
fun Context.inAllLanguages(@StringRes id: Int): List<String> = AppLanguage.entries.mapNotNull { it.locale }.map { locale ->
    val config = Configuration(resources.configuration).apply { setLocales(LocaleList(locale)) }
    createConfigurationContext(config).getString(id)
}.distinct()

/** 保质期单位。ShelfUnit.label 是存进数据库的中文，界面上用这里的。 */
fun ShelfUnit.text(res: Resources, amount: Int): String = when (this) {
    ShelfUnit.DAY -> res.getQuantityString(R.plurals.shelf_days, amount, amount)
    ShelfUnit.MONTH -> res.getQuantityString(R.plurals.shelf_months, amount, amount)
    ShelfUnit.YEAR -> res.getQuantityString(R.plurals.shelf_years, amount, amount)
}

/** 选单位的按钮上只写单位。 */
fun ShelfUnit.unitName(res: Resources): String = res.getString(
    when (this) {
        ShelfUnit.DAY -> R.string.shelf_unit_day
        ShelfUnit.MONTH -> R.string.shelf_unit_month
        ShelfUnit.YEAR -> R.string.shelf_unit_year
    }
)

/** 「9 个月」「9 months」。 */
fun ShelfLife.text(res: Resources): String = unit.text(res, amount)

/** 识别结果是怎么得出来的。 */
fun ParsedDates.explanation(res: Resources): String = when (source) {
    DateSource.LABELED -> res.getString(R.string.source_labeled)
    DateSource.COMPUTED -> res.getString(R.string.source_computed, shelfLife?.text(res) ?: "")
    DateSource.GUESSED -> res.getString(R.string.source_guessed)
    DateSource.PRODUCTION_ONLY -> res.getString(R.string.source_production_only)
    DateSource.NONE -> shelfLife?.let { res.getString(R.string.source_shelf_only, it.text(res)) }
        ?: res.getString(R.string.source_none)
}
