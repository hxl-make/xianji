package com.xianji.app.domain

import com.xianji.app.data.Category
import com.xianji.app.data.Item
import com.xianji.app.data.Location
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NutritionTest {
    private fun food(name: String, quantity: Int = 1, food: String? = null, grams: Int? = null, category: Category = Category.FOOD) = Item(
        name = name, category = category, location = Location.FRIDGE, expiryDate = LocalDate.of(2026, 11, 1), remindDays = 3,
        quantity = quantity, food = food, grams = grams,
    )

    @Test fun guessesTheHeadNoun() {
        assertEquals(FoodKind.MILK, Nutrition.guess("伊利纯牛奶 250ml"))
        assertEquals(FoodKind.YOGURT, Nutrition.guess("草莓酸奶"))
        assertEquals(FoodKind.BISCUIT, Nutrition.guess("牛奶饼干"))
        assertEquals(FoodKind.EGG, Nutrition.guess("土鸡蛋"))
        assertEquals(FoodKind.CAKE, Nutrition.guess("鸡蛋糕"))
        assertEquals(FoodKind.DUMPLINGS, Nutrition.guess("猪肉白菜水饺"))
        assertEquals(FoodKind.JUICE, Nutrition.guess("苹果汁"))
        assertEquals(FoodKind.SOFT_DRINK, Nutrition.guess("奶茶"))
        assertEquals(FoodKind.MILK, Nutrition.guess("Chocolate Milk"))
        assertEquals(FoodKind.JUICE, Nutrition.guess("orange juice"))
        assertEquals(FoodKind.VEGETABLE, Nutrition.guess("eggplant"))
        assertNull(Nutrition.guess("番茄酱"))
        assertNull(Nutrition.guess("一盒东西"))
    }

    @Test fun manualChoiceWinsOverGuess() {
        assertEquals(FoodKind.CHEESE, Nutrition.kindOf(food("纯牛奶", food = FoodKind.CHEESE.name)))
        assertNull(Nutrition.kindOf(food("纯牛奶", food = Nutrition.NONE)))
        // 不认识的种类名（比如以后的版本加的）按名称猜
        assertEquals(FoodKind.MILK, Nutrition.kindOf(food("纯牛奶", food = "SOMETHING_NEW")))
        // 药品、化妆品不算营养
        assertNull(Nutrition.kindOf(food("维生素 C 片", category = Category.MEDICINE)))
        assertEquals(FoodKind.JUICE, Nutrition.kindOf(food("橙汁", category = Category.DRINK)))
    }

    @Test fun unknownSkipsCondimentsAndNonFood() {
        assertTrue(Nutrition.isUnknown(food("一盒东西")))
        assertFalse(Nutrition.isUnknown(food("生抽酱油")))
        assertFalse(Nutrition.isUnknown(food("一盒东西", food = Nutrition.NONE)))
        assertFalse(Nutrition.isUnknown(food("面霜", category = Category.COSMETIC)))
    }

    @Test fun gramsDefaultToTypicalPackTimesQuantity() {
        assertEquals(500.0, Nutrition.gramsOf(food("纯牛奶", quantity = 2), FoodKind.MILK), 0.0)
        assertEquals(2000.0, Nutrition.gramsOf(food("纯牛奶", quantity = 2, grams = 1000), FoodKind.MILK), 0.0)
        assertEquals(250.0, Nutrition.gramsOf(food("纯牛奶", grams = 0), FoodKind.MILK), 0.0)
    }

    @Test fun sumsIntake() {
        val eaten = listOf(
            food("纯牛奶", quantity = 2),       // 2 × 250 毫升
            food("鸡蛋", quantity = 10),        // 10 × 50 克
            food("一盒东西"),
            food("生抽"),
        )
        val intake = Nutrition.intake(eaten)
        assertEquals(2, intake.counted)
        assertEquals(listOf("一盒东西"), intake.unknown)
        assertEquals(54 * 5.0 + 144 * 5.0, intake.amounts.getValue(Nutrient.ENERGY), 1e-6)
        assertEquals(3.0 * 5 + 13.3 * 5, intake.amounts.getValue(Nutrient.PROTEIN), 1e-6)
        assertEquals(104.0 * 5 + 56 * 5, intake.amounts.getValue(Nutrient.CALCIUM), 1e-6)
        assertEquals(5.0, intake.amounts.getValue(Nutrient.VITAMIN_C), 1e-6)
    }

    @Test fun needScalesWithPeopleAndDays() {
        assertEquals(60.0 * 3 * 31, Nutrition.need(Nutrient.PROTEIN, people = 3, days = 31), 1e-6)
        assertEquals(1925.0 * 2 * 30, Nutrition.need(Nutrient.ENERGY, people = 2, days = 30), 1e-6)
    }

    @Test fun everyKindHasAllNutrientsAndSaneValues() {
        FoodKind.entries.forEach { kind ->
            Nutrient.entries.forEach { n -> assertTrue("$kind $n", kind.per100g(n) >= 0) }
            assertTrue("$kind 能量", kind.per100g(Nutrient.ENERGY) <= 900)
            val macros = kind.per100g(Nutrient.PROTEIN) + kind.per100g(Nutrient.FAT) + kind.per100g(Nutrient.CARBS)
            assertTrue("$kind 三大营养素超过 100 克", macros <= 100.5)
            assertTrue("$kind 默认重量", kind.defaultGrams > 0)
            kind.keywords.forEach { assertEquals("$kind 的关键词要小写", it.lowercase(), it) }
            // 能量和三大营养素对得上（蛋白质、碳水 4 千卡/克，脂肪 9 千卡/克），抄错数字时能发现
            val kcal = kind.per100g(Nutrient.ENERGY)
            val estimate = 4 * kind.per100g(Nutrient.PROTEIN) + 9 * kind.per100g(Nutrient.FAT) + 4 * kind.per100g(Nutrient.CARBS)
            assertTrue("$kind 能量 $kcal，按营养素算是 $estimate", kotlin.math.abs(estimate - kcal) <= maxOf(0.12 * kcal, 6.0))
        }
    }
}
