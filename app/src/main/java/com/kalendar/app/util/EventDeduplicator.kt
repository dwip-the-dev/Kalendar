package com.kalendar.app.util

import com.kalendar.app.data.local.entity.EventEntity
import java.util.Locale

/**
 * Identifies calendar entries that represent the same event.
 *
 * Two entries are considered duplicates when they share the same normalised
 * title, start time, end time and all-day flag. This catches the two ways
 * duplicates reach the database today:
 *  - the same device event being imported more than once by overlapping syncs, and
 *  - the same event being exposed by multiple calendars/accounts (for example
 *    holiday calendars synced from several Google accounts).
 */
object EventDeduplicator {

    data class Signature(
        val title: String,
        val startTime: Long,
        val endTime: Long,
        val isAllDay: Boolean
    )

    private val whitespace = Regex("\\s+")

    fun signature(event: EventEntity): Signature = Signature(
        title = event.title.trim().lowercase(Locale.ROOT).replace(whitespace, " "),
        startTime = event.startTime,
        endTime = event.endTime,
        isAllDay = event.isAllDay
    )

    /**
     * Keeps a single entry per signature, preferring the oldest row (lowest id)
     * so the result is deterministic between the UI and the database cleanup.
     * The original ordering is preserved.
     */
    fun distinct(events: List<EventEntity>): List<EventEntity> {
        if (events.size < 2) return events

        val unique = LinkedHashMap<Signature, EventEntity>(events.size)
        for (event in events) {
            val key = signature(event)
            val existing = unique[key]
            if (existing == null || event.id < existing.id) {
                unique[key] = event
            }
        }
        return unique.values.toList()
    }
}

/** Convenience extension used by repositories, widgets and screens. */
fun List<EventEntity>.withoutDuplicates(): List<EventEntity> =
    EventDeduplicator.distinct(this)