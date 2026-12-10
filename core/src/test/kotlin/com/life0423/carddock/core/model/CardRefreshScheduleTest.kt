package com.life0423.carddock.core.model

import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class CardRefreshScheduleTest {
    @Test fun dailyScheduleUsesLocalTimeAndSkipsTheOccurrenceJustDelivered() {
        val schedule = CardRefreshSchedule(8, 30)
        val first = ZonedDateTime.parse("2026-12-11T08:30:00+08:00[Asia/Shanghai]")
        assertEquals(first, schedule.nextAfter(first.minusSeconds(1)))
        assertEquals(first.plusDays(1), schedule.nextAfter(first))
    }

    @Test fun selectedWeekdaysWrapAcrossTheWeek() {
        val schedule = CardRefreshSchedule(18, 0, setOf(1, 5))
        val friday = ZonedDateTime.parse("2026-12-11T18:00:00+08:00[Asia/Shanghai]")
        assertEquals(friday.plusDays(3), schedule.nextAfter(friday))
        assertEquals(friday.plusWeeks(1), schedule.nextAfter(friday.plusDays(3)))
    }

    @Test fun daylightSavingGapMovesForwardAndOverlapDoesNotRunTwice() {
        val gap = ZonedDateTime.parse("2026-03-08T00:00:00-05:00[America/New_York]")
        assertEquals(gap.plusHours(2).plusMinutes(30), CardRefreshSchedule(2, 30).nextAfter(gap))
        val first = ZonedDateTime.parse("2026-11-01T01:30:00-04:00[America/New_York]")
        assertEquals(first, CardRefreshSchedule(1, 30).nextAfter(first.minusMinutes(1)))
        assertEquals(first.plusDays(1), CardRefreshSchedule(1, 30).nextAfter(first))
    }
}
