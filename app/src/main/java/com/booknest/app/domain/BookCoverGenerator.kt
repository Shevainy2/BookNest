package com.booknest.app.domain

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * Draws an original "clothbound" cover for books that do not ship a cover image.
 * It is deterministic for the same title, so re-imports keep a consistent appearance.
 */
object BookCoverGenerator {
    private val palettes = listOf(
        intArrayOf(0xFF2D1B45.toInt(), 0xFF6C4A8A.toInt(), 0xFFE2BC7C.toInt()),
        intArrayOf(0xFF17343A.toInt(), 0xFF2E6261.toInt(), 0xFFE8C894.toInt()),
        intArrayOf(0xFF4B241C.toInt(), 0xFF92543A.toInt(), 0xFFF2D29A.toInt()),
        intArrayOf(0xFF1F2F49.toInt(), 0xFF4C6388.toInt(), 0xFFE8C78C.toInt()),
        intArrayOf(0xFF3B1F2B.toInt(), 0xFF7B4050.toInt(), 0xFFE9C78D.toInt()),
        intArrayOf(0xFF2D3320.toInt(), 0xFF5C6740.toInt(), 0xFFE4C27F.toInt()),
        intArrayOf(0xFF282334.toInt(), 0xFF574F80.toInt(), 0xFFDCB979.toInt())
    )

    fun generate(seed: String, title: String, author: String, target: File): File {
        target.parentFile?.mkdirs()
        val width = 480
        val height = 720
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val palette = palettes[abs(seed.hashCode()) % palettes.size]
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), palette[0], palette[1], Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(width * 0.74f, height * 0.2f, width * 0.78f,
                intArrayOf(0x55FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glow)

        // Decorative geometric "chapter" frame and ornaments.
        val ornament = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette[2]
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(24f, 24f, width - 24f, height - 24f, 24f, 24f, ornament)
        ornament.alpha = 90
        canvas.drawRoundRect(34f, 34f, width - 34f, height - 34f, 18f, 18f, ornament)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette[2]
            alpha = 190
            strokeWidth = 2f
        }
        canvas.drawLine(width * 0.5f, 152f, width * 0.5f, 226f, line)
        canvas.drawCircle(width * 0.5f, 120f, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette[2] })
        canvas.drawCircle(width * 0.5f - 30f, 132f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette[2]; alpha = 150 })
        canvas.drawCircle(width * 0.5f + 30f, 132f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette[2]; alpha = 150 })

        // A small stylised open book.
        val book = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette[2]
            alpha = 210
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val cx = width / 2f
        val by = 228f
        val path = android.graphics.Path().apply {
            moveTo(cx - 46f, by)
            quadTo(cx - 18f, by - 13f, cx, by + 3f)
            quadTo(cx + 18f, by - 13f, cx + 46f, by)
            lineTo(cx + 46f, by + 28f)
            quadTo(cx + 18f, by + 16f, cx, by + 33f)
            quadTo(cx - 18f, by + 16f, cx - 46f, by + 28f)
            close()
        }
        canvas.drawPath(path, book)
        canvas.drawLine(cx, by + 3f, cx, by + 33f, book)

        // Title, fitted into the available text block.
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 246, 231)
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val maxTitleWidth = width - 96f
        var titleSize = 52f
        var lines: List<String>
        do {
            titlePaint.textSize = titleSize
            lines = wrapText(title, titlePaint, maxTitleWidth).take(5)
            titleSize -= 2f
        } while (titleSize > 28f && (lines.size > 4 || lines.any { titlePaint.measureText(it) > maxTitleWidth }))
        titlePaint.textSize = titleSize
        val titleStartY = 342f
        val lineStep = titleSize * 1.25f
        lines.forEachIndexed { index, text ->
            canvas.drawText(text, cx, titleStartY + index * lineStep, titlePaint)
        }

        val authorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette[2]
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            textSize = 28f
        }
        val authorText = author.trim().ifBlank { "BookNest" }.uppercase()
        canvas.drawText(fitLine(authorText, authorPaint, width - 110f), cx, height - 92f, authorPaint)
        val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette[2]; alpha = 130; strokeWidth = 2f }
        canvas.drawLine(cx - 55f, height - 128f, cx + 55f, height - 128f, rule)

        FileOutputStream(target).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out) }
        bitmap.recycle()
        return target
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return listOf("Без названия")
        val result = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth || current.isEmpty()) {
                current = candidate
            } else {
                result += current
                current = word
            }
        }
        if (current.isNotEmpty()) result += current
        return result
    }

    private fun fitLine(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 4 && paint.measureText(text.substring(0, end) + "…") > maxWidth) end--
        return text.substring(0, end).trimEnd() + "…"
    }
}
