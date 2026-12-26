package com.example.studytimer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import java.time.LocalDate

/** Compact, accessible 7-day study trend shown on the timer dashboard. */
class OverviewWeekView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var days = List(7) { 0L }
    private val label = listOf("一", "二", "三", "四", "五", "六", "日")

    fun setDays(values: List<Long>) {
        days = if (values.size == 7) values else List(7) { 0L }
        contentDescription = "最近七天学习时长：" + days.joinToString("，") { "${it / 60} 分钟" }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val density = resources.displayMetrics.density
        val maxValue = (days.maxOrNull() ?: 0L).coerceAtLeast(1)
        val spacing = width / 7f
        val barWidth = minOf(spacing * 0.42f, 30 * density)
        val top = 7 * density
        val bottom = height - 21 * density
        val today = LocalDate.now()
        for (i in 0..6) {
            val x = spacing * (i + 0.5f)
            val h = ((bottom - top) * (days[i].toDouble() / maxValue)).toFloat().coerceAtLeast(3 * density)
            paint.color = resources.getColor(R.color.divider, null)
            canvas.drawRoundRect(RectF(x - barWidth / 2, top, x + barWidth / 2, bottom), 5 * density, 5 * density, paint)
            paint.color = if (i == 6) resources.getColor(R.color.blue_primary_dark, null) else resources.getColor(R.color.blue_primary_light, null)
            if (days[i] > 0) canvas.drawRoundRect(RectF(x - barWidth / 2, bottom - h, x + barWidth / 2, bottom), 5 * density, 5 * density, paint)
            paint.textSize = 11 * resources.displayMetrics.scaledDensity
            paint.textAlign = Paint.Align.CENTER
            paint.color = resources.getColor(R.color.text_secondary, null)
            val date = today.minusDays((6 - i).toLong())
            canvas.drawText(label[date.dayOfWeek.value - 1], x, height - 5 * density, paint)
        }
    }
}

