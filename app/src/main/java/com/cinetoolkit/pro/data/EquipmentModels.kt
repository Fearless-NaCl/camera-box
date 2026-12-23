package com.cinetoolkit.pro.data

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.sqrt

@Serializable
data class PhoneProfile(
    val id: String,
    val name: String,
    val calibratedEqFocalMm: Float = 26.0f
)

@Serializable
data class CameraBody(
    val id: String,
    val name: String,
    val sensorWidthMm: Float,
    val sensorHeightMm: Float,
    val megapixels: Float,
    val rawSizeMb: Float,
    val videoBitrateMbps: Float,
    val maxSyncDenom: Int,
    // 相对取景手机的机身测光补偿偏移 (单位: EV, 范围 -2.5 ~ +2.5)
    val meteringOffsetEv: Float = 0.0f
) {
    val diagonalMm: Float
        get() = sqrt(sensorWidthMm * sensorWidthMm + sensorHeightMm * sensorHeightMm).coerceAtLeast(1f)

    val cropFactor: Float
        get() = 43.2666f / diagonalMm

    val cocMm: Float
        get() = (diagonalMm / 1500f).coerceIn(0.005f, 0.080f)

    val sensorSpecLabel: String
        get() = "${trimFloat(sensorWidthMm)}×${trimFloat(sensorHeightMm)}mm"
}

@Serializable
data class LensProfile(
    val id: String,
    val name: String,
    val focalLengthMm: Float,
    val maxAperture: Float,
    val minFocusDistanceM: Float
)

@Serializable
data class FlashProfile(
    val id: String,
    val name: String,
    val guideNumber: Float,
    val maxSyncDenom: Int
)

@Serializable
data class StorageCardProfile(
    val id: String,
    val name: String,
    val capacityGb: Float,
    val cardType: String
)

object DefaultEquipment {
    val phones = listOf(
        PhoneProfile(
            id = "phone_ace3v",
            name = "一加 Ace 3V",
            calibratedEqFocalMm = 26.0f
        )
    )

    val bodies = listOf(
        CameraBody(
            id = "body_d610",
            name = "Nikon D610",
            sensorWidthMm = 36.0f,
            sensorHeightMm = 24.0f,
            megapixels = 24.3f,
            rawSizeMb = 30.0f,
            videoBitrateMbps = 24.0f,
            maxSyncDenom = 200,
            meteringOffsetEv = 0.0f
        ),
        CameraBody(
            id = "body_z6",
            name = "Nikon Z6",
            sensorWidthMm = 36.0f,
            sensorHeightMm = 24.0f,
            megapixels = 24.5f,
            rawSizeMb = 30.0f,
            videoBitrateMbps = 144.0f,
            maxSyncDenom = 200,
            meteringOffsetEv = 0.0f
        )
    )

    val lenses = listOf(
        LensProfile(
            id = "lens_50_18d",
            name = "50mm f/1.8D",
            focalLengthMm = 50.0f,
            maxAperture = 1.8f,
            minFocusDistanceM = 0.45f
        )
    )

    val flashes = listOf(
        FlashProfile(
            id = "flash_tr690",
            name = "捷宝 TR690",
            guideNumber = 60.0f,
            maxSyncDenom = 200
        )
    )

    val cards = listOf(
        StorageCardProfile(
            id = "card_cfe_256",
            name = "256GB CFexpress Type B",
            capacityGb = 256.0f,
            cardType = "CFexpress Type B"
        ),
        StorageCardProfile(
            id = "card_sd_64",
            name = "64GB SD",
            capacityGb = 64.0f,
            cardType = "SD"
        )
    )
}

fun trimFloat(value: Float): String {
    return if (value % 1.0f == 0.0f) {
        value.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }
}

fun formatSignedEv(ev: Float): String {
    return String.format(Locale.US, "%+.1f EV", ev)
}
