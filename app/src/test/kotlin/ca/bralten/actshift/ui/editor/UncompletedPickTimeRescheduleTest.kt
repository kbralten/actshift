package ca.bralten.actshift.ui.editor

import android.content.ContextWrapper
import ca.bralten.actshift.data.calendar.CalendarContractGateway
import ca.bralten.actshift.data.calendar.CalendarInstanceRecord
import ca.bralten.actshift.data.calendar.CalendarSyncEngine
import ca.bralten.actshift.data.prefs.UserPreferencesRepository
import ca.bralten.actshift.data.repository.ActivationRepository
import ca.bralten.actshift.domain.AbandonedActivityPolicy
import ca.bralten.actshift.domain.model.ActivityCategory
import ca.bralten.actshift.domain.model.ActivityStatus
import ca.bralten.actshift.domain.model.RecurrenceType
import ca.bralten.actshift.fakes.FakeActivationLogDao
import ca.bralten.actshift.fakes.FakeActivityTemplateDao
import ca.bralten.actshift.fakes.FakeScheduledActivityDao
import ca.bralten.actshift.fakes.InMemoryPreferencesDataStore
import ca.bralten.actshift.notifications.AlarmScheduler
import ca.bralten.actshift.notifications.NotificationHelper
import ca.bralten.actshift.ui.today.TodayViewModel
import ca.bralten.actshift.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class UncompletedPickTimeRescheduleTest {

  private val testDispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun uncompletedPastActivityRescheduledToTodayViaPickTimeReturnsToNextUp() = runTest {
    var widgetUpdates = 0
    val harness = createHarness(WidgetUpdater { widgetUpdates += 1 })
    val zone = ZoneId.systemDefault()
    val now = ZonedDateTime.now(zone)
    val twoDaysAgoMs = now.minusDays(2).withHour(10).withMinute(0).toInstant().toEpochMilli()

    val id =
      harness.repository.createActivity(
        title = "Walk",
        category = ActivityCategory.BOTH,
        durationMinutes = 10,
        startEpochMs = twoDaysAgoMs,
        recurrenceType = RecurrenceType.ONCE,
      )
    harness.repository.markUncompleted(id)

    val todayVm = TodayViewModel(repository = harness.repository)
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { todayVm.uiState.collect {} }
    advanceUntilIdle()

    assertEquals(listOf(id), todayVm.uiState.value.uncompletedActivities.map { it.id })
    assertNull(todayVm.uiState.value.nextActivity)

    val editorVm =
      ActivityEditorViewModel(
        activityId = id,
        repository = harness.repository,
        preferencesRepository = harness.prefsRepo,
      )
    advanceUntilIdle()

    val today = LocalDate.now(zone)
    assertFalse(editorVm.uiState.value.scheduledDate.isBefore(today))

    val targetTime = futureTimeToday(now)
    editorVm.updateDate(today)
    editorVm.updateTime(targetTime)
    val updatesBeforeSave = widgetUpdates
    var saved = false
    editorVm.save { saved = true }
    advanceUntilIdle()

    assertTrue(saved)
    val updated = harness.repository.getActivity(id)!!
    assertEquals(ActivityStatus.SCHEDULED, updated.status)
    assertEquals(1, updated.snoozeCount)
    assertTrue(todayVm.uiState.value.uncompletedActivities.isEmpty())
    assertEquals(id, todayVm.uiState.value.nextActivity?.id)
    assertEquals(updatesBeforeSave + 1, widgetUpdates)
  }

  @Test
  fun uncompletedActivityAlreadyHoldingTodaysFutureTimeTransitionsToScheduledOnSave() = runTest {
    val harness = createHarness()
    val zone = ZoneId.systemDefault()
    val now = ZonedDateTime.now(zone)
    val today = now.toLocalDate()
    val futureTodayMs =
      ZonedDateTime.of(today, futureTimeToday(now), zone).toInstant().toEpochMilli()

    val id =
      harness.repository.createActivity(
        title = "walk",
        category = ActivityCategory.BOTH,
        durationMinutes = 10,
        startEpochMs = futureTodayMs,
        recurrenceType = RecurrenceType.ONCE,
      )
    harness.repository.markUncompleted(id)

    val todayVm = TodayViewModel(repository = harness.repository)
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { todayVm.uiState.collect {} }
    advanceUntilIdle()

    assertEquals(listOf(id), todayVm.uiState.value.uncompletedActivities.map { it.id })
    assertNull(todayVm.uiState.value.nextActivity)

    val editorVm =
      ActivityEditorViewModel(
        activityId = id,
        repository = harness.repository,
        preferencesRepository = harness.prefsRepo,
      )
    advanceUntilIdle()

    assertEquals(today, editorVm.uiState.value.scheduledDate)

    var saved = false
    editorVm.save { saved = true }
    advanceUntilIdle()

    assertTrue(saved)
    assertEquals(ActivityStatus.SCHEDULED, harness.repository.getActivity(id)?.status)
    assertTrue(todayVm.uiState.value.uncompletedActivities.isEmpty())
    assertEquals(id, todayVm.uiState.value.nextActivity?.id)
  }

  @Test
  fun uncompletedActivityUpdatedWithExpiredPastTimestampRemainsUncompleted() = runTest {
    val harness = createHarness()
    val startMs = 1_000_000L
    val durationMinutes = 10
    val expiredNowMs =
      startMs + durationMinutes * 60_000L + AbandonedActivityPolicy.UNCOMPLETED_GRACE_MS

    val id =
      harness.repository.createActivity(
        title = "Sit in the sun",
        category = ActivityCategory.PLEASURE,
        durationMinutes = durationMinutes,
        startEpochMs = startMs,
        recurrenceType = RecurrenceType.ONCE,
      )
    harness.repository.markUncompleted(id)

    harness.repository.updateActivity(
      activityId = id,
      title = "Sit in the sun",
      category = ActivityCategory.PLEASURE,
      durationMinutes = durationMinutes,
      startEpochMs = startMs,
      nowMs = expiredNowMs,
    )

    val updated = harness.repository.getActivity(id)!!
    assertEquals(ActivityStatus.UNCOMPLETED, updated.status)
    assertEquals(0, updated.snoozeCount)
  }

  @Test
  fun alreadyScheduledActivityUpdatedViaEditorDoesNotIncrementSnoozeCount() = runTest {
    val harness = createHarness()
    val nowMs = 10_000_000L
    val futureMs = nowMs + 60L * 60_000L

    val id =
      harness.repository.createActivity(
        title = "Stretch",
        category = ActivityCategory.BOTH,
        durationMinutes = 10,
        startEpochMs = futureMs,
        recurrenceType = RecurrenceType.ONCE,
      )

    harness.repository.updateActivity(
      activityId = id,
      title = "Stretch gently",
      category = ActivityCategory.PLEASURE,
      durationMinutes = 15,
      startEpochMs = futureMs + 30L * 60_000L,
      nowMs = nowMs,
    )

    val updated = harness.repository.getActivity(id)!!
    assertEquals(ActivityStatus.SCHEDULED, updated.status)
    assertEquals(0, updated.snoozeCount)
    assertEquals("Stretch gently", updated.title)
    assertEquals(15, updated.durationMinutes)
  }

  private fun futureTimeToday(now: ZonedDateTime): LocalTime {
    val plusFive = now.toLocalTime().plusMinutes(5).withSecond(0).withNano(0)
    return if (plusFive.isAfter(now.toLocalTime())) plusFive else LocalTime.of(23, 59)
  }

  private data class Harness(
    val prefsRepo: UserPreferencesRepository,
    val repository: ActivationRepository,
  )

  private fun createHarness(widgetUpdater: WidgetUpdater = WidgetUpdater.NoOp): Harness {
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
        override fun queryInstances(
          calendarId: Long,
          windowStartMs: Long,
          windowEndMs: Long,
        ) = emptyList<CalendarInstanceRecord>()
      }
    val stubContext =
      object : ContextWrapper(null) {
        override fun getSystemService(name: String): Any? = null
        override fun getPackageName(): String = "ca.bralten.actshift"
        override fun checkSelfPermission(permission: String): Int = -1
      }

    val repository =
      ActivationRepository(
        templateDao = templateDao,
        scheduledActivityDao = scheduledDao,
        activationLogDao = logDao,
        calendarSyncEngine = CalendarSyncEngine(noopGateway, prefsRepo, scheduledDao, templateDao),
        alarmScheduler = AlarmScheduler(stubContext),
        notificationHelper = NotificationHelper(stubContext),
        widgetUpdater = widgetUpdater,
      )
    return Harness(prefsRepo, repository)
  }
}
