package com.cinetoolkit.pro.ui.screens

import android.content.pm.ActivityInfo
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.cinetoolkit.pro.data.PersistedAppState
import com.cinetoolkit.pro.data.trimFloat
import com.cinetoolkit.pro.ui.MainViewModel
import com.cinetoolkit.pro.ui.components.HapticIndustrialButton
import com.cinetoolkit.pro.ui.components.HapticSelectChip
import com.cinetoolkit.pro.ui.components.IndustrialTextField
import com.cinetoolkit.pro.ui.components.KeepScreenOnEffect
import com.cinetoolkit.pro.ui.components.findActivity
import com.cinetoolkit.pro.ui.theme.CineAlertRed
import com.cinetoolkit.pro.ui.theme.CineBgBlack
import com.cinetoolkit.pro.ui.theme.CineBorderGray
import com.cinetoolkit.pro.ui.theme.CineCardDark
import com.cinetoolkit.pro.ui.theme.CineColdWhite
import com.cinetoolkit.pro.ui.theme.CineMonoFont
import com.cinetoolkit.pro.ui.theme.CineSignalOrange
import com.cinetoolkit.pro.ui.theme.CineSurfaceElevated
import com.cinetoolkit.pro.ui.theme.CineTextSecondary
import com.cinetoolkit.pro.util.HapticsAndAudio
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun ElectronicSlateScreen(
    state: PersistedAppState,
    viewModel: MainViewModel
) {
    // 场记板保持常亮并根据配置自动切换横屏 Slate 模式
    KeepScreenOnEffect(enabled = true)

    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    DisposableEffect(state.slateAutoLandscape) {
        val activity = context.findActivity()
        if (state.slateAutoLandscape) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    val body = state.activeBody
    val lens = state.activeLens
    val fps = state.slateFps.coerceAtLeast(1)

    // 高精度跳动时间码 HH:MM:SS:FF
    var timecode by remember { mutableStateOf("00:00:00:00") }
    LaunchedEffect(fps) {
        while (true) {
            val cal = Calendar.getInstance()
            val hh = cal.get(Calendar.HOUR_OF_DAY)
            val mm = cal.get(Calendar.MINUTE)
            val ss = cal.get(Calendar.SECOND)
            val ms = cal.get(Calendar.MILLISECOND)
            val ff = ((ms * fps) / 1000).coerceIn(0, fps - 1)
            timecode = String.format(Locale.US, "%02d:%02d:%02d:%02d", hh, mm, ss, ff)
            delay(25L)
        }
    }

    // 拍板闭合动画与同步闪帧
    var stickClosed by remember { mutableStateOf(false) }
    var syncWhiteFlash by remember { mutableStateOf(false) }
    var isClappingLock by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }

    val clapperAngle by animateFloatAsState(
        targetValue = if (stickClosed) 0f else 15.5f,
        animationSpec = if (stickClosed) {
            tween(durationMillis = 42)
        } else {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        },
        label = "ClapperStickAngle"
    )

    fun triggerSlateClap() {
        if (isClappingLock) return
        isClappingLock = true
        val snappedTc = timecode
        scope.launch {
            stickClosed = true
            delay(40L)
            // 拍板撞击瞬间：原生木质清脆打板声 + 机械确认震动 + 1帧同步闪白 + Take 自动 +1
            HapticsAndAudio.playSlateClapSound()
            HapticsAndAudio.confirm(view)
            syncWhiteFlash = true
            viewModel.recordClapAndIncrementTake(snappedTc)
            delay(95L)
            syncWhiteFlash = false
            delay(130L)
            stickClosed = false
            delay(200L)
            isClappingLock = false
        }
    }

    val dateStr = remember {
        SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (syncWhiteFlash) Color.White else CineBgBlack)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(6.dp))
                .background(CineCardDark)
                .border(
                    width = if (syncWhiteFlash) 3.dp else 1.dp,
                    color = if (syncWhiteFlash) CineSignalOrange else CineBorderGray,
                    shape = RoundedCornerShape(6.dp)
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    triggerSlateClap()
                }
        ) {
            // 1. 黑白斜纹动态拍板木条 (上下双层咬合结构)
            ClapperZebraHeader(
                openAngleDegrees = clapperAngle,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            )

            // 2. 场记核心仪表主体
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // 顶部项目名与功能操作栏（点击编辑不触发打板）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "PROD // ${state.slateProjectName}",
                            fontFamily = CineMonoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = CineColdWhite
                        )
                        Text(
                            text = "$dateStr  ·  ${state.slateEnvTag}  ·  点击面板任意处打板 (Take 自动 +1)",
                            fontFamily = CineMonoFont,
                            fontSize = 10.sp,
                            color = CineTextSecondary
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HapticSelectChip(
                            label = if (state.slateAutoLandscape) "横屏锁定" else "自由方向",
                            selected = state.slateAutoLandscape,
                            onClick = {
                                viewModel.updateSlateMeta(autoLandscape = !state.slateAutoLandscape)
                            }
                        )
                        HapticSelectChip(
                            label = "打板记录",
                            selected = false,
                            onClick = { showHistoryDialog = true }
                        )
                        HapticSelectChip(
                            label = "编辑场次",
                            selected = true,
                            onClick = { showEditDialog = true }
                        )
                    }
                }

                // 中部高精度跳动时间码 + SCENE / SHOT / TAKE 大号电子读数
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 时间码主屏
                    Column(
                        modifier = Modifier
                            .weight(1.45f)
                            .background(CineBgBlack, RoundedCornerShape(5.dp))
                            .border(1.dp, CineSignalOrange, RoundedCornerShape(5.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "TIMECODE // ${state.slateFps} FPS",
                                fontFamily = CineMonoFont,
                                fontSize = 10.sp,
                                color = CineSignalOrange
                            )
                            Text(
                                text = "● TC RUN",
                                fontFamily = CineMonoFont,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = CineAlertRed
                            )
                        }
                        Text(
                            text = timecode,
                            fontFamily = CineMonoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            color = CineAlertRed
                        )
                    }

                    SlateCodeBox(
                        label = "SCENE 场",
                        value = state.slateScene,
                        modifier = Modifier.weight(0.65f)
                    )
                    SlateCodeBox(
                        label = "SHOT 镜",
                        value = state.slateShot,
                        modifier = Modifier.weight(0.65f)
                    )
                    SlateCodeBox(
                        label = "TAKE 次",
                        value = String.format(Locale.US, "%02d", state.slateTake),
                        highlight = true,
                        modifier = Modifier.weight(0.65f)
                    )
                }

                // 底部自动联动填入的当前机身与镜头规格栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CineSurfaceElevated, RoundedCornerShape(4.dp))
                        .border(1.dp, CineBorderGray, RoundedCornerShape(4.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CAM: ${body.name} (${body.sensorSpecLabel})",
                        fontFamily = CineMonoFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = CineColdWhite
                    )
                    Text(
                        text = "LENS: ${lens.name} (${trimFloat(lens.focalLengthMm)}mm)",
                        fontFamily = CineMonoFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = CineSignalOrange
                    )
                    Text(
                        text = "GATE: ${state.vfTargetFormat.shortTag}",
                        fontFamily = CineMonoFont,
                        fontSize = 11.sp,
                        color = CineTextSecondary
                    )
                }
            }
        }
    }

    if (showEditDialog) {
        SlateEditDialog(
            state = state,
            onDismiss = { showEditDialog = false },
            onSave = { proj, sc, sh, tk, fpsVal, env ->
                viewModel.updateSlateMeta(
                    project = proj,
                    scene = sc,
                    shot = sh,
                    take = tk,
                    fps = fpsVal,
                    envTag = env
                )
                showEditDialog = false
            }
        )
    }

    if (showHistoryDialog) {
        SlateHistoryDialog(
            state = state,
            onDismiss = { showHistoryDialog = false }
        )
    }
}

@Composable
private fun SlateCodeBox(
    label: String,
    value: String,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(CineSurfaceElevated, RoundedCornerShape(5.dp))
            .border(1.dp, if (highlight) CineSignalOrange else CineBorderGray, RoundedCornerShape(5.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            fontFamily = CineMonoFont,
            fontSize = 10.sp,
            color = CineTextSecondary
        )
        Text(
            text = value,
            fontFamily = CineMonoFont,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = if (highlight) CineSignalOrange else CineColdWhite,
            maxLines = 1
        )
    }
}

@Composable
private fun ClapperZebraHeader(
    openAngleDegrees: Float,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier.background(CineBgBlack)
    ) {
        val w = size.width
        val h = size.height
        val halfH = h * 0.50f
        val stripeWidth = 36.dp.toPx()

        // 下半根固定斜纹木条
        clipRect(0f, halfH, w, h) {
            drawRect(Color(0xFF141418))
            var x = -h
            var idx = 0
            while (x < w + h) {
                if (idx % 2 == 0) {
                    val path = Path().apply {
                        moveTo(x, h)
                        lineTo(x + stripeWidth, h)
                        lineTo(x + stripeWidth + halfH, halfH)
                        lineTo(x + halfH, halfH)
                        close()
                    }
                    drawPath(path, CineColdWhite)
                }
                x += stripeWidth
                idx++
            }
        }

        // 上半根可旋转闭合拍板木条（绕左下铰链旋转）
        rotate(degrees = -openAngleDegrees, pivot = Offset(0f, halfH)) {
            clipRect(0f, 0f, w, halfH) {
                drawRect(Color(0xFF141418))
                var x = -h
                var idx = 0
                while (x < w + h) {
                    if (idx % 2 == 0) {
                        val path = Path().apply {
                            moveTo(x, 0f)
                            lineTo(x + stripeWidth, 0f)
                            lineTo(x + stripeWidth + halfH, halfH)
                            lineTo(x + halfH, halfH)
                            close()
                        }
                        drawPath(path, if (idx == 0) CineSignalOrange else CineColdWhite)
                    }
                    x += stripeWidth
                    idx++
                }
            }
        }

        // 左下工业铰链铆钉
        drawCircle(CineSignalOrange, radius = 5.dp.toPx(), center = Offset(14.dp.toPx(), halfH))
    }
}

@Composable
private fun SlateEditDialog(
    state: PersistedAppState,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Int, Int, String) -> Unit
) {
    var project by remember { mutableStateOf(state.slateProjectName) }
    var scene by remember { mutableStateOf(state.slateScene) }
    var shot by remember { mutableStateOf(state.slateShot) }
    var takeStr by remember { mutableStateOf(state.slateTake.toString()) }
    var fps by remember { mutableStateOf(state.slateFps) }
    var env by remember { mutableStateOf(state.slateEnvTag) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = CineBgBlack,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, CineSignalOrange, RoundedCornerShape(6.dp))
        ) {
            Column(
                modifier = Modifier
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "编辑电子场记板元数据",
                    fontFamily = CineMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = CineSignalOrange
                )

                IndustrialTextField(project, { project = it }, "项目名称 (PROJECT)")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IndustrialTextField(scene, { scene = it }, "场号 (SCENE)", false, Modifier.weight(1f))
                    IndustrialTextField(shot, { shot = it }, "镜号 (SHOT)", false, Modifier.weight(1f))
                    IndustrialTextField(takeStr, { takeStr = it }, "次数 (TAKE)", true, Modifier.weight(1f))
                }

                Text("时间码帧率 (FPS)", fontFamily = CineMonoFont, fontSize = 11.sp, color = CineTextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(24, 25, 30, 50, 60).forEach { f ->
                        HapticSelectChip(
                            label = "${f}p",
                            selected = fps == f,
                            onClick = { fps = f }
                        )
                    }
                }

                Text("场景环境标识", fontFamily = CineMonoFont, fontSize = 11.sp, color = CineTextSecondary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("INT · DAY", "INT · NIGHT", "EXT · DAY", "EXT · NIGHT").forEach { tag ->
                        HapticSelectChip(
                            label = tag,
                            selected = env == tag,
                            onClick = { env = tag }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HapticIndustrialButton("取消", onDismiss, Modifier.weight(1f))
                    HapticIndustrialButton(
                        text = "重置 Take=1",
                        onClick = { takeStr = "1" },
                        modifier = Modifier.weight(1f)
                    )
                    HapticIndustrialButton(
                        text = "保存",
                        primary = true,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onSave(
                                project.ifBlank { "UNTITLED" },
                                scene.ifBlank { "1A" },
                                shot.ifBlank { "01" },
                                takeStr.toIntOrNull()?.coerceIn(1, 999) ?: 1,
                                fps,
                                env
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SlateHistoryDialog(
    state: PersistedAppState,
    onDismiss: () -> Unit
) {
    val logs = state.historySnapshots.filter { it.moduleTag == "SLATE" }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = CineBgBlack,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, CineBorderGray, RoundedCornerShape(6.dp))
        ) {
            Column(
                modifier = Modifier
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "近期打板历史记录 (${logs.size})",
                    fontFamily = CineMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = CineSignalOrange
                )
                if (logs.isEmpty()) {
                    Text("暂无打板记录，点击场记板即可自动打板计数。", fontSize = 12.sp, color = CineTextSecondary)
                } else {
                    logs.take(15).forEach { item ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(CineSurfaceElevated, RoundedCornerShape(4.dp))
                                .border(1.dp, CineBorderGray, RoundedCornerShape(4.dp))
                                .padding(8.dp)
                        ) {
                            Text(item.title, fontFamily = CineMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CineColdWhite)
                            Text("${item.detail}  [${item.timestamp}]", fontFamily = CineMonoFont, fontSize = 10.sp, color = CineTextSecondary)
                        }
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                HapticIndustrialButton("关闭", onDismiss, Modifier.fillMaxWidth(), primary = true)
            }
        }
    }
}
