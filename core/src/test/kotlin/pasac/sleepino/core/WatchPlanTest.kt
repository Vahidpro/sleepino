package pasac.sleepino.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchPlanTest {
    private val prefs = Preferences(zoneId = "UTC", region = HolidayRegion.NONE)

    @Test fun unsyncedTileTransitionsThroughTheSameSkyPhasesAsThePhone() {
        val timeline = watchTileTimeline(null, at("04:50"), ZoneOffset.UTC)
        val day = timeline.filter { it.start < Instant.parse("2026-12-05T00:00:00Z") }
        assertEquals(listOf(
            SkyPhase.NIGHT, SkyPhase.DAWN, SkyPhase.MORNING, SkyPhase.DAY,
            SkyPhase.GOLDEN_HOUR, SkyPhase.TWILIGHT, SkyPhase.NIGHT
        ), day.map { it.display.phase })
        assertEquals(BedtimeStage.UNCONFIGURED, day.first().display.stage)
    }

    @Test fun workExclusionPausesTheTileAndPreservesThePhoneCountdown() {
        val config = Configuration(
            prefs = prefs,
            work = listOf(DayRule(5, slots = listOf(TimeSlot(20 * 60, 21 * 60))))
        )
        val plan = plan(config)
        val timeline = watchTileTimeline(plan, at("19:00"), ZoneOffset.UTC)
        assertEquals(180, timeline.first().display.minutes)
        assertEquals(at("22:00"), timeline.first().clockTarget)
        val working = timeline.single { it.start == at("20:00") }
        assertEquals(120, working.display.minutes)
        assertNull(working.clockTarget)
        val finished = timeline.single { it.start == at("21:00") }
        assertEquals(120, finished.display.minutes)
        assertEquals(at("23:00"), finished.clockTarget)
    }

    @Test fun snoozeExpiryAndBedtimeConfirmationFollowTheCurrentOccurrence() {
        val config = Configuration(prefs = prefs)
        val occurrence = requireNotNull(TimeEngine.activeSleep(config, at("23:03")))
        val snoozed = watchNight(occurrence, ActiveSession(occurrence.key, at("23:00").toEpochMilli(), at("23:10").toEpochMilli(), 1), null)
        val plan = plan(config, snoozed)
        val timeline = watchTileTimeline(plan, at("23:03"), ZoneOffset.UTC)
        assertEquals(BedtimeStage.SNOOZED, timeline.first().display.stage)
        val elapsed = timeline.single { it.start == at("23:10") }
        assertEquals(BedtimeStage.OVERDUE, elapsed.display.stage)
        assertEquals(10, elapsed.display.minutes)

        val confirmed = plan.copy(night = snoozed.copy(confirmedAt = at("23:03").toEpochMilli()))
        assertEquals(SkyPhase.RESTING, confirmed.display(at("23:04")).phase)
        assertEquals(BedtimeStage.COUNTDOWN, confirmed.display(Instant.parse("2026-12-05T08:00:00Z")).stage)
    }

    @Test fun bluetoothFramesRoundTripUtf8() {
        val frame = ByteArrayOutputStream()
        WatchProtocol.write(frame, "Sleepino اسلیپینو", WatchProtocol.maxRequestBytes)
        assertEquals("Sleepino اسلیپینو", WatchProtocol.read(ByteArrayInputStream(frame.toByteArray()), WatchProtocol.maxRequestBytes))
    }

    @Test(expected = IOException::class)
    fun oversizedBluetoothFramesAreRejectedBeforeReadingTheBody() {
        WatchProtocol.read(ByteArrayInputStream(byteArrayOf(0, 0, 17, 0)), WatchProtocol.maxRequestBytes)
    }

    private fun at(time: String): Instant = Instant.parse("2026-12-04T${time}:00Z")

    private fun plan(config: Configuration, night: WatchNight? = null): WatchPlan =
        WatchPlan(config, night, "2026-12-02", "2027-01-18", emptySet())
}
