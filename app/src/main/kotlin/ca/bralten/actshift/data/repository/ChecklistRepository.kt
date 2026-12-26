package ca.bralten.actshift.data.repository

import ca.bralten.actshift.data.local.dao.ChecklistDailyLogDao
import ca.bralten.actshift.data.local.dao.ChecklistItemDao
import ca.bralten.actshift.data.local.entity.ChecklistDailyLogEntity
import ca.bralten.actshift.data.local.entity.ChecklistItemEntity
import ca.bralten.actshift.data.prefs.UserPreferencesRepository
import ca.bralten.actshift.domain.ChecklistScheduler
import ca.bralten.actshift.domain.ChecklistStarterLibrary
import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistDailyLog
import ca.bralten.actshift.domain.model.ChecklistItem
import ca.bralten.actshift.domain.model.ChecklistLogStatus
import ca.bralten.actshift.domain.model.ChecklistStarterTemplate
import ca.bralten.actshift.domain.model.HandledChecklistEntry
import ca.bralten.actshift.notifications.AlarmScheduler
import ca.bralten.actshift.notifications.NotificationHelper
import ca.bralten.actshift.widget.WidgetUpdater
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/**
 * Single source of truth for the opt-in Daily Checklist open task pool,
 * rollover/IGNORED backfill, completion-relative elastic scheduling, and checklist alarms.
 */
class ChecklistRepository(
  private val itemDao: ChecklistItemDao,
  private val dailyLogDao: ChecklistDailyLogDao,
  private val preferencesRepository: UserPreferencesRepository,
  private val alarmScheduler: AlarmScheduler,
  private val notificationHelper: NotificationHelper,
  private val widgetUpdater: WidgetUpdater = WidgetUpdater.NoOp,
  private val random: Random = Random.Default,
  private val zoneId: ZoneId = ZoneId.systemDefault(),
) {

  fun observeAllItems(): Flow<List<ChecklistItem>> =
    itemDao.observeAll().map { list -> list.map { it.toDomain() } }

  fun observeOpenTasks(logicalDate: LocalDate): Flow<List<ChecklistItem>> =
    itemDao.observeActive().map { list ->
      list
        .map { it.toDomain() }
        .filter { ChecklistScheduler.isOpenAndVisible(it, logicalDate) }
    }

  fun observeHandledToday(logicalDate: LocalDate): Flow<List<HandledChecklistEntry>> =
    combine(
      itemDao.observeAll(),
      dailyLogDao.observeByLogicalDate(logicalDate),
    ) { items, logs ->
      val itemMap = items.associateBy { it.id }
      logs
        .filter { it.status != ChecklistLogStatus.IGNORED }
        .mapNotNull { log ->
          val item = itemMap[log.itemId]?.toDomain() ?: return@mapNotNull null
          HandledChecklistEntry(item = item, log = log.toDomain())
        }
    }

  fun observeLogsInRange(
    startDate: LocalDate,
    endDate: LocalDate,
  ): Flow<List<ChecklistDailyLog>> =
    dailyLogDao.observeRange(startDate, endDate).map { list -> list.map { it.toDomain() } }

  fun observeAllLogs(): Flow<List<ChecklistDailyLog>> =
    dailyLogDao.observeAll().map { list -> list.map { it.toDomain() } }

  suspend fun getAllItems(): List<ChecklistItem> =
    itemDao.getAll().map { it.toDomain() }

  suspend fun getAllLogs(): List<ChecklistDailyLog> =
    dailyLogDao.getAllLogs().map { it.toDomain() }

  suspend fun getLogsInRange(
    startDate: LocalDate,
    endDate: LocalDate,
  ): List<ChecklistDailyLog> =
    dailyLogDao.getLogsInRange(startDate, endDate).map { it.toDomain() }

  suspend fun getItem(itemId: Long): ChecklistItem? =
    itemDao.getById(itemId)?.toDomain()

  suspend fun currentLogicalDate(nowMs: Long = System.currentTimeMillis()): LocalDate {
    val prefs = preferencesRepository.getCurrent()
    return ChecklistScheduler.logicalDateFor(nowMs, prefs.checklistRolloverHour, zoneId)
  }

  /**
   * Backfills IGNORED (□) rows for every past logical day an active task sat open without a
   * DONE / SKIPPED / DEFERRED entry. Paused completely when Daily Checklist is toggled off.
   */
  suspend fun finalizeMissedDays(
    nowMs: Long = System.currentTimeMillis(),
  ) {
    val prefs = preferencesRepository.getCurrent()
    if (!prefs.dailyChecklistEnabled) return

    val today = ChecklistScheduler.logicalDateFor(nowMs, prefs.checklistRolloverHour, zoneId)
    val yesterday = today.minusDays(1)
    val lastRolloverRaw = prefs.checklistLastRolloverDate
    if (lastRolloverRaw == null) {
      preferencesRepository.setChecklistLastRolloverDate(yesterday.toString())
      return
    }
    val lastRollover =
      runCatching { LocalDate.parse(lastRolloverRaw) }.getOrNull() ?: run {
        preferencesRepository.setChecklistLastRolloverDate(yesterday.toString())
        return
      }
    if (!lastRollover.isBefore(yesterday)) return

    val activeItems = itemDao.getAllActive().map { it.toDomain() }
    var day = lastRollover.plusDays(1)
    while (!day.isAfter(yesterday)) {
      for (item in activeItems) {
        if (ChecklistScheduler.isOpenOnLogicalDate(item, day)) {
          dailyLogDao.insertIgnore(
            ChecklistDailyLogEntity(
              itemId = item.id,
              logicalDate = day,
              status = ChecklistLogStatus.IGNORED,
              actedAtMillis = null,
              previousNextAvailableDate = null,
            ),
          )
        }
      }
      day = day.plusDays(1)
    }
    preferencesRepository.setChecklistLastRolloverDate(yesterday.toString())
  }

  suspend fun setDailyChecklistEnabled(
    enabled: Boolean,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    preferencesRepository.setDailyChecklistEnabled(enabled)
    val prefs = preferencesRepository.getCurrent()
    if (enabled) {
      val today = ChecklistScheduler.logicalDateFor(nowMs, prefs.checklistRolloverHour, zoneId)
      preferencesRepository.setChecklistLastRolloverDate(today.minusDays(1).toString())
      rescheduleAllAlarms(nowMs)
    } else {
      cancelAllChecklistAlarmsAndNotifications()
    }
    widgetUpdater.requestUpdate()
  }

  suspend fun setRolloverHour(
    hour: Int,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    preferencesRepository.setChecklistRolloverHour(hour)
    rescheduleAllAlarms(nowMs)
    widgetUpdater.requestUpdate()
  }

  suspend fun setReviewEnabled(
    enabled: Boolean,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    preferencesRepository.setChecklistReviewEnabled(enabled)
    if (enabled) {
      rescheduleAllAlarms(nowMs)
    } else {
      alarmScheduler.cancelChecklistReviewSweep()
      notificationHelper.cancelChecklistReviewNotification()
    }
  }

  suspend fun setReviewTimeMinutes(
    minutesSinceMidnight: Int,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    preferencesRepository.setChecklistReviewTimeMinutes(minutesSinceMidnight)
    rescheduleAllAlarms(nowMs)
  }

  suspend fun createItem(
    title: String,
    note: String?,
    cadenceType: ChecklistCadenceType,
    intervalMinDays: Int,
    intervalMaxDays: Int,
    nudgeTimeMinutes: Int? = null,
    nowMs: Long = System.currentTimeMillis(),
  ): Long {
    val prefs = preferencesRepository.getCurrent()
    val today = ChecklistScheduler.logicalDateFor(nowMs, prefs.checklistRolloverHour, zoneId)
    val cleanTitle = title.trim().ifEmpty { "Checklist task" }
    val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
    val (safeMin, safeMax) = normalizeIntervals(cadenceType, intervalMinDays, intervalMaxDays)
    val nextOrder = (itemDao.getMaxSortOrder() ?: -1) + 1

    val id =
      itemDao.insert(
        ChecklistItemEntity(
          title = cleanTitle,
          note = cleanNote,
          cadenceType = cadenceType,
          intervalMinDays = safeMin,
          intervalMaxDays = safeMax,
          nudgeTimeMinutes = nudgeTimeMinutes?.coerceIn(0, 1439),
          isActive = true,
          sortOrder = nextOrder,
          createdLogicalDate = today,
          nextAvailableDate = today,
          deferredUntilDate = null,
        ),
      )
    rescheduleAllAlarms(nowMs)
    widgetUpdater.requestUpdate()
    return id
  }

  suspend fun addStarterTemplate(
    template: ChecklistStarterTemplate,
    nowMs: Long = System.currentTimeMillis(),
  ): Long =
    createItem(
      title = template.title,
      note = template.note,
      cadenceType = template.cadenceType,
      intervalMinDays = template.intervalMinDays,
      intervalMaxDays = template.intervalMaxDays,
      nudgeTimeMinutes = null,
      nowMs = nowMs,
    )

  suspend fun updateItem(
    itemId: Long,
    title: String,
    note: String?,
    cadenceType: ChecklistCadenceType,
    intervalMinDays: Int,
    intervalMaxDays: Int,
    nudgeTimeMinutes: Int? = null,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    val existing = itemDao.getById(itemId) ?: return
    val cleanTitle = title.trim().ifEmpty { existing.title }
    val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
    val (safeMin, safeMax) = normalizeIntervals(cadenceType, intervalMinDays, intervalMaxDays)
    itemDao.update(
      existing.copy(
        title = cleanTitle,
        note = cleanNote,
        cadenceType = cadenceType,
        intervalMinDays = safeMin,
        intervalMaxDays = safeMax,
        nudgeTimeMinutes = nudgeTimeMinutes?.coerceIn(0, 1439),
      ),
    )
    rescheduleAllAlarms(nowMs)
    widgetUpdater.requestUpdate()
  }

  suspend fun archiveItem(
    itemId: Long,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    itemDao.setActive(itemId, false)
    alarmScheduler.cancelChecklistItemNudge(itemId)
    notificationHelper.cancelChecklistNudgeNotification(itemId)
    cancelReviewIfAllHandled(nowMs)
    widgetUpdater.requestUpdate()
  }

  suspend fun restoreItem(
    itemId: Long,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    val existing = itemDao.getById(itemId) ?: return
    val prefs = preferencesRepository.getCurrent()
    val today = ChecklistScheduler.logicalDateFor(nowMs, prefs.checklistRolloverHour, zoneId)
    val nextOrder = (itemDao.getMaxSortOrder() ?: -1) + 1
    itemDao.update(
      existing.copy(
        isActive = true,
        sortOrder = nextOrder,
        nextAvailableDate = today,
        deferredUntilDate = null,
      ),
    )
    rescheduleAllAlarms(nowMs)
    widgetUpdater.requestUpdate()
  }

  suspend fun deleteItem(
    itemId: Long,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    alarmScheduler.cancelChecklistItemNudge(itemId)
    notificationHelper.cancelChecklistNudgeNotification(itemId)
    itemDao.deleteById(itemId)
    cancelReviewIfAllHandled(nowMs)
    widgetUpdater.requestUpdate()
  }

  suspend fun moveItemUp(itemId: Long) {
    val active = itemDao.getAllActive().toMutableList()
    val index = active.indexOfFirst { it.id == itemId }
    if (index <= 0) return
    val current = active[index]
    val above = active[index - 1]
    active[index - 1] = current
    active[index] = above
    persistOrder(active)
  }

  suspend fun moveItemDown(itemId: Long) {
    val active = itemDao.getAllActive().toMutableList()
    val index = active.indexOfFirst { it.id == itemId }
    if (index < 0 || index >= active.lastIndex) return
    val current = active[index]
    val below = active[index + 1]
    active[index + 1] = current
    active[index] = below
    persistOrder(active)
  }

  private suspend fun persistOrder(ordered: List<ChecklistItemEntity>) {
    ordered.forEachIndexed { idx, entity ->
      if (entity.sortOrder != idx) {
        itemDao.updateSortOrder(entity.id, idx)
      }
    }
    widgetUpdater.requestUpdate()
  }

  suspend fun markDone(
    itemId: Long,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    closeItem(itemId, ChecklistLogStatus.DONE, nowMs)
  }

  suspend fun markSkipped(
    itemId: Long,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    closeItem(itemId, ChecklistLogStatus.SKIPPED, nowMs)
  }

  private suspend fun closeItem(
    itemId: Long,
    status: ChecklistLogStatus,
    nowMs: Long,
  ) {
    finalizeMissedDays(nowMs)
    val entity = itemDao.getById(itemId) ?: return
    val prefs = preferencesRepository.getCurrent()
    val today = ChecklistScheduler.logicalDateFor(nowMs, prefs.checklistRolloverHour, zoneId)
    val existingTodayLog = dailyLogDao.getByItemAndDate(itemId, today)
    val previousAvailable = existingTodayLog?.previousNextAvailableDate ?: entity.nextAvailableDate

    val nextAvailable =
      ChecklistScheduler.computeNextAvailableDate(
        closureLogicalDate = today,
        cadenceType = entity.cadenceType,
        minDays = entity.intervalMinDays,
        maxDays = entity.intervalMaxDays,
        random = random,
      )

    dailyLogDao.upsert(
      ChecklistDailyLogEntity(
        id = existingTodayLog?.id ?: 0L,
        itemId = itemId,
        logicalDate = today,
        status = status,
        actedAtMillis = nowMs,
        previousNextAvailableDate = previousAvailable,
      ),
    )
    itemDao.updateAvailability(
      id = itemId,
      nextAvailableDate = nextAvailable,
      deferredUntilDate = null,
    )
    notificationHelper.cancelChecklistNudgeNotification(itemId)
    cancelReviewIfAllHandled(nowMs)
    rescheduleItemNudge(itemId, nowMs)
    widgetUpdater.requestUpdate()
  }

  suspend fun markDeferred(
    itemId: Long,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    finalizeMissedDays(nowMs)
    val entity = itemDao.getById(itemId) ?: return
    if (!entity.toDomain().canDefer) return
    val prefs = preferencesRepository.getCurrent()
    val today = ChecklistScheduler.logicalDateFor(nowMs, prefs.checklistRolloverHour, zoneId)
    val existingTodayLog = dailyLogDao.getByItemAndDate(itemId, today)
    val previousAvailable = existingTodayLog?.previousNextAvailableDate ?: entity.nextAvailableDate

    dailyLogDao.upsert(
      ChecklistDailyLogEntity(
        id = existingTodayLog?.id ?: 0L,
        itemId = itemId,
        logicalDate = today,
        status = ChecklistLogStatus.DEFERRED,
        actedAtMillis = nowMs,
        previousNextAvailableDate = previousAvailable,
      ),
    )
    itemDao.updateAvailability(
      id = itemId,
      nextAvailableDate = entity.nextAvailableDate,
      deferredUntilDate = today.plusDays(1),
    )
    notificationHelper.cancelChecklistNudgeNotification(itemId)
    cancelReviewIfAllHandled(nowMs)
    rescheduleItemNudge(itemId, nowMs)
    widgetUpdater.requestUpdate()
  }

  suspend fun undoTodayAction(
    itemId: Long,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    val prefs = preferencesRepository.getCurrent()
    val today = ChecklistScheduler.logicalDateFor(nowMs, prefs.checklistRolloverHour, zoneId)
    val existingLog = dailyLogDao.getByItemAndDate(itemId, today) ?: return
    val restoredAvailable = existingLog.previousNextAvailableDate ?: today
    itemDao.updateAvailability(
      id = itemId,
      nextAvailableDate = restoredAvailable,
      deferredUntilDate = null,
    )
    dailyLogDao.deleteByItemAndDate(itemId, today)
    rescheduleAllAlarms(nowMs)
    widgetUpdater.requestUpdate()
  }

  suspend fun completeFromLinkedBaActivity(
    itemId: Long,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    finalizeMissedDays(nowMs)
    val entity = itemDao.getById(itemId) ?: return
    if (!entity.isActive) return
    val prefs = preferencesRepository.getCurrent()
    val today = ChecklistScheduler.logicalDateFor(nowMs, prefs.checklistRolloverHour, zoneId)
    val todayLog = dailyLogDao.getByItemAndDate(itemId, today)
    if (todayLog?.status == ChecklistLogStatus.DONE || todayLog?.status == ChecklistLogStatus.SKIPPED) {
      return
    }
    closeItem(itemId, ChecklistLogStatus.DONE, nowMs)
  }

  suspend fun handleReviewSweepFired(nowMs: Long = System.currentTimeMillis()) {
    val prefs = preferencesRepository.getCurrent()
    if (!prefs.dailyChecklistEnabled) {
      cancelAllChecklistAlarmsAndNotifications()
      return
    }
    finalizeMissedDays(nowMs)
    if (prefs.checklistReviewEnabled) {
      val today = ChecklistScheduler.logicalDateFor(nowMs, prefs.checklistRolloverHour, zoneId)
      val openCount =
        itemDao.getAllActive()
          .map { it.toDomain() }
          .count {
            ChecklistScheduler.isDueForReviewSweep(
              item = it,
              today = today,
              nowMs = nowMs,
              rolloverHour = prefs.checklistRolloverHour,
              zoneId = zoneId,
            )
          }
      if (openCount > 0) {
        notificationHelper.showChecklistReviewNotification(openCount)
      }
      val nextSweep =
        ChecklistScheduler.nextDailySweepEpochMs(
          nowMs = nowMs + 60_000L,
          reviewTimeMinutes = prefs.checklistReviewTimeMinutes,
          rolloverHour = prefs.checklistRolloverHour,
          zoneId = zoneId,
        )
      alarmScheduler.scheduleChecklistReviewSweep(nextSweep, nowMs)
    }
  }

  suspend fun handleItemNudgeFired(
    itemId: Long,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    val prefs = preferencesRepository.getCurrent()
    if (!prefs.dailyChecklistEnabled) {
      cancelAllChecklistAlarmsAndNotifications()
      return
    }
    finalizeMissedDays(nowMs)
    val entity = itemDao.getById(itemId) ?: return
    val item = entity.toDomain()
    if (!item.isActive || item.nudgeTimeMinutes == null) return

    val today = ChecklistScheduler.logicalDateFor(nowMs, prefs.checklistRolloverHour, zoneId)
    if (ChecklistScheduler.isOpenAndVisible(item, today)) {
      notificationHelper.showChecklistNudgeNotification(item)
    }
    val nextNudge =
      ChecklistScheduler.nextItemNudgeEpochMs(
        item = item,
        nowMs = nowMs + 60_000L,
        rolloverHour = prefs.checklistRolloverHour,
        zoneId = zoneId,
      )
    if (nextNudge != null) {
      alarmScheduler.scheduleChecklistItemNudge(item.id, nextNudge, nowMs)
    }
  }

  suspend fun runMaintenanceSweep(nowMs: Long = System.currentTimeMillis()) {
    val prefs = preferencesRepository.getCurrent()
    if (!prefs.dailyChecklistEnabled) return
    finalizeMissedDays(nowMs)
    rescheduleAllAlarms(nowMs)
    widgetUpdater.requestUpdate()
  }

  suspend fun rescheduleAllAlarms(nowMs: Long = System.currentTimeMillis()) {
    val prefs = preferencesRepository.getCurrent()
    if (!prefs.dailyChecklistEnabled) {
      cancelAllChecklistAlarmsAndNotifications()
      return
    }

    if (prefs.checklistReviewEnabled) {
      val nextSweep =
        ChecklistScheduler.nextDailySweepEpochMs(
          nowMs = nowMs,
          reviewTimeMinutes = prefs.checklistReviewTimeMinutes,
          rolloverHour = prefs.checklistRolloverHour,
          zoneId = zoneId,
        )
      alarmScheduler.scheduleChecklistReviewSweep(nextSweep, nowMs)
    } else {
      alarmScheduler.cancelChecklistReviewSweep()
    }

    val allItems = itemDao.getAll().map { it.toDomain() }
    for (item in allItems) {
      val nextNudge =
        ChecklistScheduler.nextItemNudgeEpochMs(
          item = item,
          nowMs = nowMs,
          rolloverHour = prefs.checklistRolloverHour,
          zoneId = zoneId,
        )
      if (nextNudge != null) {
        alarmScheduler.scheduleChecklistItemNudge(item.id, nextNudge, nowMs)
      } else {
        alarmScheduler.cancelChecklistItemNudge(item.id)
      }
    }
  }

  private suspend fun rescheduleItemNudge(itemId: Long, nowMs: Long) {
    val prefs = preferencesRepository.getCurrent()
    if (!prefs.dailyChecklistEnabled) {
      alarmScheduler.cancelChecklistItemNudge(itemId)
      return
    }
    val item = itemDao.getById(itemId)?.toDomain()
    val nextNudge =
      item?.let {
        ChecklistScheduler.nextItemNudgeEpochMs(
          item = it,
          nowMs = nowMs,
          rolloverHour = prefs.checklistRolloverHour,
          zoneId = zoneId,
        )
      }
    if (nextNudge != null) {
      alarmScheduler.scheduleChecklistItemNudge(itemId, nextNudge, nowMs)
    } else {
      alarmScheduler.cancelChecklistItemNudge(itemId)
    }
  }

  private suspend fun cancelReviewIfAllHandled(nowMs: Long) {
    val prefs = preferencesRepository.getCurrent()
    val today = ChecklistScheduler.logicalDateFor(nowMs, prefs.checklistRolloverHour, zoneId)
    val openCount =
      itemDao.getAllActive()
        .map { it.toDomain() }
        .count { ChecklistScheduler.isOpenAndVisible(it, today) }
    if (openCount == 0) {
      notificationHelper.cancelChecklistReviewNotification()
    }
  }

  private suspend fun cancelAllChecklistAlarmsAndNotifications() {
    alarmScheduler.cancelChecklistReviewSweep()
    notificationHelper.cancelChecklistReviewNotification()
    val allItems = itemDao.getAll()
    for (item in allItems) {
      alarmScheduler.cancelChecklistItemNudge(item.id)
      notificationHelper.cancelChecklistNudgeNotification(item.id)
    }
  }

  private fun normalizeIntervals(
    cadenceType: ChecklistCadenceType,
    minDays: Int,
    maxDays: Int,
  ): Pair<Int, Int> =
    when (cadenceType) {
      ChecklistCadenceType.DAILY -> 1 to 1
      ChecklistCadenceType.ELASTIC -> {
        val safeMin = minDays.coerceAtLeast(1)
        val safeMax = maxDays.coerceAtLeast(safeMin)
        safeMin to safeMax
      }
    }

  companion object {
    val starterTemplates: List<ChecklistStarterTemplate> = ChecklistStarterLibrary.starterTemplates
  }
}
