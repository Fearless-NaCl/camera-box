package com.cinetoolkit.pro.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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
import kotlin.math.max
import kotlin.math.min

object ViewfinderImageHelper {

    /**
     * 将亮度 Y (0..255) 映射为专业监视器 IRE 伪色彩 (False Color)：
     * 欠曝紫 -> 暗部蓝 -> 18%中灰绿 -> 亮肤色黄绿 -> 临界高光黄 -> 过曝死白红
     */
    private fun mapFalseColorArgb(y: Int): Int {
        return when {
            y < 18 -> 0xFF7C1FA2.toInt()          // 欠曝死黑：深紫
            y < 42 -> 0xFF3D5AFE.toInt()          // 暗部欠曝：靛蓝紫
            y in 92..120 -> 0xFF00E676.toInt()    // 18% 灰区 (IRE ~41%)：信号绿
            y in 146..176 -> 0xFFAEEA00.toInt()   // 肤色曝光区 (IRE ~62%)：黄绿
            y in 212..231 -> 0xFFFFD600.toInt()   // 高光预警：亮黄
            y >= 232 -> 0xFFFF1744.toInt()        // 高光过曝溢出：信号红
            else -> {
                // 其余过渡灰阶保留低对比轮廓，方便构图对焦
                val g = (y * 0.62f).toInt().coerceIn(0, 255)
                (0xFF shl 24) or (g shl 16) or (g shl 8) or g
            }
        }
    }

    /**
     * 高反差黑白映射（S 型曲线拉伸，便于现场观察光比与边缘焦点）
     */
    private fun mapHighContrastBwArgb(y: Int): Int {
        val contrasted = ((y - 124) * 1.52f + 124f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (contrasted shl 16) or (contrasted shl 8) or contrasted
    }

    /**
     * 从 CameraX RGBA_8888 ImageProxy 实时生成伪色彩或高反差黑白预览 Bitmap
     * 兼容骁龙 ISP 行对齐填充 (rowStride > width * pixelStride) 并自动处理传感器旋转角度
     */
    fun processRgbaFrame(
        image: ImageProxy,
        falseColor: Boolean,
        highContrastBw: Boolean
    ): Bitmap? {
        if (!falseColor && !highContrastBw) return null
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val srcW = image.width
        val srcH = image.height
        if (srcW <= 0 || srcH <= 0) return null

        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val rotation = ((image.imageInfo.rotationDegrees % 360) + 360) % 360

        // 降采样到 ~400px 短边以保证 60fps 零卡顿实时渲染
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

                val r = buffer.get(offset).toInt() and 0xFF
                val g = buffer.get(offset + 1).toInt() and 0xFF
                val b = buffer.get(offset + 2).toInt() and 0xFF
                val luma = (77 * r + 150 * g + 29 * b) shr 8

                val mappedColor = if (falseColor) {
                    mapFalseColorArgb(luma)
                } else {
                    mapHighContrastBwArgb(luma)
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
     * 仅裁切 L 型导演框内画面，叠加当前激活滤镜与工业风设备参数水印，并写入系统相册
     */
    fun captureAndSaveFramedPhoto(
        context: Context,
        previewBitmap: Bitmap,
        cropLeftNorm: Float,
        cropTopNorm: Float,
        cropWidthNorm: Float,
        cropHeightNorm: Float,
        applyFalseColor: Boolean,
        applyHighContrastBw: Boolean,
        primaryWatermark: String,
        secondaryWatermark: String
    ): Result<String> = runCatching {
        val bw = previewBitmap.width
        val bh = previewBitmap.height
        val left = (cropLeftNorm * bw).toInt().coerceIn(0, bw - 2)
        val top = (cropTopNorm * bh).toInt().coerceIn(0, bh - 2)
        val cropW = (cropWidthNorm * bw).toInt().coerceIn(2, bw - left)
        val cropH = (cropHeightNorm * bh).toInt().coerceIn(2, bh - top)

        val cropped = Bitmap.createBitmap(previewBitmap, left, top, cropW, cropH)

        // 若开启了黑白高反差或伪色彩，将滤镜同步应用至保存成片
        val filteredBitmap = if (applyFalseColor || applyHighContrastBw) {
            val pixels = IntArray(cropW * cropH)
            cropped.getPixels(pixels, 0, cropW, 0, 0, cropW, cropH)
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
            cropped.copy(Bitmap.Config.ARGB_8888, true)
        }

        // 绘制底部硬核工业风参数水印栏
        val barHeight = max(56, (cropH * 0.095f).toInt())
        val finalH = cropH + barHeight
        val output = Bitmap.createBitmap(cropW, finalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawBitmap(filteredBitmap, 0f, 0f, null)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // 纯黑底栏 + 顶部细线分割 + 左侧信号橙色块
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

        // 右侧 REC/FRAME 角标
        val badgeText = "CINE FRAME"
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

        // 写入系统 MediaStore 相册 (Pictures/CineToolkit)
        val fileName = "CINE_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"
        val resolver = context.contentResolver
        val contentValues = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/CineToolkit"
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

        "已保存至系统相册 Pictures/CineToolkit/$fileName"
    }
}
