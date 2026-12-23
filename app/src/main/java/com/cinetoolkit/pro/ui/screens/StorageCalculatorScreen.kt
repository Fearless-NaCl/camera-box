package com.cinetoolkit.pro.ui.screens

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cinetoolkit.pro.data.PersistedAppState
import com.cinetoolkit.pro.data.trimFloat
import com.cinetoolkit.pro.ui.MainViewModel
import com.cinetoolkit.pro.ui.components.HapticSelectChip
import com.cinetoolkit.pro.ui.components.HapticSlider
import com.cinetoolkit.pro.ui.components.IndustrialCard
import com.cinetoolkit.pro.ui.components.MetricReadoutBox
import com.cinetoolkit.pro.ui.theme.CineBorderGray
import com.cinetoolkit.pro.ui.theme.CineColdWhite
import com.cinetoolkit.pro.ui.theme.CineMonoFont
import com.cinetoolkit.pro.ui.theme.CineSignalOrange
import com.cinetoolkit.pro.ui.theme.CineSurfaceElevated
import com.cinetoolkit.pro.ui.theme.CineTextSecondary
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun StorageCalculatorScreen(
    state: PersistedAppState,
    viewModel: MainViewModel
) {
    val body = state.activeBody
    val card = state.activeCard

    // 文件系统实际可用容量系数 (1000^3 / 1024^3 ≈ 0.9313，扣除格式化引导开销约 0.925)
    val usableRatio = if (state.storageRealFormatFactor) 0.925 else 1.0
    val totalUsableGb = card.capacityGb.toDouble() * usableRatio
    val remainingFraction = (1.0 - state.storageUsedPercent.toDouble() / 100.0).coerceIn(0.0, 1.0)
    val remainingGb = totalUsableGb * remainingFraction
    val remainingMb = remainingGb * 1024.0

    val effectiveRawMb = (state.storageOverrideRawMb ?: body.rawSizeMb).coerceAtLeast(1f).toDouble()
    val effectiveBitrateMbps = (state.storageOverrideBitrateMbps ?: body.videoBitrateMbps).coerceAtLeast(1f).toDouble()

    // 1. 剩余可拍张数
    val remainingPhotos = (remainingMb / effectiveRawMb).toLong().coerceAtLeast(0L)
    val numberFmt = NumberFormat.getIntegerInstance(Locale.US)

    // 2. 剩余可录视频总秒数: (Remaining_MB * 8 bits/byte) / Bitrate_Mbps
    // 注意 1 MB ≈ 1.048576 × 10^6 Bytes，按工业保守下限 8.0 * remainingMb / Mbps 计算更安全不虚标
    val remainingVideoSeconds = ((remainingMb * 8.0) / effectiveBitrateMbps).toLong().coerceAtLeast(0L)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ================= 核心容量解算大屏 =================
        IndustrialCard(
            title = "存储卡剩余张数与录制时长",
            rightTag = "${card.name} + ${body.name}",
            accentBorder = true
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricReadoutBox(
                    label = "剩余可拍静态照片 (${trimFloat(effectiveRawMb.toFloat())}MB/张)",
                    value = numberFmt.format(remainingPhotos),
                    unit = "张",
                    highlight = true,
                    modifier = Modifier.weight(1f)
                )
                MetricReadoutBox(
                    label = "剩余可录视频 (${trimFloat(effectiveBitrateMbps.toFloat())}Mbps)",
                    value = formatRecordSeconds(remainingVideoSeconds),
                    highlight = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricReadoutBox(
                    label = "存储卡剩余可用空间",
                    value = String.format(Locale.US, "%.1f", remainingGb),
                    unit = "GB",
                    modifier = Modifier.weight(1f)
                )
                MetricReadoutBox(
                    label = "当前视频每秒消耗",
                    value = String.format(Locale.US, "%.1f", effectiveBitrateMbps / 8.0),
                    unit = "MB/s",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // ================= 卡空间占用模拟与格式化开销开关 =================
        IndustrialCard(title = "卡空间状态与规格快速切换") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.cards.forEach { item ->
                    HapticSelectChip(
                        label = item.name,
                        selected = item.id == card.id,
                        onClick = { viewModel.selectCard(item.id) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "卡内已用空间：${state.storageUsedPercent.roundToInt()}%",
                    fontFamily = CineMonoFont,
                    fontSize = 11.sp,
                    color = CineColdWhite
                )
                HapticSelectChip(
                    label = if (state.storageRealFormatFactor) "已扣除文件系统开销 (92.5%)" else "按标称十进制容量计算",
                    selected = state.storageRealFormatFactor,
                    onClick = { viewModel.setStorageRealFormatFactor(!state.storageRealFormatFactor) }
                )
            }

            HapticSlider(
                value = state.storageUsedPercent,
                onValueChange = { viewModel.setStorageUsedPercent(it.roundToInt().toFloat()) },
                valueRange = 0f..95f,
                tickCountForHaptics = 19
            )

            Spacer(modifier = Modifier.height(6.dp))
            Text("照片/视频规格档位（默认自动联动当前机身）", fontFamily = CineMonoFont, fontSize = 11.sp, color = CineTextSecondary)
            Spacer(modifier = Modifier.height(5.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val isAuto = state.storageOverrideRawMb == null && state.storageOverrideBitrateMbps == null
                HapticSelectChip(
                    label = "跟随 ${body.name} (${trimFloat(body.rawSizeMb)}MB / ${trimFloat(body.videoBitrateMbps)}Mbps)",
                    selected = isAuto,
                    onClick = { viewModel.setStorageOverrides(null, null) }
                )
                HapticSelectChip(
                    label = "RAW+Fine JPG (42MB)",
                    selected = state.storageOverrideRawMb == 42f,
                    onClick = { viewModel.setStorageOverrides(42f, state.storageOverrideBitrateMbps) }
                )
                HapticSelectChip(
                    label = "1080p 60p (56Mbps)",
                    selected = state.storageOverrideBitrateMbps == 56f,
                    onClick = { viewModel.setStorageOverrides(state.storageOverrideRawMb, 56f) }
                )
                HapticSelectChip(
                    label = "4K UHD (144Mbps)",
                    selected = state.storageOverrideBitrateMbps == 144f,
                    onClick = { viewModel.setStorageOverrides(state.storageOverrideRawMb, 144f) }
                )
                HapticSelectChip(
                    label = "4K 10-bit All-I (400Mbps)",
                    selected = state.storageOverrideBitrateMbps == 400f,
                    onClick = { viewModel.setStorageOverrides(state.storageOverrideRawMb, 400f) }
                )
                HapticSelectChip(
                    label = "N-RAW / ProRes (800Mbps)",
                    selected = state.storageOverrideBitrateMbps == 800f,
                    onClick = { viewModel.setStorageOverrides(state.storageOverrideRawMb, 800f) }
                )
            }
        }

        // ================= 多码流同卡对比速查矩阵 =================
        IndustrialCard(
            title = "当前剩余空间 (${String.format(Locale.US, "%.1f GB", remainingGb)}) 多规格速查表"
        ) {
            val benchmarks = listOf(
                "24MP 无损压缩 RAW (30 MB/张)" to "${numberFmt.format((remainingMb / 30.0).toLong())} 张",
                "24MP RAW + Fine JPEG (42 MB/张)" to "${numberFmt.format((remainingMb / 42.0).toLong())} 张",
                "FHD 1080p H.264 (28 Mbps)" to formatRecordSeconds(((remainingMb * 8.0) / 28.0).toLong()),
                "4K 30p 标准码流 (144 Mbps · Nikon Z6)" to formatRecordSeconds(((remainingMb * 8.0) / 144.0).toLong()),
                "4K 60p 高码流 (340 Mbps)" to formatRecordSeconds(((remainingMb * 8.0) / 340.0).toLong()),
                "电影级 ProRes 422 HQ / RAW (880 Mbps)" to formatRecordSeconds(((remainingMb * 8.0) / 880.0).toLong())
            )

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                benchmarks.forEach { (spec, out) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CineSurfaceElevated, RoundedCornerShape(4.dp))
                            .border(1.dp, CineBorderGray, RoundedCornerShape(4.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(spec, fontFamily = CineMonoFont, fontSize = 11.sp, color = CineTextSecondary)
                        Text(out, fontFamily = CineMonoFont, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CineSignalOrange)
                    }
                }
            }
        }
    }
}

private fun formatRecordSeconds(totalSec: Long): String {
    if (totalSec <= 0L) return "00m 00s"
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%dh %02dm", hours, mins)
    } else {
        String.format(Locale.US, "%02dm %02ds", mins, secs)
    }
}
