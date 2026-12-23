package com.cinetoolkit.pro.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.concurrent.futures.await
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cinetoolkit.pro.data.GuideLineType
import com.cinetoolkit.pro.data.PersistedAppState
import com.cinetoolkit.pro.data.TargetFormat
import com.cinetoolkit.pro.data.trimFloat
import com.cinetoolkit.pro.ui.MainViewModel
import com.cinetoolkit.pro.ui.components.HapticIndustrialButton
import com.cinetoolkit.pro.ui.components.HapticSelectChip
import com.cinetoolkit.pro.ui.components.HapticSlider
import com.cinetoolkit.pro.ui.components.IndustrialCard
import com.cinetoolkit.pro.ui.components.KeepScreenOnEffect
import com.cinetoolkit.pro.ui.theme.CineAlertRed
import com.cinetoolkit.pro.ui.theme.CineBgBlack
import com.cinetoolkit.pro.ui.theme.CineBorderGray
import com.cinetoolkit.pro.ui.theme.CineColdWhite
import com.cinetoolkit.pro.ui.theme.CineMonoFont
import com.cinetoolkit.pro.ui.theme.CineSafeGreen
import com.cinetoolkit.pro.ui.theme.CineSignalOrange
import com.cinetoolkit.pro.ui.theme.CineTextSecondary
import com.cinetoolkit.pro.ui.theme.CineWarnYellow
import com.cinetoolkit.pro.util.HapticsAndAudio
import com.cinetoolkit.pro.util.ViewfinderImageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.math.min
import kotlin.math.roundToInt

private data class NormalizedRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

private class CropNormHolder(
    var rect: NormalizedRect = NormalizedRect(0.1f, 0.2f, 0.8f, 0.6f)
)

@Composable
fun DirectorViewfinderScreen(
    state: PersistedAppState,
    viewModel: MainViewModel
) {
    // 取景器界面默认保持屏幕常亮
    KeepScreenOnEffect(enabled = true)

    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    var filterOverlayBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val latestFalseColor by rememberUpdatedState(state.vfFalseColorEnabled)
    val latestBw by rememberUpdatedState(state.vfBwHighContrastEnabled)

    LaunchedEffect(state.vfFalseColorEnabled, state.vfBwHighContrastEnabled) {
        if (!state.vfFalseColorEnabled && !state.vfBwHighContrastEnabled) {
            filterOverlayBitmap = null
        }
    }

    // 绑定 CameraX 实时预览 + RGBA_8888 实时伪色彩/黑白高反差分析流
    LaunchedEffect(hasCameraPermission, lifecycleOwner) {
        if (!hasCameraPermission) return@LaunchedEffect
        runCatching {
            val cameraProvider = ProcessCameraProvider.getInstance(context).await()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            val imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()

            imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                try {
                    val fc = latestFalseColor
                    val bw = latestBw
                    if (fc || bw) {
                        val processed = ViewfinderImageHelper.processRgbaFrame(
                            image = imageProxy,
                            falseColor = fc,
                            highContrastBw = bw
                        )
                        if (processed != null) {
                            filterOverlayBitmap = processed
                        }
                    }
                } finally {
                    imageProxy.close()
                }
            }

            cameraProvider.unbindAll()
            cameraProvider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                imageAnalysis
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { analysisExecutor.shutdown() }
        }
    }

    val phone = state.activePhone
    val body = state.activeBody
    val lens = state.activeLens
    val format = state.vfTargetFormat

    // 计算手机校准等效焦距 vs 目标画幅等效焦距
    val phoneEqMm = phone.calibratedEqFocalMm.coerceIn(20f, 35f)
    val simFocalMm = state.vfFocalLengthMm.coerceIn(26f, 200f)
    val targetEqMm = simFocalMm * format.cropFactor
    val exceedsWideFov = targetEqMm < phoneEqMm
    val linearFovRatio = (phoneEqMm / targetEqMm).coerceIn(0.13f, 1.0f)

    // 记录实时归一化裁切框坐标供快门精准裁切（避免在 Draw 阶段写入 Compose State）
    val cropNormHolder = remember { CropNormHolder() }
    var shutterFlash by remember { mutableStateOf(false) }
    val flashAlpha by animateFloatAsState(
        targetValue = if (shutterFlash) 0.75f else 0f,
        label = "ShutterFlash"
    )
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isCapturing by remember { mutableStateOf(false) }

    // 双指捏合无级变焦手势状态
    val latestFocalState by rememberUpdatedState(simFocalMm)
    var gestureFocalAccumulator by remember(simFocalMm) { mutableFloatStateOf(simFocalMm) }
    var lastHapticMmBucket by remember { mutableStateOf((simFocalMm / 2f).roundToInt()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ================= 电子监视器实时取景窗 =================
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(370.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black)
                .border(1.dp, CineBorderGray, RoundedCornerShape(6.dp))
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1.0f) {
                            val updated = (gestureFocalAccumulator * zoom).coerceIn(26f, 200f)
                            gestureFocalAccumulator = updated
                            val bucket = (updated / 2f).roundToInt()
                            if (bucket != lastHapticMmBucket) {
                                lastHapticMmBucket = bucket
                                HapticsAndAudio.tick(view)
                            }
                            if (kotlin.math.abs(updated - latestFocalState) >= 0.25f) {
                                viewModel.setVfFocalLength(updated)
                            }
                        }
                    }
                }
        ) {
            if (hasCameraPermission) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )

                val overlay = filterOverlayBitmap
                if ((state.vfFalseColorEnabled || state.vfBwHighContrastEnabled) && overlay != null) {
                    Image(
                        bitmap = overlay.asImageBitmap(),
                        contentDescription = "监视器滤镜预览",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "CAMERA SIGNAL OFFLINE // 需授予相机权限",
                        fontFamily = CineMonoFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = CineSignalOrange
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    HapticIndustrialButton(
                        text = "授权启用 CameraX 实时取景",
                        primary = true,
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }
                    )
                }
            }

            // L 型导演裁切框 + 半透明遮罩 + 构图参考线绘制层
            Canvas(modifier = Modifier.fillMaxSize()) {
                val vw = size.width
                val vh = size.height
                if (vw <= 0f || vh <= 0f) return@Canvas

                val maxBoxW = vw * 0.92f
                val maxBoxH = vh * 0.82f
                val targetAspect = format.aspect

                // 在监视器窗口中先算出 1.0x 基准最大画幅框，再按焦距视场比例线性缩放
                val (baseW, baseH) = if (maxBoxW / maxBoxH > targetAspect) {
                    (maxBoxH * targetAspect) to maxBoxH
                } else {
                    maxBoxW to (maxBoxW / targetAspect)
                }

                val cropW = (baseW * linearFovRatio).coerceAtLeast(64f)
                val cropH = (baseH * linearFovRatio).coerceAtLeast(64f / targetAspect)
                val cropLeft = (vw - cropW) / 2f
                val cropTop = (vh - cropH) / 2f
                val cropRight = cropLeft + cropW
                val cropBottom = cropTop + cropH

                cropNormHolder.rect = NormalizedRect(
                    left = (cropLeft / vw).coerceIn(0f, 1f),
                    top = (cropTop / vh).coerceIn(0f, 1f),
                    width = (cropW / vw).coerceIn(0.05f, 1f),
                    height = (cropH / vh).coerceIn(0.05f, 1f)
                )

                // 1. 框外四周半透明压暗遮罩（框内完全通透）
                val maskColor = Color.Black.copy(alpha = state.vfMaskAlpha)
                drawRect(maskColor, Offset(0f, 0f), ComposeSize(vw, cropTop))
                drawRect(maskColor, Offset(0f, cropBottom), ComposeSize(vw, vh - cropBottom))
                drawRect(maskColor, Offset(0f, cropTop), ComposeSize(cropLeft, cropH))
                drawRect(maskColor, Offset(cropRight, cropTop), ComposeSize(vw - cropRight, cropH))

                // 2. 框内细边框
                drawRect(
                    color = CineColdWhite.copy(alpha = 0.32f),
                    topLeft = Offset(cropLeft, cropTop),
                    size = ComposeSize(cropW, cropH),
                    style = Stroke(width = 1.dp.toPx())
                )

                // 3. 构图参考线 (三分法 / 黄金螺旋 / 安全框)
                drawCompositionGuides(
                    guide = state.vfGuideLine,
                    rect = Rect(cropLeft, cropTop, cropRight, cropBottom)
                )

                // 4. 信号橙精准 L 型四角导演框 + 中心十字准星
                val cornerLen = min(cropW, cropH).coerceAtMost(90f) * 0.24f
                val strokePx = 2.6.dp.toPx()
                val lColor = CineSignalOrange

                // 左上 L
                drawLine(lColor, Offset(cropLeft, cropTop), Offset(cropLeft + cornerLen, cropTop), strokePx, StrokeCap.Square)
                drawLine(lColor, Offset(cropLeft, cropTop), Offset(cropLeft, cropTop + cornerLen), strokePx, StrokeCap.Square)
                // 右上 L
                drawLine(lColor, Offset(cropRight - cornerLen, cropTop), Offset(cropRight, cropTop), strokePx, StrokeCap.Square)
                drawLine(lColor, Offset(cropRight, cropTop), Offset(cropRight, cropTop + cornerLen), strokePx, StrokeCap.Square)
                // 左下 L
                drawLine(lColor, Offset(cropLeft, cropBottom - cornerLen), Offset(cropLeft, cropBottom), strokePx, StrokeCap.Square)
                drawLine(lColor, Offset(cropLeft, cropBottom), Offset(cropLeft + cornerLen, cropBottom), strokePx, StrokeCap.Square)
                // 右下 L
                drawLine(lColor, Offset(cropRight - cornerLen, cropBottom), Offset(cropRight, cropBottom), strokePx, StrokeCap.Square)
                drawLine(lColor, Offset(cropRight, cropBottom - cornerLen), Offset(cropRight, cropBottom), strokePx, StrokeCap.Square)

                // 中心微准星
                val cx = (cropLeft + cropRight) / 2f
                val cy = (cropTop + cropBottom) / 2f
                val crossR = 5.dp.toPx()
                drawLine(CineColdWhite.copy(alpha = 0.65f), Offset(cx - crossR, cy), Offset(cx + crossR, cy), 1.dp.toPx())
                drawLine(CineColdWhite.copy(alpha = 0.65f), Offset(cx, cy - crossR), Offset(cx, cy + crossR), 1.dp.toPx())
            }

            // 顶部监视器 OSD 参数条
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color(0xAA0B0B0D))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${body.name} · ${format.shortTag} · ${trimFloat(simFocalMm)}mm (EQV ${trimFloat(targetEqMm)}mm)",
                    fontFamily = CineMonoFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = CineColdWhite
                )
                Text(
                    text = when {
                        state.vfFalseColorEnabled -> "FALSE COLOR"
                        state.vfBwHighContrastEnabled -> "B&W HI-CON"
                        else -> "REC.709"
                    },
                    fontFamily = CineMonoFont,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (state.vfFalseColorEnabled || state.vfBwHighContrastEnabled) CineSignalOrange else CineSafeGreen
                )
            }

            // 伪色彩 IRE 热力图色标指示条
            if (state.vfFalseColorEnabled) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 10.dp, bottom = 52.dp)
                        .background(Color(0xCC0B0B0D), RoundedCornerShape(4.dp))
                        .border(1.dp, CineBorderGray, RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FalseColorLegendDot(Color(0xFF7C1FA2), "欠曝紫")
                    FalseColorLegendDot(Color(0xFF00E676), "18%灰绿")
                    FalseColorLegendDot(Color(0xFFAEEA00), "肤色绿")
                    FalseColorLegendDot(Color(0xFFFF1744), "过曝红")
                }
            }

            if (exceedsWideFov) {
                Text(
                    text = "⚠ 目标视场宽于手机 ${trimFloat(phoneEqMm)}mm 物理广角极限",
                    fontFamily = CineMonoFont,
                    fontSize = 10.sp,
                    color = CineWarnYellow,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 30.dp)
                        .background(Color(0xCC0B0B0D), RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            // 底部快门与双指缩放提示栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color(0xBF0B0B0D))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "双指捏合无级变焦 · 快门仅裁切框内+水印",
                    fontFamily = CineMonoFont,
                    fontSize = 10.sp,
                    color = CineTextSecondary
                )

                // 实体感快门键
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(CineSignalOrange)
                        .border(2.dp, CineColdWhite, CircleShape)
                        .clickable(enabled = hasCameraPermission && !isCapturing) {
                            HapticsAndAudio.confirm(view)
                            val snap = previewView.bitmap
                            if (snap == null) {
                                statusMessage = "取景画面尚未就绪，请稍候重试"
                                return@clickable
                            }
                            isCapturing = true
                            shutterFlash = true
                            val cropCopy = cropNormHolder.rect
                            val primaryWm = "${body.name} | ${trimFloat(simFocalMm)}mm | ${format.shortTag}"
                            val secondaryWm = "LENS ${lens.name} · EQV ${trimFloat(targetEqMm)}mm · REF ${phone.name} (${trimFloat(phoneEqMm)}mm)"
                            val fcActive = state.vfFalseColorEnabled
                            val bwActive = state.vfBwHighContrastEnabled

                            scope.launch {
                                delay(110L)
                                shutterFlash = false
                                val res = withContext(Dispatchers.IO) {
                                    ViewfinderImageHelper.captureAndSaveFramedPhoto(
                                        context = context,
                                        previewBitmap = snap,
                                        cropLeftNorm = cropCopy.left,
                                        cropTopNorm = cropCopy.top,
                                        cropWidthNorm = cropCopy.width,
                                        cropHeightNorm = cropCopy.height,
                                        applyFalseColor = fcActive,
                                        applyHighContrastBw = bwActive,
                                        primaryWatermark = primaryWm,
                                        secondaryWatermark = secondaryWm
                                    )
                                }
                                statusMessage = res.fold(
                                    onSuccess = { it },
                                    onFailure = { "保存失败: ${it.message}" }
                                )
                                isCapturing = false
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = "框内裁切拍照",
                        tint = CineBgBlack,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // 快门闪白反馈层
            if (flashAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = flashAlpha))
                )
            }
        }

        if (statusMessage != null) {
            Text(
                text = "● $statusMessage",
                fontFamily = CineMonoFont,
                fontSize = 11.sp,
                color = CineSafeGreen,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        // ================= 模拟焦段控制与快捷档位 =================
        IndustrialCard(
            title = "模拟焦段 (26 – 200mm)",
            rightTag = "${trimFloat(simFocalMm)}mm · 裁切 ${String.format(java.util.Locale.US, "%.2fx", format.cropFactor)}"
        ) {
            val quickFocals = listOf(26f, 28f, 35f, 50f, 85f, 105f, 135f, 200f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HapticSelectChip(
                    label = "当前镜头 ${trimFloat(lens.focalLengthMm)}mm",
                    selected = kotlin.math.abs(simFocalMm - lens.focalLengthMm) < 0.6f,
                    onClick = { viewModel.setVfFocalLength(lens.focalLengthMm.coerceIn(26f, 200f)) }
                )
                quickFocals.forEach { focal ->
                    HapticSelectChip(
                        label = "${focal.toInt()}mm",
                        selected = kotlin.math.abs(simFocalMm - focal) < 0.8f,
                        onClick = { viewModel.setVfFocalLength(focal) }
                    )
                }
            }

            HapticSlider(
                value = simFocalMm,
                onValueChange = { viewModel.setVfFocalLength(it.roundToInt().toFloat()) },
                valueRange = 26f..200f,
                tickCountForHaptics = 58
            )
        }

        // ================= 目标画幅、参考线、伪色彩/黑白与遮罩透明度 =================
        IndustrialCard(title = "目标画幅 · 构图线 · 监视器辅助") {
            Text("目标画幅 (Aspect / Gate)", fontFamily = CineMonoFont, fontSize = 11.sp, color = CineTextSecondary)
            Spacer(modifier = Modifier.height(5.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TargetFormat.entries.forEach { item ->
                    HapticSelectChip(
                        label = item.label,
                        selected = state.vfTargetFormat == item,
                        onClick = { viewModel.setVfTargetFormat(item) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("构图参考线 & 曝光监视滤镜", fontFamily = CineMonoFont, fontSize = 11.sp, color = CineTextSecondary)
            Spacer(modifier = Modifier.height(5.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GuideLineType.entries.forEach { g ->
                    HapticSelectChip(
                        label = g.label,
                        selected = state.vfGuideLine == g,
                        onClick = { viewModel.setVfGuideLine(g) }
                    )
                }
                HapticSelectChip(
                    label = "伪色彩 False Color",
                    selected = state.vfFalseColorEnabled,
                    onClick = { viewModel.toggleVfFalseColor() }
                )
                HapticSelectChip(
                    label = "黑白高反差",
                    selected = state.vfBwHighContrastEnabled,
                    onClick = { viewModel.toggleVfBwHighContrast() }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "框外压暗遮罩不透明度：${(state.vfMaskAlpha * 100).roundToInt()}%",
                fontFamily = CineMonoFont,
                fontSize = 11.sp,
                color = CineTextSecondary
            )
            HapticSlider(
                value = state.vfMaskAlpha,
                onValueChange = { viewModel.setVfMaskAlpha(it) },
                valueRange = 0.25f..0.92f,
                tickCountForHaptics = 20
            )
        }
    }
}

@Composable
private fun FalseColorLegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape)
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(text = label, fontFamily = CineMonoFont, fontSize = 9.sp, color = CineColdWhite)
    }
}

private fun DrawScope.drawCompositionGuides(guide: GuideLineType, rect: Rect) {
    val lineColor = CineColdWhite.copy(alpha = 0.42f)
    val stroke = 1.dp.toPx()

    when (guide) {
        GuideLineType.NONE -> Unit

        GuideLineType.THIRDS -> {
            val w3 = rect.width / 3f
            val h3 = rect.height / 3f
            drawLine(lineColor, Offset(rect.left + w3, rect.top), Offset(rect.left + w3, rect.bottom), stroke)
            drawLine(lineColor, Offset(rect.left + w3 * 2f, rect.top), Offset(rect.left + w3 * 2f, rect.bottom), stroke)
            drawLine(lineColor, Offset(rect.left, rect.top + h3), Offset(rect.right, rect.top + h3), stroke)
            drawLine(lineColor, Offset(rect.left, rect.top + h3 * 2f), Offset(rect.right, rect.top + h3 * 2f), stroke)
        }

        GuideLineType.SAFE_AREA -> {
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            // 90% Action Safe
            val actionInsetX = rect.width * 0.05f
            val actionInsetY = rect.height * 0.05f
            drawRect(
                color = CineColdWhite.copy(alpha = 0.45f),
                topLeft = Offset(rect.left + actionInsetX, rect.top + actionInsetY),
                size = ComposeSize(rect.width * 0.90f, rect.height * 0.90f),
                style = Stroke(width = stroke, pathEffect = dash)
            )
            // 80% Title Safe
            val titleInsetX = rect.width * 0.10f
            val titleInsetY = rect.height * 0.10f
            drawRect(
                color = CineSignalOrange.copy(alpha = 0.55f),
                topLeft = Offset(rect.left + titleInsetX, rect.top + titleInsetY),
                size = ComposeSize(rect.width * 0.80f, rect.height * 0.80f),
                style = Stroke(width = stroke, pathEffect = dash)
            )
        }

        GuideLineType.GOLDEN_SPIRAL -> {
            // 0.618 黄金分割线 + 斐波那契黄金螺旋弧线逼近
            val phi = 0.618034f
            val gx1 = rect.left + rect.width * (1f - phi)
            val gx2 = rect.left + rect.width * phi
            val gy1 = rect.top + rect.height * (1f - phi)
            val gy2 = rect.top + rect.height * phi
            val faint = CineColdWhite.copy(alpha = 0.25f)
            drawLine(faint, Offset(gx1, rect.top), Offset(gx1, rect.bottom), stroke)
            drawLine(faint, Offset(gx2, rect.top), Offset(gx2, rect.bottom), stroke)
            drawLine(faint, Offset(rect.left, gy1), Offset(rect.right, gy1), stroke)
            drawLine(faint, Offset(rect.left, gy2), Offset(rect.right, gy2), stroke)

            // 递进黄金矩形四分之一圆弧绘制黄金螺旋
            var curLeft = rect.left
            var curTop = rect.top
            var curRight = rect.right
            var curBottom = rect.bottom
            val spiralColor = CineSignalOrange.copy(alpha = 0.78f)
            val spiralStroke = Stroke(width = 1.5.dp.toPx())

            for (step in 0 until 6) {
                val cw = curRight - curLeft
                val ch = curBottom - curTop
                if (cw < 6f || ch < 6f) break
                when (step % 4) {
                    0 -> {
                        val split = cw * phi
                        drawArc(
                            color = spiralColor,
                            startAngle = 90f,
                            sweepAngle = 90f,
                            useCenter = false,
                            topLeft = Offset(curLeft, curBottom - ch * 2f),
                            size = ComposeSize(split * 2f, ch * 2f),
                            style = spiralStroke
                        )
                        curLeft += split
                    }
                    1 -> {
                        val split = ch * phi
                        drawArc(
                            color = spiralColor,
                            startAngle = 180f,
                            sweepAngle = 90f,
                            useCenter = false,
                            topLeft = Offset(curLeft, curTop),
                            size = ComposeSize(cw * 2f, split * 2f),
                            style = spiralStroke
                        )
                        curTop += split
                    }
                    2 -> {
                        val split = cw * phi
                        drawArc(
                            color = spiralColor,
                            startAngle = 270f,
                            sweepAngle = 90f,
                            useCenter = false,
                            topLeft = Offset(curRight - split * 2f, curTop),
                            size = ComposeSize(split * 2f, ch * 2f),
                            style = spiralStroke
                        )
                        curRight -= split
                    }
                    3 -> {
                        val split = ch * phi
                        drawArc(
                            color = spiralColor,
                            startAngle = 0f,
                            sweepAngle = 90f,
                            useCenter = false,
                            topLeft = Offset(curRight - cw * 2f, curBottom - split * 2f),
                            size = ComposeSize(cw * 2f, split * 2f),
                            style = spiralStroke
                        )
                        curBottom -= split
                    }
                }
            }
        }
    }
}
