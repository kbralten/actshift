package ca.bralten.actshift.fakes

import ca.bralten.actshift.data.local.dao.ActivationLogDao
import ca.bralten.actshift.data.local.dao.ActivityTemplateDao
import ca.bralten.actshift.data.local.dao.ChecklistDailyLogDao
import ca.bralten.actshift.data.local.dao.ChecklistItemDao
import ca.bralten.actshift.data.local.dao.QuickIdeaDao
import ca.bralten.actshift.data.local.dao.ScheduledActivityDao
import ca.bralten.actshift.data.local.entity.ActivationLogEntity
import ca.bralten.actshift.data.local.entity.ActivityTemplateEntity
import ca.bralten.actshift.data.local.entity.ActivityWithLogEntity
import ca.bralten.actshift.data.local.entity.ChecklistDailyLogEntity
import ca.bralten.actshift.data.local.entity.ChecklistItemEntity
import ca.bralten.actshift.data.local.entity.QuickIdeaEntity
import ca.bralten.actshift.data.local.entity.ScheduledActivityEntity
import java.time.LocalDate
import ca.bralten.actshift.domain.EnergyLevel
import ca.bralten.actshift.domain.model.ActivityCategory
import ca.bralten.actshift.domain.model.ActivityStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class FakeActivityTemplateDao : ActivityTemplateDao {
  private val items = MutableStateFlow<List<ActivityTemplateEntity>>(emptyList())
  private var nextId = 1L

  override suspend fun insert(template: ActivityTemplateEntity): Long {
    val id = if (template.id == 0L) nextId++ else template.id
    val saved = template.copy(id = id)
    items.value = items.value.filterNot { it.id == id } + saved
    return id
  }

  override suspend fun update(template: ActivityTemplateEntity) {
    items.value = items.value.map { if (it.id == template.id) template else it }
  }

  override fun observeActiveTemplates(): Flow<List<ActivityTemplateEntity>> =
    items.map { list -> list.filter { it.isActive } }

  override suspend fun getActiveTemplates(): List<ActivityTemplateEntity> =
    items.value.filter { it.isActive }

  override suspend fun getById(id: Long): ActivityTemplateEntity? =
    items.value.firstOrNull { it.id == id }

  override suspend fun deactivate(id: Long) {
    items.value = items.value.map { if (it.id == id) it.copy(isActive = false) else it }
  }

  override suspend fun updateCalendarEventId(id: Long, calendarEventId: Long?) {
    items.value = items.value.map { if (it.id == id) it.copy(calendarEventId = calendarEventId) else it }
  }
}

class FakeScheduledActivityDao : ScheduledActivityDao {
  val items = MutableStateFlow<List<ScheduledActivityEntity>>(emptyList())
  private var nextId = 1L

  override suspend fun insert(activity: ScheduledActivityEntity): Long {
    val id = if (activity.id == 0L) nextId++ else activity.id
    val saved = activity.copy(id = id)
    items.value = items.value.filterNot { it.id == id } + saved
    return id
  }

  override suspend fun update(activity: ScheduledActivityEntity) {
    items.value = items.value.map { if (it.id == activity.id) activity else it }
  }

  override suspend fun getById(id: Long): ScheduledActivityEntity? =
    items.value.firstOrNull { it.id == id }

  override fun observeById(id: Long): Flow<ScheduledActivityEntity?> =
    items.map { list -> list.firstOrNull { it.id == id } }

  override fun observeUpcomingAndActive(): Flow<List<ScheduledActivityEntity>> =
    items.map { list ->
      list.filter { it.status == ActivityStatus.SCHEDULED || it.status == ActivityStatus.IN_PROGRESS }
        .sortedBy { it.scheduledStartEpochMs }
    }

  override fun observeUncompleted(): Flow<List<ScheduledActivityEntity>> =
    items.map { list -> list.filter { it.status == ActivityStatus.UNCOMPLETED } }

  override suspend fun getUpcomingAndActive(): List<ScheduledActivityEntity> =
    items.value.filter { it.status == ActivityStatus.SCHEDULED || it.status == ActivityStatus.IN_PROGRESS }

  override suspend fun getAllScheduled(): List<ScheduledActivityEntity> =
    items.value.filter { it.status == ActivityStatus.SCHEDULED }

  override suspend fun findByTemplateAndStart(templateId: Long, startMs: Long): ScheduledActivityEntity? =
    items.value.firstOrNull { it.templateId == templateId && it.scheduledStartEpochMs == startMs }

  override suspend fun findByCalendarInstance(eventId: Long, instanceBeginMs: Long): ScheduledActivityEntity? =
    items.value.firstOrNull { it.calendarEventId == eventId && it.calendarInstanceBeginMs == instanceBeginMs }

  override suspend fun findScheduledByCalendarEventId(eventId: Long): List<ScheduledActivityEntity> =
    items.value.filter { it.calendarEventId == eventId && it.status == ActivityStatus.SCHEDULED }

  override suspend fun updateStatus(id: Long, status: ActivityStatus) {
    items.value = items.value.map { if (it.id == id) it.copy(status = status) else it }
  }

  override suspend fun updateDetails(
    id: Long,
    title: String,
    category: ActivityCategory,
    scheduledStartEpochMs: Long,
    durationMinutes: Int,
  ) {
    items.value = items.value.map {
      if (it.id == id) {
        it.copy(
          title = title,
          category = category,
          scheduledStartEpochMs = scheduledStartEpochMs,
          durationMinutes = durationMinutes,
        )
      } else {
        it
      }
    }
  }

  override suspend fun reschedule(id: Long, newStartMs: Long) {
    items.value = items.value.map {
      if (it.id == id) {
        it.copy(
          scheduledStartEpochMs = newStartMs,
          snoozeCount = it.snoozeCount + 1,
          status = ActivityStatus.SCHEDULED,
        )
      } else {
        it
      }
    }
  }

  override suspend fun updateCalendarLink(id: Long, eventId: Long?, instanceBeginMs: Long?) {
    items.value = items.value.map {
      if (it.id == id) it.copy(calendarEventId = eventId, calendarInstanceBeginMs = instanceBeginMs) else it
    }
  }

  override suspend fun markInProgress(id: Long, startedAtMs: Long, timerEndMs: Long?) {
    items.value = items.value.map {
      if (it.id == id) {
        it.copy(status = ActivityStatus.IN_PROGRESS, startedAtEpochMs = startedAtMs, timerEndEpochMs = timerEndMs)
      } else {
        it
      }
    }
  }

  override suspend fun updateTimerEnd(id: Long, timerEndMs: Long?) {
    items.value = items.value.map { if (it.id == id) it.copy(timerEndEpochMs = timerEndMs) else it }
  }

  override suspend fun markCompleted(id: Long, completedAtMs: Long) {
    items.value = items.value.map {
      if (it.id == id) {
        it.copy(status = ActivityStatus.COMPLETED, completedAtEpochMs = completedAtMs, timerEndEpochMs = null)
      } else {
        it
      }
    }
  }

  override suspend fun deleteById(id: Long) {
    items.value = items.value.filterNot { it.id == id }
  }

  override suspend fun deleteFutureForTemplate(templateId: Long) {
    items.value = items.value.filterNot { it.templateId == templateId && it.status == ActivityStatus.SCHEDULED }
  }
}

class FakeActivationLogDao(
  private val scheduledDao: FakeScheduledActivityDao,
) : ActivationLogDao {
  val logs = MutableStateFlow<List<ActivationLogEntity>>(emptyList())
  private var nextId = 1L

  override suspend fun upsert(log: ActivationLogEntity): Long {
    val id = if (log.id == 0L) nextId++ else log.id
    val saved = log.copy(id = id)
    logs.value = logs.value.filterNot { it.activityId == log.activityId } + saved
    return id
  }

  override suspend fun getByActivityId(activityId: Long): ActivationLogEntity? =
    logs.value.firstOrNull { it.activityId == activityId }

  override suspend fun updatePostLog(
    activityId: Long,
    postDepression: Int,
    postPleasure: Int,
    postAchievement: Int,
    postLoggedAtEpochMs: Long,
    reflectionNote: String?,
  ) {
    logs.value = logs.value.map {
      if (it.activityId == activityId) {
        it.copy(
          postDepression = postDepression,
          postPleasure = postPleasure,
          postAchievement = postAchievement,
          postLoggedAtEpochMs = postLoggedAtEpochMs,
          reflectionNote = reflectionNote,
        )
      } else {
        it
      }
    }
  }

  override suspend fun updateReflectionNote(
    activityId: Long,
    reflectionNote: String?,
  ) {
    logs.value = logs.value.map {
      if (it.activityId == activityId) {
        it.copy(reflectionNote = reflectionNote)
      } else {
        it
      }
    }
  }

  override fun observeActivityWithLog(activityId: Long): Flow<ActivityWithLogEntity?> =
    combine(scheduledDao.items, logs) { activities, allLogs ->
      val activity = activities.firstOrNull { it.id == activityId } ?: return@combine null
      ActivityWithLogEntity(activity, allLogs.firstOrNull { it.activityId == activityId })
    }

  override suspend fun getActivityWithLog(activityId: Long): ActivityWithLogEntity? {
    val activity = scheduledDao.getById(activityId) ?: return null
    return ActivityWithLogEntity(activity, getByActivityId(activityId))
  }

  override fun observeCompletedHistory(): Flow<List<ActivityWithLogEntity>> =
    combine(scheduledDao.items, logs) { activities, allLogs ->
      activities
        .filter { it.status == ActivityStatus.COMPLETED }
        .mapNotNull { activity ->
          val log = allLogs.firstOrNull { it.activityId == activity.id && it.postLoggedAtEpochMs != null }
          log?.let { ActivityWithLogEntity(activity, it) }
        }
    }

  override fun observeAbandonedActivities(cutoffEpochMs: Long): Flow<List<ActivityWithLogEntity>> =
    combine(scheduledDao.items, logs) { activities, allLogs ->
      activities
        .filter { it.status == ActivityStatus.IN_PROGRESS }
        .mapNotNull { activity ->
          val log = allLogs.firstOrNull {
            it.activityId == activity.id && it.postLoggedAtEpochMs == null && it.preLoggedAtEpochMs <= cutoffEpochMs
          }
          log?.let { ActivityWithLogEntity(activity, it) }
        }
    }

  override suspend fun getAbandonedActivities(cutoffEpochMs: Long): List<ActivityWithLogEntity> =
    scheduledDao.items.value
      .filter { it.status == ActivityStatus.IN_PROGRESS }
      .mapNotNull { activity ->
        val log = logs.value.firstOrNull {
          it.activityId == activity.id && it.postLoggedAtEpochMs == null && it.preLoggedAtEpochMs <= cutoffEpochMs
        }
        log?.let { ActivityWithLogEntity(activity, it) }
      }
}

class FakeQuickIdeaDao : QuickIdeaDao {
  val items = MutableStateFlow<List<QuickIdeaEntity>>(emptyList())
  private var nextId = 1L

  override fun observeAll(): Flow<List<QuickIdeaEntity>> =
    items.map { list ->
      list.sortedWith(compareBy<QuickIdeaEntity> { it.isStarter }.thenByDescending { it.id })
    }

  override suspend fun countAll(): Int = items.value.size

  override suspend fun getExistingStarterKeys(): List<String> =
    items.value.mapNotNull { it.starterKey }

  override suspend fun insert(idea: QuickIdeaEntity): Long {
    val id = if (idea.id == 0L) nextId++ else idea.id
    val saved = idea.copy(id = id)
    items.value = items.value.filterNot { it.id == id } + saved
    return id
  }

  override suspend fun insertAll(ideas: List<QuickIdeaEntity>) {
    val current = items.value.toMutableList()
    for (idea in ideas) {
      val id = if (idea.id == 0L) nextId++ else idea.id
      current.removeAll { it.id == id }
      current.add(idea.copy(id = id))
    }
    items.value = current
  }

  override suspend fun update(
    id: Long,
    title: String,
    durationMinutes: Int,
    category: ActivityCategory,
    energyLevel: EnergyLevel,
  ) {
    items.value =
      items.value.map {
        if (it.id == id) {
          it.copy(
            title = title,
            durationMinutes = durationMinutes,
            category = category,
            energyLevel = energyLevel,
          )
        } else {
          it
        }
      }
  }

  override suspend fun deleteById(id: Long) {
    items.value = items.value.filterNot { it.id == id }
  }
}

class FakeChecklistItemDao : ChecklistItemDao {
  val items = MutableStateFlow<List<ChecklistItemEntity>>(emptyList())
  private var nextId = 1L

  override fun observeAll(): Flow<List<ChecklistItemEntity>> =
    items.map { list -> list.sortedWith(compareByDescending<ChecklistItemEntity> { it.isActive }.thenBy { it.sortOrder }.thenBy { it.id }) }

  override fun observeActive(): Flow<List<ChecklistItemEntity>> =
    items.map { list -> list.filter { it.isActive }.sortedWith(compareBy<ChecklistItemEntity> { it.sortOrder }.thenBy { it.id }) }

  override suspend fun getAllActive(): List<ChecklistItemEntity> =
    items.value.filter { it.isActive }.sortedWith(compareBy<ChecklistItemEntity> { it.sortOrder }.thenBy { it.id })

  override suspend fun getAll(): List<ChecklistItemEntity> =
    items.value.sortedWith(compareByDescending<ChecklistItemEntity> { it.isActive }.thenBy { it.sortOrder }.thenBy { it.id })

  override suspend fun getById(id: Long): ChecklistItemEntity? =
    items.value.firstOrNull { it.id == id }

  override suspend fun getMaxSortOrder(): Int? =
    items.value.filter { it.isActive }.maxOfOrNull { it.sortOrder }

  override suspend fun insert(item: ChecklistItemEntity): Long {
    val id = if (item.id == 0L) nextId++ else item.id
    val saved = item.copy(id = id)
    items.value = items.value.filterNot { it.id == id } + saved
    return id
  }

  override suspend fun update(item: ChecklistItemEntity) {
    items.value = items.value.map { if (it.id == item.id) item else it }
  }

  override suspend fun deleteById(id: Long) {
    items.value = items.value.filterNot { it.id == id }
  }

  override suspend fun updateAvailability(
    id: Long,
    nextAvailableDate: LocalDate,
    deferredUntilDate: LocalDate?,
  ) {
    items.value =
      items.value.map {
        if (it.id == id) {
          it.copy(nextAvailableDate = nextAvailableDate, deferredUntilDate = deferredUntilDate)
        } else {
          it
        }
      }
  }

  override suspend fun updateSortOrder(id: Long, sortOrder: Int) {
    items.value = items.value.map { if (it.id == id) it.copy(sortOrder = sortOrder) else it }
  }

  override suspend fun setActive(id: Long, isActive: Boolean) {
    items.value = items.value.map { if (it.id == id) it.copy(isActive = isActive) else it }
  }
}

class FakeChecklistDailyLogDao : ChecklistDailyLogDao {
  val logs = MutableStateFlow<List<ChecklistDailyLogEntity>>(emptyList())
  private var nextId = 1L

  override fun observeByLogicalDate(logicalDate: LocalDate): Flow<List<ChecklistDailyLogEntity>> =
    logs.map { list -> list.filter { it.logicalDate == logicalDate }.sortedBy { it.id } }

  override fun observeRange(
    startDate: LocalDate,
    endDate: LocalDate,
  ): Flow<List<ChecklistDailyLogEntity>> =
    logs.map { list ->
      list.filter { !it.logicalDate.isBefore(startDate) && !it.logicalDate.isAfter(endDate) }
        .sortedWith(compareBy<ChecklistDailyLogEntity> { it.logicalDate }.thenBy { it.itemId })
    }

  override fun observeAll(): Flow<List<ChecklistDailyLogEntity>> =
    logs.map { list -> list.sortedWith(compareBy<ChecklistDailyLogEntity> { it.logicalDate }.thenBy { it.itemId }) }

  override suspend fun getByItemAndDate(
    itemId: Long,
    logicalDate: LocalDate,
  ): ChecklistDailyLogEntity? =
    logs.value.firstOrNull { it.itemId == itemId && it.logicalDate == logicalDate }

  override suspend fun getLogsInRange(
    startDate: LocalDate,
    endDate: LocalDate,
  ): List<ChecklistDailyLogEntity> =
    logs.value.filter { !it.logicalDate.isBefore(startDate) && !it.logicalDate.isAfter(endDate) }
      .sortedWith(compareBy<ChecklistDailyLogEntity> { it.logicalDate }.thenBy { it.itemId })

  override suspend fun getAllLogs(): List<ChecklistDailyLogEntity> =
    logs.value.sortedWith(compareBy<ChecklistDailyLogEntity> { it.logicalDate }.thenBy { it.itemId })

  override suspend fun insertIgnore(log: ChecklistDailyLogEntity): Long {
    val existing = getByItemAndDate(log.itemId, log.logicalDate)
    if (existing != null) return -1L
    val id = if (log.id == 0L) nextId++ else log.id
    logs.value = logs.value + log.copy(id = id)
    return id
  }

  override suspend fun upsert(log: ChecklistDailyLogEntity): Long {
    val existing = getByItemAndDate(log.itemId, log.logicalDate)
    val id = existing?.id ?: if (log.id == 0L) nextId++ else log.id
    val saved = log.copy(id = id)
    logs.value = logs.value.filterNot { it.itemId == log.itemId && it.logicalDate == log.logicalDate } + saved
    return id
  }

  override suspend fun deleteByItemAndDate(
    itemId: Long,
    logicalDate: LocalDate,
  ) {
    logs.value = logs.value.filterNot { it.itemId == itemId && it.logicalDate == logicalDate }
  }
}
