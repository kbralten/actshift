package ca.bralten.actshift.data.repository

import android.content.ContextWrapper
import ca.bralten.actshift.data.prefs.UserPreferencesRepository
import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistItem
import ca.bralten.actshift.fakes.FakeChecklistDailyLogDao
import ca.bralten.actshift.fakes.FakeChecklistItemDao
import ca.bralten.actshift.fakes.InMemoryPreferencesDataStore
import ca.bralten.actshift.notifications.AlarmScheduler
import ca.bralten.actshift.notifications.NotificationHelper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ChecklistNudgeSchedulingTest {

  private val zone = ZoneId.of("America/Toronto")

  private fun epoch(date: String, hour: Int, minute: Int = 0): Long =
    ZonedDateTime.of(LocalDate.parse(date), LocalTime.of(hour, minute), zone).toInstant().toEpochMilli()

  private class RecordingScheduler(context: ContextWrapper) : AlarmScheduler(context) {
    val scheduledNudges = mutableMapOf<Long, Long>()
    val canceledNudges = mutableListOf<Long>()
    override fun scheduleChecklistReviewSweep(triggerAtEpochMs: Long, nowMs: Long) = Unit
    override fun cancelChecklistReviewSweep() = Unit
    override fun scheduleChecklistItemNudge(itemId: Long, triggerAtEpochMs: Long, nowMs: Long) {
      scheduledNudges[itemId] = triggerAtEpochMs
    }
    override fun cancelChecklistItemNudge(itemId: Long) {
      scheduledNudges.remove(itemId)
      canceledNudges += itemId
    }
  }

  private class RecordingNotifications(context: ContextWrapper) : NotificationHelper(context) {
    val shownNudges = mutableListOf<Long>()
    val canceledNudges = mutableListOf<Long>()
    override fun showChecklistReviewNotification(openCount: Int) = Unit
    override fun cancelChecklistReviewNotification() = Unit
    override fun showChecklistNudgeNotification(item: ChecklistItem) {
      shownNudges += item.id
    }
    override fun cancelChecklistNudgeNotification(itemId: Long) {
      canceledNudges += itemId
    }
  }

  private fun createStubContext() =
    object : ContextWrapper(null) {
      override fun getSystemService(name: String): Any? = null
      override fun getPackageName(): String = "ca.bralten.actshift"
      override fun checkSelfPermission(permission: String): Int = -1
    }

  @Test
  fun nudgeFiresOnlyWhenOpenAndVisibleAndReschedulesAfterClosure() = runTest {
    val ctx = createStubContext()
    val scheduler = RecordingScheduler(ctx)
    val notifications = RecordingNotifications(ctx)
    val repo =
      ChecklistRepository(
        itemDao = FakeChecklistItemDao(),
        dailyLogDao = FakeChecklistDailyLogDao(),
        preferencesRepository = UserPreferencesRepository(InMemoryPreferencesDataStore()),
        alarmScheduler = scheduler,
        notificationHelper = notifications,
        zoneId = zone,
      )

    val morning = epoch("2026-12-20", 10, 0)
    repo.setDailyChecklistEnabled(true, morning)
    val id =
      repo.createItem(
        title = "Exercise",
        note = "Even 10 mins",
        cadenceType = ChecklistCadenceType.ELASTIC,
        intervalMinDays = 2,
        intervalMaxDays = 2,
        nudgeTimeMinutes = 14 * 60,
        nowMs = morning,
      )

    assertEquals(epoch("2026-12-20", 14, 0), scheduler.scheduledNudges[id])

    // Firing while open shows nudge and advances alarm to next day
    val nudgeTime = epoch("2026-12-20", 14, 0)
    repo.handleItemNudgeFired(id, nudgeTime)
    assertEquals(listOf(id), notifications.shownNudges)
    assertEquals(epoch("2026-12-21", 14, 0), scheduler.scheduledNudges[id])

    // Deferring suppresses nudge for today and moves alarm to tomorrow
    repo.markDeferred(id, nudgeTime)
    repo.handleItemNudgeFired(id, nudgeTime)
    assertEquals(listOf(id), notifications.shownNudges)
    assertEquals(epoch("2026-12-21", 14, 0), scheduler.scheduledNudges[id])
    assertTrue(id in notifications.canceledNudges)

    // Completing on Dec 21 pushes nudge to Dec 23 (elastic +2d)
    val dec21 = epoch("2026-12-21", 12, 0)
    repo.markDone(id, dec21)
    assertEquals(epoch("2026-12-23", 14, 0), scheduler.scheduledNudges[id])

    // Firing while resting does NOT show notification
    repo.handleItemNudgeFired(id, epoch("2026-12-22", 14, 0))
    assertEquals(listOf(id), notifications.shownNudges)
  }
}
