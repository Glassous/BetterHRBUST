package com.glassous.betterhrbust.core.notify

import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId

/** 教务课表与考试的起止时间使用学校所在的中国标准时间，不随设备所在时区移动。 */
internal object ClassReminderClock {
    private val campusZone = ZoneId.of("Asia/Shanghai")

    fun now(clock: Clock = Clock.systemUTC()): LocalDateTime =
        LocalDateTime.ofInstant(clock.instant(), campusZone)

    fun epochMillis(campusTime: LocalDateTime): Long =
        campusTime.atZone(campusZone).toInstant().toEpochMilli()
}
