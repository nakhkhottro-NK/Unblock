package com.zzu.unblock.logic

/**
 * Rules about one person. The digest teaches them ("Always pass" / "Always wait"), the
 * collector asks them on the next message. Pure Kotlin, so the matching is unit tested.
 */
object People {

    /** Messaging apps add a counter to the name: "Mom (2 messages)". It is not part of it. */
    private val COUNTER = Regex("""\s*\(\d+[^)]*messages?\)\s*$""", RegexOption.IGNORE_CASE)

    /** The name as it is shown and stored. */
    fun displayName(title: String): String = title.replace(COUNTER, "").trim()

    fun matches(saved: List<String>, title: String): Boolean {
        val name = displayName(title)
        return name.isNotEmpty() && saved.any { displayName(it).equals(name, ignoreCase = true) }
    }
}
