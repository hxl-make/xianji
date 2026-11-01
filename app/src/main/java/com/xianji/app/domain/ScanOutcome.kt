package com.xianji.app.domain

/** 拍照页交给录入页的结果：照片路径和识别出的日期。 */
data class ScanOutcome(val photoPath: String?, val parsed: ParsedDates?)
