package com.xianji.app.domain

import com.xianji.app.data.Category
import com.xianji.app.data.Item

/**
 * 月度汇报比较的营养素。[dailyNeed] 是一个成年人一天的推荐量：
 * 《中国居民膳食营养素参考摄入量（2023 版）》18–49 岁、轻体力活动，男女取平均。
 * 能量 男 2150 / 女 1700 千卡；蛋白质 65 / 55 克；铁 12 / 18 毫克；钙 800 毫克；维生素 C 100 毫克；
 * 膳食纤维取 25–30 克的下限；脂肪按能量的 25%、碳水化合物按 55% 折算成克。
 */
enum class Nutrient(val dailyNeed: Double) {
    ENERGY(1925.0),
    PROTEIN(60.0),
    FAT(53.0),
    CARBS(265.0),
    FIBER(25.0),
    CALCIUM(800.0),
    IRON(15.0),
    VITAMIN_C(100.0),
}

enum class FoodGroup { DAIRY, EGG, MEAT, SEAFOOD, GRAIN, SOY, VEGETABLE, FRUIT, SNACK, DRINK, OIL_SUGAR }

private fun per100(kcal: Number, protein: Number, fat: Number, carbs: Number, fiber: Number, calcium: Number, iron: Number, vitaminC: Number) =
    listOf(kcal, protein, fat, carbs, fiber, calcium, iron, vitaminC).map { it.toDouble() }

/**
 * 常见食物每 100 克（毫升）可食部分的营养，参考《中国食物成分表》，取整后的近似值，只用来粗略估算。
 * 顺序同 [Nutrient]：能量（千卡）、蛋白质、脂肪、碳水化合物、膳食纤维（克）、钙、铁、维生素 C（毫克）。
 * [defaultGrams] 是没填净含量时，一件按多少克算（常见包装）。
 * [keywords] 用来按名称猜是哪种食物，见 [Nutrition.guess]。
 */
enum class FoodKind(val group: FoodGroup, val defaultGrams: Int, private val values: List<Double>, val keywords: List<String>) {
    MILK(FoodGroup.DAIRY, 250, per100(54, 3.0, 3.2, 3.4, 0, 104, 0.3, 1), listOf("牛奶", "纯奶", "鲜奶", "奶", "milk")),
    YOGURT(FoodGroup.DAIRY, 200, per100(72, 2.5, 2.7, 9.3, 0, 118, 0.4, 1), listOf("酸奶", "酸牛奶", "优酸乳", "乳酸菌", "yogurt", "yoghurt")),
    CHEESE(FoodGroup.DAIRY, 100, per100(328, 25.7, 23.5, 3.5, 0, 799, 2.4, 0), listOf("奶酪", "芝士", "干酪", "奶酪棒", "cheese")),
    MILK_POWDER(FoodGroup.DAIRY, 400, per100(478, 20.1, 21.2, 51.7, 0, 676, 1.2, 4), listOf("奶粉", "milk powder", "formula")),
    EGG(FoodGroup.EGG, 50, per100(144, 13.3, 8.8, 2.8, 0, 56, 2.0, 0), listOf("鸡蛋", "鸭蛋", "鹌鹑蛋", "蛋", "皮蛋", "咸蛋", "egg")),
    PORK(FoodGroup.MEAT, 500, per100(143, 20.3, 6.2, 1.5, 0, 6, 3.0, 0), listOf("猪肉", "里脊", "瘦肉", "排骨", "猪", "肉馅", "肉末", "pork")),
    PORK_FATTY(FoodGroup.MEAT, 500, per100(395, 13.2, 37.0, 2.4, 0, 6, 1.6, 0), listOf("五花肉", "五花", "肥肉", "猪蹄", "肘子", "pork belly")),
    BEEF(FoodGroup.MEAT, 500, per100(106, 20.2, 2.3, 1.2, 0, 9, 2.8, 0), listOf("牛肉", "牛排", "肥牛", "牛腩", "牛腱", "beef", "steak")),
    LAMB(FoodGroup.MEAT, 500, per100(203, 19.0, 14.1, 0, 0, 6, 2.3, 0), listOf("羊肉", "羊排", "羊", "lamb", "mutton")),
    CHICKEN(FoodGroup.MEAT, 500, per100(167, 19.3, 9.4, 1.3, 0, 9, 1.4, 0), listOf("鸡肉", "鸡胸", "鸡腿", "鸡翅", "鸡", "chicken")),
    DUCK(FoodGroup.MEAT, 500, per100(240, 15.5, 19.7, 0.2, 0, 6, 2.2, 0), listOf("鸭肉", "烤鸭", "鸭", "duck")),
    HAM_SAUSAGE(FoodGroup.MEAT, 240, per100(212, 14.0, 10.4, 15.6, 0, 9, 4.5, 0), listOf("火腿肠", "火腿", "午餐肉", "培根", "ham", "bacon")),
    SAUSAGE(FoodGroup.MEAT, 500, per100(508, 24.1, 40.7, 11.2, 0, 14, 5.8, 0), listOf("香肠", "腊肠", "腊肉", "sausage")),
    FISH(FoodGroup.SEAFOOD, 500, per100(113, 16.6, 5.2, 0, 0, 38, 0.8, 0), listOf("鱼", "鱼肉", "鱼片", "三文鱼", "带鱼", "鲈鱼", "鳕鱼", "fish", "salmon", "cod")),
    SHRIMP(FoodGroup.SEAFOOD, 300, per100(93, 18.6, 0.8, 2.8, 0, 62, 1.5, 0), listOf("虾", "虾仁", "大虾", "shrimp", "prawn")),
    RICE(FoodGroup.GRAIN, 5000, per100(346, 7.4, 0.8, 77.9, 0.7, 13, 2.3, 0), listOf("大米", "米", "粳米", "籼米", "糯米", "rice")),
    FLOUR(FoodGroup.GRAIN, 2500, per100(349, 10.3, 1.1, 75.2, 0.6, 27, 2.7, 0), listOf("面粉", "小麦粉", "flour")),
    NOODLES(FoodGroup.GRAIN, 500, per100(346, 10.3, 0.6, 75.6, 0.2, 17, 3.5, 0), listOf("挂面", "面条", "面", "意面", "米粉", "粉丝", "noodle", "pasta", "spaghetti")),
    INSTANT_NOODLES(FoodGroup.GRAIN, 100, per100(472, 9.5, 21.1, 61.6, 0.7, 25, 4.1, 0), listOf("方便面", "泡面", "拉面", "instant noodle", "ramen")),
    BREAD(FoodGroup.GRAIN, 150, per100(312, 8.3, 5.1, 58.6, 0.5, 49, 2.0, 0), listOf("面包", "吐司", "三明治", "汉堡", "bread", "toast", "sandwich", "burger", "bagel")),
    STEAMED_BUN(FoodGroup.GRAIN, 400, per100(223, 7.0, 1.1, 47.0, 1.3, 38, 1.8, 0), listOf("馒头", "花卷", "包子", "饼", "bun")),
    OATS(FoodGroup.GRAIN, 500, per100(367, 15.0, 6.7, 66.9, 5.3, 186, 7.0, 0), listOf("燕麦", "麦片", "谷物", "oat", "cereal", "granola")),
    DUMPLINGS(FoodGroup.GRAIN, 500, per100(240, 8.5, 9.5, 31.0, 1.0, 25, 1.5, 0), listOf("饺子", "水饺", "馄饨", "汤圆", "速冻", "dumpling")),
    POTATO(FoodGroup.GRAIN, 500, per100(77, 2.0, 0.2, 17.2, 0.7, 8, 0.8, 27), listOf("土豆", "马铃薯", "洋芋", "potato")),
    SWEET_POTATO(FoodGroup.GRAIN, 500, per100(99, 1.1, 0.2, 24.7, 1.6, 23, 0.5, 26), listOf("红薯", "地瓜", "紫薯", "山药", "芋头", "sweet potato", "yam")),
    TOFU(FoodGroup.SOY, 400, per100(81, 8.1, 3.7, 4.2, 0.4, 164, 1.9, 0), listOf("豆腐", "豆干", "腐竹", "千张", "tofu")),
    SOY_MILK(FoodGroup.SOY, 250, per100(31, 3.0, 1.6, 1.2, 0.4, 5, 0.4, 0), listOf("豆浆", "豆奶", "soy milk", "soymilk")),
    SOYBEAN(FoodGroup.SOY, 500, per100(390, 35.0, 16.0, 34.2, 15.5, 191, 8.2, 0), listOf("黄豆", "大豆", "绿豆", "红豆", "黑豆", "豆子", "bean")),
    LEAFY_GREENS(FoodGroup.VEGETABLE, 300, per100(24, 2.0, 0.3, 3.6, 1.4, 78, 2.4, 30), listOf("青菜", "菠菜", "小白菜", "油菜", "生菜", "空心菜", "菜心", "韭菜", "芹菜", "spinach", "lettuce", "greens", "kale")),
    CABBAGE(FoodGroup.VEGETABLE, 1500, per100(18, 1.5, 0.1, 3.2, 0.8, 50, 0.7, 31), listOf("大白菜", "白菜", "卷心菜", "包菜", "圆白菜", "cabbage")),
    TOMATO(FoodGroup.VEGETABLE, 300, per100(20, 0.9, 0.2, 4.0, 0.5, 10, 0.4, 19), listOf("番茄", "西红柿", "圣女果", "tomato")),
    CUCUMBER(FoodGroup.VEGETABLE, 300, per100(16, 0.8, 0.2, 2.9, 0.5, 24, 0.5, 9), listOf("黄瓜", "西葫芦", "冬瓜", "丝瓜", "cucumber", "zucchini")),
    CARROT(FoodGroup.VEGETABLE, 300, per100(39, 1.0, 0.2, 8.8, 1.1, 32, 1.0, 13), listOf("胡萝卜", "萝卜", "carrot")),
    BROCCOLI(FoodGroup.VEGETABLE, 400, per100(36, 4.1, 0.6, 4.3, 1.6, 67, 1.0, 51), listOf("西兰花", "西蓝花", "花菜", "菜花", "broccoli", "cauliflower")),
    MUSHROOM(FoodGroup.VEGETABLE, 250, per100(24, 2.7, 0.1, 4.1, 2.1, 6, 1.2, 2), listOf("蘑菇", "香菇", "金针菇", "平菇", "木耳", "菌", "mushroom")),
    VEGETABLE(FoodGroup.VEGETABLE, 300, per100(25, 1.5, 0.2, 4.5, 1.2, 30, 0.8, 20), listOf("蔬菜", "菜", "茄子", "辣椒", "青椒", "豆角", "洋葱", "莲藕", "南瓜", "豆芽", "vegetable", "veggie", "eggplant", "pepper", "onion")),
    APPLE(FoodGroup.FRUIT, 200, per100(53, 0.4, 0.2, 13.5, 1.2, 4, 0.6, 4), listOf("苹果", "apple")),
    BANANA(FoodGroup.FRUIT, 150, per100(93, 1.4, 0.2, 22.0, 1.2, 7, 0.4, 8), listOf("香蕉", "banana")),
    ORANGE(FoodGroup.FRUIT, 200, per100(48, 0.8, 0.2, 11.1, 0.6, 20, 0.4, 33), listOf("橙子", "橙", "橘子", "桔子", "柚子", "柑", "orange", "mandarin")),
    GRAPE(FoodGroup.FRUIT, 500, per100(44, 0.5, 0.2, 10.3, 0.4, 5, 0.4, 25), listOf("葡萄", "提子", "grape")),
    PEAR(FoodGroup.FRUIT, 250, per100(51, 0.4, 0.2, 13.3, 3.1, 9, 0.5, 6), listOf("梨", "pear")),
    WATERMELON(FoodGroup.FRUIT, 4000, per100(31, 0.6, 0.1, 6.8, 0.3, 8, 0.3, 6), listOf("西瓜", "哈密瓜", "甜瓜", "watermelon", "melon")),
    STRAWBERRY(FoodGroup.FRUIT, 300, per100(32, 1.0, 0.2, 7.1, 1.1, 18, 1.8, 47), listOf("草莓", "蓝莓", "樱桃", "车厘子", "strawberr", "blueberr", "cherr")),
    KIWI(FoodGroup.FRUIT, 100, per100(61, 0.8, 0.6, 14.5, 2.6, 27, 1.2, 62), listOf("猕猴桃", "奇异果", "kiwi")),
    FRUIT(FoodGroup.FRUIT, 250, per100(50, 0.6, 0.2, 12.0, 1.2, 12, 0.5, 20), listOf("水果", "桃", "芒果", "菠萝", "荔枝", "李子", "枣", "fruit", "peach", "mango")),
    NUTS(FoodGroup.SNACK, 250, per100(600, 20.0, 50.0, 20.0, 6.0, 60, 3.0, 1), listOf("坚果", "花生", "核桃", "瓜子", "杏仁", "腰果", "开心果", "松子", "nut", "almond", "peanut", "walnut")),
    BISCUIT(FoodGroup.SNACK, 200, per100(433, 9.0, 12.7, 71.7, 1.1, 73, 1.9, 3), listOf("饼干", "曲奇", "苏打饼", "威化", "biscuit", "cookie", "cracker")),
    CHIPS(FoodGroup.SNACK, 70, per100(548, 5.0, 37.6, 50.0, 2.5, 11, 1.2, 0), listOf("薯片", "薯条", "膨化", "chips", "crisps", "fries")),
    CHOCOLATE(FoodGroup.SNACK, 100, per100(589, 4.3, 40.1, 53.4, 1.5, 111, 1.7, 0), listOf("巧克力", "chocolate")),
    ICE_CREAM(FoodGroup.SNACK, 80, per100(127, 2.4, 5.3, 17.3, 0, 126, 0.5, 0), listOf("冰淇淋", "冰激凌", "雪糕", "冰棍", "ice cream", "popsicle")),
    CAKE(FoodGroup.SNACK, 200, per100(348, 8.6, 5.1, 67.1, 0.4, 39, 2.5, 0), listOf("蛋糕", "糕点", "月饼", "蛋黄派", "面包干", "cake", "pastry", "muffin", "pie", "donut", "doughnut")),
    JUICE(FoodGroup.DRINK, 500, per100(45, 0.5, 0.1, 10.5, 0.2, 11, 0.2, 20), listOf("果汁", "橙汁", "苹果汁", "椰汁", "juice")),
    SOFT_DRINK(FoodGroup.DRINK, 500, per100(43, 0, 0, 10.8, 0, 3, 0, 0), listOf("可乐", "汽水", "雪碧", "饮料", "奶茶", "运动饮料", "cola", "soda", "soft drink", "lemonade")),
    WATER_TEA(FoodGroup.DRINK, 500, per100(0, 0, 0, 0, 0, 0, 0, 0), listOf("矿泉水", "纯净水", "水", "茶", "咖啡", "苏打水", "water", "tea", "coffee")),
    OIL(FoodGroup.OIL_SUGAR, 5000, per100(899, 0, 99.9, 0, 0, 12, 2.9, 0), listOf("食用油", "花生油", "菜籽油", "玉米油", "橄榄油", "调和油", "油", "oil")),
    SUGAR(FoodGroup.OIL_SUGAR, 500, per100(400, 0, 0, 99.9, 0, 20, 0.6, 0), listOf("白糖", "红糖", "冰糖", "糖", "sugar")),
    HONEY(FoodGroup.OIL_SUGAR, 500, per100(321, 0.4, 1.9, 75.6, 0, 4, 1.0, 3), listOf("蜂蜜", "honey")),
    ;

    /** 每 100 克含多少 [n]。 */
    fun per100g(n: Nutrient): Double = values[n.ordinal]
}

/** 一段时间里吃完的食物营养合计。[unknown] 是吃完了但不知道是什么食物、没算进去的物品名。 */
data class NutrientIntake(val amounts: Map<Nutrient, Double>, val counted: Int, val unknown: List<String>)

object Nutrition {
    /** [Item.food] 存这个表示用户选了「不计营养」（调料、保健品等）。 */
    const val NONE = "none"

    private val EDIBLE = setOf(Category.FOOD, Category.DRINK)

    /** 调料一类：名称里有这些字就不算营养，也不算「不知道是什么」。 */
    private val CONDIMENTS = listOf(
        "酱油", "生抽", "老抽", "醋", "盐", "味精", "鸡精", "调料", "料酒", "蚝油", "番茄酱", "辣酱", "酱", "花椒", "胡椒", "八角", "咖喱",
        "sauce", "ketchup", "salt", "vinegar", "seasoning", "spice",
    )

    /**
     * 按名称猜是哪种食物。中文的名词一般在最后（「草莓酸奶」是酸奶、「牛奶饼干」是饼干），
     * 所以取结束位置最靠后的关键词；同样靠后时取更长的（「番茄酱」不是番茄）。认不出返回 null。
     */
    fun guess(name: String): FoodKind? = guessWithCondiments(name).let { it as? FoodKind }

    /** 猜的结果：[FoodKind]、[NONE]（调料）或 null（认不出）。 */
    private fun guessWithCondiments(name: String): Any? {
        val text = name.lowercase()
        var best: Any? = null
        var bestEnd = -1
        var bestLength = 0
        fun consider(candidate: Any, keyword: String) {
            val start = text.lastIndexOf(keyword)
            if (start < 0) return
            val end = start + keyword.length
            if (end > bestEnd || (end == bestEnd && keyword.length > bestLength)) {
                best = candidate
                bestEnd = end
                bestLength = keyword.length
            }
        }
        FoodKind.entries.forEach { kind -> kind.keywords.forEach { consider(kind, it) } }
        CONDIMENTS.forEach { consider(NONE, it) }
        return best
    }

    /** 这件物品按哪种食物算营养：手动选的优先，否则按名称猜。不是吃的、选了「不计」或认不出时返回 null。 */
    fun kindOf(item: Item): FoodKind? {
        if (item.category !in EDIBLE) return null
        return when (val food = item.food) {
            null -> guess(item.name)
            NONE -> null
            else -> FoodKind.entries.firstOrNull { it.name == food } ?: guess(item.name)
        }
    }

    /** 吃完了但算不出营养：是吃的，没选「不计」，名称也认不出（调料不算）。 */
    fun isUnknown(item: Item): Boolean =
        item.category in EDIBLE && item.food != NONE && kindOf(item) == null && guessWithCondiments(item.name) != NONE

    /** 这一条一共多少克：每件的净含量（没填按常见包装）× 件数。 */
    fun gramsOf(item: Item, kind: FoodKind): Double = (item.grams?.takeIf { it > 0 } ?: kind.defaultGrams).toDouble() * item.quantity

    /** 合计 [eaten] 里每种营养素吃了多少。 */
    fun intake(eaten: List<Item>): NutrientIntake {
        val amounts = Nutrient.entries.associateWith { 0.0 }.toMutableMap()
        var counted = 0
        for (item in eaten) {
            val kind = kindOf(item) ?: continue
            val grams = gramsOf(item, kind)
            Nutrient.entries.forEach { n -> amounts[n] = amounts.getValue(n) + kind.per100g(n) * grams / 100 }
            counted++
        }
        return NutrientIntake(amounts, counted, eaten.filter(::isUnknown).map { it.name })
    }

    /** [people] 个人 [days] 天的推荐量。 */
    fun need(n: Nutrient, people: Int, days: Int): Double = n.dailyNeed * people * days
}
