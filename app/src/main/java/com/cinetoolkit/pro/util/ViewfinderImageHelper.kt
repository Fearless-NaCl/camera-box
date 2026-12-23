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
     * 按专业相机机身白平衡 (Kelvin WB) 逻辑计算 RGB 通道增益（以 5500K 为 1:1 中性基准，保持恒定亮度）：
     * - 调低 K 值 (如 3200K 钨丝灯模式) -> 抑制红光、增强蓝光，画面呈现冷蓝调
     * - 调高 K 值 (如 8000K 阴影增暖模式) -> 增强红光、抑制蓝光，画面呈现暖金调
     */
    fun computeCameraWbGains(kelvin: Int): Triple<Float, Float, Float> {
        val k = kelvin.coerceIn(2000, 10000).toDouble()
        val t = ln(k / 5500.0)
        val rawR = exp(0.42 * t).toFloat()
        val rawG = 1.0f
        val rawB = exp(-0.48 * t).toFloat()

        // 归一化感知亮度，避免调节色温时导致画面整体过曝或欠曝
        val luma = (0.2126f * rawR + 0.7152f * rawG + 0.0722f * rawB).coerceAtLeast(0.01f)
        return Triple(rawR / luma, rawG / luma, rawB / luma)
    }

    fun createWbColorMatrix(kelvin: Int): ColorMatrix {
        val (rGain, gGain, bGain) = computeCameraWbGains(kelvin)
        return ColorMatrix(
            floatArrayOf(
                rGain, 0f, 0f, 0f, 0f,
                0f, gGain, 0f, 0f, 0f,
                0f, 0f, bGain, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    /**
     * 将亮度 Y (0..255) 映射为专业监视器 IRE 伪色彩 (False Color)：
     * 欠曝紫 -> 暗部蓝 -> 18%中灰绿 -> 亮肤色黄绿 -> 临界高光黄 -> 过曝死白红
     */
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
     * 从 CameraX RGBA_8888 ImageProxy 实时生成伪色彩 / 高反差黑白 / (旧系统回退)色温预览 Bitmap
     */
    fun processRgbaFrame(
        image: ImageProxy,
        falseColor: Boolean,
        highContrastBw: Boolean,
        wbEnabled: Boolean,
        wbKelvin: Int
    ): Bitmap? {
        if (!falseColor && !highContrastBw && !wbEnabled) return null
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val srcW = image.width
        val srcH = image.height
        if (srcW <= 0 || srcH <= 0) return null

        val (rGain, gGain, bGain) = if (wbEnabled) {
            computeCameraWbGains(wbKelvin)
        } else {
            Triple(1f, 1f, 1f)
        }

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

                val r = if (wbEnabled) (rawR * rGain).toInt().coerceIn(0, 255) else rawR
                val g = if (wbEnabled) (rawG * gGain).toInt().coerceIn(0, 255) else rawG
                val b = if (wbEnabled) (rawB * bGain).toInt().coerceIn(0, 255) else rawB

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

    /**
     * 按所见即所得放大画面与满幅画幅框裁切拍照，烘入实时色温/滤镜与氯化钠工具箱参数水印后存入系统相册
     */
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
        applyFalseColor: Boolean,
        applyHighContrastBw: Boolean,
        primaryWatermark: String,
        secondaryWatermark: String
    ): Result<String> = runCatching {
        // 1. 若总变焦倍率超出相机硬件上限，先按额外数字放大倍率做中心等比放大裁切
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

        // 2. 按满幅 L 型画幅框裁切
        val bw = zoomedSource.width
        val bh = zoomedSource.height
        val left = (cropLeftNorm * bw).toInt().coerceIn(0, bw - 2)
        val top = (cropTopNorm * bh).toInt().coerceIn(0, bh - 2)
        val cropW = (cropWidthNorm * bw).toInt().coerceIn(2, bw - left)
        val cropH = (cropHeightNorm * bh).toInt().coerceIn(2, bh - top)

        val cropped = Bitmap.createBitmap(zoomedSource, left, top, cropW, cropH)

        // 3. 应用实时色温矩阵滤镜
        val wbAdjusted = if (applyWb) {
            val out = Bitmap.createBitmap(cropW, cropH, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(createWbColorMatrix(wbKelvin))
            }
            c.drawBitmap(cropped, 0f, 0f, p)
            out
        } else {
            cropped.copy(Bitmap.Config.ARGB_8888, true)
        }

        // 4. 若启用伪色彩或黑白高反差则同步应用
        val filteredBitmap = if (applyFalseColor || applyHighContrastBw) {
            val pixels = IntArray(cropW * cropH)
            wbAdjusted.getPixels(pixels, 0, cropW, 0, 0, cropW, cropH)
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
            wbAdjusted
        }

        // 5. 绘制底部硬核工业风参数水印栏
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
        paint.textSize = (barHeight * 0.34f).coerceIn(16f, 42f)
        canvas.drawText(
            primaryWatermark,
            padX,
            cropH + barHeight * 0.46f,
            paint
        )

        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        paint.color = Color.parseColor("#9A9AA6")
        paint.textSize = (barHeight * 0.24f).coerceIn(12f, 28f)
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
        if (badgeRect.left > cropW * 0.62f) {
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
