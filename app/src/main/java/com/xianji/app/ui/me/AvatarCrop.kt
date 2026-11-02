package com.xianji.app.ui.me

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xianji.app.AppContainer
import com.xianji.app.R
import com.xianji.app.ui.appViewModel
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 圆圈占取景区短边的比例。 */
private const val CIRCLE = 0.8f

/** 照片放在 ViewModel 里，转屏也不丢。 */
class AvatarCropViewModel(private val c: AppContainer) : ViewModel() {
    val bitmap: Bitmap? = c.pendingAvatar.also { c.pendingAvatar = null }

    fun save(cropped: Bitmap, then: () -> Unit) = viewModelScope.launch {
        c.familyManager.setAvatar(c.photos.saveAvatar(cropped))
        then()
    }
}

/**
 * 「我的」页选好照片后进来：拖动、双指缩放把要的部分放进圆圈里，点「使用」裁出圆圈里的正方形。
 * 存的是正方形，显示时再切成圆形。
 */
@Composable
fun AvatarCropScreen(onDone: () -> Unit) {
    val vm = appViewModel { c, _ -> AvatarCropViewModel(c) }
    val bitmap = vm.bitmap
    if (bitmap == null) {
        LaunchedEffect(Unit) { onDone() }
        return
    }
    BackHandler(onBack = onDone)

    val image = remember(bitmap) { bitmap.asImageBitmap() }
    var area by remember { mutableStateOf(IntSize.Zero) }
    // 照片的缩放倍数和照片中心相对取景区中心的偏移；倍数为 0 表示还没量出取景区大小
    var scale by remember { mutableFloatStateOf(0f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var saving by remember { mutableStateOf(false) }

    val diameter = min(area.width, area.height) * CIRCLE
    val minScale = if (diameter > 0) diameter / min(bitmap.width, bitmap.height) else 0f
    if (scale == 0f && minScale > 0f) scale = minScale

    /** 照片至少要盖满圆圈。 */
    fun clamp(o: Offset, s: Float): Offset {
        val maxX = max(0f, (bitmap.width * s - diameter) / 2)
        val maxY = max(0f, (bitmap.height * s - diameter) / 2)
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    fun crop(): Bitmap {
        val side = (diameter / scale).roundToInt().coerceIn(1, min(bitmap.width, bitmap.height))
        val left = ((bitmap.width * scale / 2 - offset.x - diameter / 2) / scale).roundToInt().coerceIn(0, bitmap.width - side)
        val top = ((bitmap.height * scale / 2 - offset.y - diameter / 2) / scale).roundToInt().coerceIn(0, bitmap.height - side)
        return Bitmap.createBitmap(bitmap, left, top, side, side)
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Text(
            stringResource(R.string.avatar_crop_hint),
            Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp),
            color = Color.White,
            fontSize = 15.sp,
        )
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .onSizeChanged { area = it }
                .pointerInput(minScale) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        if (minScale <= 0f) return@detectTransformGestures
                        val next = (scale * zoom).coerceIn(minScale, minScale * 6)
                        scale = next
                        offset = clamp(offset + pan, next)
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                if (scale <= 0f) return@Canvas
                val w = bitmap.width * scale
                val h = bitmap.height * scale
                drawImage(
                    image,
                    dstOffset = IntOffset((center.x + offset.x - w / 2).roundToInt(), (center.y + offset.y - h / 2).roundToInt()),
                    dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                )
                // 圆圈外面压暗
                val r = diameter / 2
                val mask = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero, size))
                    addOval(Rect(center, r))
                }
                drawPath(mask, Color.Black.copy(alpha = 0.6f))
                drawCircle(Color.White, radius = r, center = center, style = Stroke(2.dp.toPx()))
            }
        }
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onDone) { Text(stringResource(R.string.cancel), color = Color.White, fontSize = 16.sp) }
            TextButton(
                onClick = {
                    if (scale > 0f && !saving) {
                        saving = true
                        vm.save(crop(), onDone)
                    }
                },
            ) {
                Text(stringResource(R.string.avatar_use), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
