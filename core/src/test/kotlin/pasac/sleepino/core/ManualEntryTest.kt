package pasac.sleepino.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class ManualEntryTest {
 private val date = LocalDate.of(2026, 12, 2)
 private val config = Configuration(prefs = Preferences(zoneId = "UTC"))

 @Test fun afterMidnightBelongsToTheSelectedNight() {
  assertEquals(Instant.parse("2026-12-03T01:30:00Z"), ManualEntry.resolve(config, date, 90))
 }

 @Test fun earlierBedtimeRemainsOnTheSelectedDate() {
  assertEquals(Instant.parse("2026-12-02T21:00:00Z"), ManualEntry.resolve(config, date, 1260))
 }

 @Test fun twelveHourTieUsesTheEarlierEndOfTheWindow() {
  assertEquals(Instant.parse("2026-12-02T11:00:00Z"), ManualEntry.resolve(config, date, 660))
 }

 @Test fun daylightSavingGapShiftsThePickedTimeForward() {
  val berlin = config.copy(prefs = config.prefs.copy(zoneId = "Europe/Berlin"))
  assertEquals(Instant.parse("2026-03-29T01:30:00Z"), ManualEntry.resolve(berlin, LocalDate.of(2026, 3, 28), 150))
 }

 @Test fun daylightSavingOverlapUsesTheOffsetCloserToBedtime() {
  val berlin = config.copy(prefs = config.prefs.copy(zoneId = "Europe/Berlin", baseBedtime = 720))
  assertEquals(Instant.parse("2026-10-25T01:30:00Z"), ManualEntry.resolve(berlin, LocalDate.of(2026, 10, 25), 150))
 }

 @Test fun clockOutsideBothEndsOnFallbackDayStaysInsideTheWindow() {
  val berlin = config.copy(prefs = config.prefs.copy(zoneId = "Europe/Berlin"))
  assertEquals(Instant.parse("2026-10-25T08:59:00Z"), ManualEntry.resolve(berlin, LocalDate.of(2026, 10, 24), 615))
 }

 @Test fun beforeTonightUsesThePreviousNight() {
  assertEquals(date.minusDays(1), ManualEntry.defaultDate(config, Instant.parse("2026-12-02T22:59:00Z")))
 }

 @Test fun atAndAfterTonightUsesTheCurrentNight() {
  assertEquals(date, ManualEntry.defaultDate(config, Instant.parse("2026-12-02T23:00:00Z")))
  assertEquals(date, ManualEntry.defaultDate(config, Instant.parse("2026-12-02T23:01:00Z")))
 }

 @Test fun disabledTonightUsesBaseBedtimeForTheDefaultDate() {
  val disabled = config.copy(overrides = listOf(DateOverride(date.toString(), sleepEnabled = false, bedtime = 1200)))
  assertEquals(date.minusDays(1), ManualEntry.defaultDate(disabled, Instant.parse("2026-12-02T22:00:00Z")))
  assertEquals(date, ManualEntry.defaultDate(disabled, Instant.parse("2026-12-02T23:01:00Z")))
 }

 @Test fun disabledNightUsesBaseBedtimeOnTheOwnerDateInTheConfiguredZone() {
  val disabled = config.copy(prefs = Preferences(zoneId = "Asia/Tehran", baseSleep = false, baseBedtime = 30))
  assertEquals(Instant.parse("2026-12-01T21:00:00Z") to true, ManualEntry.referenceBedtime(disabled, date))
 }

 @Test fun scheduledReferenceUsesTheOccurrenceIncludingAfterMidnight() {
  val afterMidnight = config.copy(prefs = config.prefs.copy(baseBedtime = 30))
  assertEquals(Instant.parse("2026-12-03T00:30:00Z") to false, ManualEntry.referenceBedtime(afterMidnight, date))
 }
}
