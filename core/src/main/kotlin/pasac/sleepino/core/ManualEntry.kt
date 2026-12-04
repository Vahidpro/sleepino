package pasac.sleepino.core

import java.time.Duration
import java.time.Instant
import java.time.LocalDate

object ManualEntry {
 fun referenceBedtime(config: Configuration, date: LocalDate): Pair<Instant, Boolean> =
  TimeEngine.sleep(config, date)?.let { it.start to false }
   ?: (TimeEngine.localInstant(date, config.prefs.baseBedtime, config.prefs.zone()) to true)

 fun resolve(config: Configuration, date: LocalDate, clockMinutes: Int): Instant {
  val zone = config.prefs.zone()
  val reference = referenceBedtime(config, date).first
  val referenceDate = reference.atZone(zone).toLocalDate()
  val halfDay = Duration.ofHours(12)
  val start = reference.minus(halfDay)
  val end = reference.plus(halfDay)
  val candidates = (-1L..1L).flatMap { offset ->
   val first = TimeEngine.localInstant(referenceDate.plusDays(offset), clockMinutes, zone)
   listOf(first, first.atZone(zone).withLaterOffsetAtOverlap().toInstant())
  }
  val closest = candidates.minWith(compareBy({ Duration.between(reference, it).abs() }, { it }))
  // On a longer civil day, both neighboring dates can place this clock time outside the window.
  return if (closest >= end) end.minusSeconds(60) else maxOf(start, closest)
 }

 fun defaultDate(config: Configuration, now: Instant): LocalDate {
  val today = now.atZone(config.prefs.zone()).toLocalDate()
  return if (now < referenceBedtime(config, today).first) today.minusDays(1) else today
 }
}
