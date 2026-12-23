package com.cinetoolkit.pro.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cinetoolkit.pro.data.PersistedAppState
import com.cinetoolkit.pro.ui.MainViewModel
import com.cinetoolkit.pro.ui.components.HapticIndustrialButton
import com.cinetoolkit.pro.ui.components.HapticSelectChip
import com.cinetoolkit.pro.ui.components.HapticSlider
import com.cinetoolkit.pro.ui.components.IndustrialCard
import com.cinetoolkit.pro.ui.components.KeepScreenOnEffect
import com.cinetoolkit.pro.ui.components.MetricReadoutBox
import com.cinetoolkit.pro.ui.theme.CineAlertRed
import com.cinetoolkit.pro.ui.theme.CineBorderGray
import com.cinetoolkit.pro.ui.theme.CineColdWhite
import com.cinetoolkit.pro.ui.theme.CineMonoFont
import com.cinetoolkit.pro.ui.theme.CineSafeGreen
import com.cinetoolkit.pro.ui.theme.CineSignalOrange
import com.cinetoolkit.pro.ui.theme.CineSurfaceElevated
import com.cinetoolkit.pro.ui.theme.CineTextSecondary
import com.cinetoolkit.pro.ui.theme.CineWarnYellow
import com.cinetoolkit.pro.util.HapticsAndAudio
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt

private val BASE_SHUTTERS: List<Pair<String, Double>> = listOf(
    "1/8000s" to (1.0 / 8000.0),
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
    "1/2s" to 0.50,
    "1s" to 1.0,
    "2s" to 2.0,
    "4s" to 4.0,
    "8s" to 8.0,
    "15s" to 15.0,
    "30s" to 30.0
)

@Composable
fun ExposureNdScreen(
    state: PersistedAppState,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val safeIndex = state.baseShutterIndex.coerceIn(0, BASE_SHUTTERS.lastIndex)
    val (baseLabel, baseSeconds) = BASE_SHUTTERS[safeIndex]
    val ndStops = state.ndStops.coerceIn(1, 16)
    val ndFactor = 2.0.pow(ndStops.toDouble()).roundToInt()
    val convertedSeconds = baseSeconds * 2.0.pow(ndStops.toDouble())

    // B 门倒计时器运行状态
    var isTimerRunning by remember { mutableStateOf(false) }
    var targetEndElapsedMs by remember { mutableLongStateOf(0L) }
    var remainingMs by remember(state.bulbTimerSeconds) {
        mutableLongStateOf(state.bulbTimerSeconds * 1000L)
    }
    var lastVibratedCountdownSec by remember { mutableIntStateOf(-1) }

    // B 门长曝光倒计时期间保持屏幕常亮
    KeepScreenOnEffect(enabled = isTimerRunning)

    LaunchedEffect(isTimerRunning, targetEndElapsedMs) {
        if (!isTimerRunning) return@LaunchedEffect
        while (isTimerRunning) {
            val left = (targetEndElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            remainingMs = left
            val ceilSec = ceil(left / 1000.0).toInt()

            // 最后 3 秒 (3s / 2s / 1s) 触发强机械震动预警
            if (ceilSec in 1..3 && ceilSec != lastVibratedCountdownSec) {
                lastVibratedCountdownSec = ceilSec
                HapticsAndAudio.vibratePulse(context, durationMs = 120L, amplitude = 245)
            }

            if (left <= 0L) {
                isTimerRunning = false
                lastVibratedCountdownSec = -1
                HapticsAndAudio.vibratePulse(context, durationMs = 380L, amplitude = 255)
                remainingMs = state.bulbTimerSeconds * 1000L
                break
            }
            delay(60L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ================= 1. 基准曝光 + ND 减光慢门换算 =================
        IndustrialCard(
            title = "ND 减光镜慢门一键换算",
            rightTag = "ND$ndFactor (-$ndStops EV)",
            accentBorder = true
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricReadoutBox(
                    label = "未加滤镜基准快门",
                    value = baseLabel,
                    modifier = Modifier.weight(1f)
                )
                MetricReadoutBox(
                    label = "加装 ND$ndFactor 后等效快门",
                    value = formatExposureDuration(convertedSeconds),
                    highlight = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("选择基准快门速度", fontFamily = CineMonoFont, fontSize = 11.sp, color = CineTextSecondary)
            Spacer(modifier = Modifier.height(5.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BASE_SHUTTERS.forEachIndexed { idx, (label, _) ->
                    HapticSelectChip(
                        label = label,
                        selected = idx == safeIndex,
                        onClick = { viewModel.setBaseShutterIndex(idx) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "ND 减光档位：$ndStops 档 (ND$ndFactor · 透光率 ${String.format(Locale.US, "%.4f%%", 100.0 / ndFactor)})",
                fontFamily = CineMonoFont,
                fontSize = 11.sp,
                color = CineColdWhite
            )
            Spacer(modifier = Modifier.height(5.dp))
            val commonNdStops = listOf(
                2 to "ND4 (2档)",
                3 to "ND8 (3档)",
                4 to "ND16 (4档)",
                6 to "ND64 (6档)",
                8 to "ND256 (8档)",
                10 to "ND1000 (10档)",
                15 to "ND32K (15档)"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                commonNdStops.forEach { (stop, tag) ->
                    HapticSelectChip(
                        label = tag,
                        selected = ndStops == stop,
                        onClick = { viewModel.setNdStops(stop) }
                    )
                }
            }

            HapticSlider(
                value = ndStops.toFloat(),
                onValueChange = { viewModel.setNdStops(it.roundToInt()) },
                valueRange = 1f..16f,
                tickCountForHaptics = 15
            )

            if (convertedSeconds >= 1.0) {
                val roundedSec = convertedSeconds.roundToInt().coerceIn(1, 7200)
                HapticIndustrialButton(
                    text = "将 ${roundedSec}s 一键载入下方 B 门倒计时器",
                    onClick = {
                        isTimerRunning = false
                        viewModel.setBulbTimerSeconds(roundedSec)
                        remainingMs = roundedSec * 1000L
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // ================= 2. 带最后 3 秒震动提示的 B 门倒计时器 =================
        val totalMs = (state.bulbTimerSeconds * 1000L).coerceAtLeast(1000L)
        val progress = if (isTimerRunning) {
            (remainingMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        } else 1f
        val inFinalThreeSec = isTimerRunning && remainingMs in 1..3000L

        IndustrialCard(
            title = "B 门长曝光倒计时器 (最后 3 秒强震提示)",
            rightTag = if (isTimerRunning) "● EXPOSING" else "STANDBY",
            borderColorOverride = if (inFinalThreeSec) CineAlertRed else if (isTimerRunning) CineSignalOrange else null
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatCountdownMs(if (isTimerRunning) remainingMs else totalMs),
                    fontFamily = CineMonoFont,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (inFinalThreeSec) CineAlertRed else if (isTimerRunning) CineSignalOrange else CineColdWhite
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!isTimerRunning) {
                        HapticIndustrialButton(
                            text = "启动 B 门计时",
                            primary = true,
                            onClick = {
                                val durationMs = state.bulbTimerSeconds * 1000L
                                remainingMs = durationMs
                                lastVibratedCountdownSec = -1
                                targetEndElapsedMs = SystemClock.elapsedRealtime() + durationMs
                                isTimerRunning = true
                            }
                        )
                    } else {
                        HapticIndustrialButton(
                            text = "停止 / 复位",
                            onClick = {
                                isTimerRunning = false
                                lastVibratedCountdownSec = -1
                                remainingMs = state.bulbTimerSeconds * 1000L
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 工业进度条
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(CineSurfaceElevated)
                    .border(1.dp, CineBorderGray, RoundedCornerShape(3.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(if (inFinalThreeSec) CineAlertRed else CineSignalOrange)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            val quickBulb = listOf(4, 8, 15, 30, 60, 120, 180, 300)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickBulb.forEach { sec ->
                    HapticSelectChip(
                        label = if (sec >= 60) "${sec / 60}min" else "${sec}s",
                        selected = state.bulbTimerSeconds == sec,
                        onClick = {
                            if (!isTimerRunning) {
                                viewModel.setBulbTimerSeconds(sec)
                                remainingMs = sec * 1000L
                            }
                        }
                    )
                }
            }
        }

        // ================= 3. 50Hz / 60Hz 电网无频闪安全快门速查表 =================
        IndustrialCard(
            title = "50Hz / 60Hz 交流电网防频闪快门速查表",
            rightTag = "${state.mainsFreqHz}Hz 电网 (光脉动 ${state.mainsFreqHz * 2}Hz)"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HapticSelectChip(
                    label = "50Hz (中国大陆 / 欧洲)",
                    selected = state.mainsFreqHz == 50,
                    onClick = { viewModel.setMainsFreqHz(50) },
                    modifier = Modifier.weight(1f)
                )
                HapticSelectChip(
                    label = "60Hz (北美 / 日东 / 屏幕)",
                    selected = state.mainsFreqHz == 60,
                    onClick = { viewModel.setMainsFreqHz(60) },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text("拍摄帧率参考 (FPS)", fontFamily = CineMonoFont, fontSize = 11.sp, color = CineTextSecondary)
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(24, 25, 30, 50, 60).forEach { fps ->
                    HapticSelectChip(
                        label = "${fps}fps",
                        selected = state.flickerFps == fps,
                        onClick = { viewModel.setFlickerFps(fps) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val safeShutters = if (state.mainsFreqHz == 50) {
                listOf("1/100s (首选通用)", "1/50s (24/25p 标配)", "1/25s (慢门无频闪)", "1/33.3s (3周期积分)")
            } else {
                listOf("1/120s (首选通用)", "1/60s (24/30/60p 标配)", "1/40s (3周期积分)", "1/30s (慢门无频闪)")
            }

            val riskyShutters = if (state.mainsFreqHz == 50) {
                "避免使用 1/60s、1/120s、1/250s、1/500s（50Hz 灯具下极易产生滚动横纹频闪）"
            } else {
                "避免使用 1/50s、1/100s、1/250s（60Hz 灯具下易产生明暗呼吸条纹）"
            }

            val mismatchWarning = (state.mainsFreqHz == 50 && (state.flickerFps == 30 || state.flickerFps == 60)) ||
                (state.mainsFreqHz == 60 && (state.flickerFps == 25 || state.flickerFps == 50))

            if (mismatchWarning) {
                Text(
                    text = "⚡ 异频提示：当前 ${state.flickerFps}fps 与 ${state.mainsFreqHz}Hz 电网非整数倍，请务必强制锁定以下安全快门而非 180° 快门角：",
                    fontFamily = CineMonoFont,
                    fontSize = 10.sp,
                    color = CineWarnYellow
                )
                Spacer(modifier = Modifier.height(6.dp))
            }

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                safeShutters.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowItems.forEach { item ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(CineSurfaceElevated, RoundedCornerShape(4.dp))
                                    .border(1.dp, CineSafeGreen.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "● $item",
                                    fontFamily = CineMonoFont,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CineSafeGreen
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "⚠ $riskyShutters",
                fontFamily = CineMonoFont,
                fontSize = 10.sp,
                color = CineAlertRed
            )
        }
    }
}

private fun formatExposureDuration(seconds: Double): String {
    return when {
        seconds < 0.4 -> {
            val denom = (1.0 / seconds).roundToInt().coerceAtLeast(1)
            "1/${denom}s"
        }
        seconds < 60.0 -> String.format(Locale.US, "%.1fs", seconds)
        seconds < 3600.0 -> {
            val min = (seconds / 60.0).toInt()
            val sec = (seconds % 60.0).roundToInt()
            "${min}m ${sec}s"
        }
        else -> {
            val hr = (seconds / 3600.0).toInt()
            val min = ((seconds % 3600.0) / 60.0).roundToInt()
            "${hr}h ${min}m"
        }
    }
}

private fun formatCountdownMs(ms: Long): String {
    val totalTenths = (ms / 100L).toInt()
    val tenths = totalTenths % 10
    val totalSec = totalTenths / 10
    val min = totalSec / 60
    val sec = totalSec % 60
    return String.format(Locale.US, "%02d:%02d.%d", min, sec, tenths)
}
