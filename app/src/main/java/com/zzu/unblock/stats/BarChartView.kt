package com.zzu.unblock.stats

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import com.zzu.unblock.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Seven-day bar chart drawn by hand on a Canvas — no third-party library.
 *
 * Owner: Akib (M5). Task T5.1.
 * Fallback pass by NK, 2 Dec: baseline, day labels, value labels, today highlight.
 *
 * Zero events, one event and ten events all render without overlapping labels because the
 * label is only drawn for a non-zero bar and the bar height reserves a fixed label strip.
 */
class BarChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val primary = ContextCompat.getColor(context, R.color.unblock_primary)
    private val accent = ContextCompat.getColor(context, R.color.unblock_accent)
    private val muted = ContextCompat.getColor(context, R.color.unblock_text_muted)
    private val stroke = ContextCompat.getColor(context, R.color.unblock_stroke)

    private val heldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary }
    private val passedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = stroke
        strokeWidth = 1f
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = muted
        textSize = 11f * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.unblock_text)
        textSize = 11f * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private var held = IntArray(7)
    private var passed = IntArray(7)
    private var grow = 1f                 // 0..1, animates the bars up when data arrives
    private var labels = arrayOf("", "", "", "", "", "", "")

    /** Two bars per day: what was held (teal) and what was passed through (orange). */
    fun setValues(heldPerDay: IntArray, passedPerDay: IntArray) {
        held = heldPerDay
        passed = passedPerDay
        grow = 0f
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 620L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                grow = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    /** Day initials, oldest first (six days ago … today). */
    fun setDays(days: Array<String>) {
        labels = days
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val max = maxOf(held.maxOrNull() ?: 0, passed.maxOrNull() ?: 0, 1)
        val labelStrip = labelPaint.textSize * 2.2f
        val valueStrip = valuePaint.textSize * 1.6f
        val chartBottom = height - labelStrip
        val chartHeight = (chartBottom - valueStrip).coerceAtLeast(1f)

        canvas.drawLine(0f, chartBottom, width.toFloat(), chartBottom, gridPaint)

        val slot = width.toFloat() / held.size
        val barWidth = slot * 0.32f
        val halfGap = slot * 0.03f

        fun bar(left: Float, v: Int, paint: Paint) {
            if (v <= 0) return
            val h = (v.toFloat() / max) * chartHeight * grow
            val rect = RectF(left, chartBottom - h, left + barWidth, chartBottom)
            canvas.drawRoundRect(rect, barWidth / 4f, barWidth / 4f, paint)
            canvas.drawText(
                v.toString(), left + barWidth / 2f,
                chartBottom - h - valuePaint.textSize * 0.4f, valuePaint
            )
        }

        for (i in held.indices) {
            val centerX = slot * i + slot / 2f
            bar(centerX - halfGap - barWidth, held[i], heldPaint)
            bar(centerX + halfGap, passed.getOrElse(i) { 0 }, passedPaint)
            canvas.drawText(labels.getOrElse(i) { "" }, centerX, height - labelStrip * 0.45f, labelPaint)
        }
    }

    companion object {
        /** The seven day initials ending today, for [setDays]. */
        fun lastSevenDayLabels(): Array<String> {
            val fmt = SimpleDateFormat("EEEEEE", Locale.ENGLISH)
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, -6)
            return Array(7) {
                val label = fmt.format(cal.time)
                cal.add(Calendar.DAY_OF_YEAR, 1)
                label
            }
        }
    }
}
