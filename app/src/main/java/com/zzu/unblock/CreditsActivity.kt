package com.zzu.unblock

import android.os.Bundle
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Who built which part. Shown during the demo so the marker can see five people worked here.
 *
 * Owner: Akib (task T5.4). Test case 15 depends on this screen.
 * Redesigned by NK, 2 Dec: one card per member, initials avatar, module pill.
 */
class CreditsActivity : AppCompatActivity() {

    private data class Member(
        val name: String,
        val studentId: String,
        val module: String,
        val initials: String
    )

    private val members = listOf(
        Member("Nakhkhottro Mustafi", "", "M4 · lead", "NM"),
        Member("Asibur Rahman Siam", "", "M1", "AS"),
        Member("Kenza Fadel", "", "M3", "KF"),
        Member("Fahim MD Furkan Ahamed", "", "M2", "FF"),
        Member("Akibul Islam Imon", "", "M5", "AI")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_credits)

        val container = findViewById<LinearLayout>(R.id.listMembers)
        val inflater = LayoutInflater.from(this)

        members.forEach { member ->
            val row = inflater.inflate(R.layout.item_credit, container, false)
            row.findViewById<TextView>(R.id.txtInitials).text = member.initials
            row.findViewById<TextView>(R.id.txtName).text = member.name
            // Never show a placeholder on screen during the demo; the report cover carries the ID.
            row.findViewById<TextView>(R.id.txtMeta).text =
                if (member.studentId.startsWith("2024")) "ID ${member.studentId}" else "Group-1"
            row.findViewById<TextView>(R.id.txtModule).text = member.module
            container.addView(row)
        }
    }
}
