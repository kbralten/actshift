package ca.bralten.actshift.domain

import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random

/**
 * Pure date/time scheduling math for the Daily Checklist open task pool.
 */
object ChecklistScheduler {

  const val MIN_ROLLOVER_HOUR = 0
  const val MAX_ROLLOVER_HOUR = 6
  const val DEFAULT_ROLLOVER_HOUR = 4
  const val DEFAULT_REVIEW_TIME_MINUTES = 20 * 60 + 30 // 8:30 PM

  fun logicalDateFor(
    epochMs: Long,
    rolloverHour: Int,
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): LocalDate {
    val safeRollover = rolloverHour.coerceIn(MIN_ROLLOVER_HOUR, MAX_ROLLOVER_HOUR)
    val zoned = ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMs), zoneId)
    return if (zoned.hour < safeRollover) {
      zoned.toLocalDate().minusDays(1)
    } else {
      zoned.toLocalDate()
    }
  }

  fun computeNextAvailableDate(
    closureLogicalDate: LocalDate,
    cadenceType: ChecklistCadenceType,
    minDays: Int,
    maxDays: Int,
    random: Random = Random.Default,
  ): LocalDate =
    when (cadenceType) {
      ChecklistCadenceType.DAILY -> closureLogicalDate.plusDays(1)
      ChecklistCadenceType.ELASTIC -> {
        val safeMin = minDays.coerceAtLeast(1)
        val safeMax = maxDays.coerceAtLeast(safeMin)
        val offset =
          if (safeMin == safeMax) {
            safeMin
          } else {
            random.nextInt(safeMin, safeMax + 1)
          }
        closureLogicalDate.plusDays(offset.toLong())
      }
    }

  fun isOpenAndVisible(
    item: ChecklistItem,
    today: LocalDate,
  ): Boolean =
    item.isActive &&
      !item.nextAvailableDate.isAfter(today) &&
      (item.deferredUntilDate == null || !item.deferredUntilDate.isAfter(today))

  /**
   * Returns true if [item] is open & visible on [today] and does not have a daytime nudge
   * scheduled later on the same logical day (after [nowMs]).
   */
  fun isDueForReviewSweep(
    item: ChecklistItem,
    today: LocalDate,
    nowMs: Long,
    rolloverHour: Int,
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): Boolean {
    if (!isOpenAndVisible(item, today)) return false
    val nudgeMinutes = item.nudgeTimeMinutes ?: return true
    val nudgeEpochMs = nextTriggerEpochMsForLogicalTime(today, nudgeMinutes, rolloverHour, zoneId)
    return nudgeEpochMs <= nowMs
  }

  fun isOpenOnLogicalDate(
    item: ChecklistItem,
    logicalDate: LocalDate,
  ): Boolean =
    item.isActive &&
      !item.createdLogicalDate.isAfter(logicalDate) &&
      !item.nextAvailableDate.isAfter(logicalDate)

  /**
   * Maps a time-of-day (minutes since midnight) on [targetLogicalDate] to the real wall-clock epoch ms.
   * Times earlier than [rolloverHour] belong to the late night of [targetLogicalDate], which falls on
   * the next calendar date.
   */
  fun nextTriggerEpochMsForLogicalTime(
    targetLogicalDate: LocalDate,
    timeMinutes: Int,
    rolloverHour: Int,
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): Long {
    val safeRollover = rolloverHour.coerceIn(MIN_ROLLOVER_HOUR, MAX_ROLLOVER_HOUR)
    val clamped = timeMinutes.coerceIn(0, 1439)
    val hour = clamped / 60
    val minute = clamped % 60
    val calendarDate = if (hour < safeRollover) targetLogicalDate.plusDays(1) else targetLogicalDate
    return ZonedDateTime.of(calendarDate, LocalTime.of(hour, minute), zoneId).toInstant().toEpochMilli()
  }

  fun nextDailySweepEpochMs(
    nowMs: Long,
    reviewTimeMinutes: Int,
    rolloverHour: Int,
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): Long {
    val today = logicalDateFor(nowMs, rolloverHour, zoneId)
    val candidate = nextTriggerEpochMsForLogicalTime(today, reviewTimeMinutes, rolloverHour, zoneId)
    return if (candidate <= nowMs) {
      nextTriggerEpochMsForLogicalTime(today.plusDays(1), reviewTimeMinutes, rolloverHour, zoneId)
    } else {
      candidate
    }
  }

  /**
   * Computes the next future nudge timestamp for [item], respecting both its availability date and
   * any active deferral so resting or deferred items don't fire early.
   */
  fun nextItemNudgeEpochMs(
    item: ChecklistItem,
    nowMs: Long,
    rolloverHour: Int,
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): Long? {
    if (!item.isActive) return null
    val nudgeMinutes = item.nudgeTimeMinutes ?: return null
    val today = logicalDateFor(nowMs, rolloverHour, zoneId)
    val deferred = item.deferredUntilDate
    val earliest =
      listOfNotNull(today, item.nextAvailableDate, deferred).maxOrNull() ?: today
    val candidate = nextTriggerEpochMsForLogicalTime(earliest, nudgeMinutes, rolloverHour, zoneId)
    return if (candidate <= nowMs) {
      nextTriggerEpochMsForLogicalTime(earliest.plusDays(1), nudgeMinutes, rolloverHour, zoneId)
    } else {
      candidate
    }
  }
}
