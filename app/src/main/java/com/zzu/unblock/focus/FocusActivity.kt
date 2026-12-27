package com.zzu.unblock.focus

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.zzu.unblock.R
import com.zzu.unblock.data.FocusSessionState
import com.zzu.unblock.data.UnblockDbHelper
import com.zzu.unblock.digest.DigestActivity
import com.zzu.unblock.logic.FocusRecap

/**
 * Start / stop a focus session.
 *
 * Owner: Fahim (M2). Task T2.1 (+ T2.4 edge cases).
 *
 * The activity never owns the timer: it renders [FocusSessionState], which the foreground
 * service updates. That is why rotating, leaving, or reopening the screen always shows the
 * same remaining time.
 */
class FocusActivity : AppCompatActivity() {

    private var selectedMinutes = FocusService.DEFAULT_MINUTES
    private var pendingStart = false
    // Guards the recovery below so a stale session is closed once, not on every refresh tick.
    private var expiryRecoveredFor = -1L

    private var quietFor = -1L
    private var quietText = ""

    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, REFRESH_MS)
        }
    }

    private lateinit var chip15: TextView
    private lateinit var chip25: TextView
    private lateinit var chip45: TextView
    private lateinit var txtTimer: TextView
    private lateinit var txtPlanned: TextView
    private lateinit var ring: ProgressRingView
    private lateinit var txtState: TextView
    private lateinit var txtStatus: TextView
    private lateinit var txtHeld: TextView
    private lateinit var txtPassed: TextView
    private lateinit var txtWarning: TextView
    private lateinit var btnStart: Button
    private lateinit var btnStop: Button

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (pendingStart) {
            pendingStart = false
            // The session itself does not require POST_NOTIFICATIONS; if the user said no,
            // the warning card explains why the ongoing/urgent notifications are invisible.
            beginSession()
            if (!granted) {
                txtWarning.visibility = View.VISIBLE
                txtWarning.text = getString(R.string.focus_notifications_off)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_focus)

        chip15 = findViewById(R.id.chip15)
        chip25 = findViewById(R.id.chip25)
        chip45 = findViewById(R.id.chip45)
        txtTimer = findViewById(R.id.txtTimer)
        txtPlanned = findViewById(R.id.txtPlanned)
        ring = findViewById(R.id.ring)
        txtState = findViewById(R.id.txtFocusState)
        txtStatus = findViewById(R.id.txtFocusStatus)
        txtHeld = findViewById(R.id.txtHeldCount)
        txtPassed = findViewById(R.id.txtPassedCount)
        txtWarning = findViewById(R.id.txtFocusWarning)
        btnStart = findViewById(R.id.btnStart)
        btnStop = findViewById(R.id.btnStop)

        val saved = savedInstanceState?.getInt(KEY_MINUTES, 0) ?: 0
        val snapshot = FocusSessionState.snapshot(this)
        selectedMinutes = when {
            saved in SUPPORTED_MINUTES -> saved
            snapshot.hasSession -> snapshot.plannedMinutes
            else -> FocusService.DEFAULT_MINUTES
        }

        chip15.setOnClickListener { chooseMinutes(15) }
        chip25.setOnClickListener { chooseMinutes(25) }
        chip45.setOnClickListener { chooseMinutes(45) }

        btnStart.setOnClickListener { startRequested() }
        btnStop.setOnClickListener { stopSession() }
        findViewById<View>(R.id.btnDigest).setOnClickListener {
            startActivity(Intent(this, DigestActivity::class.java))
        }
        txtWarning.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        render()
    }

    override fun onResume() {
        super.onResume()
        render()
        handler.removeCallbacks(refresh)
        handler.post(refresh)
    }

    override fun onPause() {
        handler.removeCallbacks(refresh)
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(KEY_MINUTES, selectedMinutes)
        super.onSaveInstanceState(outState)
    }

    private fun chooseMinutes(minutes: Int) {
        if (FocusSessionState.snapshot(this).isRunning) return
        selectedMinutes = minutes
        render()
    }

    private fun startRequested() {
        if (FocusSessionState.snapshot(this).isRunning) {
            render()
            return
        }

        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED

        if (needsPermission) {
            pendingStart = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            beginSession()
        }
    }

    private fun beginSession() {
        val intent = Intent(this, FocusService::class.java)
            .setAction(FocusService.ACTION_START)
            .putExtra(FocusService.EXTRA_PLANNED_MINUTES, selectedMinutes)
        ContextCompat.startForegroundService(this, intent)
        // The service writes state synchronously; give it a moment, then show the running UI.
        handler.postDelayed({ render() }, 250L)
    }

    private fun stopSession() {
        val intent = Intent(this, FocusService::class.java).setAction(FocusService.ACTION_STOP)
        startService(intent)
        handler.postDelayed({ render() }, 250L)
    }

    private fun render() {
        val snapshot = FocusSessionState.snapshot(this)
        val running = snapshot.isRunning
        val finished = snapshot.hasSession && !running

        if (running) {
            selectedMinutes = snapshot.plannedMinutes
        }

        // If the process or the phone died while a session was running, the service may never
        // have ticked past zero. Close that stale row through the service so the screen moves
        // from a frozen RUNNING 00:00 to FINISHED with the real counts.
        if (running && snapshot.remainingMs() <= 0L && expiryRecoveredFor != snapshot.sessionId) {
            expiryRecoveredFor = snapshot.sessionId
            startService(Intent(this, FocusService::class.java).setAction(FocusService.ACTION_STOP))
            handler.postDelayed({ render() }, 250L)
        }

        chip15.text = getString(R.string.focus_min_15)
        chip25.text = getString(R.string.focus_min_25)
        chip45.text = getString(R.string.focus_min_45)
        paintChip(chip15, 15, running)
        paintChip(chip25, 25, running)
        paintChip(chip45, 45, running)

        when {
            running -> {
                val remaining = snapshot.remainingMs()
                txtTimer.text = FocusService.formatRemaining(remaining)
                val plannedMs = snapshot.plannedMinutes * 60_000f
                if (plannedMs > 0f) ring.setProgress(remaining / plannedMs)
                txtStatus.text = getString(R.string.focus_status_running)
                setStatePill(R.string.focus_state_running, runningPill = true)
                val rows = UnblockDbHelper(this).notificationsForSession(snapshot.sessionId)
                txtHeld.text = rows.count { it.isHeld }.toString()
                txtPassed.text = rows.count { !it.isHeld }.toString()
            }

            finished -> {
                txtTimer.text = "00:00"
                ring.setProgress(0f)
                txtStatus.text = getString(
                    R.string.focus_status_finished_counts,
                    snapshot.held,
                    snapshot.passed,
                    longestQuiet(snapshot)
                )
                setStatePill(R.string.focus_state_finished, runningPill = false)
                txtHeld.text = snapshot.held.toString()
                txtPassed.text = snapshot.passed.toString()
            }

            else -> {
                txtTimer.text = FocusService.formatRemaining(selectedMinutes * 60_000L)
                ring.setProgress(1f, animate = false)
                txtStatus.text = getString(R.string.focus_status_idle)
                setStatePill(R.string.focus_state_idle, runningPill = false)
                txtHeld.text = "0"
                txtPassed.text = "0"
            }
        }

        txtPlanned.text = getString(R.string.focus_of_min, selectedMinutes)

        btnStart.isEnabled = !running
        btnStart.alpha = if (running) 0.5f else 1f
        btnStart.text = if (running) {
            getString(R.string.focus_state_running)
        } else {
            getString(R.string.focus_start_minutes, selectedMinutes)
        }
        btnStop.isEnabled = running
        btnStop.alpha = if (running) 1f else 0.4f

        updateWarning(running)
    }

    /** Read once per finished session, not on every refresh. */
    private fun longestQuiet(s: FocusSessionState.Snapshot): String {
        if (quietFor != s.sessionId) {
            val passedAt = UnblockDbHelper(this).notificationsForSession(s.sessionId)
                .filter { !it.isHeld }.map { it.postedAt }
            quietText = FocusRecap.minutesText(
                FocusRecap.longestQuietMs(s.startedAt, s.endedAt, passedAt)
            )
            quietFor = s.sessionId
        }
        return quietText
    }

    private fun paintChip(chip: TextView, minutes: Int, running: Boolean) {
        val selected = minutes == selectedMinutes
        chip.setBackgroundResource(
            if (selected) R.drawable.bg_pill_active else R.drawable.bg_pill
        )
        chip.setTextColor(
            ContextCompat.getColor(
                this,
                if (selected) R.color.white else R.color.unblock_text_muted
            )
        )
        chip.isEnabled = !running
        chip.alpha = if (running) 0.55f else 1f
    }

    private fun setStatePill(textRes: Int, runningPill: Boolean) {
        txtState.setText(textRes)
        txtState.setBackgroundResource(
            if (runningPill) R.drawable.bg_banner_on else R.drawable.bg_pill
        )
        txtState.setTextColor(
            ContextCompat.getColor(
                this,
                if (runningPill) R.color.unblock_success else R.color.unblock_text_muted
            )
        )
    }

    private fun updateWarning(running: Boolean) {
        val listenerOn = NotificationManagerCompat
            .getEnabledListenerPackages(this)
            .contains(packageName)
        val notificationsOn = NotificationManagerCompat.from(this).areNotificationsEnabled()

        when {
            !notificationsOn -> {
                txtWarning.visibility = View.VISIBLE
                txtWarning.text = getString(R.string.focus_notifications_off)
            }

            !listenerOn -> {
                txtWarning.visibility = View.VISIBLE
                txtWarning.text = getString(R.string.focus_access_off)
            }

            else -> txtWarning.visibility = View.GONE
        }
        // While running the card is informational; tapping it still opens the settings page.
        txtWarning.isClickable = !listenerOn || !notificationsOn || running
    }

    companion object {
        private const val KEY_MINUTES = "selected_minutes"
        private const val REFRESH_MS = 1_000L
        private val SUPPORTED_MINUTES = setOf(15, 25, 45)
    }
}
