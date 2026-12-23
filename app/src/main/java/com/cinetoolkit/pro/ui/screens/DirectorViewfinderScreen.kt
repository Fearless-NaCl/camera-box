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
import android.os.SystemClock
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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.mutableDoubleStateOf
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
import com.cinetoolkit.pro.data.MeteringMode
import com.cinetoolkit.pro.data.PersistedAppState
import com.cinetoolkit.pro.data.TargetFormat
import com.cinetoolkit.pro.data.VfExposureMode
import com.cinetoolkit.pro.data.formatSignedEv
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
import com.cinetoolkit.pro.ui.theme.CineSurfaceElevated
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
import kotlin.math.abs
import kotlin.math.ln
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

private class ViewportHolder(
    var rect: NormalizedRect = NormalizedRect(0.05f, 0.05f, 0.9f, 0.9f),
    var viewWidthPx: Float = 1000f,
    var viewHeightPx: Float = 600f
) {
    val viewAspect: Float
        get() = (viewWidthPx / viewHeightPx.coerceAtLeast(1f)).coerceAtLeast(0.2f)
}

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
    "1/4000s" to (1.0 / 4000.0),
    "1/2000s" to (1.0 / 2000.0),
    "1/1000s" to (1.0 / 1000.0),
    "1/500s" to (1.0 / 500.0),
    "1/250s" to (1.0 / 250.0),
    "1/200s" to (1.0 / 200.0),
    "1/160s" to (1.0 / 160.0),
    "1/125s" to (1.0 / 125.0),
    "1/100s" to (1.0 / 100.0),
    "1/60s" to (1.0 / 60.0),
    "1/50s" to (1.0 / 50.0),
    "1/30s" to (1.0 / 30.0),
    "1/15s" to (1.0 / 15.0),
    "1/8s" to (1.0 / 8.0),
    "1/4s" to 0.25,
    "1/2s" to 0.5,
    "1s" to 1.0,
    "2s" to 2.0,
    "4s" to 4.0,
    "8s" to 8.0,
    "15s" to 15.0
)

// 尼康 D610 标准 1/3 档快门显示序列（用于 A 挡实时测光精准读数）
private val NIKON_THIRD_STOP_SHUTTERS: List<Pair<String, Double>> = listOf(
    "1/4000s" to (1.0 / 4000.0),
    "1/3200s" to (1.0 / 3200.0),
    "1/2500s" to (1.0 / 2500.0),
    "1/2000s" to (1.0 / 2000.0),
    "1/1600s" to (1.0 / 1600.0),
    "1/1250s" to (1.0 / 1250.0),
    "1/1000s" to (1.0 / 1000.0),
    "1/800s" to (1.0 / 800.0),
    "1/640s" to (1.0 / 640.0),
    "1/500s" to (1.0 / 500.0),
    "1/400s" to (1.0 / 400.0),
    "1/320s" to (1.0 / 320.0),
    "1/250s" to (1.0 / 250.0),
    "1/200s" to (1.0 / 200.0),
    "1/160s" to (1.0 / 160.0),
    "1/125s" to (1.0 / 125.0),
    "1/100s" to (1.0 / 100.0),
    "1/80s" to (1.0 / 80.0),
    "1/60s" to (1.0 / 60.0),
    "1/50s" to (1.0 / 50.0),
    "1/40s" to (1.0 / 40.0),
    "1/30s" to (1.0 / 30.0),
    "1/25s" to (1.0 / 25.0),
    "1/20s" to (1.0 / 20.0),
    "1/15s" to (1.0 / 15.0),
    "1/13s" to (1.0 / 13.0),
    "1/10s" to (1.0 / 10.0),
    "1/8s" to (1.0 / 8.0),
    "1/6s" to (1.0 / 6.0),
    "1/5s" to 0.20,
    "1/4s" to 0.25,
    "1/3s" to (1.0 / 3.0),
    "1/2.5s" to 0.40,
    "1/2s" to 0.50,
    "1/1.6s" to 0.625,
    "1/1.3s" to 0.77,
    "1s" to 1.0,
    "1.3s" to 1.3,
    "1.6s" to 1.6,
    "2s" to 2.0,
    "2.5s" to 2.5,
    "3s" to 3.0,
    "4s" to 4.0,
    "5s" to 5.0,
    "6s" to 6.0,
    "8s" to 8.0,
    "10s" to 10.0,
    "13s" to 13.0,
    "15s" to 15.0,
    "20s" to 20.0,
    "25s" to 25.0,
    "30s" to 30.0
)

private fun nearestNikonShutterLabel(seconds: Double): String {
    val safe = seconds.coerceIn(1.0 / 4000.0, 30.0)
    return NIKON_THIRD_STOP_SHUTTERS.minByOrNull { (_, s) ->
        abs(ln(safe) - ln(s))
    }?.first ?: "1/125s"
}

private fun nearestManualShutterIndex(seconds: Double): Int {
    val safe = seconds.coerceIn(1.0 / 4000.0, 15.0)
    return VF_SHUTTER_TABLE.indices.minByOrNull { idx ->
        abs(ln(safe) - ln(VF_SHUTTER_TABLE[idx].second))
    } ?: 7
}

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
    lockManualSensor: Boolean,
    plan: PhoneExposurePlan
) {
    runCatching {
        val c2Control = Camera2CameraControl.from(camera.cameraControl)
        if (!lockDaylightWb && !lockManualSensor) {
            c2Control.clearCaptureRequestOptions()
            return
        }

        val builder = CaptureRequestOptions.Builder()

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

        if (lockManualSensor && caps.supportsManualSensor) {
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
    val (manualShutterLabel, manualShutterSec) = VF_SHUTTER_TABLE[safeShutterIdx]
    val simAperture = state.vfSimAperture.coerceAtLeast(lens.maxAperture)

    // A 挡实时闭环自动测光解算出的快门时长 (秒) 与 M 挡实时测光表读数 (-3.0 ~ +3.0 EV)
    var autoMeteredShutterSec by remember { mutableDoubleStateOf(manualShutterSec) }
    var liveMeterDiffEv by remember { mutableFloatStateOf(0.0f) }

    val activeSimShutterSec = when (state.vfExposureMode) {
        VfExposureMode.CAM_APER_PRIORITY -> autoMeteredShutterSec
        VfExposureMode.CAM_MANUAL -> manualShutterSec
        VfExposureMode.PHONE_AUTO -> manualShutterSec
    }

    val activeShutterDisplayLabel = when (state.vfExposureMode) {
        VfExposureMode.CAM_APER_PRIORITY -> nearestNikonShutterLabel(autoMeteredShutterSec)
        VfExposureMode.CAM_MANUAL -> manualShutterLabel
        VfExposureMode.PHONE_AUTO -> "AUTO"
    }

    val lockManualSensor = state.vfExposureMode != VfExposureMode.PHONE_AUTO

    val exposurePlan = remember(
        hwCaps,
        lockManualSensor,
        simAperture,
        activeSimShutterSec,
        state.vfSimIso,
        body.meteringOffsetEv
    ) {
        if (lockManualSensor) {
            computeExposurePlan(
                caps = hwCaps,
                simAperture = simAperture,
                simShutterSec = activeSimShutterSec,
                simIso = state.vfSimIso,
                meteringOffsetEv = body.meteringOffsetEv
            )
        } else {
            PhoneExposurePlan(residualGain = 1.0f)
        }
    }

    val residualGain = if (lockManualSensor) exposurePlan.residualGain else 1.0f
    val hasResidualGain = abs(residualGain - 1.0f) > 0.02f

    // 实时下发 Camera2 底层白平衡硬件锁定 (DAYLIGHT 5500K) 与三模式实时折算传感器曝光
    LaunchedEffect(
        cameraRef,
        hwCaps,
        state.vfWbEnabled,
        lockManualSensor,
        exposurePlan.hwExposureNs,
        exposurePlan.hwIso
    ) {
        val cam = cameraRef ?: return@LaunchedEffect
        applyCamera2HardwareLock(
            camera = cam,
            caps = hwCaps,
            lockDaylightWb = state.vfWbEnabled,
            lockManualSensor = lockManualSensor,
            plan = exposurePlan
        )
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

    val viewportHolder = remember { ViewportHolder() }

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
    val latestExpMode by rememberUpdatedState(state.vfExposureMode)
    val latestMeteringMode by rememberUpdatedState(state.vfMeteringMode)
    val latestSpotX by rememberUpdatedState(state.vfSpotNormX)
    val latestSpotY by rememberUpdatedState(state.vfSpotNormY)
    val latestExtraZoom by rememberUpdatedState(extraDigitalZoom)

    LaunchedEffect(needSoftwareFilterOverlay) {
        if (!needSoftwareFilterOverlay) {
            filterOverlayBitmap = null
        }
    }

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

    // CameraX 实时流：同时驱动三模式测光闭环 (A挡实时变画面亮度 / M挡实时跳测光尺) 与监视滤镜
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

            var lastMeterStepMs = 0L

            imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                try {
                    val nowMs = SystemClock.elapsedRealtime()
                    val expMode = latestExpMode

                    // 1. 尼康 D610 三模式实时测光闭环 (每 105ms 采样一次以匹配 ISP 3帧曝光生效周期，防闪烁振荡)
                    if (expMode != VfExposureMode.PHONE_AUTO && nowMs - lastMeterStepMs >= 105L) {
                        lastMeterStepMs = nowMs
                        val rect = viewportHolder.rect
                        val linearLuma = ViewfinderImageHelper.measureFrameLinearLuminance(
                            image = imageProxy,
                            viewAspect = viewportHolder.viewAspect,
                            extraDigitalZoom = latestExtraZoom,
                            cropLeftNorm = rect.left,
                            cropTopNorm = rect.top,
                            cropWidthNorm = rect.width,
                            cropHeightNorm = rect.height,
                            meteringMode = latestMeteringMode,
                            spotNormX = latestSpotX,
                            spotNormY = latestSpotY,
                            residualExposureGain = latestResidualGain
                        )
                        if (linearLuma != null) {
                            // 相对 18% 标准中灰 (0.18) 的曝光偏差 EV：正数代表当前画面偏亮，负数代表偏暗
                            val evDiff = (ln(linearLuma.toDouble() / 0.18) / ln(2.0)).toFloat()
                            liveMeterDiffEv = (liveMeterDiffEv * 0.35f + evDiff * 0.65f).coerceIn(-5f, 5f)

                            if (expMode == VfExposureMode.CAM_APER_PRIORITY) {
                                // A 挡闭环：死区 ±0.08 EV 防微抖，超出死区以 0.62 阻尼步进平滑收敛到 18% 灰 0 EV
                                if (abs(evDiff) > 0.08f) {
                                    val adjustStops = (-evDiff * 0.62f).coerceIn(-1.8f, 1.8f)
                                    val nextShutter = (autoMeteredShutterSec * 2.0.pow(adjustStops.toDouble()))
                                        .coerceIn(1.0 / 4000.0, 15.0)
                                    autoMeteredShutterSec = nextShutter
                                }
                            }
                        }
                    }

                    // 2. 伪色彩 / 黑白高反差渲染层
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
        // 左侧：大屏实时光学监视窗（支持点击屏幕指哪测哪点测光 + 双指捏合画面变焦）
        Box(
            modifier = Modifier
                .weight(1.40f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black)
                .border(1.dp, CineBorderGray, RoundedCornerShape(6.dp))
                .pointerInput(state.vfMeteringMode, state.vfExposureMode) {
                    detectTapGestures { tapOffset ->
                        // 点测光模式下（或相机测光激活时点击画面）：直接移动点测光位置并切换/触发实时测光
                        val vw = viewportHolder.viewWidthPx.coerceAtLeast(1f)
                        val vh = viewportHolder.viewHeightPx.coerceAtLeast(1f)
                        val r = viewportHolder.rect
                        val tapNormX = tapOffset.x / vw
                        val tapNormY = tapOffset.y / vh
                        if (tapNormX in r.left..(r.left + r.width) &&
                            tapNormY in r.top..(r.top + r.height)
                        ) {
                            val fx = ((tapNormX - r.left) / r.width).coerceIn(0.06f, 0.94f)
                            val fy = ((tapNormY - r.top) / r.height).coerceIn(0.06f, 0.94f)
                            if (state.vfMeteringMode == MeteringMode.SPOT) {
                                HapticsAndAudio.click(view)
                                viewModel.setVfSpotPosition(fx, fy)
                            }
                        }
                    }
                }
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
                            if (abs(updated - latestFocalState) >= 0.25f) {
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

            // 满幅固定 L 型目标画幅框 + 尼康 D610 三模式光学测光指示框
            Canvas(modifier = Modifier.fillMaxSize()) {
                val vw = size.width
                val vh = size.height
                if (vw <= 0f || vh <= 0f) return@Canvas

                viewportHolder.viewWidthPx = vw
                viewportHolder.viewHeightPx = vh

                val maxBoxW = vw * 0.94f
                val maxBoxH = vh * 0.84f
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

                viewportHolder.rect = NormalizedRect(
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

                // 绘制尼康 D610 对应物理尺寸测光框
                if (state.vfExposureMode != VfExposureMode.PHONE_AUTO) {
                    val cx = (cropLeft + cropRight) / 2f
                    val cy = (cropTop + cropBottom) / 2f
                    when (state.vfMeteringMode) {
                        MeteringMode.CENTER_WEIGHTED -> {
                            // Ø12mm 中央重点测光圆 (直径 = 画幅宽 1/3)
                            val r12 = cropW / 6f
                            drawCircle(
                                color = CineSignalOrange.copy(alpha = 0.80f),
                                radius = r12,
                                center = Offset(cx, cy),
                                style = Stroke(
                                    width = 1.4.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)
                                )
                            )
                        }
                        MeteringMode.SPOT -> {
                            // Ø3.5mm 点测光小圆 (半径 = 画幅宽 4.86%，可点击任意位置移动)
                            val rSpot = (cropW * 0.0486f).coerceAtLeast(10.dp.toPx())
                            val sx = cropLeft + state.vfSpotNormX * cropW
                            val sy = cropTop + state.vfSpotNormY * cropH
                            drawCircle(
                                color = CineSignalOrange,
                                radius = rSpot,
                                center = Offset(sx, sy),
                                style = Stroke(width = 1.8.dp.toPx())
                            )
                            drawCircle(
                                color = CineSignalOrange,
                                radius = 2.2.dp.toPx(),
                                center = Offset(sx, sy)
                            )
                        }
                        MeteringMode.MATRIX -> Unit
                    }
                }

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
                drawLine(CineColdWhite.copy(alpha = 0.55f), Offset(cx - crossR, cy), Offset(cx + crossR, cy), 1.dp.toPx())
                drawLine(CineColdWhite.copy(alpha = 0.55f), Offset(cx, cy - crossR), Offset(cx, cy + crossR), 1.dp.toPx())
            }

            // 顶部监视器 OSD 状态栏（实时跳动 A 挡测光快门或 M 挡参数）
            val wbTag = if (state.vfWbEnabled) "${state.vfWbKelvin}K" else "AWB"
            val expSummary = when (state.vfExposureMode) {
                VfExposureMode.PHONE_AUTO -> "PHONE-AE"
                VfExposureMode.CAM_APER_PRIORITY ->
                    "[A·${state.vfMeteringMode.shortTag}] f/${trimFloat(simAperture)} $activeShutterDisplayLabel ISO${state.vfSimIso}"
                VfExposureMode.CAM_MANUAL ->
                    "[M·${state.vfMeteringMode.shortTag}] f/${trimFloat(simAperture)} $activeShutterDisplayLabel ISO${state.vfSimIso}"
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color(0xC20B0B0D))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${body.name} · ${trimFloat(simFocalMm)}mm(${String.format(Locale.US, "%.1fx", totalZoomRatio)}) · $expSummary · $wbTag",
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
                        state.vfExposureMode == VfExposureMode.CAM_APER_PRIORITY -> "LIVE METER"
                        state.vfExposureMode == VfExposureMode.CAM_MANUAL -> formatSignedEv(liveMeterDiffEv)
                        else -> "REC.709"
                    },
                    fontFamily = CineMonoFont,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        state.vfExposureMode == VfExposureMode.CAM_MANUAL && abs(liveMeterDiffEv) > 0.7f -> CineWarnYellow
                        state.vfExposureMode != VfExposureMode.PHONE_AUTO || state.vfWbEnabled -> CineSignalOrange
                        else -> CineSafeGreen
                    }
                )
            }

            // 底部尼康式 -3..0..+3 EV 实时电子测光尺（A/M 挡均实时显示收敛与偏差状态）
            if (state.vfExposureMode != VfExposureMode.PHONE_AUTO) {
                NikonElectronicMeterBar(
                    meterEv = if (state.vfExposureMode == VfExposureMode.CAM_APER_PRIORITY && abs(liveMeterDiffEv) <= 0.12f) {
                        0f
                    } else {
                        liveMeterDiffEv
                    },
                    modeTag = if (state.vfMeteringMode == MeteringMode.SPOT) {
                        "点测光 Ø3.5 (点击画面移位)"
                    } else {
                        state.vfMeteringMode.label
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 6.dp)
                )
            }

            if (state.vfFalseColorEnabled) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 8.dp, bottom = 34.dp)
                        .background(Color(0xCC0B0B0D), RoundedCornerShape(4.dp))
                        .border(1.dp, CineBorderGray, RoundedCornerShape(4.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                        .align(Alignment.TopCenter)
                        .padding(top = 26.dp)
                        .background(Color(0xE00B0B0D), RoundedCornerShape(4.dp))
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
                        val cropCopy = viewportHolder.rect
                        val wbInfo = if (state.vfWbEnabled) "${state.vfWbKelvin}K" else "AWB"
                        val expInfo = when (state.vfExposureMode) {
                            VfExposureMode.PHONE_AUTO -> "PHONE AUTO-AE"
                            VfExposureMode.CAM_APER_PRIORITY ->
                                "A[${state.vfMeteringMode.shortTag}] f/${trimFloat(simAperture)} $activeShutterDisplayLabel ISO${state.vfSimIso}"
                            VfExposureMode.CAM_MANUAL ->
                                "M[${state.vfMeteringMode.shortTag}] f/${trimFloat(simAperture)} $activeShutterDisplayLabel ISO${state.vfSimIso}"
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
            // 1. 尼康 D610 三模式实时测光 & A/M 挡曝光联动
            IndustrialCard(
                title = "三模式实时测光 & 相机曝光模拟",
                rightTag = when (state.vfExposureMode) {
                    VfExposureMode.CAM_APER_PRIORITY -> "推荐快门 $activeShutterDisplayLabel"
                    VfExposureMode.CAM_MANUAL -> "测光尺 ${formatSignedEv(liveMeterDiffEv)}"
                    VfExposureMode.PHONE_AUTO -> "手机自动"
                },
                accentBorder = true
            ) {
                // 挡位选择：手机自动AE / 相机A挡(三模式实时变明暗) / 相机M挡(手动+测光表)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    VfExposureMode.entries.forEach { mode ->
                        HapticSelectChip(
                            label = mode.label,
                            selected = state.vfExposureMode == mode,
                            onClick = { viewModel.setVfExposureMode(mode) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(7.dp))

                // 尼康三种测光模式切换（全局矩阵 / 中央重点 Ø12mm / 点测光 Ø3.5mm）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    MeteringMode.entries.forEach { m ->
                        HapticSelectChip(
                            label = m.label,
                            selected = state.vfMeteringMode == m,
                            onClick = {
                                if (state.vfExposureMode == VfExposureMode.PHONE_AUTO) {
                                    viewModel.setVfExposureMode(VfExposureMode.CAM_APER_PRIORITY)
                                }
                                viewModel.setVfMeteringMode(m)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (state.vfMeteringMode == MeteringMode.SPOT && state.vfExposureMode != VfExposureMode.PHONE_AUTO) {
                    Spacer(modifier = Modifier.height(5.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "点测光位置：直接点击左侧取景画面任意明暗处",
                            fontFamily = CineMonoFont,
                            fontSize = 10.sp,
                            color = CineSignalOrange
                        )
                        HapticSelectChip(
                            label = "回中心",
                            selected = abs(state.vfSpotNormX - 0.5f) < 0.03f && abs(state.vfSpotNormY - 0.5f) < 0.03f,
                            onClick = { viewModel.setVfSpotPosition(0.5f, 0.5f) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(7.dp))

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
                            selected = state.vfExposureMode != VfExposureMode.PHONE_AUTO && abs(simAperture - ap) < 0.08f,
                            onClick = { viewModel.setVfSimAperture(ap) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(7.dp))

                // 快门控制（A 挡显示实时测光解算快门 + 一键锁定转入 M 挡；M 挡显示手动选档 + 一键对齐 0 EV）
                if (state.vfExposureMode == VfExposureMode.CAM_APER_PRIORITY) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CineSurfaceElevated, RoundedCornerShape(4.dp))
                            .border(1.dp, CineSignalOrange.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "A挡实时测光快门 (${state.vfMeteringMode.shortTag})",
                                fontFamily = CineMonoFont,
                                fontSize = 9.sp,
                                color = CineTextSecondary
                            )
                            Text(
                                text = activeShutterDisplayLabel,
                                fontFamily = CineMonoFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = CineSignalOrange
                            )
                        }
                        HapticSelectChip(
                            label = "锁定转入 M 挡",
                            selected = false,
                            onClick = {
                                val idx = nearestManualShutterIndex(autoMeteredShutterSec)
                                viewModel.setVfSimShutterIndex(idx)
                            }
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "M 挡手动快门：$manualShutterLabel",
                            fontFamily = CineMonoFont,
                            fontSize = 10.sp,
                            color = CineColdWhite
                        )
                        if (state.vfExposureMode == VfExposureMode.CAM_MANUAL) {
                            HapticSelectChip(
                                label = "按当前测光对齐 0 EV",
                                selected = abs(liveMeterDiffEv) < 0.15f,
                                onClick = {
                                    val targetSec = manualShutterSec * 2.0.pow((-liveMeterDiffEv).toDouble())
                                    val idx = nearestManualShutterIndex(targetSec)
                                    viewModel.setVfSimShutterIndex(idx)
                                }
                            )
                        }
                    }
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
                                selected = state.vfExposureMode == VfExposureMode.CAM_MANUAL && idx == safeShutterIdx,
                                onClick = { viewModel.setVfSimShutterIndex(idx) }
                            )
                        }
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
                            selected = state.vfExposureMode != VfExposureMode.PHONE_AUTO && state.vfSimIso == isoVal,
                            onClick = { viewModel.setVfSimIso(isoVal) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 机身测光基准校准
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${body.name} 基准校准：${formatSignedEv(body.meteringOffsetEv)}",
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
                            selected = abs(body.meteringOffsetEv) < 0.05f,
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

            // 2. 焦段画面放大 (26 - 200mm)
            IndustrialCard(
                title = "焦段画面放大 (${minFocalMm.toInt()}–200mm)",
                rightTag = "${trimFloat(simFocalMm)}mm · ${String.format(Locale.US, "%.2fx", totalZoomRatio)}"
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
                        selected = abs(simFocalMm - lens.focalLengthMm) < 0.6f,
                        onClick = { viewModel.setVfFocalLength(lens.focalLengthMm.coerceIn(minFocalMm, 200f)) }
                    )
                    quickFocals.forEach { focal ->
                        HapticSelectChip(
                            label = "${focal.toInt()}",
                            selected = abs(simFocalMm - focal) < 0.8f,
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
                            selected = state.vfWbEnabled && abs(state.vfWbKelvin - k) <= 100,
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

/**
 * 尼康单反取景器同款 -3 .. -2 .. -1 .. 0 .. +1 .. +2 .. +3 EV 电子测光尺
 */
@Composable
private fun NikonElectronicMeterBar(
    meterEv: Float,
    modeTag: String,
    modifier: Modifier = Modifier
) {
    val clamped = meterEv.coerceIn(-3.0f, 3.0f)
    Row(
        modifier = modifier
            .background(Color(0xD60B0B0D), RoundedCornerShape(4.dp))
            .border(1.dp, CineBorderGray, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = modeTag,
            fontFamily = CineMonoFont,
            fontSize = 9.sp,
            color = CineSignalOrange,
            fontWeight = FontWeight.Bold
        )

        Text(text = "-3", fontFamily = CineMonoFont, fontSize = 9.sp, color = CineTextSecondary)

        Canvas(
            modifier = Modifier
                .width(120.dp)
                .height(12.dp)
        ) {
            val w = size.width
            val h = size.height
            val midX = w * 0.5f
            val midY = h * 0.5f

            // 主刻度 (-3, -2, -1, 0, +1, +2, +3) 与 1/3 档细刻度
            for (third in -9..9) {
                val x = midX + (third / 9f) * (w * 0.48f)
                val isMajor = third % 3 == 0
                val tickH = if (third == 0) h else if (isMajor) h * 0.72f else h * 0.38f
                drawLine(
                    color = if (third == 0) CineColdWhite else CineTextSecondary,
                    start = Offset(x, midY - tickH / 2f),
                    end = Offset(x, midY + tickH / 2f),
                    strokeWidth = if (third == 0) 2.dp.toPx() else 1.dp.toPx()
                )
            }

            // 从 0 EV 指向当前偏差 EV 的动态能量条
            val targetX = midX + (clamped / 3.0f) * (w * 0.48f)
            val barColor = when {
                abs(clamped) <= 0.25f -> CineSafeGreen
                abs(clamped) <= 1.2f -> CineSignalOrange
                else -> CineAlertRed
            }
            drawLine(
                color = barColor,
                start = Offset(midX, midY),
                end = Offset(targetX, midY),
                strokeWidth = 3.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(
                color = barColor,
                radius = 3.5.dp.toPx(),
                center = Offset(targetX, midY)
            )
        }

        Text(text = "+3", fontFamily = CineMonoFont, fontSize = 9.sp, color = CineTextSecondary)

        Text(
            text = formatSignedEv(meterEv),
            fontFamily = CineMonoFont,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = if (abs(meterEv) <= 0.25f) CineSafeGreen else CineColdWhite
        )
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
