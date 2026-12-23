package com.cinetoolkit.pro.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cinetoolkit.pro.data.AppModuleTab
import com.cinetoolkit.pro.data.AppPreferencesRepository
import com.cinetoolkit.pro.data.CameraBody
import com.cinetoolkit.pro.data.FlashCalcMode
import com.cinetoolkit.pro.data.FlashProfile
import com.cinetoolkit.pro.data.GuideLineType
import com.cinetoolkit.pro.data.LensProfile
import com.cinetoolkit.pro.data.MeteringMode
import com.cinetoolkit.pro.data.ParameterSnapshot
import com.cinetoolkit.pro.data.PersistedAppState
import com.cinetoolkit.pro.data.StorageCardProfile
import com.cinetoolkit.pro.data.TargetFormat
import com.cinetoolkit.pro.data.VfExposureMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppPreferencesRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(PersistedAppState())
    val uiState: StateFlow<PersistedAppState> = _uiState.asStateFlow()

    private val _isRestored = MutableStateFlow(false)
    val isRestored: StateFlow<Boolean> = _isRestored.asStateFlow()

    init {
        viewModelScope.launch {
            repository.appStateFlow.collect { state ->
                _uiState.value = state
                _isRestored.value = true
            }
        }
    }

    private fun update(transform: (PersistedAppState) -> PersistedAppState) {
        viewModelScope.launch {
            repository.updateState(transform)
        }
    }

    fun selectTab(tab: AppModuleTab) = update { it.copy(currentTab = tab) }

    // ================= 设备胶囊快速切换与自动联动 =================

    fun selectPhone(phoneId: String) = update { it.copy(selectedPhoneId = phoneId) }

    fun updatePhoneCalibration(phoneId: String, eqFocalMm: Float) = update { state ->
        val clamped = eqFocalMm.coerceIn(20.0f, 35.0f)
        val updatedPhones = state.phones.map { p ->
            if (p.id == phoneId) p.copy(calibratedEqFocalMm = clamped) else p
        }
        state.copy(phones = updatedPhones)
    }

    fun updatePhoneName(phoneId: String, name: String) = update { state ->
        if (name.isBlank()) return@update state
        state.copy(
            phones = state.phones.map { p ->
                if (p.id == phoneId) p.copy(name = name.trim()) else p
            }
        )
    }

    fun selectBody(bodyId: String) = update { state ->
        val body = state.bodies.firstOrNull { it.id == bodyId } ?: return@update state
        val matchedFormat = when {
            body.cropFactor < 0.88f -> TargetFormat.MF_4_3
            body.cropFactor in 1.35f..1.75f -> TargetFormat.APSC_3_2
            else -> TargetFormat.FF_3_2
        }
        state.copy(
            selectedBodyId = body.id,
            vfTargetFormat = matchedFormat,
            storageOverrideRawMb = null,
            storageOverrideBitrateMbps = null
        )
    }

    fun selectLens(lensId: String) = update { state ->
        val lens = state.lenses.firstOrNull { it.id == lensId } ?: return@update state
        state.copy(
            selectedLensId = lens.id,
            vfFocalLengthMm = lens.focalLengthMm.coerceIn(20f, 200f),
            vfSimAperture = state.vfSimAperture.coerceAtLeast(lens.maxAperture),
            dofFocalLengthMm = lens.focalLengthMm,
            dofAperture = state.dofAperture.coerceAtLeast(lens.maxAperture),
            dofFocusDistanceM = state.dofFocusDistanceM.coerceAtLeast(lens.minFocusDistanceM)
        )
    }

    fun updateBodyMeteringOffset(bodyId: String, offsetEv: Float) = update { state ->
        val clamped = ((offsetEv * 10f).roundToInt() / 10f).coerceIn(-2.5f, 2.5f)
        state.copy(
            bodies = state.bodies.map { b ->
                if (b.id == bodyId) b.copy(meteringOffsetEv = clamped) else b
            }
        )
    }

    fun selectFlash(flashId: String) = update { state ->
        if (state.flashes.any { it.id == flashId }) {
            state.copy(selectedFlashId = flashId)
        } else state
    }

    fun selectCard(cardId: String) = update { state ->
        if (state.cards.any { it.id == cardId }) {
            state.copy(selectedCardId = cardId)
        } else state
    }

    // ================= 「我的设备库」新增、编辑与删除 =================

    fun upsertBody(body: CameraBody) = update { state ->
        val exists = state.bodies.any { it.id == body.id }
        val nextList = if (exists) {
            state.bodies.map { if (it.id == body.id) body else it }
        } else {
            state.bodies + body
        }
        state.copy(bodies = nextList, selectedBodyId = body.id)
    }

    fun deleteBody(bodyId: String) = update { state ->
        if (state.bodies.size <= 1) return@update state
        val remaining = state.bodies.filterNot { it.id == bodyId }
        val nextSelected = if (state.selectedBodyId == bodyId) remaining.first().id else state.selectedBodyId
        state.copy(bodies = remaining, selectedBodyId = nextSelected)
    }

    fun upsertLens(lens: LensProfile) = update { state ->
        val exists = state.lenses.any { it.id == lens.id }
        val nextList = if (exists) {
            state.lenses.map { if (it.id == lens.id) lens else it }
        } else {
            state.lenses + lens
        }
        state.copy(
            lenses = nextList,
            selectedLensId = lens.id,
            vfFocalLengthMm = lens.focalLengthMm.coerceIn(20f, 200f),
            dofFocalLengthMm = lens.focalLengthMm,
            dofAperture = state.dofAperture.coerceAtLeast(lens.maxAperture)
        )
    }

    fun deleteLens(lensId: String) = update { state ->
        if (state.lenses.size <= 1) return@update state
        val remaining = state.lenses.filterNot { it.id == lensId }
        val nextSelected = if (state.selectedLensId == lensId) remaining.first().id else state.selectedLensId
        state.copy(lenses = remaining, selectedLensId = nextSelected)
    }

    fun upsertFlash(flash: FlashProfile) = update { state ->
        val exists = state.flashes.any { it.id == flash.id }
        val nextList = if (exists) {
            state.flashes.map { if (it.id == flash.id) flash else it }
        } else {
            state.flashes + flash
        }
        state.copy(flashes = nextList, selectedFlashId = flash.id)
    }

    fun deleteFlash(flashId: String) = update { state ->
        if (state.flashes.size <= 1) return@update state
        val remaining = state.flashes.filterNot { it.id == flashId }
        val nextSelected = if (state.selectedFlashId == flashId) remaining.first().id else state.selectedFlashId
        state.copy(flashes = remaining, selectedFlashId = nextSelected)
    }

    fun upsertCard(card: StorageCardProfile) = update { state ->
        val exists = state.cards.any { it.id == card.id }
        val nextList = if (exists) {
            state.cards.map { if (it.id == card.id) card else it }
        } else {
            state.cards + card
        }
        state.copy(cards = nextList, selectedCardId = card.id)
    }

    fun deleteCard(cardId: String) = update { state ->
        if (state.cards.size <= 1) return@update state
        val remaining = state.cards.filterNot { it.id == cardId }
        val nextSelected = if (state.selectedCardId == cardId) remaining.first().id else state.selectedCardId
        state.copy(cards = remaining, selectedCardId = nextSelected)
    }

    // ================= 1. 导演取景器与色温预览状态 =================

    fun setVfFocalLength(mm: Float) = update {
        it.copy(vfFocalLengthMm = mm.coerceIn(20f, 200f))
    }

    fun setVfTargetFormat(format: TargetFormat) = update {
        it.copy(vfTargetFormat = format)
    }

    fun setVfGuideLine(guide: GuideLineType) = update {
        it.copy(vfGuideLine = guide)
    }

    fun toggleVfFalseColor() = update { state ->
        val next = !state.vfFalseColorEnabled
        state.copy(
            vfFalseColorEnabled = next,
            vfBwHighContrastEnabled = if (next) false else state.vfBwHighContrastEnabled
        )
    }

    fun toggleVfBwHighContrast() = update { state ->
        val next = !state.vfBwHighContrastEnabled
        state.copy(
            vfBwHighContrastEnabled = next,
            vfFalseColorEnabled = if (next) false else state.vfFalseColorEnabled
        )
    }

    fun setVfMaskAlpha(alpha: Float) = update {
        it.copy(vfMaskAlpha = alpha.coerceIn(0.25f, 0.92f))
    }

    fun setVfWbEnabled(enabled: Boolean) = update {
        it.copy(vfWbEnabled = enabled)
    }

    fun setVfWbKelvin(kelvin: Int) = update {
        it.copy(
            vfWbEnabled = true,
            vfWbKelvin = kelvin.coerceIn(2000, 10000)
        )
    }

    fun setVfExposureMode(mode: VfExposureMode) = update {
        it.copy(vfExposureMode = mode)
    }

    fun setVfMeteringMode(mode: MeteringMode) = update { state ->
        // 首次切到点测光或重复点击时保持当前点位；默认居中
        state.copy(vfMeteringMode = mode)
    }

    fun setVfSpotPosition(normX: Float, normY: Float) = update {
        it.copy(
            vfSpotNormX = normX.coerceIn(0.06f, 0.94f),
            vfSpotNormY = normY.coerceIn(0.06f, 0.94f)
        )
    }

    fun setVfSimAperture(fStop: Float) = update { state ->
        val nextMode = if (state.vfExposureMode == VfExposureMode.PHONE_AUTO) {
            VfExposureMode.CAM_APER_PRIORITY
        } else {
            state.vfExposureMode
        }
        state.copy(
            vfExposureMode = nextMode,
            vfSimAperture = fStop.coerceIn(0.95f, 32f)
        )
    }

    fun setVfSimShutterIndex(index: Int) = update {
        it.copy(
            vfExposureMode = VfExposureMode.CAM_MANUAL,
            vfSimShutterIndex = index.coerceIn(0, 30)
        )
    }

    fun setVfSimIso(iso: Int) = update { state ->
        val nextMode = if (state.vfExposureMode == VfExposureMode.PHONE_AUTO) {
            VfExposureMode.CAM_APER_PRIORITY
        } else {
            state.vfExposureMode
        }
        state.copy(
            vfExposureMode = nextMode,
            vfSimIso = iso.coerceIn(50, 25600)
        )
    }

    // ================= 2. 景深与超焦距状态 =================

    fun setDofFocalLength(mm: Float) = update {
        it.copy(dofFocalLengthMm = mm.coerceIn(12f, 400f))
    }

    fun setDofAperture(fStop: Float) = update {
        it.copy(dofAperture = fStop.coerceIn(0.95f, 32f))
    }

    fun setDofFocusDistance(meters: Float) = update {
        it.copy(dofFocusDistanceM = meters.coerceIn(0.20f, 50f))
    }

    // ================= 3. 闪光灯与色温状态 =================

    fun setFlashMode(mode: FlashCalcMode) = update { it.copy(flashMode = mode) }
    fun setFlashPowerDenom(denom: Int) = update { it.copy(flashPowerDenom = denom) }
    fun setFlashIso(iso: Int) = update { it.copy(flashIso = iso) }
    fun setFlashDistance(meters: Float) = update { it.copy(flashDistanceM = meters.coerceIn(0.3f, 30f)) }
    fun setFlashAperture(aperture: Float) = update { it.copy(flashAperture = aperture.coerceIn(1.0f, 32f)) }
    fun setFlashShutterDenom(denom: Int) = update { it.copy(flashShutterDenom = denom) }
    fun setColorTempKelvin(kelvin: Int) = update { it.copy(colorTempKelvin = kelvin.coerceIn(2000, 10000)) }

    // ================= 4. 曝光、ND 与防频闪状态 =================

    fun setBaseShutterIndex(index: Int) = update { it.copy(baseShutterIndex = index) }
    fun setNdStops(stops: Int) = update { it.copy(ndStops = stops.coerceIn(1, 16)) }
    fun setBulbTimerSeconds(sec: Int) = update { it.copy(bulbTimerSeconds = sec.coerceIn(1, 7200)) }
    fun setMainsFreqHz(hz: Int) = update { it.copy(mainsFreqHz = if (hz == 60) 60 else 50) }
    fun setFlickerFps(fps: Int) = update { it.copy(flickerFps = fps) }

    // ================= 5. 存储卡计算器状态 =================

    fun setStorageUsedPercent(percent: Float) = update {
        it.copy(storageUsedPercent = percent.coerceIn(0f, 95f))
    }

    fun setStorageRealFormatFactor(enabled: Boolean) = update {
        it.copy(storageRealFormatFactor = enabled)
    }

    fun setStorageOverrides(rawMb: Float?, bitrateMbps: Float?) = update {
        it.copy(
            storageOverrideRawMb = rawMb,
            storageOverrideBitrateMbps = bitrateMbps
        )
    }

    // ================= 历史参数快照 =================

    fun saveSnapshot(moduleTag: String, title: String, detail: String) = update { state ->
        val now = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date())
        val snap = ParameterSnapshot(
            id = UUID.randomUUID().toString(),
            moduleTag = moduleTag,
            title = title,
            detail = detail,
            timestamp = now
        )
        state.copy(historySnapshots = (listOf(snap) + state.historySnapshots).take(40))
    }

    fun deleteSnapshot(id: String) = update { state ->
        state.copy(historySnapshots = state.historySnapshots.filterNot { it.id == id })
    }
}
