package com.xianji.app.ui.scan

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.xianji.app.R
import com.xianji.app.XianjiApp
import com.xianji.app.data.rotated
import com.xianji.app.data.scaledDown
import com.xianji.app.domain.DateParser
import com.xianji.app.domain.Fmt
import com.xianji.app.domain.ParsedDates
import com.xianji.app.domain.ScanOutcome
import com.xianji.app.sync.InvitePayload
import com.xianji.app.sync.InviteQr
import com.xianji.app.ui.await
import com.xianji.app.ui.components.PrimaryButton
import com.xianji.app.ui.explanation
import com.xianji.app.ui.res
import com.xianji.app.ui.theme.XjIcons
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ScanMode { DATE, PHOTO, RESCAN, QR }

private val Blue = Color(0xFF0866FF)
private val Ink = Color(0xFF1C1E21)
private val Muted = Color(0xFF65676B)

@Composable
fun ScanScreen(
    mode: ScanMode,
    onClose: () -> Unit,
    onResult: (ScanOutcome) -> Unit,
    onManual: () -> Unit,
    onQrResult: (InvitePayload) -> Unit = {},
) {
    val context = LocalContext.current
    val container = (context.applicationContext as XianjiApp).container
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    fun hasCamera() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(hasCamera()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        asked = true
    }
    LaunchedEffect(Unit) { if (!granted && !asked) permission.launch(Manifest.permission.CAMERA) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = hasCamera() }

    LightSystemBarIcons()

    val recognizer = remember(mode) {
        if (mode == ScanMode.QR) null else TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val qrDelivered = remember { AtomicBoolean(false) }
    DisposableEffect(recognizer) {
        onDispose { recognizer?.close() }
    }
    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    var live by remember { mutableStateOf<LiveScan?>(null) }
    var busy by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }

    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(selector(Size(2560, 1920), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
            .build()
    }

    if (granted) {
        DisposableEffect(lifecycleOwner, mode, recognizer) {
            val future = ProcessCameraProvider.getInstance(context)
            var disposed = false
            var provider: ProcessCameraProvider? = null
            var analysis: ImageAnalysis? = null
            val cases = mutableListOf<UseCase>()
            future.addListener({
                if (disposed) return@addListener
                runCatching {
                    val readyProvider = future.get().also { provider = it }
                    val preview = Preview.Builder().setResolutionSelector(selector(null, null)).build()
                        .also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    cases += preview
                    cases += imageCapture
                    analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(selector(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { a ->
                            if (mode == ScanMode.QR) {
                                a.setAnalyzer(executor, QrAnalyzer(ContextCompat.getMainExecutor(context), qrDelivered) { payload ->
                                    if (!disposed) onQrResult(payload)
                                })
                            } else if (recognizer != null) {
                                a.setAnalyzer(executor, TextAnalyzer(recognizer) { text, w, h ->
                                    if (!disposed) live = nextLiveScan(live, text, w, h)
                                })
                            }
                            cases += a
                        }
                    camera = readyProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, *cases.toTypedArray())
                }.onFailure { error = R.string.scan_camera_failed }
            }, ContextCompat.getMainExecutor(context))
            onDispose {
                disposed = true
                analysis?.clearAnalyzer()
                runCatching { provider?.unbind(*cases.toTypedArray()) }
                camera = null
            }
        }
    }
    LaunchedEffect(torch, camera) { camera?.cameraControl?.enableTorch(torch) }

    suspend fun finish(bitmap: Bitmap?, liveCandidate: ParsedDates? = null) {
        if (bitmap == null) {
            busy = false
            error = R.string.scan_photo_bad
            return
        }
        if (mode == ScanMode.QR) {
            val payload = withContext(Dispatchers.Default) {
                val scaled = bitmap.scaledDown(1600)
                val pixels = IntArray(scaled.width * scaled.height)
                scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
                InviteQr.decodeRgb(pixels, scaled.width, scaled.height)
            }
            if (payload != null && qrDelivered.compareAndSet(false, true)) {
                onQrResult(payload)
            } else if (payload == null) {
                busy = false
                error = R.string.scan_qr_invalid
            }
            return
        }
        val still: ParsedDates? = recognizer?.let { rec ->
            try {
                val input = withContext(Dispatchers.Default) { InputImage.fromBitmap(bitmap.scaledDown(2048), 0) }
                DateParser.parse(rec.process(input).await().text, LocalDate.now())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
        val best = DateParser.pickBest(liveCandidate, still)
        val path = try {
            container.photos.save(bitmap)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            busy = false
            error = R.string.scan_capture_failed
            return
        }
        onResult(ScanOutcome(path, best))
    }

    fun shoot() {
        if (busy || camera == null) return
        busy = true
        error = null
        val liveCandidate = live?.takeIf { SystemClock.elapsedRealtime() - it.at < 3_000 }?.parsed
        imageCapture.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    val bitmap = try {
                        withContext(Dispatchers.Default) {
                            runCatching { image.toBitmap().rotated(image.imageInfo.rotationDegrees) }.getOrNull()
                        }
                    } finally {
                        image.close()
                    }
                    finish(bitmap, liveCandidate)
                }
            }

            override fun onError(exception: ImageCaptureException) {
                busy = false
                error = R.string.scan_capture_failed
            }
        })
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            busy = true
            error = null
            scope.launch { finish(container.photos.load(uri)) }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (granted) {
                    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                    Overlay(live, showFrame = mode != ScanMode.PHOTO, squareFrame = mode == ScanMode.QR)
                } else {
                    PermissionPane(
                        asked = asked,
                        onRequest = {
                            val activity = context as? Activity
                            if (asked && activity != null && !activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                )
                            } else {
                                permission.launch(Manifest.permission.CAMERA)
                            }
                        },
                    )
                }

                TopBar(
                    title = stringResource(
                        when (mode) {
                            ScanMode.PHOTO -> R.string.edit_take_photo
                            ScanMode.QR -> R.string.join_scan_qr
                            else -> R.string.scan_title_date
                        }
                    ),
                    torch = torch,
                    showTorch = camera?.cameraInfo?.hasFlashUnit() == true,
                    onClose = onClose,
                    onTorch = { torch = !torch },
                )

                if (granted) {
                    Text(
                        stringResource(
                            error ?: when (mode) {
                                ScanMode.PHOTO -> R.string.scan_hint_photo
                                ScanMode.QR -> R.string.scan_hint_qr
                                else -> R.string.scan_hint_date
                            }
                        ),
                        Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 76.dp)
                            .clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        color = Color.White,
                        fontSize = 14.sp,
                    )
                }

                val result = live?.parsed
                if (result != null) {
                    LiveResultCard(result, onUse = ::shoot, Modifier.align(Alignment.BottomCenter).padding(12.dp))
                }
            }

            Controls(
                mode = mode,
                enabled = granted && !busy,
                onGallery = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onShoot = ::shoot,
                onManual = onManual,
            )
        }

        if (busy) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = Color.White)
                    Text(stringResource(R.string.scan_recognizing), color = Color.White, fontSize = 15.sp)
                }
            }
        }
    }
}

private fun selector(size: Size?, rule: Int?): ResolutionSelector {
    val builder = ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
    if (size != null && rule != null) builder.setResolutionStrategy(ResolutionStrategy(size, rule))
    return builder.build()
}

/** 相机页是黑底，状态栏图标改成白色，离开时恢复。 */
@Composable
private fun LightSystemBarIcons() {
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        if (window == null) {
            onDispose { }
        } else {
            val controller = WindowCompat.getInsetsController(window, view)
            val status = controller.isAppearanceLightStatusBars
            val nav = controller.isAppearanceLightNavigationBars
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            onDispose {
                controller.isAppearanceLightStatusBars = status
                controller.isAppearanceLightNavigationBars = nav
            }
        }
    }
}

/** 取景框四个角 + 识别到的日期位置。 */
@Composable
private fun Overlay(live: LiveScan?, showFrame: Boolean, squareFrame: Boolean = false) {
    Canvas(Modifier.fillMaxSize()) {
        if (showFrame) {
            val side = min(size.width, size.height) * 0.66f
            val w = if (squareFrame) side else size.width * 0.84f
            val h = if (squareFrame) side else size.height * 0.2f
            val left = (size.width - w) / 2f
            val top = size.height * (if (squareFrame) 0.42f else 0.4f) - h / 2f
            val arm = 28.dp.toPx()
            val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            val corners = Path().apply {
                moveTo(left, top + arm); lineTo(left, top); lineTo(left + arm, top)
                moveTo(left + w - arm, top); lineTo(left + w, top); lineTo(left + w, top + arm)
                moveTo(left, top + h - arm); lineTo(left, top + h); lineTo(left + arm, top + h)
                moveTo(left + w - arm, top + h); lineTo(left + w, top + h); lineTo(left + w, top + h - arm)
            }
            drawPath(corners, Color.White, style = stroke)
        }
        if (live != null && live.width > 0 && live.height > 0) {
            // 预览和分析画面都是 4:3、居中裁切，按同样的比例换算坐标
            val scale = max(size.width / live.width, size.height / live.height)
            val dx = (size.width - live.width * scale) / 2f
            val dy = (size.height - live.height * scale) / 2f
            val pad = 4.dp.toPx()
            live.boxes.forEach { r ->
                val topLeft = Offset(r.left * scale + dx - pad, r.top * scale + dy - pad)
                val boxSize = androidx.compose.ui.geometry.Size(r.width() * scale + pad * 2, r.height() * scale + pad * 2)
                val radius = CornerRadius(6.dp.toPx())
                drawRoundRect(Blue.copy(alpha = 0.18f), topLeft, boxSize, radius)
                drawRoundRect(Blue, topLeft, boxSize, radius, style = Stroke(2.dp.toPx()))
            }
        }
    }
}

@Composable
private fun TopBar(title: String, torch: Boolean, showTorch: Boolean, onClose: () -> Unit, onTorch: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(onClose, stringResource(R.string.close), Color.Black.copy(alpha = 0.5f)) {
            Icon(XjIcons.Close, null, Modifier.size(22.dp), tint = Color.White)
        }
        Text(title, Modifier.weight(1f), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (showTorch) {
            RoundButton(onTorch, stringResource(if (torch) R.string.scan_torch_off else R.string.scan_torch_on), if (torch) Color.White else Color.Black.copy(alpha = 0.5f)) {
                Icon(XjIcons.Bolt, null, Modifier.size(22.dp), tint = if (torch) Ink else Color.White)
            }
        } else {
            Spacer(Modifier.size(44.dp))
        }
    }
}

@Composable
private fun RoundButton(onClick: () -> Unit, description: String, background: Color, content: @Composable () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(background)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun LiveResultCard(result: ParsedDates, onUse: () -> Unit, modifier: Modifier) {
    val expiry = result.expiry
    val production = result.production
    val res = res()
    val headline = when {
        expiry != null -> stringResource(R.string.item_expires_on, Fmt.date(res, expiry))
        production != null -> stringResource(R.string.scan_made_on, Fmt.date(res, production))
        else -> return
    }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White)
            .clickable(role = Role.Button, onClick = onUse).padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Blue), contentAlignment = Alignment.Center) {
            Icon(XjIcons.Check, null, Modifier.size(20.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.scan_recognized, result.explanation(res)), color = Muted, fontSize = 13.sp)
            Text(headline, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            stringResource(R.string.scan_use),
            Modifier.clip(RoundedCornerShape(18.dp)).background(Blue).padding(horizontal = 16.dp, vertical = 8.dp),
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun Controls(mode: ScanMode, enabled: Boolean, onGallery: () -> Unit, onShoot: () -> Unit, onManual: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Color.Black).navigationBarsPadding().height(150.dp).padding(horizontal = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            SideButton(stringResource(R.string.scan_gallery), onGallery) {
                Box(Modifier.size(48.dp).border(2.dp, Color.White, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(XjIcons.Image, null, Modifier.size(24.dp), tint = Color.White)
                }
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            val shoot = stringResource(R.string.scan_shoot)
            Box(
                Modifier.size(78.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onShoot).semantics { contentDescription = shoot },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(62.dp).clip(CircleShape).background(if (enabled) Color.White else Color.White.copy(alpha = 0.5f)))
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (mode == ScanMode.DATE) {
                SideButton(stringResource(R.string.scan_manual), onManual) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF3A3B3C)), contentAlignment = Alignment.Center) {
                        Icon(XjIcons.Edit, null, Modifier.size(22.dp), tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun SideButton(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        icon()
        Text(label, color = Color.White, fontSize = 12.sp)
    }
}

@Composable
private fun PermissionPane(asked: Boolean, onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(XjIcons.Camera, null, Modifier.size(48.dp), tint = Color.White)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.scan_permission_title), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(if (asked) R.string.scan_permission_denied else R.string.scan_permission_text),
            color = Color(0xFFB0B3B8),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        PrimaryButton(stringResource(R.string.scan_permission_button), onRequest, Modifier.width(200.dp))
    }
}

private class QrAnalyzer(
    private val mainExecutor: java.util.concurrent.Executor,
    private val delivered: AtomicBoolean,
    private val onQr: (InvitePayload) -> Unit,
) : ImageAnalysis.Analyzer {
    private var lastAt = 0L

    override fun analyze(image: ImageProxy) {
        try {
            if (delivered.get()) return
            val now = SystemClock.elapsedRealtime()
            if (now - lastAt < 180) return
            lastAt = now
            val plane = image.planes.firstOrNull() ?: return
            val yuv = extractLuminance(plane, image.width, image.height)
            val payload = InviteQr.decodeYuv(yuv, image.width, image.height) ?: return
            if (delivered.compareAndSet(false, true)) {
                mainExecutor.execute { onQr(payload) }
            }
        } finally {
            image.close()
        }
    }

    private fun extractLuminance(plane: ImageProxy.PlaneProxy, width: Int, height: Int): ByteArray {
        val buf = plane.buffer.duplicate()
        buf.rewind()
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val out = ByteArray(width * height)
        if (pixelStride == 1 && rowStride == width) {
            buf.get(out, 0, out.size)
            return out
        }
        val row = ByteArray(rowStride)
        for (y in 0 until height) {
            val len = if (y == height - 1) min(rowStride, buf.remaining()) else rowStride
            buf.get(row, 0, len)
            if (pixelStride == 1) {
                System.arraycopy(row, 0, out, y * width, width)
            } else {
                for (x in 0 until width) {
                    out[y * width + x] = row[x * pixelStride]
                }
            }
        }
        return out
    }
}
