package com.cinetoolkit.pro.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cinetoolkit.pro.ui.theme.CineBorderGray
import com.cinetoolkit.pro.ui.theme.CineCardDark
import com.cinetoolkit.pro.ui.theme.CineColdWhite
import com.cinetoolkit.pro.ui.theme.CineMonoFont
import com.cinetoolkit.pro.ui.theme.CineOrangeDim
import com.cinetoolkit.pro.ui.theme.CineSignalOrange
import com.cinetoolkit.pro.ui.theme.CineSurfaceElevated
import com.cinetoolkit.pro.ui.theme.CineTextMuted
import com.cinetoolkit.pro.ui.theme.CineTextSecondary
import com.cinetoolkit.pro.util.HapticsAndAudio
import kotlin.math.roundToInt

fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * 屏幕常亮控制（取景器默认开启，B门倒计时或电子场记板工作时同步使用）
 */
@Composable
fun KeepScreenOnEffect(enabled: Boolean = true) {
    val context = LocalContext.current
    DisposableEffect(enabled, context) {
        val window = context.findActivity()?.window
        if (enabled) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (enabled) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
}

/**
 * 1.dp 细线小圆角硬核工业卡片
 */
@Composable
fun IndustrialCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    rightTag: String? = null,
    accentBorder: Boolean = false,
    borderColorOverride: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(6.dp)
    val borderColor = borderColorOverride ?: if (accentBorder) CineSignalOrange else CineBorderGray

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = CineCardDark,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            if (title != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(13.dp)
                                .background(CineSignalOrange, RoundedCornerShape(1.dp))
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = title,
                            color = CineColdWhite,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (rightTag != null) {
                        Text(
                            text = rightTag,
                            fontFamily = CineMonoFont,
                            color = CineSignalOrange,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
            content()
        }
    }
}

/**
 * 带原生机械微震动反馈的工业档位胶囊按钮
 */
@Composable
fun HapticSelectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    alert: Boolean = false
) {
    val view = LocalView.current
    val shape = RoundedCornerShape(4.dp)
    val border = when {
        alert -> Color(0xFFFF2A3C)
        selected -> CineSignalOrange
        else -> CineBorderGray
    }
    val bg = when {
        alert && selected -> Color(0x33FF2A3C)
        selected -> CineOrangeDim
        else -> CineSurfaceElevated
    }
    val textColor = when {
        alert -> Color(0xFFFF6B78)
        selected -> CineSignalOrange
        else -> CineColdWhite
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable {
                HapticsAndAudio.click(view)
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = CineMonoFont,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = textColor,
            maxLines = 1
        )
    }
}

/**
 * 带震动反馈的工业执行按钮
 */
@Composable
fun HapticIndustrialButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true
) {
    val view = LocalView.current
    OutlinedButton(
        onClick = {
            if (primary) HapticsAndAudio.confirm(view) else HapticsAndAudio.click(view)
            onClick()
        },
        enabled = enabled,
        modifier = modifier.height(38.dp),
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(
            1.dp,
            if (!enabled) CineBorderGray else if (primary) CineSignalOrange else CineBorderGray
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (primary) CineSignalOrange else CineSurfaceElevated,
            contentColor = if (primary) Color(0xFF0B0B0D) else CineColdWhite,
            disabledContainerColor = CineCardDark,
            disabledContentColor = CineTextMuted
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            fontFamily = CineMonoFont,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }
}

/**
 * 带步进机械刻度震动的工业滑块
 */
@Composable
fun HapticSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    tickCountForHaptics: Int = 30,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    var lastTickBucket by remember {
        mutableIntStateOf(((value - valueRange.start) / span * tickCountForHaptics).roundToInt())
    }

    Slider(
        value = value.coerceIn(valueRange.start, valueRange.endInclusive),
        onValueChange = { newVal ->
            val bucket = ((newVal - valueRange.start) / span * tickCountForHaptics).roundToInt()
            if (bucket != lastTickBucket) {
                lastTickBucket = bucket
                HapticsAndAudio.tick(view)
            }
            onValueChange(newVal)
        },
        valueRange = valueRange,
        modifier = modifier,
        colors = SliderDefaults.colors(
            thumbColor = CineSignalOrange,
            activeTrackColor = CineSignalOrange,
            inactiveTrackColor = CineBorderGray
        )
    )
}

/**
 * 冷白等宽数字仪表读数格
 */
@Composable
fun MetricReadoutBox(
    label: String,
    value: String,
    unit: String = "",
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier = modifier
            .background(CineSurfaceElevated, shape)
            .border(1.dp, if (highlight) CineSignalOrange else CineBorderGray, shape)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            fontFamily = CineMonoFont,
            fontSize = 10.sp,
            color = CineTextSecondary
        )
        Spacer(modifier = Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                fontFamily = CineMonoFont,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = if (highlight) CineSignalOrange else CineColdWhite
            )
            if (unit.isNotEmpty()) {
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = unit,
                    fontFamily = CineMonoFont,
                    fontSize = 11.sp,
                    color = CineTextSecondary,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
        }
    }
}
