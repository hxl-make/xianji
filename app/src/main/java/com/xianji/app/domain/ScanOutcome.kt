package com.xianji.app.domain

/** 拍照页交给录入页的结果：照片路径和识别出的日期。 */
data class ScanOutcome(val photoPath: String?, val parsed: ParsedDates?)

/** 快门时的预览优先；明确的日期标签可以纠正无标签的猜测。 */
fun mergeScanDates(preview: ParsedDates?, photo: ParsedDates?): ParsedDates? {
    if (preview == null) return photo
    if (photo == null) return preview
    val readings = listOf(preview, photo)
    var made = readings.firstOrNull { it.productionLabeled } ?: readings.firstOrNull { it.production != null }
    var expires = readings.firstOrNull { it.source == DateSource.LABELED || it.source == DateSource.COMPUTED }
        ?: readings.firstOrNull { it.expiry != null }
    val production = made?.production
    val expiry = expires?.expiry
    if (production != null && expiry != null && expires.source != DateSource.COMPUTED && made !== expires) {
        // 同一裸日期有时会在两次识别中被赋予不同角色；仅两端都有明确标签时才接受同日。
        val expiryLabeled = expires.source == DateSource.LABELED
        if (production > expiry || (production == expiry && !(made.productionLabeled && expiryLabeled))) {
            val keepProduction = if (made.productionLabeled == expiryLabeled) made === preview else made.productionLabeled
            if (keepProduction) expires = null else made = null
        }
    }
    val shelf = preview.shelfLife ?: photo.shelfLife
    val printed = expires?.takeUnless { it.source == DateSource.COMPUTED }
    val calculated = made?.production?.let { shelf?.expiryFrom(it) }
    val source = when {
        printed != null -> printed.source
        calculated != null -> DateSource.COMPUTED
        made != null -> DateSource.PRODUCTION_ONLY
        else -> DateSource.NONE
    }
    return ParsedDates(
        expiry = printed?.expiry ?: calculated,
        production = made?.production,
        shelfLife = shelf,
        openedDays = preview.openedDays ?: photo.openedDays,
        source = source,
        matched = (preview.matched + photo.matched).distinct(),
        productionLabeled = made?.productionLabeled == true,
    )
}
