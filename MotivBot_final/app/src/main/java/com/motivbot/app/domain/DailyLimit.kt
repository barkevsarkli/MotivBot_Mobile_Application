package com.motivbot.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * How many analyses one participant (this phone) may run a day. The study gives each participant
 * [ANALYSES_PER_DAY]. A day is the phone's calendar day, so the count starts again at midnight. Only
 * analyses that reached a result count, also one with backup messages; a failed or retried one does not.
 *
 * The count is kept on the phone, so reinstalling the app or changing the phone's date resets it.
 */
object DailyLimit {
    const val ANALYSES_PER_DAY = 3

    fun remainingToday(analysedAt: List<Long>, now: Long, zone: ZoneId): Int =
        (ANALYSES_PER_DAY - analysedAt.count { day(it, zone) == day(now, zone) }).coerceAtLeast(0)

    /** The times that can still count: today's, and later ones (from a clock that was set back). */
    fun pruned(analysedAt: List<Long>, now: Long, zone: ZoneId): List<Long> =
        analysedAt.filter { !day(it, zone).isBefore(day(now, zone)) }

    private fun day(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
}
