package ca.bralten.actshift.domain.model

import java.time.LocalDate

enum class ChecklistCadenceType(val label: String) {
  DAILY("Every Day"),
  ELASTIC("Elastic Interval"),
}

enum class ChecklistLogStatus(val label: String, val symbol: String) {
  IGNORED("Ignored", "□"),
  DONE("Done", "■"),
  DEFERRED("Deferred", "•"),
  SKIPPED("Skipped", "✕"),
}

data class ChecklistItem(
  val id: Long,
  val title: String,
  val note: String?,
  val cadenceType: ChecklistCadenceType,
  val intervalMinDays: Int,
  val intervalMaxDays: Int,
  val nudgeTimeMinutes: Int?,
  val isActive: Boolean,
  val sortOrder: Int,
  val createdLogicalDate: LocalDate,
  val nextAvailableDate: LocalDate,
  val deferredUntilDate: LocalDate?,
) {
  val canDefer: Boolean
    get() =
      cadenceType == ChecklistCadenceType.ELASTIC &&
        !(intervalMinDays.coerceAtLeast(1) == 1 && intervalMaxDays.coerceAtLeast(1) == 1)

  fun cadenceSummary(): String =
    when (cadenceType) {
      ChecklistCadenceType.DAILY -> "Every day"
      ChecklistCadenceType.ELASTIC -> {
        val min = intervalMinDays.coerceAtLeast(1)
        val max = intervalMaxDays.coerceAtLeast(min)
        if (min == max) {
          if (min == 1) "Every day" else "Every $min days"
        } else {
          "Every $min–$max days"
        }
      }
    }
}

data class ChecklistDailyLog(
  val id: Long,
  val itemId: Long,
  val logicalDate: LocalDate,
  val status: ChecklistLogStatus,
  val actedAtMillis: Long?,
  val previousNextAvailableDate: LocalDate? = null,
)

data class HandledChecklistEntry(
  val item: ChecklistItem,
  val log: ChecklistDailyLog,
)

data class ChecklistStarterTemplate(
  val title: String,
  val note: String?,
  val cadenceType: ChecklistCadenceType,
  val intervalMinDays: Int = 1,
  val intervalMaxDays: Int = 1,
)
