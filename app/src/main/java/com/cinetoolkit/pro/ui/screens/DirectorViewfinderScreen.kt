package com.cinetoolkit.pro.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
import java.util.Locale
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
    var rect: NormalizedRect = NormalizedRect(0.05f, 0.05f, 0.9f, 0.9f)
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

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    var filterOverlayBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val supportsHardwareRenderEffect = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val needSoftwareFilterOverlay = state.vfFalseColorEnabled ||
        state.vfBwHighContrastEnabled ||
        (!supportsHardwareRenderEffect && state.vfWbEnabled)

    val latestNeedOverlay by rememberUpdatedState(needSoftwareFilterOverlay)
    val latestFalseColor by rememberUpdatedState(state.vfFalseColorEnabled)
    val latestBw by rememberUpdatedState(state.vfBwHighContrastEnabled)
    val latestWbEnabled by rememberUpdatedState(state.vfWbEnabled)
    val latestWbKelvin by rememberUpdatedState(state.vfWbKelvin)

    LaunchedEffect(needSoftwareFilterOverlay) {
        if (!needSoftwareFilterOverlay) {
            filterOverlayBitmap = null
        }
    }

    // Android 12+ (含一加 Ace 3V Android 14/15) 直接在 TextureView GPU 渲染层实时应用色温矩阵，60fps 满分辨率零延迟
    LaunchedEffect(
        state.vfWbEnabled,
        state.vfWbKelvin,
        state.vfFalseColorEnabled,
        state.vfBwHighContrastEnabled
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (state.vfWbEnabled && !state.vfFalseColorEnabled && !state.vfBwHighContrastEnabled) {
                val cm = ViewfinderImageHelper.createWbColorMatrix(state.vfWbKelvin)
                previewView.setRenderEffect(
                    RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm))
                )
            } else {
                previewView.setRenderEffect(null)
            }
        }
    }

    // 绑定 CameraX 实时预览 + 滤镜分析流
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
                    if (latestNeedOverlay) {
                        val processed = ViewfinderImageHelper.processRgbaFrame(
                            image = imageProxy,
                            falseColor = latestFalseColor,
                            highContrastBw = latestBw,
                            wbEnabled = latestWbEnabled,
                            wbKelvin = latestWbKelvin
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
            cameraRef = cameraProvider.bindToLifecycle(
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

    // ================= 原生相机式画面放大变焦逻辑 =================
    val phoneEqMm = phone.calibratedEqFocalMm.coerceIn(20f, 35f)
    val minFocalMm = min(26f, phoneEqMm)
    val simFocalMm = state.vfFocalLengthMm.coerceIn(minFocalMm, 200f)
    val targetEqMm = simFocalMm * format.cropFactor
    val exceedsWideFov = targetEqMm < phoneEqMm - 0.2f

    // 计算相对手机主摄基准焦距的总放大倍率 (例如 26mm -> 50mm = 1.92x，200mm = 7.69x)
    val totalZoomRatio = (targetEqMm / phoneEqMm).coerceAtLeast(1.0f)
    val maxHwZoom = (cameraRef?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 8.0f).coerceAtLeast(1.0f)
    val hwZoomRatio = totalZoomRatio.coerceIn(1.0f, maxHwZoom)
    val extraDigitalZoom = (totalZoomRatio / hwZoomRatio).coerceAtLeast(1.0f)

    // 实时驱动一加 Ace 3V 相机底层 ISP 变焦放大画面
    LaunchedEffect(cameraRef, hwZoomRatio) {
        runCatching {
            cameraRef?.cameraControl?.setZoomRatio(hwZoomRatio)
        }
    }

    val cropNormHolder = remember { CropNormHolder() }
    var shutterFlash by remember { mutableStateOf(false) }
    val flashAlpha by animateFloatAsState(
        targetValue = if (shutterFlash) 0.75f else 0f,
        label = "ShutterFlash"
    )
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isCapturing by remember { mutableStateOf(false) }

    // 双指捏合无级画面变焦手势
    val latestFocalState by rememberUpdatedState(simFocalMm)
    var gestureFocalAccumulator by remember(simFocalMm) { mutableFloatStateOf(simFocalMm) }
    var lastHapticMmBucket by remember { mutableStateOf((simFocalMm / 2f).roundToInt()) }

    // ================= 20:9 横屏左右分栏：左侧满幅监视器 + 右侧操控台 =================
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 左侧：大屏实时取景监视窗（L 框始终固定撑满，画面随焦段原生放大）
        Box(
            modifier = Modifier
                .weight(1.42f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black)
                .border(1.dp, CineBorderGray, RoundedCornerShape(6.dp))
                .pointerInput(minFocalMm) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1.0f) {
                            val updated = (gestureFocalAccumulator * zoom).coerceIn(minFocalMm, 200f)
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
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .graphicsLayer {
                            scaleX = extraDigitalZoom
                            scaleY = extraDigitalZoom
                        }
                ) {
                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize()
                    )

                    val overlay = filterOverlayBitmap
                    if (needSoftwareFilterOverlay && overlay != null) {
                        Image(
                            bitmap = overlay.asImageBitmap(),
                            contentDescription = "监视器实时滤镜预览",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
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

            // 满幅固定 L 型目标画幅框 + 框外比例遮罩 + 参考线
            Canvas(modifier = Modifier.fillMaxSize()) {
                val vw = size.width
                val vh = size.height
                if (vw <= 0f || vh <= 0f) return@Canvas

                val maxBoxW = vw * 0.94f
                val maxBoxH = vh * 0.86f
                val targetAspect = format.aspect

                // 取景框始终最大化撑满当前监视器窗口，不随焦段缩小
                val (cropW, cropH) = if (maxBoxW / maxBoxH > targetAspect) {
                    (maxBoxH * targetAspect) to maxBoxH
                } else {
                    maxBoxW to (maxBoxW / targetAspect)
                }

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

                val maskColor = Color.Black.copy(alpha = state.vfMaskAlpha)
                drawRect(maskColor, Offset(0f, 0f), ComposeSize(vw, cropTop))
                drawRect(maskColor, Offset(0f, cropBottom), ComposeSize(vw, vh - cropBottom))
                drawRect(maskColor, Offset(0f, cropTop), ComposeSize(cropLeft, cropH))
                drawRect(maskColor, Offset(cropRight, cropTop), ComposeSize(vw - cropRight, cropH))

                drawRect(
                    color = CineColdWhite.copy(alpha = 0.30f),
                    topLeft = Offset(cropLeft, cropTop),
                    size = ComposeSize(cropW, cropH),
                    style = Stroke(width = 1.dp.toPx())
                )

                drawCompositionGuides(
                    guide = state.vfGuideLine,
                    rect = Rect(cropLeft, cropTop, cropRight, cropBottom)
                )

                val cornerLen = min(cropW, cropH).coerceAtMost(96f) * 0.22f
                val strokePx = 2.6.dp.toPx()
                val lColor = CineSignalOrange

                drawLine(lColor, Offset(cropLeft, cropTop), Offset(cropLeft + cornerLen, cropTop), strokePx, StrokeCap.Square)
                drawLine(lColor, Offset(cropLeft, cropTop), Offset(cropLeft, cropTop + cornerLen), strokePx, StrokeCap.Square)
                drawLine(lColor, Offset(cropRight - cornerLen, cropTop), Offset(cropRight, cropTop), strokePx, StrokeCap.Square)
                drawLine(lColor, Offset(cropRight, cropTop), Offset(cropRight, cropTop + cornerLen), strokePx, StrokeCap.Square)
                drawLine(lColor, Offset(cropLeft, cropBottom - cornerLen), Offset(cropLeft, cropBottom), strokePx, StrokeCap.Square)
                drawLine(lColor, Offset(cropLeft, cropBottom), Offset(cropLeft + cornerLen, cropBottom), strokePx, StrokeCap.Square)
                drawLine(lColor, Offset(cropRight - cornerLen, cropBottom), Offset(cropRight, cropBottom), strokePx, StrokeCap.Square)
                drawLine(lColor, Offset(cropRight, cropBottom - cornerLen), Offset(cropRight, cropBottom), strokePx, StrokeCap.Square)

                val cx = (cropLeft + cropRight) / 2f
                val cy = (cropTop + cropBottom) / 2f
                val crossR = 5.dp.toPx()
                drawLine(CineColdWhite.copy(alpha = 0.65f), Offset(cx - crossR, cy), Offset(cx + crossR, cy), 1.dp.toPx())
                drawLine(CineColdWhite.copy(alpha = 0.65f), Offset(cx, cy - crossR), Offset(cx, cy + crossR), 1.dp.toPx())
            }

            // 顶部监视器 OSD 状态栏
            val wbTag = if (state.vfWbEnabled) "${state.vfWbKelvin}K" else "AWB"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color(0xB30B0B0D))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${body.name} · ${format.shortTag} · ${trimFloat(simFocalMm)}mm (${String.format(Locale.US, "%.2fx", totalZoomRatio)}) · WB $wbTag",
                    fontFamily = CineMonoFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = CineColdWhite
                )
                Text(
                    text = when {
                        state.vfFalseColorEnabled -> "FALSE COLOR"
                        state.vfBwHighContrastEnabled -> "B&W HI-CON"
                        state.vfWbEnabled -> "KELVIN LIVE"
                        else -> "REC.709"
                    },
                    fontFamily = CineMonoFont,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (state.vfFalseColorEnabled || state.vfBwHighContrastEnabled || state.vfWbEnabled) {
                        CineSignalOrange
                    } else {
                        CineSafeGreen
                    }
                )
            }

            if (state.vfFalseColorEnabled) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 10.dp, bottom = 8.dp)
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
                        .padding(top = 28.dp)
                        .background(Color(0xCC0B0B0D), RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }

            if (statusMessage != null) {
                Text(
                    text = "● $statusMessage",
                    fontFamily = CineMonoFont,
                    fontSize = 10.sp,
                    color = CineSafeGreen,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                        .background(Color(0xD90B0B0D), RoundedCornerShape(4.dp))
                        .border(1.dp, CineSafeGreen.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            // 右侧符合横屏拇指握持的快门按钮
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
                    .size(48.dp)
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
                        val wbInfo = if (state.vfWbEnabled) "${state.vfWbKelvin}K" else "AWB"
                        val primaryWm = "${body.name} | ${trimFloat(simFocalMm)}mm | ${format.shortTag} | WB $wbInfo"
                        val secondaryWm = "LENS ${lens.name} · ${String.format(Locale.US, "%.2fx", totalZoomRatio)} (EQV ${trimFloat(targetEqMm)}mm)"
                        val wbActive = state.vfWbEnabled
                        val wbK = state.vfWbKelvin
                        val fcActive = state.vfFalseColorEnabled
                        val bwActive = state.vfBwHighContrastEnabled
                        val extraZoomSnap = extraDigitalZoom

                        scope.launch {
                            delay(100L)
                            shutterFlash = false
                            val res = withContext(Dispatchers.IO) {
                                ViewfinderImageHelper.captureAndSaveFramedPhoto(
                                    context = context,
                                    previewBitmap = snap,
                                    extraDigitalZoom = extraZoomSnap,
                                    cropLeftNorm = cropCopy.left,
                                    cropTopNorm = cropCopy.top,
                                    cropWidthNorm = cropCopy.width,
                                    cropHeightNorm = cropCopy.height,
                                    applyWb = wbActive,
                                    wbKelvin = wbK,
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
                    modifier = Modifier.size(22.dp)
                )
            }

            if (flashAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = flashAlpha))
                )
            }
        }

        // 右侧：独立垂直滚动操控台（变焦放大、实时色温预览、画幅与监视辅助）
        Column(
            modifier = Modifier
                .weight(1.0f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. 原生画面变焦控制 (26 - 200mm)
            IndustrialCard(
                title = "焦段画面放大 (${minFocalMm.toInt()}–200mm)",
                rightTag = "${trimFloat(simFocalMm)}mm · ${String.format(Locale.US, "%.2fx", totalZoomRatio)}",
                accentBorder = true
            ) {
                val quickFocals = listOf(26f, 35f, 50f, 85f, 105f, 135f, 200f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    HapticSelectChip(
                        label = "镜头 ${trimFloat(lens.focalLengthMm)}mm",
                        selected = kotlin.math.abs(simFocalMm - lens.focalLengthMm) < 0.6f,
                        onClick = { viewModel.setVfFocalLength(lens.focalLengthMm.coerceIn(minFocalMm, 200f)) }
                    )
                    quickFocals.forEach { focal ->
                        HapticSelectChip(
                            label = "${focal.toInt()}",
                            selected = kotlin.math.abs(simFocalMm - focal) < 0.8f,
                            onClick = { viewModel.setVfFocalLength(focal) }
                        )
                    }
                }

                HapticSlider(
                    value = simFocalMm,
                    onValueChange = { viewModel.setVfFocalLength(it.roundToInt().toFloat()) },
                    valueRange = minFocalMm..200f,
                    tickCountForHaptics = 58
                )
            }

            // 2. 实时色温 (白平衡 K 值) 调整与预览
            IndustrialCard(
                title = "实时色温预览 (2000K–10000K)",
                rightTag = if (state.vfWbEnabled) "${state.vfWbKelvin}K 生效中" else "AWB 原生"
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    HapticSelectChip(
                        label = "AWB 原色",
                        selected = !state.vfWbEnabled,
                        onClick = { viewModel.setVfWbEnabled(false) }
                    )
                    listOf(
                        3200 to "3200K 钨丝冷",
                        4300 to "4300K 荧光",
                        5500 to "5500K 日光",
                        6500 to "6500K 阴天暖",
                        8000 to "8000K 阴影金"
                    ).forEach { (k, label) ->
                        HapticSelectChip(
                            label = label,
                            selected = state.vfWbEnabled && kotlin.math.abs(state.vfWbKelvin - k) <= 100,
                            onClick = { viewModel.setVfWbKelvin(k) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                ViewfinderWbSpectrumBar(
                    kelvin = state.vfWbKelvin,
                    active = state.vfWbEnabled
                )

                HapticSlider(
                    value = state.vfWbKelvin.toFloat(),
                    onValueChange = { raw ->
                        val snapped = ((raw / 100f).roundToInt() * 100).coerceIn(2000, 10000)
                        viewModel.setVfWbKelvin(snapped)
                    },
                    valueRange = 2000f..10000f,
                    tickCountForHaptics = 40
                )
            }

            // 3. 画幅、参考线、伪色彩/黑白与框外遮罩
            IndustrialCard(title = "画幅 · 构图线 · 监视滤镜") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    TargetFormat.entries.forEach { item ->
                        HapticSelectChip(
                            label = item.shortTag,
                            selected = state.vfTargetFormat == item,
                            onClick = { viewModel.setVfTargetFormat(item) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    GuideLineType.entries.forEach { g ->
                        HapticSelectChip(
                            label = g.label,
                            selected = state.vfGuideLine == g,
                            onClick = { viewModel.setVfGuideLine(g) }
                        )
                    }
                    HapticSelectChip(
                        label = "伪色彩",
                        selected = state.vfFalseColorEnabled,
                        onClick = { viewModel.toggleVfFalseColor() }
                    )
                    HapticSelectChip(
                        label = "黑白反差",
                        selected = state.vfBwHighContrastEnabled,
                        onClick = { viewModel.toggleVfBwHighContrast() }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "比例黑边压暗：${(state.vfMaskAlpha * 100).roundToInt()}%",
                    fontFamily = CineMonoFont,
                    fontSize = 10.sp,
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
}

@Composable
private fun ViewfinderWbSpectrumBar(kelvin: Int, active: Boolean) {
    val norm = ((kelvin - 2000f) / 8000f).coerceIn(0f, 1f)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(18.dp)
            .border(1.dp, if (active) CineSignalOrange else CineBorderGray, RoundedCornerShape(3.dp))
    ) {
        // 左低K值画面偏冷蓝 -> 5500K中性白 -> 右高K值画面偏暖金（直观对应画面实际冷暖变化）
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF4A90FF), // 2000K 画面冷蓝
                    Color(0xFFA8D0FF), // 3200K 微冷蓝
                    Color(0xFFF6F6F4), // 5500K 中性白
                    Color(0xFFFFC470), // 7500K 暖金
                    Color(0xFFFF7B24)  // 10000K 浓郁暖橙
                )
            )
        )
        val px = norm * size.width
        drawLine(Color.Black, Offset(px, 0f), Offset(px, size.height), strokeWidth = 4.dp.toPx())
        drawLine(
            if (active) CineSignalOrange else CineColdWhite,
            Offset(px, 0f),
            Offset(px, size.height),
            strokeWidth = 2.dp.toPx()
        )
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
            val actionInsetX = rect.width * 0.05f
            val actionInsetY = rect.height * 0.05f
            drawRect(
                color = CineColdWhite.copy(alpha = 0.45f),
                topLeft = Offset(rect.left + actionInsetX, rect.top + actionInsetY),
                size = ComposeSize(rect.width * 0.90f, rect.height * 0.90f),
                style = Stroke(width = stroke, pathEffect = dash)
            )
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
