package com.xianji.app

import androidx.compose.runtime.Composable

/** 正式版不显示演示字幕（调试版的实现在 src/debug）。 */
@Composable
fun DemoCaptionHost(content: @Composable () -> Unit) = content()
