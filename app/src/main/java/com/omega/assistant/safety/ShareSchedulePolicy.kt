package com.omega.assistant.safety

import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException

/** Shared bounds for scheduled share reminders. Dates use the device's local timezone. */
object ShareSchedulePolicy {
    const val MAX_DELAY_MINUTES = 10_080L

    fun triggerAtMillis(
        scheduledAt: String,
        now: LocalDateTime = LocalDateTime.now()
    ): Long? {
        val dateTime = try {
            LocalDateTime.parse(scheduledAt)
        } catch (_: DateTimeParseException) {
            return null
        }
        val delay = Duration.between(now, dateTime).toMinutes()
        if (delay !in 1..MAX_DELAY_MINUTES) return null
        return dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}
