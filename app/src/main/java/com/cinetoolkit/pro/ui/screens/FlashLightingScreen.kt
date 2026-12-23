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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cinetoolkit.pro.data.FlashCalcMode
import com.cinetoolkit.pro.data.PersistedAppState
import com.cinetoolkit.pro.data.trimFloat
import com.cinetoolkit.pro.ui.MainViewModel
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
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private data class GelFilterSpec(val name: String, val miredShift: Int, val tint: Color)

@Composable
fun FlashLightingScreen(
    state: PersistedAppState,
    viewModel: MainViewModel
) {
    val body = state.activeBody
    val flash = state.activeFlash

    // 机身与闪光灯最高同步速度取更严格者 (例如 Nikon D610/Z6 1/200s)
    val maxSyncDenom = min(body.maxSyncDenom, flash.maxSyncDenom)
    val isOverSync = state.flashShutterDenom > maxSyncDenom

    // 有效闪光指数 GN_eff = GN_100 * sqrt(ISO / 100) * sqrt(1 / powerDenom)
    val powerFraction = 1.0 / state.flashPowerDenom.coerceAtLeast(1).toDouble()
    val isoFactor = sqrt(state.flashIso.toDouble() / 100.0)
    val effectiveGn = flash.guideNumber.toDouble() * isoFactor * sqrt(powerFraction)

    // 双向解算：定灯距算光圈 vs 定光圈算灯距
    val solvedAperture = (effectiveGn / state.flashDistanceM.coerceAtLeast(0.2f)).toFloat()
    val solvedDistanceM = (effectiveGn / state.flashAperture.coerceAtLeast(0.7f)).toFloat()

    val powerSteps = listOf(1, 2, 4, 8, 16, 32, 64, 128)
    val isoSteps = listOf(50, 100, 200, 400, 800, 1600, 3200, 6400)
    val shutterDenoms = listOf(30, 60, 125, 160, 200, 250, 500, 1000, 2000, 4000)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 超同步快门速度红色高亮警告条
        if (isOverSync) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CineAlertRedDim, RoundedCornerShape(5.dp))
                    .border(1.dp, CineAlertRed, RoundedCornerShape(5.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = "⚠ 闪光同步超速警告：1/${state.flashShutterDenom}s > 最高同步 1/${maxSyncDenom}s",
                    fontFamily = CineMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = CineAlertRed
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "当前组合 (${body.name} + ${flash.name}) 物理帘幕最高同步为 1/${maxSyncDenom}s。超速将产生快门黑边遮挡，请降回 1/${maxSyncDenom}s 以内或确认开启 HSS 高速同步（GN 值将衰减约 1.5~2 档）。",
                    fontSize = 11.sp,
                    color = CineColdWhite
                )
            }
        }

        // 闪光灯双向解算主读数
        IndustrialCard(
            title = "闪光灯 GN 双向曝光计算",
            rightTag = "${flash.name} · GN${trimFloat(flash.guideNumber)} @ISO100",
            accentBorder = !isOverSync,
            borderColorOverride = if (isOverSync) CineAlertRed else null
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FlashCalcMode.entries.forEach { mode ->
                    HapticSelectChip(
                        label = mode.label,
                        selected = state.flashMode == mode,
                        onClick = { viewModel.setFlashMode(mode) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.flashMode == FlashCalcMode.DIST_TO_APERTURE) {
                    MetricReadoutBox(
                        label = "建议匹配光圈 (f/)",
                        value = String.format(Locale.US, "f/%.1f", solvedAperture),
                        highlight = true,
                        modifier = Modifier.weight(1f)
                    )
                    MetricReadoutBox(
                        label = "当前有效 GN 指数",
                        value = String.format(Locale.US, "%.1f", effectiveGn),
                        unit = "m",
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    MetricReadoutBox(
                        label = "建议主灯距离",
                        value = String.format(Locale.US, "%.2f", solvedDistanceM),
                        unit = "m",
                        highlight = true,
                        modifier = Modifier.weight(1f)
                    )
                    MetricReadoutBox(
                        label = "当前有效 GN 指数",
                        value = String.format(Locale.US, "%.1f", effectiveGn),
                        unit = "m",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 功率档位 1/1 - 1/128
            Text(
                text = "输出功率档位：1/${state.flashPowerDenom}",
                fontFamily = CineMonoFont,
                fontSize = 11.sp,
                color = CineColdWhite
            )
            Spacer(modifier = Modifier.height(5.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                powerSteps.forEach { denom ->
                    HapticSelectChip(
                        label = "1/$denom",
                        selected = state.flashPowerDenom == denom,
                        onClick = { viewModel.setFlashPowerDenom(denom) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 感光度 ISO
            Text(
                text = "感光度：ISO ${state.flashIso}",
                fontFamily = CineMonoFont,
                fontSize = 11.sp,
                color = CineColdWhite
            )
            Spacer(modifier = Modifier.height(5.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                isoSteps.forEach { iso ->
                    HapticSelectChip(
                        label = "ISO $iso",
                        selected = state.flashIso == iso,
                        onClick = { viewModel.setFlashIso(iso) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 输入变量滑块 (距离 或 光圈)
            if (state.flashMode == FlashCalcMode.DIST_TO_APERTURE) {
                Text(
                    text = "布光灯距：${String.format(Locale.US, "%.2f m", state.flashDistanceM)}",
                    fontFamily = CineMonoFont,
                    fontSize = 11.sp,
                    color = CineColdWhite
                )
                HapticSlider(
                    value = state.flashDistanceM,
                    onValueChange = { viewModel.setFlashDistance((it * 20f).roundToInt() / 20f) },
                    valueRange = 0.5f..20f,
                    tickCountForHaptics = 40
                )
            } else {
                Text(
                    text = "目标光圈：f/${trimFloat(state.flashAperture)}",
                    fontFamily = CineMonoFont,
                    fontSize = 11.sp,
                    color = CineColdWhite
                )
                HapticSlider(
                    value = state.flashAperture,
                    onValueChange = { viewModel.setFlashAperture((it * 10f).roundToInt() / 10f) },
                    valueRange = 1.2f..22f,
                    tickCountForHaptics = 35
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 同步快门检测栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "快门速度：1/${state.flashShutterDenom}s",
                    fontFamily = CineMonoFont,
                    fontSize = 11.sp,
                    color = if (isOverSync) CineAlertRed else CineColdWhite
                )
                Text(
                    text = if (isOverSync) "超速 (上限 1/${maxSyncDenom}s)" else "● 安全同步 (≤1/${maxSyncDenom}s)",
                    fontFamily = CineMonoFont,
                    fontSize = 11.sp,
                    color = if (isOverSync) CineAlertRed else CineSafeGreen
                )
            }
            Spacer(modifier = Modifier.height(5.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                shutterDenoms.forEach { denom ->
                    val over = denom > maxSyncDenom
                    HapticSelectChip(
                        label = "1/${denom}s",
                        selected = state.flashShutterDenom == denom,
                        alert = over,
                        onClick = { viewModel.setFlashShutterDenom(denom) }
                    )
                }
            }
        }

        // ================= 2000K–10000K 色温标尺与 CTO/CTB 滤色片参考 =================
        IndustrialCard(
            title = "2000K – 10000K 色温标尺与 CTO/CTB 滤色片换算",
            rightTag = "${state.colorTempKelvin}K (${(1_000_000f / state.colorTempKelvin).roundToInt()} Mired)"
        ) {
            val kelvinPresets = listOf(
                2000 to "烛光 2000K",
                3200 to "钨丝灯 3200K",
                4300 to "暖白荧光 4300K",
                5500 to "标准闪光/日光 5500K",
                6500 to "阴天散射 6500K",
                8500 to "蓝天阴影 8500K"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                kelvinPresets.forEach { (k, label) ->
                    HapticSelectChip(
                        label = label,
                        selected = kotlin.math.abs(state.colorTempKelvin - k) <= 100,
                        onClick = { viewModel.setColorTempKelvin(k) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 连续渐变色温光谱标尺
            KelvinGradientScale(kelvin = state.colorTempKelvin)

            HapticSlider(
                value = state.colorTempKelvin.toFloat(),
                onValueChange = { raw ->
                    val snapped = ((raw / 100f).roundToInt() * 100).coerceIn(2000, 10000)
                    viewModel.setColorTempKelvin(snapped)
                },
                valueRange = 2000f..10000f,
                tickCountForHaptics = 40
            )

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "以当前光源 ${state.colorTempKelvin}K 加装雷登 CTO(降色温变暖) / CTB(升色温变冷) 后输出色温：",
                fontFamily = CineMonoFont,
                fontSize = 10.sp,
                color = CineTextSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))

            val baseMired = 1_000_000.0 / state.colorTempKelvin.toDouble()
            val gels = listOf(
                GelFilterSpec("Full CTO (+131M)", 131, Color(0xFFFF7A2F)),
                GelFilterSpec("1/2 CTO (+68M)", 68, Color(0xFFFF9E5E)),
                GelFilterSpec("1/4 CTO (+36M)", 36, Color(0xFFFFBE8F)),
                GelFilterSpec("1/4 CTB (-36M)", -36, Color(0xFFA6D1FF)),
                GelFilterSpec("1/2 CTB (-68M)", -68, Color(0xFF70B5FF)),
                GelFilterSpec("Full CTB (-131M)", -131, Color(0xFF3D94FF))
            )

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                gels.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        pair.forEach { gel ->
                            val newMired = baseMired + gel.miredShift
                            val resultText = if (newMired <= 40.0) {
                                ">25000K 极冷蓝"
                            } else {
                                "${(1_000_000.0 / newMired).roundToInt()} K"
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(CineSurfaceElevated, RoundedCornerShape(4.dp))
                                    .border(1.dp, CineBorderGray, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = gel.name,
                                    fontFamily = CineMonoFont,
                                    fontSize = 10.sp,
                                    color = gel.tint
                                )
                                Text(
                                    text = resultText,
                                    fontFamily = CineMonoFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = CineColdWhite
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KelvinGradientScale(kelvin: Int) {
    val norm = ((kelvin - 2000f) / 8000f).coerceIn(0f, 1f)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .border(1.dp, CineBorderGray, RoundedCornerShape(4.dp))
    ) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFFFF6D00), // 2000K 烛光深橙
                    Color(0xFFFFAB40), // 3200K 钨丝暖黄
                    Color(0xFFFFF8E7), // 5500K 标准日光白
                    Color(0xFFD6EAFF), // 7500K 阴天冷白
                    Color(0xFF6EA8FF)  // 10000K 晴空蓝
                )
            )
        )
        val px = norm * size.width
        drawLine(Color.Black, Offset(px, 0f), Offset(px, size.height), strokeWidth = 4.dp.toPx())
        drawLine(CineSignalOrange, Offset(px, 0f), Offset(px, size.height), strokeWidth = 2.dp.toPx())
    }
}
