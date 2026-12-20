package ca.bralten.actshift.domain

import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistStarterTemplate

object ChecklistStarterLibrary {
  val starterTemplates: List<ChecklistStarterTemplate> =
    listOf(
      ChecklistStarterTemplate(
        title = "Brush teeth",
        note = "Even a quick brush counts",
        cadenceType = ChecklistCadenceType.DAILY,
      ),
      ChecklistStarterTemplate(
        title = "Take medication",
        note = null,
        cadenceType = ChecklistCadenceType.DAILY,
      ),
      ChecklistStarterTemplate(
        title = "Exercise",
        note = "Even 10 mins counts",
        cadenceType = ChecklistCadenceType.ELASTIC,
        intervalMinDays = 2,
        intervalMaxDays = 3,
      ),
      ChecklistStarterTemplate(
        title = "Tidy kitchen",
        note = "Reset the sink or counters",
        cadenceType = ChecklistCadenceType.ELASTIC,
        intervalMinDays = 1,
        intervalMaxDays = 2,
      ),
      ChecklistStarterTemplate(
        title = "Water plants",
        note = "Check soil moisture first",
        cadenceType = ChecklistCadenceType.ELASTIC,
        intervalMinDays = 3,
        intervalMaxDays = 5,
      ),
      ChecklistStarterTemplate(
        title = "Laundry",
        note = "One small load",
        cadenceType = ChecklistCadenceType.ELASTIC,
        intervalMinDays = 5,
        intervalMaxDays = 7,
      ),
    )
}
