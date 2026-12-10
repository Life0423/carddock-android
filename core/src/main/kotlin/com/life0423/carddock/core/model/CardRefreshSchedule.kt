package com.life0423.carddock.core.model

import java.time.LocalTime
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable

/** 设备当地时间。空集合表示每天，星期一到星期日分别为 1 到 7。 */
@Serializable
data class CardRefreshSchedule(val hour: Int, val minute: Int, val days: Set<Int> = emptySet()) {
    init {
        require(hour in 0..23 && minute in 0..59 && days.all { it in 1..7 })
    }

    fun nextAfter(now: ZonedDateTime): ZonedDateTime {
        val time = LocalTime.of(hour, minute)
        var date = now.toLocalDate()
        while (true) {
            if (days.isEmpty() || date.dayOfWeek.value in days) {
                // 夏令时跳过的时刻顺延；秋季重叠的时刻只在第一次触发。
                val candidate = date.atTime(time).atZone(now.zone)
                if (candidate.isAfter(now)) return candidate
            }
            date = date.plusDays(1)
        }
    }
}
