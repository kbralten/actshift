package ca.bralten.actshift.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import ca.bralten.actshift.domain.model.ChecklistDailyLog
import ca.bralten.actshift.domain.model.ChecklistLogStatus
import java.time.LocalDate

@Entity(
  tableName = "checklist_daily_logs",
  foreignKeys = [
    ForeignKey(
      entity = ChecklistItemEntity::class,
      parentColumns = ["id"],
      childColumns = ["itemId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [
    Index(value = ["itemId", "logicalDate"], unique = true),
    Index(value = ["logicalDate"]),
  ],
)
data class ChecklistDailyLogEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val itemId: Long,
  val logicalDate: LocalDate,
  val status: ChecklistLogStatus,
  val actedAtMillis: Long? = null,
  val previousNextAvailableDate: LocalDate? = null,
) {
  fun toDomain(): ChecklistDailyLog =
    ChecklistDailyLog(
      id = id,
      itemId = itemId,
      logicalDate = logicalDate,
      status = status,
      actedAtMillis = actedAtMillis,
      previousNextAvailableDate = previousNextAvailableDate,
    )
}
