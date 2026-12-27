package com.zzu.unblock.rules

import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.zzu.unblock.R
import com.zzu.unblock.data.UnblockDbHelper
import com.zzu.unblock.logic.QuietHours
import com.zzu.unblock.logic.RulePreview
import java.util.Calendar

/**
 * Allow-list, custom urgent words and quiet hours.
 *
 * Owner: Akib (M5). Task T5.3.
 * Fallback pass by NK, 2 Dec: installed apps with icons, tap to allow or hold,
 * keyword editor, quiet-hours window. All three are read by NotificationCollector
 * through the same `rule` table, so the screen and the engine cannot disagree.
 */
class RulesActivity : AppCompatActivity() {

    private data class AppRow(
        val packageName: String,
        val label: String,
        val icon: Drawable?,
        var allowed: Boolean
    )

    private lateinit var db: UnblockDbHelper
    private val apps = mutableListOf<AppRow>()
    private lateinit var summary: TextView
    private lateinit var appsContainer: LinearLayout
    private lateinit var keywordsContainer: LinearLayout
    private lateinit var noKeywords: TextView
    private lateinit var input: EditText
    private lateinit var quietWindow: TextView
    private lateinit var quietState: TextView
    private lateinit var quietClear: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_rules)

        db = UnblockDbHelper(this)
        summary = findViewById(R.id.txtAllowed)
        appsContainer = findViewById(R.id.listApps)
        keywordsContainer = findViewById(R.id.listKeywords)
        noKeywords = findViewById(R.id.txtNoKeywords)
        input = findViewById(R.id.inputKeyword)
        quietWindow = findViewById(R.id.txtQuietWindow)
        quietState = findViewById(R.id.txtQuietState)
        quietClear = findViewById(R.id.btnQuietClear)

        findViewById<Button>(R.id.btnAddKeyword).setOnClickListener { addKeyword() }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { addKeyword(); true } else false
        }

        findViewById<View>(R.id.cardQuiet).setOnClickListener { pickQuietHours() }
        quietClear.setOnClickListener { saveQuietHours(null) }

        findViewById<View>(R.id.cardKnock).setOnClickListener {
            if (db.rules(UnblockDbHelper.RULE_KNOCK).isEmpty()) {
                db.addRule(UnblockDbHelper.RULE_KNOCK, "on")
            } else {
                db.removeRule(UnblockDbHelper.RULE_KNOCK, "on")
            }
            renderKnock()
        }

        findViewById<View>(R.id.cardCrowd).setOnClickListener {
            if (db.rules(UnblockDbHelper.RULE_CROWD_OFF).isEmpty()) {
                db.addRule(UnblockDbHelper.RULE_CROWD_OFF, "off")
            } else {
                db.removeRule(UnblockDbHelper.RULE_CROWD_OFF, "off")
            }
            renderCrowd()
        }

        // Rule preview: what this word would have changed in the last seven days.
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = previewWord(s?.toString().orEmpty())
        })

        renderKnock()
        renderCrowd()
        renderPeople()
        loadApps()
        renderKeywords()
        renderQuietHours()
    }

    // ------------------------------------------------------------------ apps

    private fun loadApps() {
        val allowed = db.rules(UnblockDbHelper.RULE_ALLOWED_APP).toSet()
        val pm = packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val seen = mutableSetOf<String>()

        pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
            .mapNotNull { it.activityInfo?.applicationInfo }
            .filter { it.packageName != packageName && it.packageName != "com.android.shell" }
            .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }
            .forEach { info ->
                if (!seen.add(info.packageName)) return@forEach
                apps += AppRow(
                    packageName = info.packageName,
                    label = pm.getApplicationLabel(info).toString(),
                    icon = runCatching { pm.getApplicationIcon(info) }.getOrNull(),
                    allowed = info.packageName in allowed
                )
            }

        appsContainer.removeAllViews()
        val inflater = LayoutInflater.from(this)
        apps.forEach { app ->
            val row = inflater.inflate(R.layout.item_app_rule, appsContainer, false)
            row.findViewById<TextView>(R.id.txtAppName).text = app.label
            row.findViewById<ImageView>(R.id.imgAppIcon).setImageDrawable(app.icon)
            bindState(row, app.allowed)
            row.setOnClickListener {
                app.allowed = !app.allowed
                if (app.allowed) {
                    db.addRule(UnblockDbHelper.RULE_ALLOWED_APP, app.packageName)
                } else {
                    db.removeRule(UnblockDbHelper.RULE_ALLOWED_APP, app.packageName)
                }
                bindState(row, app.allowed)
                renderSummary()
            }
            appsContainer.addView(row)
        }
        renderSummary()
    }

    private fun bindState(row: View, allowed: Boolean) {
        val state = row.findViewById<TextView>(R.id.txtState)
        state.text = getString(if (allowed) R.string.rule_state_allowed else R.string.rule_state_held)
        state.setTextColor(getColor(if (allowed) R.color.white else R.color.unblock_text_muted))
        state.setBackgroundResource(if (allowed) R.drawable.bg_pill_active else R.drawable.bg_pill)
    }

    private fun renderSummary() {
        val count = apps.count { it.allowed }
        summary.text = when (count) {
            0 -> getString(R.string.rules_none_allowed)
            1 -> "1 app always passes. The rest waits for the digest."
            else -> "$count apps always pass. The rest waits for the digest."
        }
    }

    // ------------------------------------------------------------------ knock and people

    private fun renderKnock() =
        renderSwitch(R.id.txtKnockState, db.rules(UnblockDbHelper.RULE_KNOCK).isNotEmpty())

    private fun renderCrowd() =
        renderSwitch(R.id.txtCrowdState, db.rules(UnblockDbHelper.RULE_CROWD_OFF).isEmpty())

    private fun previewWord(word: String) {
        val view = findViewById<TextView>(R.id.txtWordPreview)
        view.visibility = if (word.trim().length < 2) View.GONE else View.VISIBLE
        // Takes the place of the hint, so the field does not slide under the keyboard.
        findViewById<View>(R.id.txtWordHint).visibility =
            if (view.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        val r = RulePreview.forWord(word, db.history())
        view.text = getString(R.string.preview_word, word.trim(), r.wouldPass, r.held)
    }

    private fun renderSwitch(id: Int, on: Boolean) {
        findViewById<TextView>(id).apply {
            text = getString(if (on) R.string.knock_on else R.string.knock_off)
            setTextColor(getColor(if (on) R.color.white else R.color.unblock_text_muted))
            setBackgroundResource(if (on) R.drawable.bg_pill_active else R.drawable.bg_pill)
        }
    }

    private fun renderPeople() {
        val container = findViewById<LinearLayout>(R.id.listPeople)
        container.removeAllViews()
        listOf(
            UnblockDbHelper.RULE_PERSON_PASS to R.string.people_passes,
            UnblockDbHelper.RULE_PERSON_WAIT to R.string.people_waits
        ).forEach { (type, label) ->
            db.rules(type).sorted().forEach { name ->
                val row = LayoutInflater.from(this).inflate(R.layout.item_keyword, container, false)
                row.findViewById<TextView>(R.id.txtKeyword).text = getString(label, name)
                row.findViewById<View>(R.id.btnRemove).setOnClickListener {
                    db.removeRule(type, name)
                    renderPeople()
                }
                container.addView(row)
            }
        }
    }

    // ------------------------------------------------------------------ keywords

    private fun addKeyword() {
        val word = input.text.toString().trim()
        if (word.isEmpty()) return
        val existing = db.rules(UnblockDbHelper.RULE_KEYWORD)
        if (existing.any { it.equals(word, ignoreCase = true) }) {
            Toast.makeText(this, "Already on the list", Toast.LENGTH_SHORT).show()
            return
        }
        db.addRule(UnblockDbHelper.RULE_KEYWORD, word.lowercase())
        input.setText("")
        renderKeywords()
    }

    private fun renderKeywords() {
        val words = db.rules(UnblockDbHelper.RULE_KEYWORD).sorted()
        keywordsContainer.removeAllViews()
        val inflater = LayoutInflater.from(this)
        words.forEach { word ->
            val row = inflater.inflate(R.layout.item_keyword, keywordsContainer, false)
            row.findViewById<TextView>(R.id.txtKeyword).text = word
            row.findViewById<View>(R.id.btnRemove).setOnClickListener {
                db.removeRule(UnblockDbHelper.RULE_KEYWORD, word)
                renderKeywords()
            }
            keywordsContainer.addView(row)
        }
        noKeywords.visibility = if (words.isEmpty()) View.VISIBLE else View.GONE
    }

    // ------------------------------------------------------------------ quiet hours

    private fun renderQuietHours() {
        val value = db.rules(UnblockDbHelper.RULE_QUIET_HOURS).firstOrNull()
        val window = QuietHours.parse(value)
        if (window == null) {
            quietWindow.text = getString(R.string.rules_quiet_none)
            quietState.text = getString(R.string.rules_quiet_tap)
            quietClear.visibility = View.GONE
            return
        }
        val (start, end) = window
        quietWindow.text = "${QuietHours.format(start)} → ${QuietHours.format(end)}"
        val minute = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
        val inside = QuietHours.isInside(start, end, minute)
        quietState.text = getString(if (inside) R.string.rules_quiet_active else R.string.rules_quiet_scheduled)
        quietClear.visibility = View.VISIBLE
    }

    private fun pickQuietHours() {
        val existing = QuietHours.parse(db.rules(UnblockDbHelper.RULE_QUIET_HOURS).firstOrNull())
        val startMinute = existing?.first ?: 21 * 60
        pickTime(startMinute) { start ->
            pickTime(existing?.second ?: 7 * 60) { end ->
                if (start == end) {
                    Toast.makeText(this, "Start and end cannot be the same", Toast.LENGTH_SHORT).show()
                } else {
                    saveQuietHours(QuietHours.windowText(start, end))
                }
            }
        }
    }

    private fun pickTime(initial: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(
            this,
            { _, hour, minute -> onPicked(hour * 60 + minute) },
            initial / 60,
            initial % 60,
            true
        ).show()
    }

    private fun saveQuietHours(value: String?) {
        db.removeRule(UnblockDbHelper.RULE_QUIET_HOURS, db.rules(UnblockDbHelper.RULE_QUIET_HOURS).firstOrNull().orEmpty())
        if (value != null) db.addRule(UnblockDbHelper.RULE_QUIET_HOURS, value)
        renderQuietHours()
    }
}
