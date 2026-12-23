package com.cinetoolkit.pro.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cinetoolkit.pro.data.PersistedAppState
import com.cinetoolkit.pro.data.trimFloat
import com.cinetoolkit.pro.ui.MainViewModel
import com.cinetoolkit.pro.ui.components.HapticIndustrialButton
import com.cinetoolkit.pro.ui.components.HapticSelectChip
import com.cinetoolkit.pro.ui.components.HapticSlider
import com.cinetoolkit.pro.ui.components.IndustrialCard
import com.cinetoolkit.pro.ui.components.MetricReadoutBox
import com.cinetoolkit.pro.ui.theme.CineAlertRed
import com.cinetoolkit.pro.ui.theme.CineAlertRedDim
import com.cinetoolkit.pro.ui.theme.CineBorderGray
import com.cinetoolkit.pro.ui.theme.CineColdWhite
import com.cinetoolkit.pro.ui.theme.CineMonoFont
import com.cinetoolkit.pro.ui.theme.CineSafeGreen
import com.cinetoolkit.pro.ui.theme.CineSignalOrange
import com.cinetoolkit.pro.ui.theme.CineSurfaceElevated
import com.cinetoolkit.pro.ui.theme.CineTextSecondary
import java.util.Locale
import kotlin.math.ln
import kotlin.math.roundToInt

@Composable
fun DofCalculatorScreen(
    state: PersistedAppState,
    viewModel: MainViewModel
) {
    val body = state.activeBody
    val lens = state.activeLens

    val cocMm = body.cocMm.toDouble()
    val fMm = state.dofFocalLengthMm.toDouble()
    val aperture = state.dofAperture.coerceAtLeast(lens.maxAperture).toDouble()
    val distM = state.dofFocusDistanceM.toDouble()
    val distMm = distM * 1000.0

    // 光学景深与超焦距公式 (单位: mm -> m)
    val hyperfocalMm = (fMm * fMm) / (aperture * cocMm) + fMm
    val hyperfocalM = hyperfocalMm / 1000.0

    val nearMm = (distMm * (hyperfocalMm - fMm)) / (hyperfocalMm + distMm - 2.0 * fMm)
    val nearM = (nearMm / 1000.0).coerceAtLeast(0.05)

    val isFarInfinite = distMm >= (hyperfocalMm - fMm)
    val farM: Double? = if (isFarInfinite) {
        null
    } else {
        ((distMm * (hyperfocalMm - fMm)) / (hyperfocalMm - distMm)) / 1000.0
    }

    val frontDofM = (distM - nearM).coerceAtLeast(0.0)
    val rearDofM = farM?.let { (it - distM).coerceAtLeast(0.0) }
    val totalDofM = farM?.let { (it - nearM).coerceAtLeast(0.0) }
    val belowMinFocus = distM < lens.minFocusDistanceM - 0.001

    val standardStops = listOf(1.2f, 1.4f, 1.8f, 2.0f, 2.8f, 4.0f, 5.6f, 8.0f, 11f, 16f, 22f)
        .filter { it >= lens.maxAperture - 0.05f }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 最近对焦距离越界红色预警
        if (belowMinFocus) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CineAlertRedDim, RoundedCornerShape(5.dp))
                    .border(1.dp, CineAlertRed, RoundedCornerShape(5.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "⚠ 当前对焦距离 ${formatMeters(distM)} 低于镜头 ${lens.name} 物理最近对焦距离 (${trimFloat(lens.minFocusDistanceM)}m)，无法合焦！",
                    fontFamily = CineMonoFont,
                    fontSize = 11.sp,
                    color = CineAlertRed
                )
            }
        }

        // 核心景深读数仪表盘
        IndustrialCard(
            title = "光学景深与超焦距解算",
            rightTag = "${body.name} · CoC ${String.format(Locale.US, "%.3fmm", body.cocMm)}",
            accentBorder = true
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricReadoutBox(
                    label = "总景深清晰范围",
                    value = if (totalDofM == null) "∞ 无限远" else formatMeters(totalDofM),
                    highlight = true,
                    modifier = Modifier.weight(1f)
                )
                MetricReadoutBox(
                    label = "超焦距点 (H)",
                    value = formatMeters(hyperfocalM),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricReadoutBox(
                    label = "清晰近界 (前景深 ${formatMeters(frontDofM)})",
                    value = formatMeters(nearM),
                    modifier = Modifier.weight(1f)
                )
                MetricReadoutBox(
                    label = if (rearDofM == null) "清晰远界 (后景深 ∞)" else "清晰远界 (后景深 ${formatMeters(rearDofM)})",
                    value = if (farM == null) "∞" else formatMeters(farM),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 动态对数景深标尺可视化
            Text(
                text = "动态对数景深标尺 (橙色区=合焦清晰带 · 白线=对焦点 · 绿标=超焦距 H)",
                fontFamily = CineMonoFont,
                fontSize = 10.sp,
                color = CineTextSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))

            DofDynamicRulerCanvas(
                minFocusM = lens.minFocusDistanceM.toDouble(),
                nearM = nearM,
                focusM = distM,
                farM = farM,
                hyperfocalM = hyperfocalM
            )
        }

        // 光圈、对焦距离、焦段拨轮控制
        IndustrialCard(
            title = "镜头光圈 · 对焦距离 · 焦段",
            rightTag = "${lens.name} (最大 f/${trimFloat(lens.maxAperture)})"
        ) {
            Text(
                text = "工作光圈：f/${trimFloat(aperture.toFloat())}",
                fontFamily = CineMonoFont,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = CineColdWhite
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                standardStops.forEach { stop ->
                    HapticSelectChip(
                        label = "f/${trimFloat(stop)}",
                        selected = kotlin.math.abs(aperture.toFloat() - stop) < 0.08f,
                        onClick = { viewModel.setDofAperture(stop) }
                    )
                }
            }
            HapticSlider(
                value = aperture.toFloat(),
                onValueChange = { raw ->
                    val rounded = (raw * 10f).roundToInt() / 10f
                    viewModel.setDofAperture(rounded.coerceAtLeast(lens.maxAperture))
                },
                valueRange = lens.maxAperture..22f,
                tickCountForHaptics = 32
            )

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "对焦距离：${formatMeters(distM)}",
                    fontFamily = CineMonoFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = CineColdWhite
                )
                HapticSelectChip(
                    label = "设为超焦距 ${formatMeters(hyperfocalM)}",
                    selected = kotlin.math.abs(distM - hyperfocalM) < 0.15,
                    onClick = { viewModel.setDofFocusDistance(hyperfocalM.toFloat().coerceIn(0.3f, 50f)) }
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            val quickDistances = listOf(lens.minFocusDistanceM, 0.7f, 1.0f, 1.5f, 2.0f, 3.0f, 5.0f, 10.0f, 20.0f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickDistances.forEach { d ->
                    HapticSelectChip(
                        label = "${trimFloat(d)}m",
                        selected = kotlin.math.abs(distM - d) < 0.06,
                        onClick = { viewModel.setDofFocusDistance(d) }
                    )
                }
            }

            HapticSlider(
                value = distM.toFloat(),
                onValueChange = { raw ->
                    val snapped = (raw * 20f).roundToInt() / 20f
                    viewModel.setDofFocusDistance(snapped)
                },
                valueRange = 0.25f..30f,
                tickCountForHaptics = 60
            )

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "计算焦段：${trimFloat(state.dofFocalLengthMm)}mm",
                    fontFamily = CineMonoFont,
                    fontSize = 12.sp,
                    color = CineColdWhite
                )
                HapticSelectChip(
                    label = "同步当前镜头 (${trimFloat(lens.focalLengthMm)}mm)",
                    selected = kotlin.math.abs(state.dofFocalLengthMm - lens.focalLengthMm) < 0.5f,
                    onClick = { viewModel.setDofFocalLength(lens.focalLengthMm) }
                )
            }
            HapticSlider(
                value = state.dofFocalLengthMm,
                onValueChange = { viewModel.setDofFocalLength(it.roundToInt().toFloat()) },
                valueRange = 14f..200f,
                tickCountForHaptics = 45
            )

            Spacer(modifier = Modifier.height(6.dp))
            HapticIndustrialButton(
                text = "保存景深参数至历史快照",
                primary = true,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val farText = farM?.let { formatMeters(it) } ?: "∞"
                    viewModel.saveSnapshot(
                        moduleTag = "DOF",
                        title = "${body.name} · ${trimFloat(state.dofFocalLengthMm)}mm f/${trimFloat(aperture.toFloat())} @ ${formatMeters(distM)}",
                        detail = "清晰范围 ${formatMeters(nearM)} ~ $farText | 超焦距 H=${formatMeters(hyperfocalM)}"
                    )
                }
            )
        }

        // 历史景深快照回看
        val dofSnaps = state.historySnapshots.filter { it.moduleTag == "DOF" }
        if (dofSnaps.isNotEmpty()) {
            IndustrialCard(title = "景深历史快照 (${dofSnaps.size})") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    dofSnaps.take(5).forEach { snap ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(CineSurfaceElevated, RoundedCornerShape(4.dp))
                                .border(1.dp, CineBorderGray, RoundedCornerShape(4.dp))
                                .padding(8.dp)
                        ) {
                            Text(snap.title, fontFamily = CineMonoFont, fontSize = 11.sp, color = CineSignalOrange, fontWeight = FontWeight.Bold)
                            Text("${snap.detail}  [${snap.timestamp}]", fontFamily = CineMonoFont, fontSize = 10.sp, color = CineTextSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DofDynamicRulerCanvas(
    minFocusM: Double,
    nearM: Double,
    focusM: Double,
    farM: Double?,
    hyperfocalM: Double
) {
    val minAxisM = 0.20
    val maxAxisM = 60.0

    fun mapLogX(meters: Double, width: Float): Float {
        val clamped = meters.coerceIn(minAxisM, maxAxisM)
        val norm = (ln(clamped) - ln(minAxisM)) / (ln(maxAxisM) - ln(minAxisM))
        return (norm * width).toFloat()
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(CineSurfaceElevated, RoundedCornerShape(4.dp))
            .border(1.dp, CineBorderGray, RoundedCornerShape(4.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        val w = size.width
        val h = size.height
        val midY = h * 0.52f

        // 基准刻度轨道
        drawLine(CineBorderGray, Offset(0f, midY), Offset(w, midY), strokeWidth = 2.dp.toPx())

        // 清晰范围高亮色带
        val nearX = mapLogX(nearM, w)
        val farX = if (farM == null || farM >= maxAxisM) w else mapLogX(farM, w)
        val zoneWidth = (farX - nearX).coerceAtLeast(3.dp.toPx())
        drawRoundRect(
            color = CineSignalOrange.copy(alpha = 0.36f),
            topLeft = Offset(nearX, midY - 12.dp.toPx()),
            size = Size(zoneWidth, 24.dp.toPx()),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
        )
        drawLine(CineSignalOrange, Offset(nearX, midY - 13.dp.toPx()), Offset(nearX, midY + 13.dp.toPx()), 2.dp.toPx())
        drawLine(CineSignalOrange, Offset(farX, midY - 13.dp.toPx()), Offset(farX, midY + 13.dp.toPx()), 2.dp.toPx())

        // 对数距离刻度线 (0.3, 0.5, 1, 2, 5, 10, 20, 50m)
        val ticks = listOf(0.3, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0)
        ticks.forEach { t ->
            val tx = mapLogX(t, w)
            drawLine(CineTextSecondary.copy(alpha = 0.5f), Offset(tx, midY + 6.dp.toPx()), Offset(tx, midY + 14.dp.toPx()), 1.dp.toPx())
        }

        // 最近对焦物理红线
        val minFx = mapLogX(minFocusM, w)
        drawLine(CineAlertRed, Offset(minFx, midY - 10.dp.toPx()), Offset(minFx, midY + 10.dp.toPx()), 1.8.dp.toPx())

        // 超焦距 H 绿标线
        val hx = mapLogX(hyperfocalM, w)
        drawLine(CineSafeGreen, Offset(hx, 2.dp.toPx()), Offset(hx, h - 2.dp.toPx()), 2.dp.toPx())

        // 当前对焦点白标线
        val fx = mapLogX(focusM, w)
        drawLine(CineColdWhite, Offset(fx, 0f), Offset(fx, h), 2.6.dp.toPx())
    }
}

private fun formatMeters(m: Double): String {
    return if (m < 1.0) {
        String.format(Locale.US, "%.2fm", m)
    } else if (m < 10.0) {
        String.format(Locale.US, "%.2fm", m)
    } else {
        String.format(Locale.US, "%.1fm", m)
    }
}
