package com.zzu.unblock.digest

import android.content.Intent
import android.content.pm.PackageManager
import android.text.Editable
import android.text.TextWatcher
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.zzu.unblock.R
import com.zzu.unblock.data.HeldNotification
import com.zzu.unblock.data.UnblockDbHelper
import com.zzu.unblock.logic.People
import com.zzu.unblock.logic.Promises
import com.zzu.unblock.logic.RulePreview
import com.zzu.unblock.logic.Suggestions
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Everything that was held, grouped by app.
 *
 * Owner: Kenza (M3). Tasks T3.1 – T3.4, T3.6.
 *
 * Status on 2 Dec:
 *  T3.1 header text + empty state — done
 *  T3.2 grouped adapter (app header + item rows) — done
 *  T3.3 tap to expand, long press to dismiss, open app, reason line — done (2 Dec)
 *  T3.4 "This session" / "Today" filter — done
 *
 * The fallback implementation was written by NK because feat/digest had no commits;
 * Kenza keeps the credits for the design and for whatever she lands before the freeze.
 */
class DigestActivity : AppCompatActivity() {

    private lateinit var db: UnblockDbHelper
    private lateinit var list: ListView
    private lateinit var header: TextView
    private lateinit var empty: TextView
    private lateinit var pillSession: TextView
    private lateinit var pillToday: TextView
    private lateinit var search: EditText

    private var showingToday = true
    private var query = ""
    private var visible: List<HeldNotification> = emptyList()
    private val collapsed = mutableSetOf<String>()      // app groups the user closed
    private val adapter = DigestAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_digest)

        db = UnblockDbHelper(this)
        list = findViewById(R.id.listDigest)
        header = findViewById(R.id.txtDigestHeader)
        empty = findViewById(R.id.txtDigestEmpty)
        pillSession = findViewById(R.id.txtFilterSession)
        pillToday = findViewById(R.id.txtFilterToday)
        search = findViewById(R.id.inputSearch)

        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ ->
            adapter.rows.getOrNull(position)?.let { row ->
                when (row) {
                    is Row.Item -> {
                        row.expanded = !row.expanded
                        if (row.expanded) opened(row.notification)
                        adapter.notifyDataSetChanged()
                    }
                    is Row.Header -> {
                        if (!collapsed.add(row.label)) collapsed.remove(row.label)
                        reload()
                    }
                }
            }
        }
        list.setOnItemLongClickListener { _, _, position, _ ->
            val row = adapter.rows.getOrNull(position) as? Row.Item ?: return@setOnItemLongClickListener false
            db.dismissNotification(row.notification.id)
            Toast.makeText(this, "Dismissed", Toast.LENGTH_SHORT).show()
            reload()
            true
        }

        pillToday.setOnClickListener { showingToday = true; reload() }
        pillSession.setOnClickListener { showingToday = false; reload() }

        // T3.5 (NK, 3 Dec): find one message in a long digest.
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                reload()
            }
        })

        // T3.6 (NK, 3 Dec): hand the digest to any app — notes, mail, chat.
        findViewById<TextView>(R.id.btnShare).setOnClickListener { shareDigest() }

        reload()
    }

    /** Opening a message is the signal both Suggestions and Promises listen to. */
    private fun opened(n: HeldNotification) {
        if (n.openedAt == 0L) db.markOpened(n.id)
        renderNotices()
    }

    /** Two cards that only appear when there is something to say. */
    private fun renderNotices() {
        val history = db.history()

        // Only rows the two filters can show: a name must never stay without a message to open.
        val today = startOfToday()
        val lastSession = db.lastSessionId()
        val promised = Promises.open(
            history.filter { it.postedAt >= today || (lastSession > 0L && it.sessionId == lastSession) }
        )
        findViewById<TextView>(R.id.txtPromises).apply {
            visibility = if (promised.isEmpty()) View.GONE else View.VISIBLE
            text = getString(R.string.promise_text, promised.joinToString(", "))
        }

        val settled = db.rules(UnblockDbHelper.RULE_PERSON_PASS) +
            db.rules(UnblockDbHelper.RULE_PERSON_WAIT) + db.rules(UnblockDbHelper.RULE_SUGGEST_NO)
        val s = Suggestions.find(history, settled)
        val card = findViewById<View>(R.id.cardSuggest)
        card.visibility = if (s == null) View.GONE else View.VISIBLE
        if (s == null) return
        val preview = RulePreview.forPerson(s.name, history)
        findViewById<TextView>(R.id.txtSuggest).text = if (s.pass) {
            getString(R.string.suggest_pass, s.times, s.name, preview.wouldPass, preview.held)
        } else {
            getString(R.string.suggest_wait, s.times, s.name)
        }
        findViewById<TextView>(R.id.btnSuggestYes).apply {
            text = getString(if (s.pass) R.string.teach_pass else R.string.teach_wait)
            setOnClickListener {
                db.addRule(
                    if (s.pass) UnblockDbHelper.RULE_PERSON_PASS else UnblockDbHelper.RULE_PERSON_WAIT,
                    s.name
                )
                adapter.notifyDataSetChanged()
                renderNotices()
            }
        }
        findViewById<View>(R.id.btnSuggestNo).setOnClickListener {
            db.addRule(UnblockDbHelper.RULE_SUGGEST_NO, s.name)
            renderNotices()
        }
    }

    private fun reload() {
        val all = if (showingToday) {
            db.notificationsBetween(startOfToday(), System.currentTimeMillis())
        } else {
            val lastSession = db.lastSessionId()
            if (lastSession < 0) emptyList() else db.notificationsForSession(lastSession)
        }

        val notifications = if (query.isEmpty()) all else all.filter { n ->
            n.title.contains(query, true) ||
                n.body.contains(query, true) ||
                n.appLabel.contains(query, true)
        }
        visible = notifications

        adapter.submit(group(notifications))

        val apps = notifications.map { it.appLabel.ifBlank { it.packageName } }.distinct().size
        val urgent = notifications.count { it.isUrgent }
        header.text = when {
            notifications.isEmpty() -> getString(R.string.digest_header_empty)
            urgent == 0 -> "$apps ${if (apps == 1) "app" else "apps"}, " +
                    "${notifications.size} ${if (notifications.size == 1) "notification" else "notifications"} held"
            else -> "$apps ${if (apps == 1) "app" else "apps"}, " +
                    "${notifications.size} ${if (notifications.size == 1) "notification" else "notifications"} · " +
                    "$urgent passed through"
        }

        renderNotices()

        val isEmpty = notifications.isEmpty()
        empty.text = if (query.isNotEmpty()) getString(R.string.digest_no_match)
        else getString(R.string.digest_empty)
        empty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        list.visibility = if (isEmpty) View.GONE else View.VISIBLE

        pillToday.setBackgroundResource(if (showingToday) R.drawable.bg_pill_active else R.drawable.bg_pill)
        pillToday.setTextColor(getColor(if (showingToday) R.color.white else R.color.unblock_text_muted))
        pillSession.setBackgroundResource(if (showingToday) R.drawable.bg_pill else R.drawable.bg_pill_active)
        pillSession.setTextColor(getColor(if (showingToday) R.color.unblock_text_muted else R.color.white))
    }

    /** T3.6: the current view as plain text, so it can leave the app without a library. */
    private fun shareDigest() {
        if (visible.isEmpty()) {
            Toast.makeText(this, "Nothing to share yet", Toast.LENGTH_SHORT).show()
            return
        }
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val body = buildString {
            append(getString(R.string.digest_share_title))
            append(" · ")
            append(SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date()))
            append("\n\n")
            visible.sortedByDescending { it.postedAt }.forEach { n ->
                append("• ")
                append(n.appLabel.ifBlank { n.packageName })
                append(" — ")
                append(n.title.ifBlank { n.body })
                append(" (")
                append(fmt.format(Date(n.postedAt)))
                append(if (n.isUrgent) ", urgent" else ", held")
                append(")\n")
            }
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.digest_share_subject))
            putExtra(Intent.EXTRA_TEXT, body)
        }
        startActivity(Intent.createChooser(send, getString(R.string.digest_share)))
    }

    /** The digest is where a wrong decision is noticed, so this is where the rule is taught. */
    private fun bindTeach(button: TextView, title: String, type: String) {
        val name = People.displayName(title)
        val on = People.matches(db.rules(type), title)
        button.setBackgroundResource(if (on) R.drawable.bg_pill_active else R.drawable.bg_pill)
        button.setTextColor(getColor(if (on) R.color.white else R.color.unblock_primary))
        button.setOnClickListener {
            // One person, one rule: choosing the other side replaces the first.
            listOf(UnblockDbHelper.RULE_PERSON_PASS, UnblockDbHelper.RULE_PERSON_WAIT).forEach { t ->
                db.rules(t).filter { People.matches(listOf(it), title) }.forEach { db.removeRule(t, it) }
            }
            if (!on) db.addRule(type, name)
            val message = when {
                on -> R.string.teach_removed
                type == UnblockDbHelper.RULE_PERSON_PASS -> R.string.teach_pass_done
                else -> R.string.teach_wait_done
            }
            Toast.makeText(this, getString(message, name), Toast.LENGTH_SHORT).show()
            adapter.notifyDataSetChanged()
            renderNotices()
        }
    }

    /** Newest app group first, items inside a group newest first. */
    private fun group(all: List<HeldNotification>): List<Row> {
        val byApp = all.groupBy { it.appLabel.ifBlank { it.packageName } }
        return byApp.entries
            .sortedByDescending { (_, items) -> items.maxOf { it.postedAt } }
            .flatMap { (label, items) ->
                val sorted = items.sortedByDescending { it.postedAt }
                listOf(Row.Header(label, sorted.size, sorted.first().packageName)) +
                        if (label in collapsed) emptyList() else sorted.map { Row.Item(it) }
            }
    }

    private fun startOfToday(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    // ------------------------------------------------------------------ adapter

    private sealed class Row {
        data class Header(val label: String, val count: Int, val packageName: String) : Row()
        class Item(val notification: HeldNotification) : Row() { var expanded = false }
    }

    private inner class DigestAdapter : BaseAdapter() {

        val rows = mutableListOf<Row>()
        private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

        fun submit(newRows: List<Row>) {
            rows.clear()
            rows.addAll(newRows)
            notifyDataSetChanged()
        }

        override fun getCount() = rows.size
        override fun getItem(position: Int): Row = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (rows[position] is Row.Header) 0 else 1
        override fun isEnabled(position: Int) = true

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            return when (val row = rows[position]) {
                is Row.Header -> headerView(row, convertView, parent)
                is Row.Item -> itemView(row, convertView, parent)
            }
        }

        private fun headerView(row: Row.Header, convertView: View?, parent: ViewGroup): View {
            val view = convertView
                ?: LayoutInflater.from(parent.context).inflate(R.layout.item_digest_header, parent, false)
            view.findViewById<TextView>(R.id.txtAppName).text = row.label
            view.findViewById<TextView>(R.id.txtAppCount).text =
                "${row.count} ${if (row.label in collapsed) "▸" else "▾"}"
            val icon = view.findViewById<ImageView>(R.id.imgAppIcon)
            icon.setImageDrawable(
                runCatching { packageManager.getApplicationIcon(row.packageName) }.getOrNull()
            )
            return view
        }

        private fun itemView(row: Row.Item, convertView: View?, parent: ViewGroup): View {
            val view = convertView
                ?: LayoutInflater.from(parent.context).inflate(R.layout.item_digest_row, parent, false)
            val n = row.notification
            view.findViewById<TextView>(R.id.txtTitle).text = n.title.ifBlank { n.appLabel }
            val body = view.findViewById<TextView>(R.id.txtBody)
            body.text = n.body
            body.maxLines = if (row.expanded) Int.MAX_VALUE else 2
            view.findViewById<TextView>(R.id.txtTime).text = timeFormat.format(Date(n.postedAt))
            view.findViewById<TextView>(R.id.txtUrgent).visibility =
                if (n.isUrgent) View.VISIBLE else View.GONE

            // T3.3: expanded rows explain the decision and can open the source app.
            val actions = view.findViewById<View>(R.id.rowActions)
            if (row.expanded) {
                if (actions.visibility != View.VISIBLE) {
                    actions.visibility = View.VISIBLE
                    actions.alpha = 0f
                    actions.translationY = -6f * resources.displayMetrics.density
                    actions.animate().alpha(1f).translationY(0f).setDuration(180L).start()
                }
            } else {
                actions.visibility = View.GONE
            }
            view.findViewById<TextView>(R.id.txtReason).text = n.reason.orEmpty()
            val teach = view.findViewById<View>(R.id.rowTeach)
            teach.visibility =
                if (row.expanded && People.displayName(n.title).isNotEmpty()) View.VISIBLE else View.GONE
            if (row.expanded) {
                bindTeach(view.findViewById(R.id.btnAlwaysPass), n.title, UnblockDbHelper.RULE_PERSON_PASS)
                bindTeach(view.findViewById(R.id.btnAlwaysWait), n.title, UnblockDbHelper.RULE_PERSON_WAIT)
            }
            view.findViewById<TextView>(R.id.btnOpenApp).setOnClickListener {
                val launch = packageManager.getLaunchIntentForPackage(n.packageName)
                if (launch == null) {
                    Toast.makeText(this@DigestActivity, "This app cannot be opened", Toast.LENGTH_SHORT).show()
                } else {
                    startActivity(launch)
                }
            }
            return view
        }
    }
}
