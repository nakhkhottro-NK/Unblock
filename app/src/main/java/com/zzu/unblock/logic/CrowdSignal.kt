package com.zzu.unblock.logic

import com.zzu.unblock.data.HeldNotification

/**
 * Three different people who write about the same thing within ten minutes are a signal, even if
 * nobody says "urgent": the exam moved, the lab is closed, someone had an accident. Works across
 * apps, on the phone, and only from messages that Unblock already sees. Pure Kotlin.
 */
object CrowdSignal {

    const val MIN_PEOPLE = 3
    const val WINDOW_MS = 10 * 60 * 1000L
    private const val REASON = "people mention: "

    fun reason(word: String): String = "$MIN_PEOPLE $REASON$word"

    /** Words everybody uses, and greetings that arrive from many people on the same day. */
    private val COMMON = (
        "about after again also because been before call came come could does doing done dont each even " +
            "every from give going good have hello here into just know last later like look make many message " +
            "more much need next night only okay other over people please really same says send should some " +
            "sorry soon still sure take tell than thank thanks that their them then there these they thing " +
            "think this time today tomorrow tonight very wait want well went were what when where which will " +
            "with would yeah your morning evening afternoon happy merry year birthday christmas holiday " +
            "festival congratulations mubarak love http https www photo video sticker voice missed " +
            "আমি তুমি আমার তোমার আপনি আপনার আছে আছো কেমন করো করছি করবে হবে হয়েছে এখন একটা কালকে আজকে " +
            "শুভ সকাল রাত্রি ধন্যবাদ জন্মদিন মোবারক নববর্ষ"
        ).split(' ').toSet()

    fun words(text: String): Set<String> =
        Regex("""[\p{L}\p{M}]{4,}""").findAll(text.lowercase()).map { it.value }
            .filter { it !in COMMON }.toSet()

    /** The word that enough people share, or null. One word signals once per window. */
    fun find(
        sender: String,
        body: String,
        postedAt: Long,
        recent: List<HeldNotification>
    ): String? {
        val window = recent.filter {
            it.postedAt <= postedAt && it.postedAt >= postedAt - WINDOW_MS
        }
        val me = People.displayName(sender).lowercase()
        return words(body).sorted().firstOrNull { word ->
            window.none { it.reason.orEmpty().endsWith("$REASON$word") } &&
                (window.filter { word in words(it.body) }
                    .map { People.displayName(it.title).lowercase() } + me)
                    .filter { it.isNotEmpty() }.toSet().size >= MIN_PEOPLE
        }
    }
}
