package ca.bralten.actshift.data.local

import androidx.room.TypeConverter
import ca.bralten.actshift.domain.EnergyLevel
import ca.bralten.actshift.domain.model.ActivityCategory
import ca.bralten.actshift.domain.model.ActivityStatus
import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistLogStatus
import java.time.LocalDate

class Converters {
  @TypeConverter
  fun fromActivityCategory(category: ActivityCategory): String = category.name

  @TypeConverter
  fun toActivityCategory(value: String): ActivityCategory =
    ActivityCategory.entries.firstOrNull { it.name == value } ?: ActivityCategory.BOTH

  @TypeConverter
  fun fromActivityStatus(status: ActivityStatus): String = status.name

  @TypeConverter
  fun toActivityStatus(value: String): ActivityStatus =
    ActivityStatus.entries.firstOrNull { it.name == value } ?: ActivityStatus.SCHEDULED

  @TypeConverter
  fun fromEnergyLevel(level: EnergyLevel): String = level.name

  @TypeConverter
  fun toEnergyLevel(value: String): EnergyLevel =
    when (value) {
      "VERY_LOW" -> EnergyLevel.LOW
      "MODERATE" -> EnergyLevel.HIGH
      else -> EnergyLevel.entries.firstOrNull { it.name == value } ?: EnergyLevel.LOW
    }

  @TypeConverter
  fun fromLocalDate(date: LocalDate?): String? = date?.toString()

  @TypeConverter
  fun toLocalDate(value: String?): LocalDate? = value?.let { LocalDate.parse(it) }

  @TypeConverter
  fun fromChecklistCadenceType(type: ChecklistCadenceType): String = type.name

  @TypeConverter
  fun toChecklistCadenceType(value: String): ChecklistCadenceType =
    ChecklistCadenceType.entries.firstOrNull { it.name == value } ?: ChecklistCadenceType.DAILY

  @TypeConverter
  fun fromChecklistLogStatus(status: ChecklistLogStatus): String = status.name

  @TypeConverter
  fun toChecklistLogStatus(value: String): ChecklistLogStatus =
    ChecklistLogStatus.entries.firstOrNull { it.name == value } ?: ChecklistLogStatus.IGNORED
}
