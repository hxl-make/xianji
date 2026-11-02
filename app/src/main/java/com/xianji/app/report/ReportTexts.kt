package com.xianji.app.report

import android.content.res.Resources
import androidx.annotation.StringRes
import com.xianji.app.R
import com.xianji.app.domain.FoodGroup
import com.xianji.app.domain.FoodKind
import com.xianji.app.domain.Fmt
import com.xianji.app.domain.Money
import com.xianji.app.domain.Nutrient
import java.text.NumberFormat
import java.time.LocalDate

/** 用 [res] 的语言把月度汇报、营养素、食物种类写成文字。 */
class ReportTexts(private val res: Resources) : ReportWriter {
    override val author: String get() = res.getString(R.string.report_author)

    fun title(r: MonthlyReport): String {
        val month = Fmt.month(res, r.month)
        return if (r.partial) {
            res.getString(R.string.report_title_partial, month, Fmt.shortDate(res, LocalDate.of(r.year, r.month, r.lastDay), LocalDate.of(r.year, 1, 1)))
        } else {
            res.getString(R.string.report_title_month, month)
        }
    }

    fun money(cents: Long): String = res.getString(R.string.money_yuan, Money.format(cents))

    /** 「全家 3 人 · 31 天」。 */
    fun scope(r: MonthlyReport): String = res.getString(
        R.string.report_scope,
        res.getQuantityString(R.plurals.report_people, r.people, r.people),
        res.getQuantityString(R.plurals.report_days, r.lastDay, r.lastDay),
    )

    fun usedLine(r: MonthlyReport): String =
        if (r.used == 0) res.getString(R.string.report_no_used) else res.getQuantityString(R.plurals.report_used, r.used, r.used, money(r.usedCents))

    fun wastedLine(r: MonthlyReport): String =
        if (r.wastedCount == 0) res.getString(R.string.report_no_waste)
        else res.getQuantityString(R.plurals.report_wasted, r.wastedCount, r.wastedCount, money(r.wastedCents))

    fun unpricedNote(r: MonthlyReport): String? = r.wastedUnpriced.takeIf { it > 0 }?.let {
        res.getQuantityString(R.plurals.report_wasted_unpriced, it, it)
    }

    fun unknownNote(r: MonthlyReport): String? = r.unknownFoods.takeIf { it.isNotEmpty() }?.let {
        res.getString(R.string.report_unknown_foods, it.take(5).joinToString(res.getString(R.string.list_separator)))
    }

    fun wastedItem(w: WastedLine): String {
        val name = if (w.quantity > 1) "${w.name} × ${w.quantity}" else w.name
        return w.cents?.let { res.getString(R.string.report_wasted_item, name, money(it)) } ?: name
    }

    fun nutrientName(n: Nutrient): String = res.getString(nutrientNameRes(n))

    /** 「1,234 千卡」「56 克」。 */
    fun amount(n: Nutrient, value: Double): String {
        val number = NumberFormat.getIntegerInstance(res.configuration.locales[0]).format(Math.round(value))
        return res.getString(
            when (n) {
                Nutrient.ENERGY -> R.string.amount_kcal
                Nutrient.CALCIUM, Nutrient.IRON, Nutrient.VITAMIN_C -> R.string.amount_mg
                else -> R.string.amount_g
            },
            number,
        )
    }

    /** 「蛋白质 112%」。 */
    fun nutrientPercent(line: NutrientLine): String = "${line.kind?.let(::nutrientName) ?: line.nutrient} ${line.percent}%"

    /** 消息正文：给旧版本和通知看的纯文字。 */
    override fun text(report: MonthlyReport): String = buildString {
        val sep = res.getString(R.string.list_separator)
        appendLine(title(report))
        appendLine(scope(report))
        appendLine()
        appendLine(usedLine(report))
        if (report.hasNutrition) {
            report.enough.takeIf { it.isNotEmpty() }?.let { lines ->
                appendLine(res.getString(R.string.report_enough_line, lines.joinToString(sep) { nutrientPercent(it) }))
            }
            report.short.takeIf { it.isNotEmpty() }?.let { lines ->
                appendLine(res.getString(R.string.report_short_line, lines.joinToString(sep) { nutrientPercent(it) }))
            }
        }
        unknownNote(report)?.let(::appendLine)
        appendLine()
        appendLine(wastedLine(report))
        if (report.wasted.isNotEmpty()) appendLine(report.wasted.take(10).joinToString(sep) { wastedItem(it) })
        unpricedNote(report)?.let(::appendLine)
        appendLine()
        append(res.getString(R.string.report_footnote))
    }

    companion object {
        @StringRes
        fun nutrientNameRes(n: Nutrient): Int = when (n) {
            Nutrient.ENERGY -> R.string.nutrient_energy
            Nutrient.PROTEIN -> R.string.nutrient_protein
            Nutrient.FAT -> R.string.nutrient_fat
            Nutrient.CARBS -> R.string.nutrient_carbs
            Nutrient.FIBER -> R.string.nutrient_fiber
            Nutrient.CALCIUM -> R.string.nutrient_calcium
            Nutrient.IRON -> R.string.nutrient_iron
            Nutrient.VITAMIN_C -> R.string.nutrient_vitamin_c
        }

        @StringRes
        fun groupName(g: FoodGroup): Int = when (g) {
            FoodGroup.DAIRY -> R.string.food_group_dairy
            FoodGroup.EGG -> R.string.food_group_egg
            FoodGroup.MEAT -> R.string.food_group_meat
            FoodGroup.SEAFOOD -> R.string.food_group_seafood
            FoodGroup.GRAIN -> R.string.food_group_grain
            FoodGroup.SOY -> R.string.food_group_soy
            FoodGroup.VEGETABLE -> R.string.food_group_vegetable
            FoodGroup.FRUIT -> R.string.food_group_fruit
            FoodGroup.SNACK -> R.string.food_group_snack
            FoodGroup.DRINK -> R.string.food_group_drink
            FoodGroup.OIL_SUGAR -> R.string.food_group_oil_sugar
        }

        @StringRes
        fun foodName(k: FoodKind): Int = when (k) {
            FoodKind.MILK -> R.string.food_milk
            FoodKind.YOGURT -> R.string.food_yogurt
            FoodKind.CHEESE -> R.string.food_cheese
            FoodKind.MILK_POWDER -> R.string.food_milk_powder
            FoodKind.EGG -> R.string.food_egg
            FoodKind.PORK -> R.string.food_pork
            FoodKind.PORK_FATTY -> R.string.food_pork_fatty
            FoodKind.BEEF -> R.string.food_beef
            FoodKind.LAMB -> R.string.food_lamb
            FoodKind.CHICKEN -> R.string.food_chicken
            FoodKind.DUCK -> R.string.food_duck
            FoodKind.HAM_SAUSAGE -> R.string.food_ham_sausage
            FoodKind.SAUSAGE -> R.string.food_sausage
            FoodKind.FISH -> R.string.food_fish
            FoodKind.SHRIMP -> R.string.food_shrimp
            FoodKind.RICE -> R.string.food_rice
            FoodKind.FLOUR -> R.string.food_flour
            FoodKind.NOODLES -> R.string.food_noodles
            FoodKind.INSTANT_NOODLES -> R.string.food_instant_noodles
            FoodKind.BREAD -> R.string.food_bread
            FoodKind.STEAMED_BUN -> R.string.food_steamed_bun
            FoodKind.OATS -> R.string.food_oats
            FoodKind.DUMPLINGS -> R.string.food_dumplings
            FoodKind.POTATO -> R.string.food_potato
            FoodKind.SWEET_POTATO -> R.string.food_sweet_potato
            FoodKind.TOFU -> R.string.food_tofu
            FoodKind.SOY_MILK -> R.string.food_soy_milk
            FoodKind.SOYBEAN -> R.string.food_soybean
            FoodKind.LEAFY_GREENS -> R.string.food_leafy_greens
            FoodKind.CABBAGE -> R.string.food_cabbage
            FoodKind.TOMATO -> R.string.food_tomato
            FoodKind.CUCUMBER -> R.string.food_cucumber
            FoodKind.CARROT -> R.string.food_carrot
            FoodKind.BROCCOLI -> R.string.food_broccoli
            FoodKind.MUSHROOM -> R.string.food_mushroom
            FoodKind.VEGETABLE -> R.string.food_vegetable
            FoodKind.APPLE -> R.string.food_apple
            FoodKind.BANANA -> R.string.food_banana
            FoodKind.ORANGE -> R.string.food_orange
            FoodKind.GRAPE -> R.string.food_grape
            FoodKind.PEAR -> R.string.food_pear
            FoodKind.WATERMELON -> R.string.food_watermelon
            FoodKind.STRAWBERRY -> R.string.food_strawberry
            FoodKind.KIWI -> R.string.food_kiwi
            FoodKind.FRUIT -> R.string.food_fruit
            FoodKind.NUTS -> R.string.food_nuts
            FoodKind.BISCUIT -> R.string.food_biscuit
            FoodKind.CHIPS -> R.string.food_chips
            FoodKind.CHOCOLATE -> R.string.food_chocolate
            FoodKind.ICE_CREAM -> R.string.food_ice_cream
            FoodKind.CAKE -> R.string.food_cake
            FoodKind.JUICE -> R.string.food_juice
            FoodKind.SOFT_DRINK -> R.string.food_soft_drink
            FoodKind.WATER_TEA -> R.string.food_water_tea
            FoodKind.OIL -> R.string.food_oil
            FoodKind.SUGAR -> R.string.food_sugar
            FoodKind.HONEY -> R.string.food_honey
        }
    }
}
