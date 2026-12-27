package com.zzu.unblock

import android.Manifest
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.zzu.unblock.data.FocusSessionState
import com.zzu.unblock.data.UnblockDbHelper
import com.zzu.unblock.digest.DigestActivity
import com.zzu.unblock.focus.FocusService
import com.zzu.unblock.focus.FocusActivity
import com.zzu.unblock.rules.RulesActivity
import com.zzu.unblock.stats.StatsActivity
import java.util.Calendar

/**
 * Landing screen: permission wizard + navigation. This is the app's front door.
 *
 * Owner: Siam (M1, task T1.3) for the permission part;
 *         everyone else: your own row goes to your own screen.
 */
class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        findViewById<View>(R.id.btnOpenSettings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        findViewById<View>(R.id.btnFocus).setOnClickListener {
            startActivity(Intent(this, FocusActivity::class.java))
        }
        findViewById<View>(R.id.btnDigest).setOnClickListener {
            startActivity(Intent(this, DigestActivity::class.java))
        }
        findViewById<View>(R.id.btnStats).setOnClickListener {
            startActivity(Intent(this, StatsActivity::class.java))
        }
        findViewById<View>(R.id.btnRules).setOnClickListener {
            startActivity(Intent(this, RulesActivity::class.java))
        }
        findViewById<View>(R.id.btnCredits).setOnClickListener {
            startActivity(Intent(this, CreditsActivity::class.java))
        }

        enterStaggered()
    }

    /** One soft entrance: the cards arrive in reading order instead of all at once. */
    private fun enterStaggered() {
        val content = findViewById<View>(R.id.homeContent) as android.view.ViewGroup
        val lift = 18f * resources.displayMetrics.density
        for (i in 0 until content.childCount) {
            val child = content.getChildAt(i)
            child.alpha = 0f
            child.translationY = lift
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(40L * i)
                .setDuration(320L)
                .start()
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionBanner()
        updateTodayStrip()
    }

    /**
     * T1.3 extra (NK, 2 Dec): the home screen answers "what happened today?" without a tap.
     * Counts come from the same database the digest reads, so the numbers always agree.
     */
    private fun updateTodayStrip() {
        val db = UnblockDbHelper(this)
        // A session killed with the app must not show as "running" any more. The saved snapshot
        // is past its planned end, so the open database row is closed here (M2 recovery path).
        val focus = FocusSessionState.snapshot(this)
        if (focus.isRunning && focus.remainingMs() <= 0L) {
            db.closeOpenSessions(at = focus.plannedEndAt)
        }
        val midnight = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        countUp(findViewById(R.id.txtHeldToday), db.countHeld(midnight))
        countUp(findViewById(R.id.txtPassedToday), db.countPassed(midnight))

        val focusMinutes = db.recentSessions(20)
            .filter { (start, _) -> start >= midnight }
            .sumOf { (start, end) -> ((end ?: System.currentTimeMillis()) - start) / 60_000L }
        countUp(findViewById(R.id.txtFocusToday), focusMinutes.toInt(), suffix = " min")

        val last = db.lastSessionSummary()
        findViewById<TextView>(R.id.txtLastSession).text =
            if (last == null) getString(R.string.today_last_none)
            else getString(R.string.today_last_fmt, last.minutes, last.held, last.passed)

        val running = db.currentSessionId() > 0
        findViewById<TextView>(R.id.txtTodayStatus).text =
            getString(if (running) R.string.today_running else R.string.today_idle)
    }

    /** Small motion, not decoration: the number counts up once when the screen opens. */
    private fun countUp(view: TextView, target: Int, suffix: String = "") {
        val from = view.tag as? Int ?: 0
        if (from == target) return
        view.tag = target
        ValueAnimator.ofInt(from, target).apply {
            duration = 520L
            addUpdateListener { view.text = "${it.animatedValue}$suffix" }
            start()
        }
    }

    /**
     * T1.3 permission wizard: the card explains what is read, the button opens the system
     * listener page, and onResume flips the red/green banner within a second of the user
     * returning. No notification content ever leaves the device.
     */
    private fun updatePermissionBanner() {
        val enabled = NotificationManagerCompat
            .getEnabledListenerPackages(this)
            .contains(packageName)

        val banner = findViewById<TextView>(R.id.txtPermission)
        val button = findViewById<TextView>(R.id.btnOpenSettings)

        if (enabled) {
            banner.text = getString(R.string.permission_on)
            banner.setBackgroundResource(R.drawable.bg_banner_on)
            banner.setTextColor(ContextCompat.getColor(this, R.color.unblock_success))
            button.text = getString(R.string.open_settings_again)
        } else {
            banner.text = getString(R.string.permission_off)
            banner.setBackgroundResource(R.drawable.bg_banner_off)
            banner.setTextColor(ContextCompat.getColor(this, R.color.unblock_accent))
            button.text = getString(R.string.open_settings)
        }
    }
}
