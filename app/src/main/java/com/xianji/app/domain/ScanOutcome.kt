package com.xianji.app.domain

/** 拍照页交给录入页的结果：照片路径和识别出的日期。 */
data class ScanOutcome(val photoPath: String?, val parsed: ParsedDates?)

/** 从编辑页重拍/换图返回的结果；[rescanDate] 为 true 表示用户主动重拍识别日期，false 表示换商品图顺带识别。 */
data class RetakeOutcome(val scan: ScanOutcome, val rescanDate: Boolean)
