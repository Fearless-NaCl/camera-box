package com.cinetoolkit.pro.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.camera.core.ImageProxy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

object ViewfinderImageHelper {

    /**
     * 基于手机 Camera2 锁死 CONTROL_AWB_MODE_DAYLIGHT (出厂 ~5500K 物理标定基准) 后的色度适应增益：
     * - 5500K = (1.0, 1.0, 1.0) 原生出厂日光标定基准
     * - <5500K (如 3200K 钨丝灯档)：压红提蓝，可将 3200K 暖光现场还原为正白；日光下则呈冷蓝调
     * - >5500K (如 7500K 阴影档)：提红压蓝，可将冷阴影还原为正白；日光下则呈暖金调
     */
    fun computeCameraWbGains(kelvin: Int): Triple<Float, Float, Float> {
        val k = kelvin.coerceIn(2000, 10000).toDouble()
        val t = ln(k / 5500.0)
        val rawR = exp(0.45 * t).toFloat()
        val rawG = 1.0f
        val rawB = exp(-0.52 * t).toFloat()

        val luma = (0.2126f * rawR + 0.7152f * rawG + 0.0722f * rawB).coerceAtLeast(0.01f)
        return Triple(rawR / luma, rawG / luma, rawB / luma)
    }

    /**
     * 合并白平衡色温增益与超出传感器物理极限时的残余曝光增益
     */
    fun createCombinedColorMatrix(
        wbEnabled: Boolean,
        kelvin: Int,
        residualExposureGain: Float = 1.0f
    ): ColorMatrix {
        val (wr, wg, wb) = if (wbEnabled) computeCameraWbGains(kelvin) else Triple(1f, 1f, 1f)
        val eg = residualExposureGain.coerceIn(0.05f, 12.0f)
        return ColorMatrix(
            floatArrayOf(
                wr * eg, 0f, 0f, 0f, 0f,
                0f, wg * eg, 0f, 0f, 0f,
                0f, 0f, wb * eg, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    private fun mapFalseColorArgb(y: Int): Int {
        return when {
            y < 18 -> 0xFF7C1FA2.toInt()
            y < 42 -> 0xFF3D5AFE.toInt()
            y in 92..120 -> 0xFF00E676.toInt()
            y in 146..176 -> 0xFFAEEA00.toInt()
            y in 212..231 -> 0xFFFFD600.toInt()
            y >= 232 -> 0xFFFF1744.toInt()
            else -> {
                val g = (y * 0.62f).toInt().coerceIn(0, 255)
                (0xFF shl 24) or (g shl 16) or (g shl 8) or g
            }
        }
    }

    private fun mapHighContrastBwArgb(y: Int): Int {
        val contrasted = ((y - 124) * 1.52f + 124f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (contrasted shl 16) or (contrasted shl 8) or contrasted
    }

    /**
     * 实时处理伪色彩 / 黑白高反差 / 残余曝光与色温增益（使伪色彩热力图精准反映相机曝光模拟结果）
     */
    fun processRgbaFrame(
        image: ImageProxy,
        falseColor: Boolean,
        highContrastBw: Boolean,
        wbEnabled: Boolean,
        wbKelvin: Int,
        residualExposureGain: Float
    ): Bitmap? {
        val hasResidualExp = kotlin.math.abs(residualExposureGain - 1.0f) > 0.02f
        if (!falseColor && !highContrastBw && !wbEnabled && !hasResidualExp) return null
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val srcW = image.width
        val srcH = image.height
        if (srcW <= 0 || srcH <= 0) return null

        val (wr, wg, wb) = if (wbEnabled) computeCameraWbGains(wbKelvin) else Triple(1f, 1f, 1f)
        val eg = residualExposureGain.coerceIn(0.05f, 12.0f)
        val rMul = wr * eg
        val gMul = wg * eg
        val bMul = wb * eg
        val applyChannelMul = wbEnabled || hasResidualExp

        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val rotation = ((image.imageInfo.rotationDegrees % 360) + 360) % 360

        val step = max(1, min(srcW, srcH) / 360)
        val sampledW = srcW / step
        val sampledH = srcH / step
        if (sampledW <= 0 || sampledH <= 0) return null

        val outW = if (rotation == 90 || rotation == 270) sampledH else sampledW
        val outH = if (rotation == 90 || rotation == 270) sampledW else sampledH
        val outPixels = IntArray(outW * outH)
        val limit = buffer.limit()

        for (sy in 0 until sampledH) {
            val rowBase = (sy * step) * rowStride
            for (sx in 0 until sampledW) {
                val offset = rowBase + (sx * step) * pixelStride
                if (offset + 2 >= limit) continue

                val rawR = buffer.get(offset).toInt() and 0xFF
                val rawG = buffer.get(offset + 1).toInt() and 0xFF
                val rawB = buffer.get(offset + 2).toInt() and 0xFF

                val r = if (applyChannelMul) (rawR * rMul).toInt().coerceIn(0, 255) else rawR
                val g = if (applyChannelMul) (rawG * gMul).toInt().coerceIn(0, 255) else rawG
                val b = if (applyChannelMul) (rawB * bMul).toInt().coerceIn(0, 255) else rawB

                val luma = (77 * r + 150 * g + 29 * b) shr 8

                val mappedColor = when {
                    falseColor -> mapFalseColorArgb(luma)
                    highContrastBw -> mapHighContrastBwArgb(luma)
                    else -> (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }

                val (dx, dy) = when (rotation) {
                    90 -> (sampledH - 1 - sy) to sx
                    180 -> (sampledW - 1 - sx) to (sampledH - 1 - sy)
                    270 -> sy to (sampledW - 1 - sx)
                    else -> sx to sy
                }
                val dstIdx = dy * outW + dx
                if (dstIdx in outPixels.indices) {
                    outPixels[dstIdx] = mappedColor
                }
            }
        }

        return Bitmap.createBitmap(outPixels, outW, outH, Bitmap.Config.ARGB_8888)
    }

    fun captureAndSaveFramedPhoto(
        context: Context,
        previewBitmap: Bitmap,
        extraDigitalZoom: Float,
        cropLeftNorm: Float,
        cropTopNorm: Float,
        cropWidthNorm: Float,
        cropHeightNorm: Float,
        applyWb: Boolean,
        wbKelvin: Int,
        residualExposureGain: Float,
        applyFalseColor: Boolean,
        applyHighContrastBw: Boolean,
        primaryWatermark: String,
        secondaryWatermark: String
    ): Result<String> = runCatching {
        val safeDigitalZoom = extraDigitalZoom.coerceAtLeast(1.0f)
        val zoomedSource = if (safeDigitalZoom > 1.01f) {
            val zw = (previewBitmap.width / safeDigitalZoom).toInt().coerceAtLeast(2)
            val zh = (previewBitmap.height / safeDigitalZoom).toInt().coerceAtLeast(2)
            val zx = ((previewBitmap.width - zw) / 2).coerceAtLeast(0)
            val zy = ((previewBitmap.height - zh) / 2).coerceAtLeast(0)
            val sub = Bitmap.createBitmap(previewBitmap, zx, zy, zw, zh)
            Bitmap.createScaledBitmap(sub, previewBitmap.width, previewBitmap.height, true)
        } else {
            previewBitmap
        }

        val bw = zoomedSource.width
        val bh = zoomedSource.height
        val left = (cropLeftNorm * bw).toInt().coerceIn(0, bw - 2)
        val top = (cropTopNorm * bh).toInt().coerceIn(0, bh - 2)
        val cropW = (cropWidthNorm * bw).toInt().coerceIn(2, bw - left)
        val cropH = (cropHeightNorm * bh).toInt().coerceIn(2, bh - top)

        val cropped = Bitmap.createBitmap(zoomedSource, left, top, cropW, cropH)

        val needColorMatrix = applyWb || kotlin.math.abs(residualExposureGain - 1.0f) > 0.02f
        val wbAndExpAdjusted = if (needColorMatrix) {
            val out = Bitmap.createBitmap(cropW, cropH, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(
                    createCombinedColorMatrix(applyWb, wbKelvin, residualExposureGain)
                )
            }
            c.drawBitmap(cropped, 0f, 0f, p)
            out
        } else {
            cropped.copy(Bitmap.Config.ARGB_8888, true)
        }

        val filteredBitmap = if (applyFalseColor || applyHighContrastBw) {
            val pixels = IntArray(cropW * cropH)
            wbAndExpAdjusted.getPixels(pixels, 0, cropW, 0, 0, cropW, cropH)
            for (i in pixels.indices) {
                val c = pixels[i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val y = (77 * r + 150 * g + 29 * b) shr 8
                pixels[i] = if (applyFalseColor) mapFalseColorArgb(y) else mapHighContrastBwArgb(y)
            }
            Bitmap.createBitmap(pixels, cropW, cropH, Bitmap.Config.ARGB_8888)
        } else {
            wbAndExpAdjusted
        }

        val barHeight = max(56, (cropH * 0.095f).toInt())
        val finalH = cropH + barHeight
        val output = Bitmap.createBitmap(cropW, finalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawBitmap(filteredBitmap, 0f, 0f, null)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.parseColor("#0B0B0D")
        canvas.drawRect(0f, cropH.toFloat(), cropW.toFloat(), finalH.toFloat(), paint)

        paint.color = Color.parseColor("#26262C")
        canvas.drawRect(0f, cropH.toFloat(), cropW.toFloat(), cropH + 2f, paint)

        val accentW = max(6f, cropW * 0.01f)
        paint.color = Color.parseColor("#FF5A1F")
        canvas.drawRect(0f, cropH.toFloat(), accentW, finalH.toFloat(), paint)

        val padX = accentW + max(14f, cropW * 0.022f)
        paint.typeface = Typeface.MONOSPACE
        paint.color = Color.parseColor("#F4F4F6")
        paint.textSize = (barHeight * 0.33f).coerceIn(15f, 40f)
        canvas.drawText(
            primaryWatermark,
            padX,
            cropH + barHeight * 0.46f,
            paint
        )

        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        paint.color = Color.parseColor("#9A9AA6")
        paint.textSize = (barHeight * 0.23f).coerceIn(11f, 26f)
        canvas.drawText(
            "$secondaryWatermark  ·  $timestamp",
            padX,
            cropH + barHeight * 0.80f,
            paint
        )

        val badgeText = "NaCl TOOLKIT"
        val badgeTextSize = (barHeight * 0.22f).coerceIn(11f, 24f)
        paint.textSize = badgeTextSize
        val textW = paint.measureText(badgeText)
        val badgeRect = RectF(
            cropW - textW - 36f,
            cropH + barHeight * 0.24f,
            cropW - 14f,
            cropH + barHeight * 0.74f
        )
        if (badgeRect.left > cropW * 0.65f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            paint.color = Color.parseColor("#FF5A1F")
            canvas.drawRoundRect(badgeRect, 4f, 4f, paint)
            paint.style = Paint.Style.FILL
            canvas.drawText(
                badgeText,
                badgeRect.left + 11f,
                badgeRect.centerY() + badgeTextSize * 0.35f,
                paint
            )
        }

        val fileName = "NACL_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"
        val resolver = context.contentResolver
        val contentValues = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/NaClToolkit"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
            ?: error("无法创建相册文件记录")

        resolver.openOutputStream(uri)?.use { stream ->
            if (!output.compress(Bitmap.CompressFormat.JPEG, 95, stream)) {
                error("JPEG 编码写入失败")
            }
        } ?: error("无法打开相册输出流")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val doneValues = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(uri, doneValues, null, null)
        }

        "已保存至相册 Pictures/NaClToolkit/$fileName"
    }
}
