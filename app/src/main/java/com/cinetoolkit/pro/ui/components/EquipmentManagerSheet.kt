package com.cinetoolkit.pro.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cinetoolkit.pro.data.CameraBody
import com.cinetoolkit.pro.data.FlashProfile
import com.cinetoolkit.pro.data.LensProfile
import com.cinetoolkit.pro.data.PersistedAppState
import com.cinetoolkit.pro.data.StorageCardProfile
import com.cinetoolkit.pro.data.formatSignedEv
import com.cinetoolkit.pro.data.trimFloat
import com.cinetoolkit.pro.ui.MainViewModel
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
import java.util.UUID
import kotlin.math.roundToInt

@Composable
fun EquipmentManagerDialog(
    state: PersistedAppState,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    val phone = state.activePhone
    var categoryTab by remember { mutableIntStateOf(0) } // 0=机身, 1=镜头, 2=闪光灯, 3=存储卡
    val categories = listOf("相机机身", "光学镜头", "闪光灯", "存储卡")

    // 编辑态缓存
    var editingBody by remember { mutableStateOf<CameraBody?>(null) }
    var editingLens by remember { mutableStateOf<LensProfile?>(null) }
    var editingFlash by remember { mutableStateOf<FlashProfile?>(null) }
    var editingCard by remember { mutableStateOf<StorageCardProfile?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f)
                .border(1.dp, CineSignalOrange, RoundedCornerShape(6.dp)),
            shape = RoundedCornerShape(6.dp),
            color = CineBgBlack
        ) {
            Column(
                modifier = Modifier
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // 标题栏
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "MY GEAR LIBRARY // 我的设备库",
                            fontFamily = CineMonoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = CineSignalOrange
                        )
                        Text(
                            text = "新增/编辑器材自动持久化至 DataStore 并全局联动",
                            fontSize = 11.sp,
                            color = CineTextSecondary
                        )
                    }
                    IconButton(onClick = {
                        HapticsAndAudio.click(view)
                        onDismiss()
                    }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "关闭",
                            tint = CineColdWhite
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 1. 当前取景手机精准焦距校准 (一加 Ace 3V 默认 26mm, 20-35mm 校准)
                IndustrialCard(
                    title = "当前取景手机基准校准",
                    rightTag = "${trimFloat(phone.calibratedEqFocalMm)}mm EQV",
                    accentBorder = true
                ) {
                    var phoneNameInput by remember(phone.id) { mutableStateOf(phone.name) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IndustrialTextField(
                            value = phoneNameInput,
                            onValueChange = {
                                phoneNameInput = it
                                viewModel.updatePhoneName(phone.id, it)
                            },
                            label = "取景手机型号",
                            modifier = Modifier.weight(1f)
                        )
                        HapticIndustrialButton(
                            text = "重置26mm",
                            onClick = { viewModel.updatePhoneCalibration(phone.id, 26.0f) }
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "主摄等效全画幅焦距校准 (20.0mm – 35.0mm)：当前 ${trimFloat(phone.calibratedEqFocalMm)}mm",
                        fontFamily = CineMonoFont,
                        fontSize = 11.sp,
                        color = CineTextSecondary
                    )
                    HapticSlider(
                        value = phone.calibratedEqFocalMm,
                        onValueChange = { raw ->
                            val snapped = (raw * 2f).roundToInt() / 2f
                            viewModel.updatePhoneCalibration(phone.id, snapped)
                        },
                        valueRange = 20f..35f,
                        tickCountForHaptics = 30
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 2. 四类器材分类切换
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEachIndexed { idx, label ->
                        HapticSelectChip(
                            label = label,
                            selected = categoryTab == idx,
                            onClick = {
                                categoryTab = idx
                                editingBody = null
                                editingLens = null
                                editingFlash = null
                                editingCard = null
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                when (categoryTab) {
                    0 -> BodyLibrarySection(
                        state = state,
                        editing = editingBody,
                        onStartAdd = {
                            editingBody = CameraBody(
                                id = "body_${UUID.randomUUID().toString().take(8)}",
                                name = "Custom Camera",
                                sensorWidthMm = 36.0f,
                                sensorHeightMm = 24.0f,
                                megapixels = 24.0f,
                                rawSizeMb = 30.0f,
                                videoBitrateMbps = 150.0f,
                                maxSyncDenom = 200
                            )
                        },
                        onStartEdit = { editingBody = it },
                        onSave = {
                            viewModel.upsertBody(it)
                            editingBody = null
                        },
                        onCancelEdit = { editingBody = null },
                        onSelect = { viewModel.selectBody(it) },
                        onDelete = { viewModel.deleteBody(it) }
                    )

                    1 -> LensLibrarySection(
                        state = state,
                        editing = editingLens,
                        onStartAdd = {
                            editingLens = LensProfile(
                                id = "lens_${UUID.randomUUID().toString().take(8)}",
                                name = "35mm f/1.4",
                                focalLengthMm = 35.0f,
                                maxAperture = 1.4f,
                                minFocusDistanceM = 0.30f
                            )
                        },
                        onStartEdit = { editingLens = it },
                        onSave = {
                            viewModel.upsertLens(it)
                            editingLens = null
                        },
                        onCancelEdit = { editingLens = null },
                        onSelect = { viewModel.selectLens(it) },
                        onDelete = { viewModel.deleteLens(it) }
                    )

                    2 -> FlashLibrarySection(
                        state = state,
                        editing = editingFlash,
                        onStartAdd = {
                            editingFlash = FlashProfile(
                                id = "flash_${UUID.randomUUID().toString().take(8)}",
                                name = "Custom Speedlite",
                                guideNumber = 60.0f,
                                maxSyncDenom = 200
                            )
                        },
                        onStartEdit = { editingFlash = it },
                        onSave = {
                            viewModel.upsertFlash(it)
                            editingFlash = null
                        },
                        onCancelEdit = { editingFlash = null },
                        onSelect = { viewModel.selectFlash(it) },
                        onDelete = { viewModel.deleteFlash(it) }
                    )

                    3 -> CardLibrarySection(
                        state = state,
                        editing = editingCard,
                        onStartAdd = {
                            editingCard = StorageCardProfile(
                                id = "card_${UUID.randomUUID().toString().take(8)}",
                                name = "128GB SDXC",
                                capacityGb = 128.0f,
                                cardType = "SDXC"
                            )
                        },
                        onStartEdit = { editingCard = it },
                        onSave = {
                            viewModel.upsertCard(it)
                            editingCard = null
                        },
                        onCancelEdit = { editingCard = null },
                        onSelect = { viewModel.selectCard(it) },
                        onDelete = { viewModel.deleteCard(it) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BodyLibrarySection(
    state: PersistedAppState,
    editing: CameraBody?,
    onStartAdd: () -> Unit,
    onStartEdit: (CameraBody) -> Unit,
    onSave: (CameraBody) -> Unit,
    onCancelEdit: () -> Unit,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HapticIndustrialButton(
            text = "+ 新增相机机身档案",
            onClick = onStartAdd,
            primary = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (editing != null) {
            var name by remember(editing.id) { mutableStateOf(editing.name) }
            var sw by remember(editing.id) { mutableStateOf(trimFloat(editing.sensorWidthMm)) }
            var sh by remember(editing.id) { mutableStateOf(trimFloat(editing.sensorHeightMm)) }
            var mp by remember(editing.id) { mutableStateOf(trimFloat(editing.megapixels)) }
            var rawMb by remember(editing.id) { mutableStateOf(trimFloat(editing.rawSizeMb)) }
            var bitrate by remember(editing.id) { mutableStateOf(trimFloat(editing.videoBitrateMbps)) }
            var sync by remember(editing.id) { mutableStateOf(editing.maxSyncDenom.toString()) }
            var evOffset by remember(editing.id) { mutableStateOf(trimFloat(editing.meteringOffsetEv)) }

            IndustrialCard(title = "编辑机身参数", accentBorder = true) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IndustrialTextField(name, { name = it }, "机身型号 (如 Nikon Z6)", false, Modifier.weight(1.6f))
                    IndustrialTextField(evOffset, { evOffset = it }, "测光校准(EV)", true, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IndustrialTextField(sw, { sw = it }, "传感器宽(mm)", true, Modifier.weight(1f))
                    IndustrialTextField(sh, { sh = it }, "传感器高(mm)", true, Modifier.weight(1f))
                    IndustrialTextField(mp, { mp = it }, "像素(MP)", true, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IndustrialTextField(rawMb, { rawMb = it }, "RAW体积(MB)", true, Modifier.weight(1f))
                    IndustrialTextField(bitrate, { bitrate = it }, "视频码率(Mbps)", true, Modifier.weight(1f))
                    IndustrialTextField(sync, { sync = it }, "同步分母(200)", true, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HapticIndustrialButton("取消", onCancelEdit, Modifier.weight(1f))
                    HapticIndustrialButton(
                        text = "保存并启用",
                        primary = true,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onSave(
                                editing.copy(
                                    name = name.ifBlank { "Custom Body" },
                                    sensorWidthMm = sw.toFloatOrNull()?.coerceIn(4f, 70f) ?: 36f,
                                    sensorHeightMm = sh.toFloatOrNull()?.coerceIn(3f, 55f) ?: 24f,
                                    megapixels = mp.toFloatOrNull()?.coerceIn(2f, 200f) ?: 24f,
                                    rawSizeMb = rawMb.toFloatOrNull()?.coerceIn(2f, 300f) ?: 30f,
                                    videoBitrateMbps = bitrate.toFloatOrNull()?.coerceIn(5f, 4000f) ?: 144f,
                                    maxSyncDenom = sync.toIntOrNull()?.coerceIn(30, 8000) ?: 200,
                                    meteringOffsetEv = evOffset.toFloatOrNull()?.coerceIn(-2.5f, 2.5f) ?: 0f
                                )
                            )
                        }
                    )
                }
            }
        }

        state.bodies.forEach { item ->
            GearListItemRow(
                title = item.name,
                subtitle = "${item.sensorSpecLabel} · 测光校准 ${formatSignedEv(item.meteringOffsetEv)} · RAW ${trimFloat(item.rawSizeMb)}MB · ${trimFloat(item.videoBitrateMbps)}Mbps · 同步 1/${item.maxSyncDenom}s",
                selected = item.id == state.selectedBodyId,
                canDelete = state.bodies.size > 1,
                onSelect = { onSelect(item.id) },
                onEdit = { onStartEdit(item) },
                onDelete = { onDelete(item.id) }
            )
        }
    }
}

@Composable
private fun LensLibrarySection(
    state: PersistedAppState,
    editing: LensProfile?,
    onStartAdd: () -> Unit,
    onStartEdit: (LensProfile) -> Unit,
    onSave: (LensProfile) -> Unit,
    onCancelEdit: () -> Unit,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HapticIndustrialButton(
            text = "+ 新增光学镜头档案",
            onClick = onStartAdd,
            primary = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (editing != null) {
            var name by remember(editing.id) { mutableStateOf(editing.name) }
            var focal by remember(editing.id) { mutableStateOf(trimFloat(editing.focalLengthMm)) }
            var maxAp by remember(editing.id) { mutableStateOf(trimFloat(editing.maxAperture)) }
            var minDist by remember(editing.id) { mutableStateOf(trimFloat(editing.minFocusDistanceM)) }

            IndustrialCard(title = "编辑镜头参数", accentBorder = true) {
                IndustrialTextField(name, { name = it }, "镜头名称 (如 50mm f/1.8D)")
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IndustrialTextField(focal, { focal = it }, "焦距(mm)", true, Modifier.weight(1f))
                    IndustrialTextField(maxAp, { maxAp = it }, "最大光圈(f/)", true, Modifier.weight(1f))
                    IndustrialTextField(minDist, { minDist = it }, "最近对焦(m)", true, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HapticIndustrialButton("取消", onCancelEdit, Modifier.weight(1f))
                    HapticIndustrialButton(
                        text = "保存并启用",
                        primary = true,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onSave(
                                editing.copy(
                                    name = name.ifBlank { "Custom Lens" },
                                    focalLengthMm = focal.toFloatOrNull()?.coerceIn(8f, 800f) ?: 50f,
                                    maxAperture = maxAp.toFloatOrNull()?.coerceIn(0.95f, 16f) ?: 1.8f,
                                    minFocusDistanceM = minDist.toFloatOrNull()?.coerceIn(0.1f, 10f) ?: 0.45f
                                )
                            )
                        }
                    )
                }
            }
        }

        state.lenses.forEach { item ->
            GearListItemRow(
                title = item.name,
                subtitle = "焦段 ${trimFloat(item.focalLengthMm)}mm · 最大光圈 f/${trimFloat(item.maxAperture)} · 最近对焦 ${trimFloat(item.minFocusDistanceM)}m",
                selected = item.id == state.selectedLensId,
                canDelete = state.lenses.size > 1,
                onSelect = { onSelect(item.id) },
                onEdit = { onStartEdit(item) },
                onDelete = { onDelete(item.id) }
            )
        }
    }
}

@Composable
private fun FlashLibrarySection(
    state: PersistedAppState,
    editing: FlashProfile?,
    onStartAdd: () -> Unit,
    onStartEdit: (FlashProfile) -> Unit,
    onSave: (FlashProfile) -> Unit,
    onCancelEdit: () -> Unit,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HapticIndustrialButton(
            text = "+ 新增闪光灯档案",
            onClick = onStartAdd,
            primary = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (editing != null) {
            var name by remember(editing.id) { mutableStateOf(editing.name) }
            var gn by remember(editing.id) { mutableStateOf(trimFloat(editing.guideNumber)) }
            var sync by remember(editing.id) { mutableStateOf(editing.maxSyncDenom.toString()) }

            IndustrialCard(title = "编辑闪光灯参数", accentBorder = true) {
                IndustrialTextField(name, { name = it }, "闪光灯型号 (如 捷宝 TR690)")
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IndustrialTextField(gn, { gn = it }, "GN 指数(ISO100)", true, Modifier.weight(1f))
                    IndustrialTextField(sync, { sync = it }, "最高同步分母(200)", true, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HapticIndustrialButton("取消", onCancelEdit, Modifier.weight(1f))
                    HapticIndustrialButton(
                        text = "保存并启用",
                        primary = true,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onSave(
                                editing.copy(
                                    name = name.ifBlank { "Custom Flash" },
                                    guideNumber = gn.toFloatOrNull()?.coerceIn(5f, 150f) ?: 60f,
                                    maxSyncDenom = sync.toIntOrNull()?.coerceIn(30, 8000) ?: 200
                                )
                            )
                        }
                    )
                }
            }
        }

        state.flashes.forEach { item ->
            GearListItemRow(
                title = item.name,
                subtitle = "闪光指数 GN ${trimFloat(item.guideNumber)} (ISO 100) · 最高同步快门 1/${item.maxSyncDenom}s",
                selected = item.id == state.selectedFlashId,
                canDelete = state.flashes.size > 1,
                onSelect = { onSelect(item.id) },
                onEdit = { onStartEdit(item) },
                onDelete = { onDelete(item.id) }
            )
        }
    }
}

@Composable
private fun CardLibrarySection(
    state: PersistedAppState,
    editing: StorageCardProfile?,
    onStartAdd: () -> Unit,
    onStartEdit: (StorageCardProfile) -> Unit,
    onSave: (StorageCardProfile) -> Unit,
    onCancelEdit: () -> Unit,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HapticIndustrialButton(
            text = "+ 新增存储卡档案",
            onClick = onStartAdd,
            primary = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (editing != null) {
            var name by remember(editing.id) { mutableStateOf(editing.name) }
            var cap by remember(editing.id) { mutableStateOf(trimFloat(editing.capacityGb)) }
            var type by remember(editing.id) { mutableStateOf(editing.cardType) }

            IndustrialCard(title = "编辑存储卡参数", accentBorder = true) {
                IndustrialTextField(name, { name = it }, "存储卡显示名称 (如 256GB CFexpress Type B)")
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IndustrialTextField(cap, { cap = it }, "标称容量(GB)", true, Modifier.weight(1f))
                    IndustrialTextField(type, { type = it }, "卡介质类型", false, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HapticIndustrialButton("取消", onCancelEdit, Modifier.weight(1f))
                    HapticIndustrialButton(
                        text = "保存并启用",
                        primary = true,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onSave(
                                editing.copy(
                                    name = name.ifBlank { "${cap}GB $type" },
                                    capacityGb = cap.toFloatOrNull()?.coerceIn(4f, 8192f) ?: 64f,
                                    cardType = type.ifBlank { "SD" }
                                )
                            )
                        }
                    )
                }
            }
        }

        state.cards.forEach { item ->
            GearListItemRow(
                title = item.name,
                subtitle = "容量 ${trimFloat(item.capacityGb)} GB · 规格 ${item.cardType}",
                selected = item.id == state.selectedCardId,
                canDelete = state.cards.size > 1,
                onSelect = { onSelect(item.id) },
                onEdit = { onStartEdit(item) },
                onDelete = { onDelete(item.id) }
            )
        }
    }
}

@Composable
private fun GearListItemRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    canDelete: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val view = LocalView.current
    val shape = RoundedCornerShape(5.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) CineCardDark else CineSurfaceElevated, shape)
            .border(1.dp, if (selected) CineSignalOrange else CineBorderGray, shape)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (selected) "● $title [当前使用]" else title,
                fontFamily = CineMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = if (selected) CineSignalOrange else CineColdWhite
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontFamily = CineMonoFont,
                fontSize = 10.sp,
                color = CineTextSecondary
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!selected) {
                HapticSelectChip(label = "选用", selected = false, onClick = onSelect)
                Spacer(modifier = Modifier.width(4.dp))
            }
            IconButton(
                onClick = {
                    HapticsAndAudio.click(view)
                    onEdit()
                },
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.Default.Edit, contentDescription = "编辑", tint = CineColdWhite, modifier = Modifier.size(16.dp))
            }
            if (canDelete) {
                IconButton(
                    onClick = {
                        HapticsAndAudio.click(view)
                        onDelete()
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "删除", tint = CineAlertRed, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
fun IndustrialTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    numeric: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth()
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = {
            Text(text = label, fontFamily = CineMonoFont, fontSize = 10.sp)
        },
        singleLine = true,
        textStyle = TextStyle(
            fontFamily = CineMonoFont,
            fontSize = 13.sp,
            color = CineColdWhite
        ),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = CineSignalOrange,
            unfocusedBorderColor = CineBorderGray,
            focusedLabelColor = CineSignalOrange,
            unfocusedLabelColor = CineTextSecondary,
            cursorColor = CineSignalOrange
        ),
        modifier = modifier
    )
}
