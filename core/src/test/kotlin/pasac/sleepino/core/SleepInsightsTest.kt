package pasac.sleepino.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class SleepInsightsTest {
    private val utc = ZoneId.of("UTC")

    private fun baseConfig(
        bedtime: Int = 1380, // 23:00
        wake: Int = 420, // 07:00
        caffeineEnabled: Boolean = true,
        caffeineHours: Int = 8,
        zoneId: String = "UTC"
    ) = Configuration(
        prefs = Preferences(
            baseSleep = true,
            baseBedtime = bedtime,
            baseWake = wake,
            zoneId = zoneId,
            caffeineCutoffEnabled = caffeineEnabled,
            caffeineCutoffHours = caffeineHours
        )
    )

    private val noHolidays = object : HolidayProvider {
        override fun status(date: LocalDate, region: HolidayRegion) = HolidayState.WORKDAY
        override fun getDataStatus(region: HolidayRegion, year: Int) = HolidayDataStatus(null, null, "test", true)
    }

    private fun recordFor(config: Configuration, date: LocalDate, deltaMinutes: Long, unscheduled: Boolean = false, wakeConfirmed: Long? = null, quality: Int? = null): SleepRecord {
        val scheduled = TimeEngine.sleep(config, date)!!.start.toEpochMilli()
        return SleepRecord(
            key = date.toString(),
            ownerDate = date.toString(),
            scheduled = scheduled,
            confirmed = scheduled + deltaMinutes * 60_000L,
            unscheduled = unscheduled,
            wakeConfirmed = wakeConfirmed,
            quality = quality
        )
    }

    @Test fun streakCountsConsecutiveOnTimeAndKeepsActiveBeforeBedtime() {
        val config = baseConfig()
        val today = LocalDate.of(2026, 6, 10)
        val history = listOf(
            // Old best streak of 4
            recordFor(config, today.minusDays(9), 0),
            recordFor(config, today.minusDays(8), -10),
            recordFor(config, today.minusDays(7), 15),
            recordFor(config, today.minusDays(6), 5),
            // Break on day -5 (late by 40m)
            recordFor(config, today.minusDays(5), 40),
            // Unscheduled ignored on day -4 -> breaks scheduled streak
            recordFor(config, today.minusDays(4), 0, unscheduled = true),
            // Current streak of 3 (days -3, -2, -1)
            recordFor(config, today.minusDays(3), 0),
            recordFor(config, today.minusDays(2), -5),
            recordFor(config, today.minusDays(1), 10)
        )
        // Before today's 23:00 bedtime -> active streak should still be 3
        val middayNow = today.atTime(14, 0).atZone(utc).toInstant()
        val streak = computeStreak(config, history, middayNow)
        assertEquals(3, streak.current)
        assertEquals(4, streak.best)
        assertEquals(false, streak.activeToday)

        // Confirm today on time -> streak becomes 4 and activeToday = true
        val withToday = history + recordFor(config, today, 2)
        val updated = computeStreak(config, withToday, today.atTime(23, 5).atZone(utc).toInstant())
        assertEquals(4, updated.current)
        assertEquals(4, updated.best)
        assertEquals(true, updated.activeToday)
    }

    @Test fun noonAxisWrapsMidnightSmoothlyAndConsistencyBounds() {
        val config = baseConfig(bedtime = 1410) // 23:30
        val beforeMidnight = LocalDate.of(2026, 6, 1).atTime(23, 30).atZone(utc).toInstant()
        val afterMidnight = LocalDate.of(2026, 6, 2).atTime(0, 20).atZone(utc).toInstant()
        assertEquals(690, noonAxisMinutes(beforeMidnight, utc))
        assertEquals(740, noonAxisMinutes(afterMidnight, utc))

        val endDate = LocalDate.of(2026, 6, 10)
        val wakeMs = endDate.plusDays(1).atTime(7, 30).atZone(utc).toInstant().toEpochMilli()
        val history = listOf(
            recordFor(config, endDate.minusDays(2), 0),
            recordFor(config, endDate.minusDays(1), 0),
            recordFor(config, endDate, 0, wakeConfirmed = wakeMs, quality = 5)
        )
        val trend = buildBedtimeTrend(config, history, endDate, days = 14)
        assertEquals(14, trend.size)
        assertEquals(100, consistencyScore(trend))
        assertEquals(480L, trend.last().sleepDurationMinutes)
        assertEquals(5, trend.last().quality)

        // High variance -> low bounded score
        val wildHistory = listOf(
            recordFor(config, endDate.minusDays(1), -120),
            recordFor(config, endDate, 120)
        )
        val wildScore = consistencyScore(buildBedtimeTrend(config, wildHistory, endDate, days = 7))
        assertNotNull(wildScore)
        assertTrue(wildScore!! in 0..10)
        assertNull(consistencyScore(listOf(trend.last())))
    }

    @Test fun dailyTimelineCoversFullDayAndRespectsDstAndCaffeineCutoff() {
        val config = baseConfig(caffeineEnabled = true, caffeineHours = 8, zoneId = "America/New_York")
        // Spring forward DST day (23 hours)
        val dstDate = LocalDate.of(2026, 3, 8)
        val now = dstDate.atTime(12, 0).atZone(ZoneId.of("America/New_York")).toInstant()
        val timeline = buildDailyTimeline(config, dstDate, now, noHolidays)
        assertEquals(0f, timeline.segments.first().startFraction, 0.001f)
        assertEquals(1f, timeline.segments.last().endFraction, 0.001f)
        assertNotNull(timeline.caffeineCutoff)
        assertNotNull(timeline.caffeineCutoffFraction)
        assertNotNull(timeline.nowFraction)
        assertTrue(timeline.caffeineCutoffFraction!! in 0.4f..0.8f)

        val disabled = baseConfig(caffeineEnabled = false, zoneId = "UTC")
        val noCaf = buildDailyTimeline(disabled, dstDate, dstDate.atTime(12, 0).atZone(utc).toInstant(), noHolidays)
        assertNull(noCaf.caffeineCutoff)
        assertNull(noCaf.caffeineCutoffFraction)
    }

    @Test fun pendingMorningCheckInRespectsWindowAndDismissal() {
        val config = baseConfig()
        val nightDate = LocalDate.of(2026, 6, 9)
        val record = recordFor(config, nightDate, 0)
        val tooSoon = nightDate.plusDays(1).atTime(0, 30).atZone(utc).toInstant()
        assertNull(pendingMorningCheckIn(config, tooSoon, listOf(record), null))

        val morning = nightDate.plusDays(1).atTime(7, 30).atZone(utc).toInstant()
        assertEquals(record.key, pendingMorningCheckIn(config, morning, listOf(record), null)?.key)
        assertNull(pendingMorningCheckIn(config, morning, listOf(record), record.key))

        val done = record.copy(wakeConfirmed = morning.toEpochMilli(), quality = 4)
        assertNull(pendingMorningCheckIn(config, morning, listOf(done), null))
    }

    @Test fun lunarPhaseIsPeriodicBetweenZeroAndOne() {
        val newMoon = Instant.parse("2000-01-06T18:14:00Z")
        assertEquals(0f, lunarPhaseFraction(newMoon), 0.01f)
        val fullMoon = newMoon.plusSeconds((29.53058867 / 2.0 * 86_400.0).toLong())
        assertEquals(0.5f, lunarPhaseFraction(fullMoon), 0.01f)
        val modern = lunarPhaseFraction(Instant.parse("2026-12-25T22:30:00Z"))
        assertTrue(modern >= 0f && modern < 1f)
    }

    @Test fun thinkingScheduleAppearsInTimelineBudgetAndActiveWindow() {
        val day = LocalDate.of(2026, 6, 10)
        val config = baseConfig().copy(
            thinking = listOf(DayRule(day.dayOfWeek.value, slots = listOf(TimeSlot(21 * 60, 21 * 60 + 20))))
        )
        val inside = day.atTime(21, 5).atZone(utc).toInstant()
        val timeline = buildDailyTimeline(config, day, inside, noHolidays)
        assertTrue(timeline.segments.any { it.kind == Kind.THINKING })
        val budget = TimeEngine.budget(config, day, 1, inside, noHolidays)
        assertEquals(20L, budget.breakdown[Kind.THINKING]?.toMinutes())
        assertNotNull(TimeEngine.activeThinking(config, inside, noHolidays))
        assertNull(TimeEngine.activeThinking(config, day.atTime(15, 0).atZone(utc).toInstant(), noHolidays))
    }
}
