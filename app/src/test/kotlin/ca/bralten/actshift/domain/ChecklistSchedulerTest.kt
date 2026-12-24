package ca.bralten.actshift.domain

import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random

class ChecklistSchedulerTest {

  private val zone = ZoneId.of("America/Toronto")

  private fun epoch(date: String, hour: Int, minute: Int = 0): Long =
    ZonedDateTime.of(LocalDate.parse(date), LocalTime.of(hour, minute), zone).toInstant().toEpochMilli()

  @Test
  fun logicalDateRespectsRolloverHour() {
    assertEquals(LocalDate.of(2026, 12, 19), ChecklistScheduler.logicalDateFor(epoch("2026-12-20", 0, 30), 4, zone))
    assertEquals(LocalDate.of(2026, 12, 19), ChecklistScheduler.logicalDateFor(epoch("2026-12-20", 3, 59), 4, zone))
    assertEquals(LocalDate.of(2026, 12, 20), ChecklistScheduler.logicalDateFor(epoch("2026-12-20", 4, 0), 4, zone))
    assertEquals(LocalDate.of(2026, 12, 20), ChecklistScheduler.logicalDateFor(epoch("2026-12-20", 14, 0), 4, zone))
  }

  @Test
  fun computeNextAvailableDateHandlesDailyAndElasticBounds() {
    val today = LocalDate.of(2026, 12, 20)
    assertEquals(
      today.plusDays(1),
      ChecklistScheduler.computeNextAvailableDate(today, ChecklistCadenceType.DAILY, 1, 1),
    )
    assertEquals(
      today.plusDays(3),
      ChecklistScheduler.computeNextAvailableDate(today, ChecklistCadenceType.ELASTIC, 3, 3),
    )
    val rng = Random(42)
    val results =
      (1..50).map {
        ChecklistScheduler.computeNextAvailableDate(today, ChecklistCadenceType.ELASTIC, 2, 4, rng)
      }
    assertTrue(results.all { it in setOf(today.plusDays(2), today.plusDays(3), today.plusDays(4)) })
    assertTrue(results.toSet().size > 1)
  }

  @Test
  fun isOpenAndVisibleChecksActiveAvailableAndDeferral() {
    val today = LocalDate.of(2026, 12, 20)
    val base =
      ChecklistItem(
        id = 1L,
        title = "Exercise",
        note = null,
        cadenceType = ChecklistCadenceType.ELASTIC,
        intervalMinDays = 2,
        intervalMaxDays = 3,
        nudgeTimeMinutes = null,
        isActive = true,
        sortOrder = 0,
        createdLogicalDate = today.minusDays(5),
        nextAvailableDate = today.minusDays(1),
        deferredUntilDate = null,
      )
    assertTrue(ChecklistScheduler.isOpenAndVisible(base, today))
    assertFalse(ChecklistScheduler.isOpenAndVisible(base.copy(isActive = false), today))
    assertFalse(ChecklistScheduler.isOpenAndVisible(base.copy(nextAvailableDate = today.plusDays(1)), today))
    assertFalse(ChecklistScheduler.isOpenAndVisible(base.copy(deferredUntilDate = today.plusDays(1)), today))
    assertTrue(ChecklistScheduler.isOpenAndVisible(base.copy(deferredUntilDate = today), today))
  }

  @Test
  fun lateNightLogicalTimeMapsToNextWallCalendarDay() {
    val logicalDay = LocalDate.of(2026, 12, 20)
    // 1:30 AM with 4:00 AM rollover belongs to logical day Dec 20 -> real calendar Dec 21 1:30 AM
    val lateNight = ChecklistScheduler.nextTriggerEpochMsForLogicalTime(logicalDay, 90, 4, zone)
    val zonedLate = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(lateNight), zone)
    assertEquals(LocalDate.of(2026, 12, 21), zonedLate.toLocalDate())
    assertEquals(1, zonedLate.hour)
    assertEquals(30, zonedLate.minute)

    // 8:30 PM with 4:00 AM rollover stays on calendar Dec 20
    val evening = ChecklistScheduler.nextTriggerEpochMsForLogicalTime(logicalDay, 20 * 60 + 30, 4, zone)
    val zonedEvening = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(evening), zone)
    assertEquals(LocalDate.of(2026, 12, 20), zonedEvening.toLocalDate())
    assertEquals(20, zonedEvening.hour)
    assertEquals(30, zonedEvening.minute)
  }

  @Test
  fun nextDailySweepAdvancesToNextLogicalDayIfPassed() {
    val beforeSweep = epoch("2026-12-20", 19, 0)
    val nextBefore = ChecklistScheduler.nextDailySweepEpochMs(beforeSweep, 20 * 60 + 30, 4, zone)
    assertEquals(epoch("2026-12-20", 20, 30), nextBefore)

    val afterSweep = epoch("2026-12-20", 21, 0)
    val nextAfter = ChecklistScheduler.nextDailySweepEpochMs(afterSweep, 20 * 60 + 30, 4, zone)
    assertEquals(epoch("2026-12-21", 20, 30), nextAfter)
  }

  @Test
  fun nextItemNudgeRespectsRestingAndDeferralDates() {
    val today = LocalDate.of(2026, 12, 20)
    val nowMs = epoch("2026-12-20", 10, 0)
    val resting =
      ChecklistItem(
        id = 1L,
        title = "Laundry",
        note = null,
        cadenceType = ChecklistCadenceType.ELASTIC,
        intervalMinDays = 3,
        intervalMaxDays = 5,
        nudgeTimeMinutes = 14 * 60,
        isActive = true,
        sortOrder = 0,
        createdLogicalDate = today.minusDays(5),
        nextAvailableDate = today.plusDays(3),
        deferredUntilDate = null,
      )
    assertEquals(epoch("2026-12-23", 14, 0), ChecklistScheduler.nextItemNudgeEpochMs(resting, nowMs, 4, zone))

    val deferred = resting.copy(nextAvailableDate = today, deferredUntilDate = today.plusDays(1))
    assertEquals(epoch("2026-12-21", 14, 0), ChecklistScheduler.nextItemNudgeEpochMs(deferred, nowMs, 4, zone))

    assertNull(ChecklistScheduler.nextItemNudgeEpochMs(resting.copy(isActive = false), nowMs, 4, zone))
    assertNull(ChecklistScheduler.nextItemNudgeEpochMs(resting.copy(nudgeTimeMinutes = null), nowMs, 4, zone))
  }

  @Test
  fun isDueForReviewSweepExcludesItemsWithFutureNudgeToday() {
    val today = LocalDate.of(2026, 12, 20)
    val sweepAt7Pm = epoch("2026-12-20", 19, 0)
    val base =
      ChecklistItem(
        id = 1L,
        title = "Brush teeth",
        note = null,
        cadenceType = ChecklistCadenceType.DAILY,
        intervalMinDays = 1,
        intervalMaxDays = 1,
        nudgeTimeMinutes = null,
        isActive = true,
        sortOrder = 0,
        createdLogicalDate = today.minusDays(2),
        nextAvailableDate = today,
        deferredUntilDate = null,
      )

    // No nudge -> due for sweep
    assertTrue(ChecklistScheduler.isDueForReviewSweep(base, today, sweepAt7Pm, 4, zone))
    // Past nudge (2:00 PM) -> due for sweep
    assertTrue(ChecklistScheduler.isDueForReviewSweep(base.copy(nudgeTimeMinutes = 14 * 60), today, sweepAt7Pm, 4, zone))
    // Exact same time (7:00 PM) -> due for sweep
    assertTrue(ChecklistScheduler.isDueForReviewSweep(base.copy(nudgeTimeMinutes = 19 * 60), today, sweepAt7Pm, 4, zone))
    // Future nudge same evening (9:30 PM) -> excluded
    assertFalse(ChecklistScheduler.isDueForReviewSweep(base.copy(nudgeTimeMinutes = 21 * 60 + 30), today, sweepAt7Pm, 4, zone))
    // Late-night future nudge after midnight (1:00 AM with 4:00 AM rollover) -> excluded
    assertFalse(ChecklistScheduler.isDueForReviewSweep(base.copy(nudgeTimeMinutes = 60), today, sweepAt7Pm, 4, zone))
    // Resting or deferred -> excluded even with no nudge
    assertFalse(ChecklistScheduler.isDueForReviewSweep(base.copy(nextAvailableDate = today.plusDays(1)), today, sweepAt7Pm, 4, zone))
    assertFalse(ChecklistScheduler.isDueForReviewSweep(base.copy(deferredUntilDate = today.plusDays(1)), today, sweepAt7Pm, 4, zone))
  }
}
