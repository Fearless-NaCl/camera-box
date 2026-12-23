package com.cinetoolkit.pro.data

import kotlinx.serialization.Serializable
import kotlin.math.sqrt

@Serializable
enum class AppModuleTab(val title: String, val code: String) {
    VIEWFINDER("导演取景", "DIR"),
    DOF("景深标尺", "DOF"),
    FLASH("闪光布光", "FLS"),
    EXPOSURE_ND("曝光ND", "EXP"),
    SLATE("电子场记", "SLT"),
    STORAGE("存储计算", "MEM")
}

@Serializable
enum class TargetFormat(
    val label: String,
    val shortTag: String,
    val sensorW: Float,
    val sensorH: Float,
    val aspect: Float
) {
    FF_3_2("全画幅 3:2", "FF 3:2", 36.0f, 24.0f, 1.5f),
    S35_16_9("Super 35 16:9", "S35 16:9", 24.89f, 14.0f, 16f / 9f),
    APSC_3_2("APS-C 3:2", "APS-C 3:2", 23.6f, 15.7f, 1.5f),
    MF_4_3("中画幅 4:3", "MF 4:3", 43.8f, 32.9f, 4f / 3f),
    ANA_239("变形宽银幕 2.39:1", "ANA 2.39:1", 36.0f, 15.06f, 2.39f);

    val cropFactor: Float
        get() = 43.2666f / sqrt(sensorW * sensorW + sensorH * sensorH)
}

@Serializable
enum class GuideLineType(val label: String) {
    NONE("关闭"),
    THIRDS("三分法"),
    GOLDEN_SPIRAL("黄金螺旋"),
    SAFE_AREA("安全框")
}

@Serializable
enum class FlashCalcMode(val label: String) {
    DIST_TO_APERTURE("定灯距 → 算光圈"),
    APERTURE_TO_DIST("定光圈 → 算灯距")
}

@Serializable
data class ParameterSnapshot(
    val id: String,
    val moduleTag: String,
    val title: String,
    val detail: String,
    val timestamp: String
)

@Serializable
data class PersistedAppState(
    // 1. 全局激活模块与设备组合
    val currentTab: AppModuleTab = AppModuleTab.VIEWFINDER,
    val phones: List<PhoneProfile> = DefaultEquipment.phones,
    val bodies: List<CameraBody> = DefaultEquipment.bodies,
    val lenses: List<LensProfile> = DefaultEquipment.lenses,
    val flashes: List<FlashProfile> = DefaultEquipment.flashes,
    val cards: List<StorageCardProfile> = DefaultEquipment.cards,
    val selectedPhoneId: String = "phone_ace3v",
    val selectedBodyId: String = "body_d610",
    val selectedLensId: String = "lens_50_18d",
    val selectedFlashId: String = "flash_tr690",
    val selectedCardId: String = "card_cfe_256",

    // 2. 导演取景器持久化参数
    val vfFocalLengthMm: Float = 50.0f,
    val vfTargetFormat: TargetFormat = TargetFormat.FF_3_2,
    val vfGuideLine: GuideLineType = GuideLineType.THIRDS,
    val vfFalseColorEnabled: Boolean = false,
    val vfBwHighContrastEnabled: Boolean = false,
    val vfMaskAlpha: Float = 0.70f,

    // 3. 景深与超焦距持久化参数
    val dofFocalLengthMm: Float = 50.0f,
    val dofAperture: Float = 1.8f,
    val dofFocusDistanceM: Float = 2.0f,

    // 4. 闪光灯与色温持久化参数
    val flashMode: FlashCalcMode = FlashCalcMode.DIST_TO_APERTURE,
    val flashPowerDenom: Int = 4, // 1/4 功率
    val flashIso: Int = 100,
    val flashDistanceM: Float = 3.0f,
    val flashAperture: Float = 5.6f,
    val flashShutterDenom: Int = 160, // 1/160s
    val colorTempKelvin: Int = 5500,

    // 5. 曝光、ND 与防频闪持久化参数
    val baseShutterIndex: Int = 11, // 默认 1/125s
    val ndStops: Int = 10, // 默认 ND1000 (10 档)
    val bulbTimerSeconds: Int = 15,
    val mainsFreqHz: Int = 50,
    val flickerFps: Int = 25,

    // 6. 电子场记板持久化参数
    val slateProjectName: String = "STORM STUDIO",
    val slateScene: String = "01A",
    val slateShot: String = "01",
    val slateTake: Int = 1,
    val slateFps: Int = 24,
    val slateEnvTag: String = "INT · DAY",
    val slateAutoLandscape: Boolean = true,

    // 7. 存储卡计算器持久化参数
    val storageUsedPercent: Float = 0.0f,
    val storageRealFormatFactor: Boolean = true,
    val storageOverrideRawMb: Float? = null,
    val storageOverrideBitrateMbps: Float? = null,

    // 8. 历史快照记录 (场记打板记录 & 光学参数快照)
    val historySnapshots: List<ParameterSnapshot> = emptyList()
) {
    val activePhone: PhoneProfile
        get() = phones.firstOrNull { it.id == selectedPhoneId }
            ?: phones.firstOrNull()
            ?: DefaultEquipment.phones.first()

    val activeBody: CameraBody
        get() = bodies.firstOrNull { it.id == selectedBodyId }
            ?: bodies.firstOrNull()
            ?: DefaultEquipment.bodies.first()

    val activeLens: LensProfile
        get() = lenses.firstOrNull { it.id == selectedLensId }
            ?: lenses.firstOrNull()
            ?: DefaultEquipment.lenses.first()

    val activeFlash: FlashProfile
        get() = flashes.firstOrNull { it.id == selectedFlashId }
            ?: flashes.firstOrNull()
            ?: DefaultEquipment.flashes.first()

    val activeCard: StorageCardProfile
        get() = cards.firstOrNull { it.id == selectedCardId }
            ?: cards.firstOrNull()
            ?: DefaultEquipment.cards.first()
}
