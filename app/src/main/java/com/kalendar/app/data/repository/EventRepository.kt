package com.kalendar.app.data.repository

import com.kalendar.app.data.local.dao.CalendarDao
import com.kalendar.app.data.local.dao.EventDao
import com.kalendar.app.data.local.entity.EventEntity
import com.kalendar.app.data.local.entity.PendingAction
import com.kalendar.app.util.withoutDuplicates
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId

/**
 * Repository for event operations. All reads come from Room (offline-first).
 * Write operations mark changes with pendingAction for sync.
 *
 * Every read collapses entries that describe the same event (same title,
 * start/end time and all-day flag) so the UI never shows the same event twice.
 */
class EventRepository(
    private val eventDao: EventDao,
    private val calendarDao: CalendarDao
) {
    fun getEventsForDay(date: LocalDate): Flow<List<EventEntity>> {
        val zone = ZoneId.systemDefault()
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return eventDao.getEventsForDay(dayStart, dayEnd).map { it.withoutDuplicates() }
    }

    fun getEventsForMonth(year: Int, month: Int): Flow<List<EventEntity>> {
        val zone = ZoneId.systemDefault()
        val monthStart = LocalDate.of(year, month, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val monthEnd = LocalDate.of(year, month, 1).plusMonths(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return eventDao.getEventsForMonth(monthStart, monthEnd).map { it.withoutDuplicates() }
    }

    fun getDaysWithEventsInMonth(year: Int, month: Int): Flow<List<Long>> {
        val zone = ZoneId.systemDefault()
        val monthStart = LocalDate.of(year, month, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val monthEnd = LocalDate.of(year, month, 1).plusMonths(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return eventDao.getDaysWithEventsInMonth(monthStart, monthEnd)
    }

    fun getAllEvents(): Flow<List<EventEntity>> =
        eventDao.getAllEvents().map { it.withoutDuplicates() }

    fun getEventById(id: Long): Flow<EventEntity?> = eventDao.getEventById(id)

    suspend fun createEvent(event: EventEntity): Long {
        val newEvent = event.copy(
            pendingAction = if (event.googleEventId != null) PendingAction.CREATE else PendingAction.NONE,
            lastModified = System.currentTimeMillis()
        )
        return eventDao.insert(newEvent)
    }

    suspend fun updateEvent(event: EventEntity) {
        val updated = event.copy(
            pendingAction = if (event.googleEventId != null) PendingAction.UPDATE else event.pendingAction,
            lastModified = System.currentTimeMillis()
        )
        eventDao.update(updated)
    }

    suspend fun deleteEvent(id: Long) {
        val event = eventDao.getEventByIdOnce(id)
        if (event != null) {
            if (event.googleEventId != null) {
                // Soft delete — sync engine will push the delete to Google
                eventDao.softDelete(id)
            } else {
                // Local-only event — hard delete immediately
                eventDao.hardDelete(id)
            }
        }
    }

    suspend fun getPendingEvents(): List<EventEntity> = eventDao.getPendingEvents()

    suspend fun getDeletedPendingEvents(): List<EventEntity> = eventDao.getDeletedPendingEvents()

    suspend fun markSynced(id: Long) {
        eventDao.updatePendingAction(id, PendingAction.NONE)
    }

    suspend fun cleanupSyncedDeletes() = eventDao.cleanupSyncedDeletes()

    /**
     * Removes duplicate rows that point to the same device/Google event
     * (identical non-null [EventEntity.googleEventId]) keeping a single copy.
     *
     * These rows are created when overlapping syncs import the same provider
     * event twice. Only rows addressing the exact same provider event are
     * collapsed, so no genuinely distinct calendar entry is ever deleted.
     * A row from a visible calendar is preferred as the survivor.
     *
     * @return the ids of the rows that were deleted, so their pending reminder
     *         alarms can be cancelled by the caller.
     */
    suspend fun removeDuplicateEvents(): List<Long> {
        val visibleCalendarIds = calendarDao.getVisibleCalendarIds().toSet()
        fun isVisible(event: EventEntity) =
            event.calendarId == 0L || event.calendarId in visibleCalendarIds

        val providerEvents = eventDao.getAllEventsOnce().filter { !it.googleEventId.isNullOrBlank() }

        val keepers = HashMap<String, EventEntity>()
        for (event in providerEvents) {
            val googleId = event.googleEventId!!
            val current = keepers[googleId]
            keepers[googleId] = when {
                current == null -> event
                isVisible(event) && !isVisible(current) -> event
                isVisible(current) && !isVisible(event) -> current
                event.id < current.id -> event
                else -> current
            }
        }

        val keptIds = keepers.values.map { it.id }.toSet()
        val duplicateIds = providerEvents
            .map { it.id }
            .filterNot { it in keptIds }

        if (duplicateIds.isNotEmpty()) {
            eventDao.hardDeleteAll(duplicateIds)
        }
        return duplicateIds
    }
}
