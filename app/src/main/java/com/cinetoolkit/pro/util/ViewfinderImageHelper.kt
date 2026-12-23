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
import com.cinetoolkit.pro.data.MeteringMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

object ViewfinderImageHelper {

    // IEC 61966-2-1 标准 sRGB -> 线性相对光强查找表 (18% 中灰 ≈ sRGB 118 -> Linear 0.181)
    private val SRGB_TO_LINEAR_LUT = FloatArray(256) { i ->
        val c = i / 255.0
        val lin = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        lin.toFloat()
    }

    fun computeCameraWbGains(kelvin: Int): Triple<Float, Float, Float> {
        val k = kelvin.coerceIn(2000, 10000).toDouble()
        val t = ln(k / 5500.0)
        val rawR = exp(0.45 * t).toFloat()
        val rawG = 1.0f
        val rawB = exp(-0.52 * t).toFloat()

        val luma = (0.2126f * rawR + 0.7152f * rawG + 0.0722f * rawB).coerceAtLeast(0.01f)
        return Triple(rawR / luma, rawG / luma, rawB / luma)
    }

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

    /**
     * 零内存分配实时测光解算：严格按尼康 D610 三种测光模式几何光学权重测量框内线性亮度 (0.18 = 18% 标准中灰)
     * - MATRIX (全局矩阵)：分区中央微加权 + 高光防溢出保护
     * - CENTER_WEIGHTED (中央重点)：中央 Ø12mm 圆 (1/3 画幅宽) 占 75% 权重 + 四周占 25% 权重
     * - SPOT (点测光)：目标点周围 Ø3.5mm 小圆 (约 9.7% 画幅宽，约占画幅面积 1.5%) 独立测光
     */
    fun measureFrameLinearLuminance(
        image: ImageProxy,
        viewAspect: Float,
        extraDigitalZoom: Float,
        cropLeftNorm: Float,
        cropTopNorm: Float,
        cropWidthNorm: Float,
        cropHeightNorm: Float,
        meteringMode: MeteringMode,
        spotNormX: Float,
        spotNormY: Float,
        residualExposureGain: Float
    ): Float? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val srcW = image.width
        val srcH = image.height
        if (srcW <= 4 || srcH <= 4 || viewAspect <= 0.05f) return null

        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val limit = buffer.limit()
        val rotation = ((image.imageInfo.rotationDegrees % 360) + 360) % 360

        val uprightW = if (rotation == 90 || rotation == 270) srcH else srcW
        val uprightH = if (rotation == 90 || rotation == 270) srcW else srcH
        val imgAspect = uprightW.toFloat() / uprightH.toFloat()

        // PreviewView FILL_CENTER + 数字变焦在直立图像上的可见归一化窗口
        val safeZoom = extraDigitalZoom.coerceAtLeast(1.0f)
        val visW = (if (imgAspect > viewAspect) viewAspect / imgAspect else 1f) / safeZoom
        val visH = (if (imgAspect > viewAspect) 1f else imgAspect / viewAspect) / safeZoom
        val originX = 0.5f - visW * 0.5f
        val originY = 0.5f - visH * 0.5f

        val eg = residualExposureGain.coerceIn(0.05f, 12.0f)

        // 将正立归一化坐标 (ux, uy) 反映射回传感器原始字节偏移并转线性亮度
        fun sampleUprightLinear(ux: Float, uy: Float): Float {
            val cx = (ux * (uprightW - 1)).toInt().coerceIn(0, uprightW - 1)
            val cy = (uy * (uprightH - 1)).toInt().coerceIn(0, uprightH - 1)
            val (sx, sy) = when (rotation) {
                90 -> cy to (srcH - 1 - cx)
                180 -> (srcW - 1 - cx) to (srcH - 1 - cy)
                270 -> (srcW - 1 - cy) to cx
                else -> cx to cy
            }
            val offset = sy * rowStride + sx * pixelStride
            if (offset + 2 >= limit) return 0.18f
            val r = ((buffer.get(offset).toInt() and 0xFF) * eg).toInt().coerceIn(0, 255)
            val g = ((buffer.get(offset + 1).toInt() and 0xFF) * eg).toInt().coerceIn(0, 255)
            val b = ((buffer.get(offset + 2).toInt() and 0xFF) * eg).toInt().coerceIn(0, 255)
            return 0.2126f * SRGB_TO_LINEAR_LUT[r] +
                0.7152f * SRGB_TO_LINEAR_LUT[g] +
                0.0722f * SRGB_TO_LINEAR_LUT[b]
        }

        val frameAspect = (cropWidthNorm * viewAspect) / cropHeightNorm.coerceAtLeast(0.05f)

        return when (meteringMode) {
            MeteringMode.SPOT -> {
                // Ø3.5mm / 36mm => 半径占画幅宽 0.0486 (在点测小圆内高密度 9×9 采样)
                val radiusX = 0.0486f
                val radiusY = radiusX * frameAspect
                var sum = 0f
                var count = 0
                for (gy in -4..4) {
                    for (gx in -4..4) {
                        val nx = gx / 4f
                        val ny = gy / 4f
                        if (nx * nx + ny * ny <= 1.0f) {
                            val fx = (spotNormX + nx * radiusX).coerceIn(0.01f, 0.99f)
                            val fy = (spotNormY + ny * radiusY).coerceIn(0.01f, 0.99f)
                            val vx = cropLeftNorm + fx * cropWidthNorm
                            val vy = cropTopNorm + fy * cropHeightNorm
                            val ux = (originX + vx * visW).coerceIn(0f, 1f)
                            val uy = (originY + vy * visH).coerceIn(0f, 1f)
                            sum += sampleUprightLinear(ux, uy)
                            count++
                        }
                    }
                }
                if (count > 0) (sum / count).coerceIn(0.001f, 1.0f) else 0.18f
            }

            MeteringMode.CENTER_WEIGHTED -> {
                // Ø12mm / 36mm => 直径占画幅宽 1/3 (半径 0.1667)，圈内 75% 权重 + 圈外 25% 权重
                val radiusX = 0.1667f
                val radiusY = radiusX * frameAspect
                var centerSum = 0f
                var centerCount = 0
                var outerSum = 0f
                var outerCount = 0

                val cols = 24
                val rows = 16
                for (ry in 0 until rows) {
                    val fy = (ry + 0.5f) / rows
                    val dy = (fy - 0.5f) / radiusY
                    for (cx in 0 until cols) {
                        val fx = (cx + 0.5f) / cols
                        val dx = (fx - 0.5f) / radiusX
                        val vx = cropLeftNorm + fx * cropWidthNorm
                        val vy = cropTopNorm + fy * cropHeightNorm
                        val ux = (originX + vx * visW).coerceIn(0f, 1f)
                        val uy = (originY + vy * visH).coerceIn(0f, 1f)
                        val lum = sampleUprightLinear(ux, uy)
                        if (dx * dx + dy * dy <= 1.0f) {
                            centerSum += lum
                            centerCount++
                        } else {
                            outerSum += lum
                            outerCount++
                        }
                    }
                }
                val cAvg = if (centerCount > 0) centerSum / centerCount else 0.18f
                val oAvg = if (outerCount > 0) outerSum / outerCount else cAvg
                (0.75f * cAvg + 0.25f * oAvg).coerceIn(0.001f, 1.0f)
            }

            MeteringMode.MATRIX -> {
                // 24 分区矩阵评估 + 高光防死白加权
                val cols = 24
                val rows = 16
                var weightedSum = 0f
                var weightTotal = 0f
                var highSum = 0f
                var highCount = 0

                for (ry in 0 until rows) {
                    val fy = (ry + 0.5f) / rows
                    for (cx in 0 until cols) {
                        val fx = (cx + 0.5f) / cols
                        val vx = cropLeftNorm + fx * cropWidthNorm
                        val vy = cropTopNorm + fy * cropHeightNorm
                        val ux = (originX + vx * visW).coerceIn(0f, 1f)
                        val uy = (originY + vy * visH).coerceIn(0f, 1f)
                        val lum = sampleUprightLinear(ux, uy)

                        // 中心 60% 构图区域赋予 1.35x 柔和权重
                        val isMid = fx in 0.2f..0.8f && fy in 0.2f..0.8f
                        val w = if (isMid) 1.35f else 0.90f
                        weightedSum += lum * w
                        weightTotal += w
                        if (lum > 0.55f) {
                            highSum += lum
                            highCount++
                        }
                    }
                }
                val baseAvg = if (weightTotal > 0f) weightedSum / weightTotal else 0.18f
                // 若画面存在显著高光区 (>12% 面积高亮)，混入高光抑制权重防止天空/背景死白
                val highlightRatio = highCount.toFloat() / (cols * rows).toFloat()
                val matrixLum = if (highlightRatio > 0.12f && highCount > 0) {
                    val highAvg = highSum / highCount
                    baseAvg * 0.78f + highAvg * 0.22f
                } else {
                    baseAvg
                }
                matrixLum.coerceIn(0.001f, 1.0f)
            }
        }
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
