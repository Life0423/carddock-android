package com.life0423.carddock.platform

import android.app.AlarmManager
import android.app.Application
import android.content.Intent
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CardRefreshSchedule
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CardRefreshAlarmsTest {
    @Test fun delayedDeliverySurvivesSyncAndOnlyFiresCurrentCardsOnce() {
        val context = RuntimeEnvironment.getApplication()
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        val schedule = CardRefreshSchedule(8, 30)
        val first = CardRecord("a", "A", refreshSchedule = schedule)
        val second = first.copy(id = "b")
        val removed = first.copy(id = "c")
        val edited = first.copy(id = "d")
        val start = ZonedDateTime.parse("2026-12-11T08:29:00+08:00[Asia/Shanghai]")
        CardRefreshAlarms.reconcile(context, listOf(first, second, removed, edited), Intent.ACTION_BOOT_COMPLETED, start)
        val alarm = requireNotNull(alarms.peekNextScheduledAlarm())
        assertEquals(start.plusMinutes(1).toInstant().toEpochMilli(), alarm.triggerAtMs)
        val fire = shadowOf(alarm.operation).savedIntent.action

        val late = start.plusMinutes(15)
        val cards = listOf(first, second, edited.copy(refreshSchedule = CardRefreshSchedule(19, 0)))
        CardRefreshAlarms.reconcile(context, cards, now = late)
        assertEquals(mapOf("a" to schedule, "b" to schedule), CardRefreshAlarms.reconcile(context, cards, fire, late))
        CardRefreshAlarms.reconcile(context, cards, fire, late, completed = "a")
        // 后台作业被停止后，系统重投时只剩未完成的卡。
        assertEquals(mapOf("b" to schedule), CardRefreshAlarms.reconcile(context, cards, fire, late))
        CardRefreshAlarms.reconcile(context, cards, fire, late, completed = "b")
        assertTrue(CardRefreshAlarms.reconcile(context, cards, fire, late).isEmpty())
        assertEquals(late.withHour(19).withMinute(0).toInstant().toEpochMilli(), requireNotNull(alarms.peekNextScheduledAlarm()).triggerAtMs)
        CardRefreshAlarms.reconcile(context, emptyList(), now = late)
        assertNull(alarms.peekNextScheduledAlarm())
    }

    @Test fun zoneChangedUsesTheNewLocalClockAndBootRestoresItsAlarm() {
        val context = RuntimeEnvironment.getApplication()
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        val cards = listOf(CardRecord("x", "X", refreshSchedule = CardRefreshSchedule(9, 0)))
        val shanghai = ZonedDateTime.parse("2026-12-11T07:00:00+08:00[Asia/Shanghai]")
        CardRefreshAlarms.reconcile(context, cards, Intent.ACTION_BOOT_COMPLETED, shanghai)
        val tokyo = shanghai.withZoneSameInstant(ZoneId.of("Asia/Tokyo"))
        CardRefreshAlarms.reconcile(context, cards, Intent.ACTION_TIMEZONE_CHANGED, tokyo)
        val due = tokyo.withHour(9).toInstant().toEpochMilli()
        assertEquals(due, requireNotNull(alarms.nextScheduledAlarm).triggerAtMs)
        CardRefreshAlarms.reconcile(context, cards, Intent.ACTION_BOOT_COMPLETED, tokyo)
        assertEquals(due, requireNotNull(alarms.peekNextScheduledAlarm()).triggerAtMs)
    }
}
