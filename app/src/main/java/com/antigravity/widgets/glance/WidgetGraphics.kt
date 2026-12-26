package com.antigravity.widgets.glance

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import com.antigravity.widgets.model.DotState
import com.antigravity.widgets.model.WidgetNode

/**
 * Shared color parsing & high-DPI Bitmap canvas renderers so Android Jetpack Glance
 * Home Screen widgets can render crisp Ring Gauges, Multi-Week Dot Matrices, and Pie Charts
 * identically to the Compose live preview without RemoteViews layout limitations.
 */
object WidgetGraphics {

    fun parseHexColor(hex: String?, fallback: Color): Color {
        val argb = parseHexArgb(hex) ?: return fallback
        return Color(argb)
    }

    fun parseHexArgb(hex: String?): Int? {
        if (hex.isNullOrBlank()) return null
        val clean = hex.trim().removePrefix("#")
        return when (clean.length) {
            6 -> runCatching { (0xFF000000L or clean.toLong(16)).toInt() }.getOrNull()
            8 -> runCatching { clean.toLong(16).toInt() }.getOrNull()
            else -> null
        }
    }

    fun renderRingGaugeBitmap(node: WidgetNode.RingGauge, scale: Float = 3f): Bitmap? = runCatching {
        val px = (node.sizeDp.coerceIn(48, 160) * scale).toInt()
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888) ?: return null
        val canvas = Canvas(bmp)
        val strokePx = node.strokeDp.coerceIn(3, 16) * scale
        val pad = strokePx / 2f + 2f * scale
        val oval = RectF(pad, pad, px - pad, px - pad)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            strokeCap = Paint.Cap.ROUND
            color = parseHexArgb(node.trackHex) ?: 0xFFE8E8EC.toInt()
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            strokeCap = Paint.Cap.ROUND
            color = parseHexArgb(node.colorHex) ?: 0xFFE05344.toInt()
        }

        canvas.drawArc(oval, 0f, 360f, false, trackPaint)
        val sweep = 360f * node.progress.coerceIn(0f, 1f)
        if (sweep > 0f) {
            canvas.drawArc(oval, -90f, sweep, false, fillPaint)
        }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = parseHexArgb(node.textHex) ?: 0xFF111827.toInt()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = (px * (if (node.centerText.length >= 3) 0.28f else 0.34f))
        }
        val centerY = px / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(node.centerText, px / 2f, centerY, textPaint)
        bmp
    }.getOrNull()

    fun renderDotMatrixBitmap(node: WidgetNode.DotMatrix, scale: Float = 3f): Bitmap? = runCatching {
        val cols = node.columnHeaders.size.coerceAtLeast(1)
        val rows = node.rows.size.coerceAtLeast(1)
        val hasLabels = node.rows.any { it.label.isNotBlank() }

        val labelColW = if (hasLabels) 46f * scale else 0f
        val cellW = 24f * scale
        val cellH = 22f * scale
        val headerH = 18f * scale
        val width = (labelColW + cols * cellW + 4f * scale).toInt().coerceAtLeast(64)
        val height = (headerH + rows * cellH + 4f * scale).toInt().coerceAtLeast(48)

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) ?: return null
        val canvas = Canvas(bmp)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = parseHexArgb(node.labelHex) ?: 0xFFF9D0DE.toInt()
            textSize = 9.5f * scale
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = parseHexArgb(node.labelHex) ?: 0xFFF9D0DE.toInt()
            textSize = 9f * scale
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        node.columnHeaders.forEachIndexed { c, hdr ->
            val cx = labelColW + c * cellW + cellW / 2f
            canvas.drawText(hdr, cx, 12f * scale, headerPaint)
        }

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f * scale
            color = parseHexArgb(node.todayHex) ?: 0xFFFFFFFF.toInt()
        }
        val radius = 7.2f * scale

        node.rows.forEachIndexed { r, row ->
            val cy = headerH + r * cellH + cellH / 2f
            if (hasLabels && row.label.isNotBlank()) {
                val ty = cy - (labelPaint.descent() + labelPaint.ascent()) / 2f
                canvas.drawText(row.label, 2f * scale, ty, labelPaint)
            }
            row.dots.forEachIndexed { c, st ->
                val cx = labelColW + c * cellW + cellW / 2f
                when (st) {
                    DotState.PAST -> {
                        dotPaint.color = parseHexArgb(node.pastHex) ?: 0xFFC23B72.toInt()
                        canvas.drawCircle(cx, cy, radius, dotPaint)
                    }
                    DotState.DONE -> {
                        dotPaint.color = parseHexArgb(node.doneHex) ?: 0xFFF6B3A8.toInt()
                        canvas.drawCircle(cx, cy, radius, dotPaint)
                    }
                    DotState.TODAY -> {
                        dotPaint.color = parseHexArgb(node.doneHex) ?: 0xFFF6B3A8.toInt()
                        canvas.drawCircle(cx, cy, radius - 1.2f * scale, dotPaint)
                        canvas.drawCircle(cx, cy, radius, ringPaint)
                    }
                    DotState.TARGET -> {
                        dotPaint.color = parseHexArgb(node.targetHex) ?: 0xFFFDE68A.toInt()
                        canvas.drawCircle(cx, cy, radius, dotPaint)
                    }
                    DotState.EMPTY -> {
                        dotPaint.color = parseHexArgb(node.emptyHex) ?: 0xFF7A1241.toInt()
                        canvas.drawCircle(cx, cy, radius * 0.72f, dotPaint)
                    }
                }
            }
        }
        bmp
    }.getOrNull()

    fun renderPieChartBitmap(node: WidgetNode.PieChart, scale: Float = 3f): Bitmap? = runCatching {
        val px = (node.sizeDp.coerceIn(48, 160) * scale).toInt()
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888) ?: return null
        val canvas = Canvas(bmp)
        val total = node.slices.sumOf { it.value.toDouble() }.toFloat().coerceAtLeast(0.001f)
        val pad = 2f * scale
        val oval = RectF(pad, pad, px - pad, px - pad)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val sepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * scale
            color = parseHexArgb(node.separatorHex) ?: 0xFFEFF6FF.toInt()
        }

        var startAngle = -90f
        node.slices.forEach { slice ->
            val sweep = 360f * (slice.value.coerceAtLeast(0f) / total)
            fillPaint.color = parseHexArgb(slice.colorHex) ?: 0xFF2563EB.toInt()
            canvas.drawArc(oval, startAngle, sweep, true, fillPaint)
            canvas.drawArc(oval, startAngle, sweep, true, sepPaint)
            startAngle += sweep
        }

        if (node.donutRatio > 0.05f) {
            fillPaint.color = parseHexArgb(node.separatorHex) ?: 0xFFEFF6FF.toInt()
            canvas.drawCircle(px / 2f, px / 2f, (px / 2f) * node.donutRatio.coerceIn(0.1f, 0.75f), fillPaint)
        }
        bmp
    }.getOrNull()
}
