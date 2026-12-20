package ca.bralten.actshift.domain

import ca.bralten.actshift.domain.model.ChecklistDailyLog
import ca.bralten.actshift.domain.model.ChecklistItem
import ca.bralten.actshift.domain.model.ChecklistLogStatus
import java.time.LocalDate

enum class ChecklistHistoryRange(val label: String, val days: Long?) {
  LAST_14_DAYS("14d", 14L),
  LAST_30_DAYS("30d", 30L),
  LAST_90_DAYS("90d", 90L),
  ALL_TIME("All", null),
}

data class ChecklistMatrixRow(
  val logicalDate: LocalDate,
  val cells: List<ChecklistLogStatus?>,
)

data class ChecklistMatrixData(
  val columns: List<ChecklistItem>,
  val rows: List<ChecklistMatrixRow>,
  val startDate: LocalDate,
  val endDate: LocalDate,
  val range: ChecklistHistoryRange,
)

/**
 * Shared pure-JVM matrix builder consumed by both the in-app History Matrix viewer
 * and the landscape columnar PDF exporter.
 */
object ChecklistMatrixBuilder {

  fun build(
    items: List<ChecklistItem>,
    logs: List<ChecklistDailyLog>,
    range: ChecklistHistoryRange,
    todayLogicalDate: LocalDate,
  ): ChecklistMatrixData {
    val startDate =
      when (val days = range.days) {
        null -> {
          val earliestLog = logs.minOfOrNull { it.logicalDate }
          val earliestItem = items.minOfOrNull { it.createdLogicalDate }
          listOfNotNull(earliestLog, earliestItem, todayLogicalDate).minOrNull() ?: todayLogicalDate
        }
        else -> todayLogicalDate.minusDays(days - 1L)
      }
    val endDate = todayLogicalDate

    val logsInRange =
      logs.filter { !it.logicalDate.isBefore(startDate) && !it.logicalDate.isAfter(endDate) }
    val itemIdsWithLogsInRange = logsInRange.mapTo(mutableSetOf()) { it.itemId }

    val orderedItems =
      items
        .sortedWith(
          compareByDescending<ChecklistItem> { it.isActive }
            .thenBy { it.sortOrder }
            .thenBy { it.id },
        )
        .filter { item ->
          when (range) {
            ChecklistHistoryRange.ALL_TIME -> true
            else -> item.isActive || item.id in itemIdsWithLogsInRange
          }
        }

    val lookup = mutableMapOf<Pair<Long, LocalDate>, ChecklistLogStatus>()
    for (log in logsInRange) {
      lookup[log.itemId to log.logicalDate] = log.status
    }

    val rows = mutableListOf<ChecklistMatrixRow>()
    var day = startDate
    while (!day.isAfter(endDate)) {
      val cells = orderedItems.map { item -> lookup[item.id to day] }
      rows += ChecklistMatrixRow(logicalDate = day, cells = cells)
      day = day.plusDays(1)
    }

    return ChecklistMatrixData(
      columns = orderedItems,
      rows = rows,
      startDate = startDate,
      endDate = endDate,
      range = range,
    )
  }

  /**
   * Splits columns into page-sized horizontal chunks for PDF pagination.
   */
  fun <T> chunkColumns(columns: List<T>, maxPerPage: Int): List<List<T>> {
    val safeSize = maxPerPage.coerceAtLeast(1)
    return if (columns.isEmpty()) listOf(emptyList()) else columns.chunked(safeSize)
  }
}
