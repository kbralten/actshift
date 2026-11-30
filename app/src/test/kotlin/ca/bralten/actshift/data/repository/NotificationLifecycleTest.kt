package ca.bralten.actshift.data.repository

import android.content.ContextWrapper
import ca.bralten.actshift.data.calendar.CalendarContractGateway
import ca.bralten.actshift.data.calendar.CalendarInstanceRecord
import ca.bralten.actshift.data.calendar.CalendarSyncEngine
import ca.bralten.actshift.data.local.entity.ScheduledActivityEntity
import ca.bralten.actshift.data.prefs.UserPreferencesRepository
import ca.bralten.actshift.domain.model.ActivityCategory
import ca.bralten.actshift.domain.model.ActivityStatus
import ca.bralten.actshift.domain.model.RecurrenceType
import ca.bralten.actshift.fakes.FakeActivationLogDao
import ca.bralten.actshift.fakes.FakeActivityTemplateDao
import ca.bralten.actshift.fakes.FakeScheduledActivityDao
import ca.bralten.actshift.fakes.InMemoryPreferencesDataStore
import ca.bralten.actshift.notifications.AlarmScheduler
import ca.bralten.actshift.notifications.NotificationHelper
import ca.bralten.actshift.widget.WidgetUpdater
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationLifecycleTest {

  @Test
  fun startAlarmDoesNotScheduleCompletionAlarmAndUnstartedActivityNeverShowsCompletionNotification() = runTest {
    val harness = createHarness()
    val activityId =
      harness.repository.createActivity(
        title = "Morning walk",
        category = ActivityCategory.BOTH,
        durationMinutes = 10,
        startEpochMs = 1_000_000L,
        recurrenceType = RecurrenceType.ONCE,
      )
    harness.scheduler.scheduledCompletionAlarms.clear()

    harness.repository.handleStartAlarmFired(activityId)

    assertEquals(listOf(activityId), harness.notifications.shownStartIds)
    assertTrue(harness.scheduler.scheduledCompletionAlarms.isEmpty())

    // Even if a completion alarm fires while SCHEDULED or UNCOMPLETED, no completion notification is shown.
    harness.repository.handleCompletionAlarmFired(activityId)
    assertTrue(harness.notifications.shownCompletionIds.isEmpty())

    harness.repository.markUncompleted(activityId)
    harness.repository.handleCompletionAlarmFired(activityId)
    assertTrue(harness.notifications.shownCompletionIds.isEmpty())
  }

  @Test
  fun startingActivitySchedulesCompletionNotificationNMinutesAfterStart() = runTest {
    val harness = createHarness()
    val scheduledStart = 1_000_000L
    val durationMinutes = 5
    val activityId =
      harness.repository.createActivity(
        title = "Stretch",
        category = ActivityCategory.PLEASURE,
        durationMinutes = durationMinutes,
        startEpochMs = scheduledStart,
        recurrenceType = RecurrenceType.ONCE,
      )

    // User starts 20 minutes after scheduled start, without timer.
    val actualStartMs = scheduledStart + 20 * 60_000L
    harness.scheduler.scheduledCompletionAlarms.clear()
    harness.repository.recordPreCheckIn(
      activityId = activityId,
      depression = 4,
      pleasure = 2,
      achievement = 2,
      startTimer = false,
      nowMs = actualStartMs,
    )

    assertEquals(
      listOf(activityId to (actualStartMs + durationMinutes * 60_000L)),
      harness.scheduler.scheduledCompletionAlarms,
    )

    harness.repository.handleCompletionAlarmFired(activityId)
    assertEquals(listOf(activityId), harness.notifications.shownCompletionIds)
  }

  @Test
  fun startingActivityWithTimerSchedulesCompletionNMinutesAfterStartAndSuppressesAfterPostCheckIn() = runTest {
    val harness = createHarness()
    val durationMinutes = 10
    val activityId =
      harness.repository.createActivity(
        title = "Read",
        category = ActivityCategory.PLEASURE,
        durationMinutes = durationMinutes,
        startEpochMs = 2_000_000L,
        recurrenceType = RecurrenceType.ONCE,
      )

    val actualStartMs = 2_500_000L
    harness.scheduler.scheduledCompletionAlarms.clear()
    harness.repository.recordPreCheckIn(
      activityId = activityId,
      depression = 5,
      pleasure = 3,
      achievement = 2,
      startTimer = true,
      nowMs = actualStartMs,
    )

    assertEquals(
      listOf(activityId to (actualStartMs + durationMinutes * 60_000L)),
      harness.scheduler.scheduledCompletionAlarms,
    )

    harness.repository.recordPostCheckIn(
      activityId = activityId,
      depression = 3,
      pleasure = 5,
      achievement = 4,
      reflectionNote = null,
      nowMs = actualStartMs + durationMinutes * 60_000L,
    )

    harness.repository.handleCompletionAlarmFired(activityId)
    assertTrue(harness.notifications.shownCompletionIds.isEmpty())
    assertEquals(ActivityStatus.COMPLETED, harness.repository.getActivity(activityId)?.status)
  }

  @Test
  fun rescheduleAllAlarmsUsesExactDurationForInProgressWithoutTimer() = runTest {
    val harness = createHarness()
    val durationMinutes = 5
    val activityId =
      harness.repository.createActivity(
        title = "Hydrate",
        category = ActivityCategory.ACHIEVEMENT,
        durationMinutes = durationMinutes,
        startEpochMs = 1_000_000L,
        recurrenceType = RecurrenceType.ONCE,
      )
    val startedAtMs = 1_200_000L
    harness.repository.recordPreCheckIn(
      activityId = activityId,
      depression = 4,
      pleasure = 2,
      achievement = 3,
      startTimer = false,
      nowMs = startedAtMs,
    )

    harness.scheduler.scheduledCompletionAlarms.clear()
    harness.repository.rescheduleAllAlarms(nowMs = startedAtMs + 60_000L)

    assertEquals(
      listOf(activityId to (startedAtMs + durationMinutes * 60_000L)),
      harness.scheduler.scheduledCompletionAlarms,
    )
  }

  private data class Harness(
    val repository: ActivationRepository,
    val scheduler: RecordingAlarmScheduler,
    val notifications: RecordingNotificationHelper,
  )

  private fun createHarness(): Harness {
    val prefsRepo = UserPreferencesRepository(InMemoryPreferencesDataStore())
    val templateDao = FakeActivityTemplateDao()
    val scheduledDao = FakeScheduledActivityDao()
    val logDao = FakeActivationLogDao(scheduledDao)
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
    val stubContext = object : ContextWrapper(null) {
      override fun getSystemService(name: String): Any? = null
      override fun getPackageName(): String = "ca.bralten.actshift"
      override fun checkSelfPermission(permission: String): Int = -1
    }
    val scheduler = RecordingAlarmScheduler(stubContext)
    val notifications = RecordingNotificationHelper(stubContext)
    val repository =
      ActivationRepository(
        templateDao = templateDao,
        scheduledActivityDao = scheduledDao,
        activationLogDao = logDao,
        calendarSyncEngine = CalendarSyncEngine(noopGateway, prefsRepo, scheduledDao, templateDao),
        alarmScheduler = scheduler,
        notificationHelper = notifications,
        widgetUpdater = WidgetUpdater.NoOp,
      )
    return Harness(repository, scheduler, notifications)
  }

  private class RecordingAlarmScheduler(context: ContextWrapper) : AlarmScheduler(context) {
    val scheduledCompletionAlarms = mutableListOf<Pair<Long, Long>>()

    override fun scheduleStartAlarm(activity: ScheduledActivityEntity, nowMs: Long) = Unit

    override fun scheduleCompletionAlarm(activityId: Long, triggerAtEpochMs: Long, nowMs: Long) {
      scheduledCompletionAlarms += activityId to triggerAtEpochMs
    }

    override fun cancelAlarmsForActivity(activityId: Long) = Unit
  }

  private class RecordingNotificationHelper(context: ContextWrapper) : NotificationHelper(context) {
    val shownStartIds = mutableListOf<Long>()
    val shownCompletionIds = mutableListOf<Long>()

    override fun showStartNotification(activity: ScheduledActivityEntity) {
      shownStartIds += activity.id
    }

    override fun showActiveTimerNotification(activity: ScheduledActivityEntity, timerEndEpochMs: Long) = Unit

    override fun showCompletionNotification(activity: ScheduledActivityEntity) {
      shownCompletionIds += activity.id
    }

    override fun cancelActiveTimerNotification(activityId: Long) = Unit

    override fun cancelNotificationsForActivity(activityId: Long) = Unit
  }
}
