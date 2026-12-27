package com.zzu.unblock.stats

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.zzu.unblock.R
import com.zzu.unblock.data.UnblockDbHelper
import java.util.Calendar

/**
 * How the week went: held vs passed, top interrupting apps, average session length.
 *
 * Owner: Akib (M5). Tasks T5.2, T5.5, T5.6.
 * Fallback pass by NK, 2 Dec: per-day counts feed the chart, average session length.
 */
class StatsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_stats)

        val db = UnblockDbHelper(this)
        val now = System.currentTimeMillis()
        val since = now - 7L * 24 * 60 * 60 * 1000

        val held = db.countHeld(since)
        val passed = db.countPassed(since)
        findViewById<TextView>(R.id.txtStatsSummary).text =
            "Last 7 days — held: $held, passed: $passed"

        // One bar per day, oldest first, so the chart tells the same story as the digest.
        val perDay = IntArray(7)
        val passedPerDay = IntArray(7)
        val dayStarts = LongArray(7)
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -6)
        }
        for (i in 0..6) {
            val start = cal.timeInMillis
            val end = start + 24 * 60 * 60 * 1000
            dayStarts[i] = start
            val rows = db.notificationsBetween(start, end - 1)
            perDay[i] = rows.count { it.isHeld }
            passedPerDay[i] = rows.size - perDay[i]
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        findViewById<BarChartView>(R.id.chart).apply {
            setDays(BarChartView.lastSevenDayLabels())
            setValues(perDay, passedPerDay)
        }

        // T5.7 (NK, 3 Dec): one line that says how much quiet time the week actually bought.
        val weekMinutes = db.recentSessions(20)
            .mapNotNull { (start, end) ->
                if (end == null || start < since) null else ((end - start) / 60_000L).toInt()
            }
            .sum()
        val busiestIndex = perDay.indices.maxByOrNull { perDay[it] } ?: 6
        val extra = findViewById<TextView>(R.id.txtStatsExtra)
        extra.text = if (weekMinutes == 0 && perDay.all { it == 0 }) {
            getString(R.string.stats_extra_empty)
        } else {
            getString(
                R.string.stats_extra_fmt,
                weekMinutes,
                BarChartView.lastSevenDayLabels()[busiestIndex]
            )
        }

        val average = averageSessionMinutes(db)
        val top = db.topApps(since)
        findViewById<TextView>(R.id.txtTopApps).text = buildString {
            if (average > 0) {
                append("Average session: ").append(average).append(" min\n\n")
            }
            if (top.isEmpty()) {
                append(getString(R.string.stats_no_data))
            } else {
                top.forEach { (label, count) ->
                    append(label).append(" — ").append(count)
                        .append(if (count == 1) " notification\n" else " notifications\n")
                }
            }
        }.trim()
    }

    /** T5.2: only finished sessions count; a session killed with the app is not a duration. */
    private fun averageSessionMinutes(db: UnblockDbHelper): Int {
        val finished = db.recentSessions(7).mapNotNull { (start, end) ->
            end?.let { (it - start) / 60_000L }
        }.filter { it >= 0 }
        if (finished.isEmpty()) return 0
        return (finished.average()).toInt()
    }
}
