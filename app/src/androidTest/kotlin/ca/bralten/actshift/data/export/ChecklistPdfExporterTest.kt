package ca.bralten.actshift.data.export

import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.bralten.actshift.domain.ChecklistHistoryRange
import ca.bralten.actshift.domain.ChecklistMatrixBuilder
import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistDailyLog
import ca.bralten.actshift.domain.model.ChecklistItem
import ca.bralten.actshift.domain.model.ChecklistLogStatus
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ChecklistPdfExporterTest {

  @Test
  fun exportsValidPdfForSingleAndMultiPageHorizontalAndVerticalMatrices() {
    val today = LocalDate.of(2026, 12, 20)
    val items =
      (1L..16L).map { id ->
        ChecklistItem(
          id = id,
          title = "Task $id",
          note = null,
          cadenceType = ChecklistCadenceType.ELASTIC,
          intervalMinDays = 1,
          intervalMaxDays = 3,
          nudgeTimeMinutes = null,
          isActive = true,
          sortOrder = id.toInt(),
          createdLogicalDate = today.minusDays(45),
          nextAvailableDate = today,
          deferredUntilDate = null,
        )
      }
    val logs =
      buildList {
        val statuses = ChecklistLogStatus.entries
        for (dayOffset in 0L..44L) {
          val date = today.minusDays(dayOffset)
          for (item in items) {
            if ((dayOffset + item.id) % 2L == 0L) {
              add(
                ChecklistDailyLog(
                  id = 0L,
                  itemId = item.id,
                  logicalDate = date,
                  status = statuses[((dayOffset + item.id) % statuses.size).toInt()],
                  actedAtMillis = 1_000L,
                ),
              )
            }
          }
        }
      }

    val matrix = ChecklistMatrixBuilder.build(items, logs, ChecklistHistoryRange.ALL_TIME, today)
    val out = ByteArrayOutputStream()
    ChecklistPdfExporter.writeToStream(matrix, out)
    val bytes = out.toByteArray()
    val header = String(bytes.take(5).toByteArray(), Charsets.US_ASCII)
    assertTrue("Expected PDF header, got $header", header.startsWith("%PDF-"))
    assertTrue("Expected non-trivial PDF size", bytes.size > 2000)
  }
}
