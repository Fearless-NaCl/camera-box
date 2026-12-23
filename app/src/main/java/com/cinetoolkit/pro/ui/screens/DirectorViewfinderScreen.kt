package com.cinetoolkit.pro.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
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
import com.cinetoolkit.pro.data.formatSignedEv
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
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

private data class PhoneCameraCaps(
    val physicalAperture: Float = 1.8f,
    val minExposureNs: Long = 20_000L,
    val maxExposureNs: Long = 200_000_000L,
    val minIso: Int = 50,
    val maxIso: Int = 6400,
    val supportsDaylightAwb: Boolean = true,
    val supportsManualSensor: Boolean = false
)

private data class PhoneExposurePlan(
    val hwExposureNs: Long = 8_000_000L,
    val hwIso: Int = 100,
    val residualGain: Float = 1.0f
)

private val VF_SHUTTER_TABLE: List<Pair<String, Double>> = listOf(
    "1/4000" to (1.0 / 4000.0),
    "1/2000" to (1.0 / 2000.0),
    "1/1000" to (1.0 / 1000.0),
    "1/500" to (1.0 / 500.0),
    "1/250" to (1.0 / 250.0),
    "1/200" to (1.0 / 200.0),
    "1/160" to (1.0 / 160.0),
    "1/125" to (1.0 / 125.0),
    "1/100" to (1.0 / 100.0),
    "1/60" to (1.0 / 60.0),
    "1/50" to (1.0 / 50.0),
    "1/30" to (1.0 / 30.0),
    "1/15" to (1.0 / 15.0),
    "1/8" to (1.0 / 8.0),
    "1/4" to 0.25,
    "1/2" to 0.5,
    "1s" to 1.0,
    "2s" to 2.0,
    "4s" to 4.0,
    "8s" to 8.0,
    "15s" to 15.0
)

@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
private fun queryPhoneCameraCaps(camera: Camera): PhoneCameraCaps {
    return runCatching {
        val c2Info = Camera2CameraInfo.from(camera.cameraInfo)
        val aperture = c2Info.getCameraCharacteristic(
            CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES
        )?.firstOrNull()?.takeIf { it > 0.5f } ?: 1.8f

        val expRange = c2Info.getCameraCharacteristic(
            CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE
        )
        val isoRange = c2Info.getCameraCharacteristic(
            CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE
        )
        val awbModes = c2Info.getCameraCharacteristic(
            CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES
        ) ?: IntArray(0)

        PhoneCameraCaps(
            physicalAperture = aperture,
            minExposureNs = expRange?.lower ?: 20_000L,
            maxExposureNs = expRange?.upper ?: 200_000_000L,
            minIso = isoRange?.lower ?: 50,
            maxIso = isoRange?.upper ?: 6400,
            supportsDaylightAwb = awbModes.contains(CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT),
            supportsManualSensor = expRange != null && isoRange != null
        )
    }.getOrDefault(PhoneCameraCaps())
}

/**
 * 将目标相机 [光圈 N_cam + 快门 t_cam + ISO_cam + 机身测光偏移 ΔEV]
 * 精确折算到手机固定光圈 N_phone 下的底层 SENSOR_EXPOSURE_TIME 与 SENSOR_SENSITIVITY。
 * 为保证实时取景不卡顿，预览单帧硬件曝光上限控制在 40ms (25fps)，慢门长曝光进光量自动等比折算进硬件 ISO 与残余增益。
 */
private fun computeExposurePlan(
    caps: PhoneCameraCaps,
    simAperture: Float,
    simShutterSec: Double,
    simIso: Int,
    meteringOffsetEv: Float
): PhoneExposurePlan {
    val apertureRatioSq = (caps.physicalAperture.toDouble() / simAperture.coerceAtLeast(0.7f).toDouble()).pow(2.0)
    val evFactor = 2.0.pow(meteringOffsetEv.toDouble())
    val targetSecIso = simShutterSec * simIso.toDouble() * apertureRatioSq * evFactor

    if (!caps.supportsManualSensor) {
        return PhoneExposurePlan(residualGain = 1.0f)
    }

    val baseIso = caps.minIso.coerceAtLeast(100)
    val maxLivePreviewNs = min(caps.maxExposureNs, 40_000_000L).coerceAtLeast(caps.minExposureNs)
    val idealExposureNs = ((targetSecIso / baseIso.toDouble()) * 1_000_000_000.0).toLong()
    val hwExposureNs = idealExposureNs.coerceIn(caps.minExposureNs, maxLivePreviewNs)

    val actualExposureSec = hwExposureNs.toDouble() / 1_000_000_000.0
    val idealIso = (targetSecIso / actualExposureSec).roundToInt()
    val hwIso = idealIso.coerceIn(caps.minIso, caps.maxIso)

    val achievedSecIso = actualExposureSec * hwIso.toDouble()
    val residual = (targetSecIso / achievedSecIso.coerceAtLeast(1e-9))
        .toFloat()
        .coerceIn(0.06f, 10.0f)

    return PhoneExposurePlan(
        hwExposureNs = hwExposureNs,
        hwIso = hwIso,
        residualGain = residual
    )
}

@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
private fun applyCamera2HardwareLock(
    camera: Camera,
    caps: PhoneCameraCaps,
    lockDaylightWb: Boolean,
    manualExposure: Boolean,
    plan: PhoneExposurePlan
) {
    runCatching {
        val c2Control = Camera2CameraControl.from(camera.cameraControl)
        if (!lockDaylightWb && !manualExposure) {
            c2Control.clearCaptureRequestOptions()
            return
        }

        val builder = CaptureRequestOptions.Builder()

        // 1. 硬件白平衡锁定：锁死在手机出厂标定的 DAYLIGHT (~5500K)，彻底消除 AWB 随画面漂移与双重补偿
        if (lockDaylightWb && caps.supportsDaylightAwb) {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AWB_MODE,
                CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT
            )
        } else {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AWB_MODE,
                CameraMetadata.CONTROL_AWB_MODE_AUTO
            )
        }

        // 2. 硬件手动曝光锁定：关闭手机自动测光，写入与尼康机身折算对齐的快门时长与感光度
        if (manualExposure && caps.supportsManualSensor) {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CameraMetadata.CONTROL_AE_MODE_OFF
            )
            builder.setCaptureRequestOption(
                CaptureRequest.SENSOR_EXPOSURE_TIME,
                plan.hwExposureNs
            )
            builder.setCaptureRequestOption(
                CaptureRequest.SENSOR_SENSITIVITY,
                plan.hwIso
            )
            builder.setCaptureRequestOption(
                CaptureRequest.SENSOR_FRAME_DURATION,
                max(plan.hwExposureNs, 33_333_333L)
            )
        } else {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CameraMetadata.CONTROL_AE_MODE_ON
            )
        }

        c2Control.setCaptureRequestOptions(builder.build())
    }
}

@Composable
fun DirectorViewfinderScreen(
    state: PersistedAppState,
    viewModel: MainViewModel
) {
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
    var hwCaps by remember { mutableStateOf(PhoneCameraCaps()) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    var filterOverlayBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val phone = state.activePhone
    val body = state.activeBody
    val lens = state.activeLens
    val format = state.vfTargetFormat

    val safeShutterIdx = state.vfSimShutterIndex.coerceIn(0, VF_SHUTTER_TABLE.lastIndex)
    val (simShutterLabel, simShutterSec) = VF_SHUTTER_TABLE[safeShutterIdx]
    val simAperture = state.vfSimAperture.coerceAtLeast(lens.maxAperture)

    val exposurePlan = remember(
        hwCaps,
        state.vfManualExposureEnabled,
        simAperture,
        simShutterSec,
        state.vfSimIso,
        body.meteringOffsetEv
    ) {
        if (state.vfManualExposureEnabled) {
            computeExposurePlan(
                caps = hwCaps,
                simAperture = simAperture,
                simShutterSec = simShutterSec,
                simIso = state.vfSimIso,
                meteringOffsetEv = body.meteringOffsetEv
            )
        } else {
            PhoneExposurePlan(residualGain = 1.0f)
        }
    }

    val residualGain = if (state.vfManualExposureEnabled) exposurePlan.residualGain else 1.0f
    val hasResidualGain = kotlin.math.abs(residualGain - 1.0f) > 0.02f

    // 实时下发 Camera2 底层白平衡硬件锁定 (DAYLIGHT 5500K) 与手动传感器曝光参数
    LaunchedEffect(
        cameraRef,
        hwCaps,
        state.vfWbEnabled,
        state.vfManualExposureEnabled,
        exposurePlan.hwExposureNs,
        exposurePlan.hwIso
    ) {
        val cam = cameraRef ?: return@LaunchedEffect
        applyCamera2HardwareLock(
            camera = cam,
            caps = hwCaps,
            lockDaylightWb = state.vfWbEnabled,
            manualExposure = state.vfManualExposureEnabled,
            plan = exposurePlan
        )
    }

    val supportsHardwareRenderEffect = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val needSoftwareFilterOverlay = state.vfFalseColorEnabled ||
        state.vfBwHighContrastEnabled ||
        (!supportsHardwareRenderEffect && (state.vfWbEnabled || hasResidualGain))

    val latestNeedOverlay by rememberUpdatedState(needSoftwareFilterOverlay)
    val latestFalseColor by rememberUpdatedState(state.vfFalseColorEnabled)
    val latestBw by rememberUpdatedState(state.vfBwHighContrastEnabled)
    val latestWbEnabled by rememberUpdatedState(state.vfWbEnabled)
    val latestWbKelvin by rememberUpdatedState(state.vfWbKelvin)
    val latestResidualGain by rememberUpdatedState(residualGain)

    LaunchedEffect(needSoftwareFilterOverlay) {
        if (!needSoftwareFilterOverlay) {
            filterOverlayBitmap = null
        }
    }

    // Android 12+ 直接在 GPU RenderNode 层应用精准色度矩阵 + 超界残余曝光增益
    LaunchedEffect(
        state.vfWbEnabled,
        state.vfWbKelvin,
        residualGain,
        state.vfFalseColorEnabled,
        state.vfBwHighContrastEnabled
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val needGpuMatrix = (state.vfWbEnabled || hasResidualGain) &&
                !state.vfFalseColorEnabled &&
                !state.vfBwHighContrastEnabled
            if (needGpuMatrix) {
                val cm = ViewfinderImageHelper.createCombinedColorMatrix(
                    wbEnabled = state.vfWbEnabled,
                    kelvin = state.vfWbKelvin,
                    residualExposureGain = residualGain
                )
                previewView.setRenderEffect(
                    RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm))
                )
            } else {
                previewView.setRenderEffect(null)
            }
        }
    }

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
                            wbKelvin = latestWbKelvin,
                            residualExposureGain = latestResidualGain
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
            val boundCam = cameraProvider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                imageAnalysis
            )
            hwCaps = queryPhoneCameraCaps(boundCam)
            cameraRef = boundCam
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { analysisExecutor.shutdown() }
        }
    }

    // ================= 原生相机式画面放大变焦 =================
    val phoneEqMm = phone.calibratedEqFocalMm.coerceIn(20f, 35f)
    val minFocalMm = min(26f, phoneEqMm)
    val simFocalMm = state.vfFocalLengthMm.coerceIn(minFocalMm, 200f)
    val targetEqMm = simFocalMm * format.cropFactor
    val exceedsWideFov = targetEqMm < phoneEqMm - 0.2f

    val totalZoomRatio = (targetEqMm / phoneEqMm).coerceAtLeast(1.0f)
    val maxHwZoom = (cameraRef?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 8.0f).coerceAtLeast(1.0f)
    val hwZoomRatio = totalZoomRatio.coerceIn(1.0f, maxHwZoom)
    val extraDigitalZoom = (totalZoomRatio / hwZoomRatio).coerceAtLeast(1.0f)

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

    val latestFocalState by rememberUpdatedState(simFocalMm)
    var gestureFocalAccumulator by remember(simFocalMm) { mutableFloatStateOf(simFocalMm) }
    var lastHapticMmBucket by remember { mutableStateOf((simFocalMm / 2f).roundToInt()) }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 左侧：大屏实时光学监视窗
        Box(
            modifier = Modifier
                .weight(1.40f)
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

            // 满幅固定 L 型目标画幅框
            Canvas(modifier = Modifier.fillMaxSize()) {
                val vw = size.width
                val vh = size.height
                if (vw <= 0f || vh <= 0f) return@Canvas

                val maxBoxW = vw * 0.94f
                val maxBoxH = vh * 0.86f
                val targetAspect = format.aspect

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
            val wbTag = if (state.vfWbEnabled) "${state.vfWbKelvin}K(LOCK)" else "AWB"
            val expTag = if (state.vfManualExposureEnabled) {
                "f/${trimFloat(simAperture)} ${simShutterLabel} ISO${state.vfSimIso}"
            } else {
                "AUTO-AE"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color(0xBC0B0B0D))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${body.name} · ${trimFloat(simFocalMm)}mm(${String.format(Locale.US, "%.1fx", totalZoomRatio)}) · $expTag · $wbTag",
                    fontFamily = CineMonoFont,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = CineColdWhite,
                    maxLines = 1
                )
                Text(
                    text = when {
                        state.vfFalseColorEnabled -> "FALSE COLOR"
                        state.vfBwHighContrastEnabled -> "B&W HI-CON"
                        state.vfManualExposureEnabled || state.vfWbEnabled -> "ISP LOCKED"
                        else -> "REC.709"
                    },
                    fontFamily = CineMonoFont,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (state.vfFalseColorEnabled || state.vfManualExposureEnabled || state.vfWbEnabled) {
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
                        .padding(top = 26.dp)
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

            // 右侧快门键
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
                        val expInfo = if (state.vfManualExposureEnabled) {
                            "f/${trimFloat(simAperture)} ${simShutterLabel} ISO${state.vfSimIso} (${formatSignedEv(body.meteringOffsetEv)})"
                        } else {
                            "AUTO-AE"
                        }
                        val primaryWm = "${body.name} | ${trimFloat(simFocalMm)}mm | ${format.shortTag} | WB $wbInfo"
                        val secondaryWm = "$expInfo · ${lens.name}"
                        val wbActive = state.vfWbEnabled
                        val wbK = state.vfWbKelvin
                        val resGainSnap = residualGain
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
                                    residualExposureGain = resGainSnap,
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

        // 右侧：独立操控台
        Column(
            modifier = Modifier
                .weight(1.0f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. 焦段画面放大 (26 - 200mm)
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

            // 2. 相机手动曝光等效模拟 & 机身测光校准
            IndustrialCard(
                title = "相机曝光对齐 & 机身测光校准",
                rightTag = if (state.vfManualExposureEnabled) {
                    "手机物理 f/${trimFloat(hwCaps.physicalAperture)} 硬件折算"
                } else {
                    "手机自动测光 AE"
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HapticSelectChip(
                        label = "手机自动 AE",
                        selected = !state.vfManualExposureEnabled,
                        onClick = { viewModel.setVfManualExposureEnabled(false) },
                        modifier = Modifier.weight(1f)
                    )
                    HapticSelectChip(
                        label = "模拟相机手动挡 M",
                        selected = state.vfManualExposureEnabled,
                        onClick = { viewModel.setVfManualExposureEnabled(true) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 光圈 f/
                Text(
                    text = "相机光圈：f/${trimFloat(simAperture)}",
                    fontFamily = CineMonoFont,
                    fontSize = 10.sp,
                    color = CineColdWhite
                )
                Spacer(modifier = Modifier.height(4.dp))
                val apertureStops = listOf(1.4f, 1.8f, 2.0f, 2.8f, 4.0f, 5.6f, 8.0f, 11f, 16f, 22f)
                    .filter { it >= lens.maxAperture - 0.05f }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    apertureStops.forEach { ap ->
                        HapticSelectChip(
                            label = "f/${trimFloat(ap)}",
                            selected = state.vfManualExposureEnabled && kotlin.math.abs(simAperture - ap) < 0.08f,
                            onClick = { viewModel.setVfSimAperture(ap) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(7.dp))

                // 快门 S
                Text(
                    text = "相机快门：$simShutterLabel",
                    fontFamily = CineMonoFont,
                    fontSize = 10.sp,
                    color = CineColdWhite
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    VF_SHUTTER_TABLE.forEachIndexed { idx, (label, _) ->
                        HapticSelectChip(
                            label = label,
                            selected = state.vfManualExposureEnabled && idx == safeShutterIdx,
                            onClick = { viewModel.setVfSimShutterIndex(idx) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(7.dp))

                // ISO
                Text(
                    text = "相机 ISO：${state.vfSimIso}",
                    fontFamily = CineMonoFont,
                    fontSize = 10.sp,
                    color = CineColdWhite
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf(50, 100, 200, 400, 800, 1600, 3200, 6400, 12800).forEach { isoVal ->
                        HapticSelectChip(
                            label = "$isoVal",
                            selected = state.vfManualExposureEnabled && state.vfSimIso == isoVal,
                            onClick = { viewModel.setVfSimIso(isoVal) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 机身测光偏移校准 (-2.5 ~ +2.5 EV，随当前机身独立持久化)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${body.name} 测光校准：${formatSignedEv(body.meteringOffsetEv)}",
                        fontFamily = CineMonoFont,
                        fontSize = 10.sp,
                        color = CineSignalOrange,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        HapticSelectChip(
                            label = "-0.1",
                            selected = false,
                            onClick = {
                                viewModel.updateBodyMeteringOffset(body.id, body.meteringOffsetEv - 0.1f)
                            }
                        )
                        HapticSelectChip(
                            label = "归零",
                            selected = kotlin.math.abs(body.meteringOffsetEv) < 0.05f,
                            onClick = { viewModel.updateBodyMeteringOffset(body.id, 0.0f) }
                        )
                        HapticSelectChip(
                            label = "+0.1",
                            selected = false,
                            onClick = {
                                viewModel.updateBodyMeteringOffset(body.id, body.meteringOffsetEv + 0.1f)
                            }
                        )
                    }
                }

                HapticSlider(
                    value = body.meteringOffsetEv,
                    onValueChange = { raw ->
                        val snapped = (raw * 10f).roundToInt() / 10f
                        viewModel.updateBodyMeteringOffset(body.id, snapped)
                    },
                    valueRange = -2.0f..2.0f,
                    tickCountForHaptics = 40
                )
            }

            // 3. 硬件锁定基准物理色温预览 (2000K–10000K)
            IndustrialCard(
                title = "硬件锁死基准色温 (2000K–10000K)",
                rightTag = if (state.vfWbEnabled) "${state.vfWbKelvin}K (ISP锁死5500K)" else "AWB 自动"
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    HapticSelectChip(
                        label = "AWB 自动",
                        selected = !state.vfWbEnabled,
                        onClick = { viewModel.setVfWbEnabled(false) }
                    )
                    listOf(
                        3200 to "3200K 钨丝",
                        4300 to "4300K 荧光",
                        5500 to "5500K 日光基准",
                        6500 to "6500K 阴天",
                        8000 to "8000K 阴影"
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

            // 4. 画幅、构图线、伪色彩/黑白与遮罩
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
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF4A90FF),
                    Color(0xFFA8D0FF),
                    Color(0xFFF6F6F4),
                    Color(0xFFFFC470),
                    Color(0xFFFF7B24)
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
