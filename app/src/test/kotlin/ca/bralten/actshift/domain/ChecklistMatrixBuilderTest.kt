package ca.bralten.actshift.domain

import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistDailyLog
import ca.bralten.actshift.domain.model.ChecklistItem
import ca.bralten.actshift.domain.model.ChecklistLogStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ChecklistMatrixBuilderTest {

  private fun item(id: Long, title: String, active: Boolean = true, order: Int = 0) =
    ChecklistItem(
      id = id,
      title = title,
      note = null,
      cadenceType = ChecklistCadenceType.DAILY,
      intervalMinDays = 1,
      intervalMaxDays = 1,
      nudgeTimeMinutes = null,
      isActive = active,
      sortOrder = order,
      createdLogicalDate = LocalDate.of(2026, 12, 1),
      nextAvailableDate = LocalDate.of(2026, 12, 20),
      deferredUntilDate = null,
    )

  @Test
  fun buildsChronologicalRowsWithActiveAndArchivedColumns() {
    val active = item(1L, "Brush teeth", active = true, order = 0)
    val archivedWithLog = item(2L, "Old task", active = false, order = 1)
    val archivedWithoutLog = item(3L, "Never logged", active = false, order = 2)
    val today = LocalDate.of(2026, 12, 20)

    val logs =
      listOf(
        ChecklistDailyLog(1L, 1L, today.minusDays(2), ChecklistLogStatus.DONE, 100L),
        ChecklistDailyLog(2L, 1L, today.minusDays(1), ChecklistLogStatus.IGNORED, null),
        ChecklistDailyLog(3L, 2L, today.minusDays(1), ChecklistLogStatus.SKIPPED, 200L),
      )

    val matrix14 =
      ChecklistMatrixBuilder.build(
        items = listOf(archivedWithoutLog, archivedWithLog, active),
        logs = logs,
        range = ChecklistHistoryRange.LAST_14_DAYS,
        todayLogicalDate = today,
      )

    assertEquals(14, matrix14.rows.size)
    assertEquals(today.minusDays(13), matrix14.rows.first().logicalDate)
    assertEquals(today, matrix14.rows.last().logicalDate)
    assertEquals(listOf(1L, 2L), matrix14.columns.map { it.id })

    val rowMinus2 = matrix14.rows.first { it.logicalDate == today.minusDays(2) }
    assertEquals(ChecklistLogStatus.DONE, rowMinus2.cells[0])
    assertNull(rowMinus2.cells[1])

    val rowMinus1 = matrix14.rows.first { it.logicalDate == today.minusDays(1) }
    assertEquals(ChecklistLogStatus.IGNORED, rowMinus1.cells[0])
    assertEquals(ChecklistLogStatus.SKIPPED, rowMinus1.cells[1])

    val matrixAll =
      ChecklistMatrixBuilder.build(
        items = listOf(archivedWithoutLog, archivedWithLog, active),
        logs = logs,
        range = ChecklistHistoryRange.ALL_TIME,
        todayLogicalDate = today,
      )
    assertEquals(listOf(1L, 2L, 3L), matrixAll.columns.map { it.id })
  }

  @Test
  fun chunkColumnsSplitsWideMatricesCleanly() {
    val cols = (1..26).toList()
    val chunks = ChecklistMatrixBuilder.chunkColumns(cols, 12)
    assertEquals(3, chunks.size)
    assertEquals(12, chunks[0].size)
    assertEquals(12, chunks[1].size)
    assertEquals(2, chunks[2].size)
  }
}
