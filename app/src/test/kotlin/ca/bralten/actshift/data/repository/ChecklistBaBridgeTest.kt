package ca.bralten.actshift.data.repository

import android.content.ContextWrapper
import ca.bralten.actshift.data.calendar.CalendarContractGateway
import ca.bralten.actshift.data.calendar.CalendarInstanceRecord
import ca.bralten.actshift.data.calendar.CalendarSyncEngine
import ca.bralten.actshift.data.local.entity.ScheduledActivityEntity
import ca.bralten.actshift.data.prefs.UserPreferencesRepository
import ca.bralten.actshift.domain.model.ActivityCategory
import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistItem
import ca.bralten.actshift.domain.model.ChecklistLogStatus
import ca.bralten.actshift.domain.model.RecurrenceType
import ca.bralten.actshift.fakes.FakeActivationLogDao
import ca.bralten.actshift.fakes.FakeActivityTemplateDao
import ca.bralten.actshift.fakes.FakeChecklistDailyLogDao
import ca.bralten.actshift.fakes.FakeChecklistItemDao
import ca.bralten.actshift.fakes.FakeScheduledActivityDao
import ca.bralten.actshift.fakes.InMemoryPreferencesDataStore
import ca.bralten.actshift.notifications.AlarmScheduler
import ca.bralten.actshift.notifications.NotificationHelper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ChecklistBaBridgeTest {

  private val zone = ZoneId.of("America/Toronto")

  private fun epoch(date: String, hour: Int, minute: Int = 0): Long =
    ZonedDateTime.of(LocalDate.parse(date), LocalTime.of(hour, minute), zone).toInstant().toEpochMilli()

  @Test
  fun completingLinkedBaActivityMarksChecklistDoneAndDiscardingLeavesItOpen() = runTest {
    val stubContext =
      object : ContextWrapper(null) {
        override fun getSystemService(name: String): Any? = null
        override fun getPackageName(): String = "ca.bralten.actshift"
        override fun checkSelfPermission(permission: String): Int = -1
      }
    val prefs = UserPreferencesRepository(InMemoryPreferencesDataStore())
    val checklistItemDao = FakeChecklistItemDao()
    val checklistLogDao = FakeChecklistDailyLogDao()
    val noopScheduler =
      object : AlarmScheduler(stubContext) {
        override fun scheduleStartAlarm(activity: ScheduledActivityEntity, nowMs: Long) = Unit
        override fun scheduleCompletionAlarm(activityId: Long, triggerAtEpochMs: Long, nowMs: Long) = Unit
        override fun cancelAlarmsForActivity(activityId: Long) = Unit
        override fun scheduleChecklistReviewSweep(triggerAtEpochMs: Long, nowMs: Long) = Unit
        override fun cancelChecklistReviewSweep() = Unit
        override fun scheduleChecklistItemNudge(itemId: Long, triggerAtEpochMs: Long, nowMs: Long) = Unit
        override fun cancelChecklistItemNudge(itemId: Long) = Unit
      }
    val noopNotifications =
      object : NotificationHelper(stubContext) {
        override fun showStartNotification(activity: ScheduledActivityEntity) = Unit
        override fun showActiveTimerNotification(activity: ScheduledActivityEntity, timerEndEpochMs: Long) = Unit
        override fun showCompletionNotification(activity: ScheduledActivityEntity) = Unit
        override fun cancelActiveTimerNotification(activityId: Long) = Unit
        override fun cancelNotificationsForActivity(activityId: Long) = Unit
        override fun showChecklistReviewNotification(openCount: Int) = Unit
        override fun cancelChecklistReviewNotification() = Unit
        override fun showChecklistNudgeNotification(item: ChecklistItem) = Unit
        override fun cancelChecklistNudgeNotification(itemId: Long) = Unit
      }
    val noopGateway =
      object : CalendarContractGateway {
        override fun hasCalendarPermissions() = false
        override fun findOrCreateDedicatedCalendar() = null
        override fun upsertEvent(
          calendarId: Long,
          existingEventId: Long?,
          title: String,
          startEpochMs: Long,
          durationMinutes: Int,
          rrule: String?,
        ) = null
        override fun deleteEvent(calendarId: Long, eventId: Long) = false
        override fun queryInstances(calendarId: Long, windowStartMs: Long, windowEndMs: Long) =
          emptyList<CalendarInstanceRecord>()
      }

    val checklistRepo =
      ChecklistRepository(
        itemDao = checklistItemDao,
        dailyLogDao = checklistLogDao,
        preferencesRepository = prefs,
        alarmScheduler = noopScheduler,
        notificationHelper = noopNotifications,
        zoneId = zone,
      )
    val templateDao = FakeActivityTemplateDao()
    val scheduledDao = FakeScheduledActivityDao()
    val activationRepo =
      ActivationRepository(
        templateDao = templateDao,
        scheduledActivityDao = scheduledDao,
        activationLogDao = FakeActivationLogDao(scheduledDao),
        calendarSyncEngine = CalendarSyncEngine(noopGateway, prefs, scheduledDao, templateDao),
        alarmScheduler = noopScheduler,
        notificationHelper = noopNotifications,
        onLinkedChecklistActivityCompleted = { itemId, nowMs ->
          checklistRepo.completeFromLinkedBaActivity(itemId, nowMs)
        },
      )

    val day1 = epoch("2026-12-20", 15, 0)
    checklistRepo.setDailyChecklistEnabled(true, day1)
    val itemId =
      checklistRepo.createItem(
        title = "Exercise",
        note = "10 mins",
        cadenceType = ChecklistCadenceType.ELASTIC,
        intervalMinDays = 2,
        intervalMaxDays = 2,
        nowMs = day1,
      )

    // First promote and discard -> checklist item must remain open
    val discardedActivityId =
      activationRepo.createActivity(
        title = "Exercise",
        category = ActivityCategory.ACHIEVEMENT,
        durationMinutes = 10,
        startEpochMs = day1,
        recurrenceType = RecurrenceType.ONCE,
        linkedChecklistItemId = itemId,
      )
    activationRepo.discardAbandonedActivity(discardedActivityId)
    assertNull(checklistLogDao.getByItemAndDate(itemId, LocalDate.of(2026, 12, 20)))
    assertEquals(LocalDate.of(2026, 12, 20), checklistRepo.getItem(itemId)?.nextAvailableDate)

    // Now promote, pre-check-in, and complete post-check-in -> auto marks checklist Done
    val completedActivityId =
      activationRepo.createActivity(
        title = "Exercise",
        category = ActivityCategory.ACHIEVEMENT,
        durationMinutes = 10,
        startEpochMs = day1,
        recurrenceType = RecurrenceType.ONCE,
        linkedChecklistItemId = itemId,
      )
    activationRepo.recordPreCheckIn(completedActivityId, 5, 2, 2, startTimer = false, nowMs = day1)
    activationRepo.recordPostCheckIn(completedActivityId, 3, 5, 6, "Felt better!", nowMs = day1 + 600_000L)

    assertEquals(ChecklistLogStatus.DONE, checklistLogDao.getByItemAndDate(itemId, LocalDate.of(2026, 12, 20))?.status)
    assertEquals(LocalDate.of(2026, 12, 22), checklistRepo.getItem(itemId)?.nextAvailableDate)
  }
}
