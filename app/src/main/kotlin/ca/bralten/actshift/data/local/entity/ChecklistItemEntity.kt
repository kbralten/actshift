package ca.bralten.actshift.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistItem
import java.time.LocalDate

@Entity(
  tableName = "checklist_items",
  indices = [
    Index(value = ["isActive", "sortOrder"]),
    Index(value = ["nextAvailableDate"]),
  ],
)
data class ChecklistItemEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val title: String,
  val note: String? = null,
  val cadenceType: ChecklistCadenceType = ChecklistCadenceType.DAILY,
  val intervalMinDays: Int = 1,
  val intervalMaxDays: Int = 1,
  val nudgeTimeMinutes: Int? = null,
  val isActive: Boolean = true,
  val sortOrder: Int = 0,
  val createdLogicalDate: LocalDate,
  val nextAvailableDate: LocalDate,
  val deferredUntilDate: LocalDate? = null,
) {
  fun toDomain(): ChecklistItem =
    ChecklistItem(
      id = id,
      title = title,
      note = note,
      cadenceType = cadenceType,
      intervalMinDays = intervalMinDays,
      intervalMaxDays = intervalMaxDays,
      nudgeTimeMinutes = nudgeTimeMinutes,
      isActive = isActive,
      sortOrder = sortOrder,
      createdLogicalDate = createdLogicalDate,
      nextAvailableDate = nextAvailableDate,
      deferredUntilDate = deferredUntilDate,
    )
}
