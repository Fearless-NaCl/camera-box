package com.cinetoolkit.pro.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cinetoolkit.pro.data.PersistedAppState
import com.cinetoolkit.pro.data.trimFloat
import com.cinetoolkit.pro.ui.theme.CineBgBlack
import com.cinetoolkit.pro.ui.theme.CineBorderGray
import com.cinetoolkit.pro.ui.theme.CineCardDark
import com.cinetoolkit.pro.ui.theme.CineColdWhite
import com.cinetoolkit.pro.ui.theme.CineMonoFont
import com.cinetoolkit.pro.ui.theme.CineOrangeDim
import com.cinetoolkit.pro.ui.theme.CineSignalOrange
import com.cinetoolkit.pro.ui.theme.CineSurfaceElevated
import com.cinetoolkit.pro.ui.theme.CineTextSecondary
import com.cinetoolkit.pro.util.HapticsAndAudio

/**
 * 20:9 横屏专属单行紧凑顶部设备胶囊栏
 */
@Composable
fun EquipmentCapsuleBar(
    state: PersistedAppState,
    onSelectBody: (String) -> Unit,
    onSelectLens: (String) -> Unit,
    onSelectFlash: (String) -> Unit,
    onSelectCard: (String) -> Unit,
    onOpenManager: () -> Unit
) {
    val view = LocalView.current
    val phone = state.activePhone
    val body = state.activeBody
    val lens = state.activeLens
    val flash = state.activeFlash
    val card = state.activeCard

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CineCardDark)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 品牌铭牌
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(CineSignalOrange, RoundedCornerShape(2.dp))
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "氯化钠工具箱",
                fontFamily = CineMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = CineColdWhite
            )
        }

        // 中部横向可滚动器材切换胶囊
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CapsuleActionPill(
                tag = "REF",
                title = "${phone.name} (${trimFloat(phone.calibratedEqFocalMm)}mm)",
                onClick = onOpenManager
            )

            CapsuleDropdownPill(
                tag = "BODY",
                title = body.name,
                options = state.bodies.map { it.id to "${it.name} (${it.sensorSpecLabel})" },
                selectedId = body.id,
                onSelect = onSelectBody,
                onManage = onOpenManager
            )

            CapsuleDropdownPill(
                tag = "LENS",
                title = lens.name,
                options = state.lenses.map {
                    it.id to "${it.name} (最近${trimFloat(it.minFocusDistanceM)}m)"
                },
                selectedId = lens.id,
                onSelect = onSelectLens,
                onManage = onOpenManager
            )

            CapsuleDropdownPill(
                tag = "FLASH",
                title = "${flash.name} GN${trimFloat(flash.guideNumber)}",
                options = state.flashes.map {
                    it.id to "${it.name} (GN${trimFloat(it.guideNumber)} · 1/${it.maxSyncDenom}s)"
                },
                selectedId = flash.id,
                onSelect = onSelectFlash,
                onManage = onOpenManager
            )

            CapsuleDropdownPill(
                tag = "CARD",
                title = card.name,
                options = state.cards.map { it.id to it.name },
                selectedId = card.id,
                onSelect = onSelectCard,
                onManage = onOpenManager
            )
        }

        // 右侧设备库管理按钮
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(CineOrangeDim)
                .border(1.dp, CineSignalOrange, RoundedCornerShape(4.dp))
                .clickable {
                    HapticsAndAudio.click(view)
                    onOpenManager()
                }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = "设备库",
                tint = CineSignalOrange,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "设备库",
                fontFamily = CineMonoFont,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = CineSignalOrange
            )
        }
    }
}

@Composable
private fun CapsuleActionPill(
    tag: String,
    title: String,
    onClick: () -> Unit
) {
    val view = LocalView.current
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(CineSurfaceElevated)
            .border(1.dp, CineBorderGray, shape)
            .clickable {
                HapticsAndAudio.click(view)
                onClick()
            }
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = tag,
            fontFamily = CineMonoFont,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = CineSignalOrange
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            fontFamily = CineMonoFont,
            fontSize = 11.sp,
            color = CineColdWhite
        )
    }
}

@Composable
private fun CapsuleDropdownPill(
    tag: String,
    title: String,
    options: List<Pair<String, String>>,
    selectedId: String,
    onSelect: (String) -> Unit,
    onManage: () -> Unit
) {
    val view = LocalView.current
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(4.dp)

    Box {
        Row(
            modifier = Modifier
                .clip(shape)
                .background(CineSurfaceElevated)
                .border(1.dp, CineBorderGray, shape)
                .clickable {
                    HapticsAndAudio.click(view)
                    expanded = true
                }
                .padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tag,
                fontFamily = CineMonoFont,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = CineSignalOrange
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = title,
                fontFamily = CineMonoFont,
                fontSize = 11.sp,
                color = CineColdWhite
            )
            Spacer(modifier = Modifier.width(2.dp))
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = CineTextSecondary,
                modifier = Modifier.size(13.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .background(CineBgBlack)
                .border(1.dp, CineBorderGray)
        ) {
            options.forEach { (id, label) ->
                val isSelected = id == selectedId
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (isSelected) "● $label" else label,
                            fontFamily = CineMonoFont,
                            fontSize = 12.sp,
                            color = if (isSelected) CineSignalOrange else CineColdWhite
                        )
                    },
                    onClick = {
                        HapticsAndAudio.click(view)
                        onSelect(id)
                        expanded = false
                    }
                )
            }
            DropdownMenuItem(
                text = {
                    Text(
                        text = "+ 新增 / 编辑器材档案...",
                        fontFamily = CineMonoFont,
                        fontSize = 11.sp,
                        color = CineSignalOrange
                    )
                },
                onClick = {
                    HapticsAndAudio.click(view)
                    expanded = false
                    onManage()
                }
            )
        }
    }
}
