package com.xianji.app.domain

/** 拍照页交给录入页的结果：照片路径和识别出的日期。 */
data class ScanOutcome(val photoPath: String?, val parsed: ParsedDates?) : java.io.Serializable

/** 标签优于推算和猜测；同级读数采用成片，另一次识别补充缺失字段。 */
fun mergeScanDates(preview: ParsedDates?, photo: ParsedDates?): ParsedDates? {
    val readings = listOfNotNull(photo, preview)
    if (readings.isEmpty()) return null
    var made = readings.firstOrNull { it.production != null && it.productionLabeled }
        ?: readings.firstOrNull { it.production != null }
    var expires = readings.filter { it.expiry != null }.maxByOrNull {
        when (it.source) {
            DateSource.LABELED -> 3
            DateSource.COMPUTED -> 2
            else -> 1
        }
    }
    val selectedProduction = made
    val selectedExpiry = expires
    if (selectedProduction != null && selectedExpiry != null &&
        selectedExpiry.source != DateSource.COMPUTED && !datesInOrder(selectedProduction, selectedExpiry)
    ) {
        val expiryLabeled = selectedExpiry.source == DateSource.LABELED
        val keepProduction = if (selectedProduction.productionLabeled == expiryLabeled) {
            selectedProduction === photo && selectedExpiry !== photo
        } else {
            selectedProduction.productionLabeled
        }
        if (keepProduction) {
            expires = readings.firstOrNull { datesInOrder(selectedProduction, it) }
        } else {
            made = readings.firstOrNull { datesInOrder(it, selectedExpiry) }
        }
    }
    val shelf = readings.firstNotNullOfOrNull { it.shelfLife }
    val printed = expires?.takeUnless { it.source == DateSource.COMPUTED }
    val calculated = made?.production?.let { shelf?.expiryFrom(it) }
    val source = when {
        printed?.source == DateSource.LABELED -> DateSource.LABELED
        calculated != null -> DateSource.COMPUTED
        printed != null -> printed.source
        made != null -> DateSource.PRODUCTION_ONLY
        else -> DateSource.NONE
    }
    return ParsedDates(
        expiry = if (source == DateSource.COMPUTED) calculated else printed?.expiry,
        production = made?.production,
        shelfLife = shelf,
        openedDays = readings.firstNotNullOfOrNull { it.openedDays },
        source = source,
        matched = readings.flatMap { it.matched }.distinct(),
        productionLabeled = made?.productionLabeled == true,
    )
}

private fun datesInOrder(production: ParsedDates, expiry: ParsedDates): Boolean {
    val start = production.production ?: return false
    val end = expiry.expiry ?: return false
    // 跨两次识别的同日结果需要明确标签，避免把同一裸日期填入两个字段。
    return start < end || (start == end &&
        (production === expiry || (production.productionLabeled && expiry.source == DateSource.LABELED)))
}
