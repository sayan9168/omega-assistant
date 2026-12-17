package com.omega.assistant

import com.omega.assistant.safety.ShareSchedulePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class ShareSchedulePolicyTest {
    @Test
    fun `accepts valid local schedule within seven days`() {
        val now = LocalDateTime.of(2026, 12, 16, 10, 0)
        val scheduled = now.plusHours(2)
        assertEquals(
            scheduled.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
            ShareSchedulePolicy.triggerAtMillis(scheduled.toString(), now)
        )
    }

    @Test
    fun `rejects malformed past and too distant schedules`() {
        val now = LocalDateTime.of(2026, 12, 16, 10, 0)
        assertNull(ShareSchedulePolicy.triggerAtMillis("not-a-date", now))
        assertNull(ShareSchedulePolicy.triggerAtMillis(now.minusMinutes(1).toString(), now))
        assertNull(ShareSchedulePolicy.triggerAtMillis(now.plusDays(8).toString(), now))
    }
}
