package ca.bralten.actshift.data.repository

import android.content.ContextWrapper
import ca.bralten.actshift.data.prefs.UserPreferencesRepository
import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistItem
import ca.bralten.actshift.domain.model.ChecklistLogStatus
import ca.bralten.actshift.fakes.FakeChecklistDailyLogDao
import ca.bralten.actshift.fakes.FakeChecklistItemDao
import ca.bralten.actshift.fakes.InMemoryPreferencesDataStore
import ca.bralten.actshift.notifications.AlarmScheduler
import ca.bralten.actshift.notifications.NotificationHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random

class ChecklistRepositoryTest {

  private val zone = ZoneId.of("America/Toronto")

  private fun epoch(date: String, hour: Int, minute: Int = 0): Long =
    ZonedDateTime.of(LocalDate.parse(date), LocalTime.of(hour, minute), zone).toInstant().toEpochMilli()

  private class FakeChecklistAlarmScheduler(context: ContextWrapper) : AlarmScheduler(context) {
    var reviewSweepScheduledAt: Long? = null
    var reviewSweepCanceled = 0
    val itemNudges = mutableMapOf<Long, Long>()
    val canceledNudges = mutableListOf<Long>()

    override fun scheduleChecklistReviewSweep(triggerAtEpochMs: Long, nowMs: Long) {
      reviewSweepScheduledAt = triggerAtEpochMs
    }

    override fun cancelChecklistReviewSweep() {
      reviewSweepScheduledAt = null
      reviewSweepCanceled += 1
    }

    override fun scheduleChecklistItemNudge(itemId: Long, triggerAtEpochMs: Long, nowMs: Long) {
      itemNudges[itemId] = triggerAtEpochMs
    }

    override fun cancelChecklistItemNudge(itemId: Long) {
      itemNudges.remove(itemId)
      canceledNudges += itemId
    }
  }

  private class FakeChecklistNotificationHelper(context: ContextWrapper) : NotificationHelper(context) {
    val shownReviewCounts = mutableListOf<Int>()
    var reviewCanceledCount = 0
    val shownNudgeItemIds = mutableListOf<Long>()
    val canceledNudgeItemIds = mutableListOf<Long>()

    override fun showChecklistReviewNotification(openCount: Int) {
      shownReviewCounts += openCount
    }

    override fun cancelChecklistReviewNotification() {
      reviewCanceledCount += 1
    }

    override fun showChecklistNudgeNotification(item: ChecklistItem) {
      shownNudgeItemIds += item.id
    }

    override fun cancelChecklistNudgeNotification(itemId: Long) {
      canceledNudgeItemIds += itemId
    }
  }

  private data class Harness(
    val itemDao: FakeChecklistItemDao,
    val logDao: FakeChecklistDailyLogDao,
    val prefs: UserPreferencesRepository,
    val scheduler: FakeChecklistAlarmScheduler,
    val notifications: FakeChecklistNotificationHelper,
    val repo: ChecklistRepository,
  )

  private fun createHarness(): Harness {
    val stubContext =
      object : ContextWrapper(null) {
        override fun getSystemService(name: String): Any? = null
        override fun getPackageName(): String = "ca.bralten.actshift"
        override fun checkSelfPermission(permission: String): Int = -1
      }
    val itemDao = FakeChecklistItemDao()
    val logDao = FakeChecklistDailyLogDao()
    val prefs = UserPreferencesRepository(InMemoryPreferencesDataStore())
    val scheduler = FakeChecklistAlarmScheduler(stubContext)
    val notifications = FakeChecklistNotificationHelper(stubContext)
    val repo =
      ChecklistRepository(
        itemDao = itemDao,
        dailyLogDao = logDao,
        preferencesRepository = prefs,
        alarmScheduler = scheduler,
        notificationHelper = notifications,
        random = Random(7),
        zoneId = zone,
      )
    return Harness(itemDao, logDao, prefs, scheduler, notifications, repo)
  }

  @Test
  fun doneSkipAndDeferFollowOpenPoolAndElasticSemantics() = runTest {
    val h = createHarness()
    val day1 = epoch("2026-12-20", 12, 0)
    h.repo.setDailyChecklistEnabled(true, day1)

    val id =
      h.repo.createItem(
        title = "Exercise",
        note = "10 min walk",
        cadenceType = ChecklistCadenceType.ELASTIC,
        intervalMinDays = 2,
        intervalMaxDays = 2,
        nowMs = day1,
      )

    // Defer hides from today without advancing nextAvailableDate
    h.repo.markDeferred(id, day1)
    assertTrue(h.repo.observeOpenTasks(LocalDate.of(2026, 12, 20)).first().isEmpty())
    assertEquals(LocalDate.of(2026, 12, 20), h.repo.getItem(id)?.nextAvailableDate)
    assertEquals(LocalDate.of(2026, 12, 21), h.repo.getItem(id)?.deferredUntilDate)
    assertEquals(ChecklistLogStatus.DEFERRED, h.logDao.getByItemAndDate(id, LocalDate.of(2026, 12, 20))?.status)

    // Visible again next logical day
    assertEquals(1, h.repo.observeOpenTasks(LocalDate.of(2026, 12, 21)).first().size)

    // Undo on day1 restores immediately
    h.repo.undoTodayAction(id, day1)
    assertEquals(1, h.repo.observeOpenTasks(LocalDate.of(2026, 12, 20)).first().size)
    assertNull(h.logDao.getByItemAndDate(id, LocalDate.of(2026, 12, 20)))

    // Skip on day2 advances nextAvailableDate to day2 + 2 days
    val day2 = epoch("2026-12-21", 10, 0)
    h.repo.markSkipped(id, day2)
    assertEquals(LocalDate.of(2026, 12, 23), h.repo.getItem(id)?.nextAvailableDate)
    assertEquals(ChecklistLogStatus.SKIPPED, h.logDao.getByItemAndDate(id, LocalDate.of(2026, 12, 21))?.status)

    // Undo restores previousNextAvailableDate (Dec 20)
    h.repo.undoTodayAction(id, day2)
    assertEquals(LocalDate.of(2026, 12, 20), h.repo.getItem(id)?.nextAvailableDate)

    // Done on day2 advances identically to Skip
    h.repo.markDone(id, day2)
    assertEquals(LocalDate.of(2026, 12, 23), h.repo.getItem(id)?.nextAvailableDate)
    assertEquals(ChecklistLogStatus.DONE, h.logDao.getByItemAndDate(id, LocalDate.of(2026, 12, 21))?.status)
  }

  @Test
  fun finalizeMissedDaysBackfillsMultiDayGapAndPausesWhileDisabled() = runTest {
    val h = createHarness()
    val dec1 = epoch("2026-12-01", 12, 0)
    h.repo.setDailyChecklistEnabled(true, dec1)
    val id = h.repo.createItem("Brush teeth", null, ChecklistCadenceType.DAILY, 1, 1, nowMs = dec1)

    // Jump forward 3 days (Dec 1, 2, 3 should be IGNORED; Dec 4 is today)
    val dec4 = epoch("2026-12-04", 12, 0)
    h.repo.finalizeMissedDays(dec4)

    assertEquals(ChecklistLogStatus.IGNORED, h.logDao.getByItemAndDate(id, LocalDate.of(2026, 12, 1))?.status)
    assertEquals(ChecklistLogStatus.IGNORED, h.logDao.getByItemAndDate(id, LocalDate.of(2026, 12, 2))?.status)
    assertEquals(ChecklistLogStatus.IGNORED, h.logDao.getByItemAndDate(id, LocalDate.of(2026, 12, 3))?.status)
    assertNull(h.logDao.getByItemAndDate(id, LocalDate.of(2026, 12, 4)))

    // Disable on Dec 4, re-enable on Dec 8 -> Dec 4..7 must NOT be backfilled as IGNORED
    h.repo.setDailyChecklistEnabled(false, dec4)
    assertTrue(h.scheduler.reviewSweepCanceled >= 1)
    val dec8 = epoch("2026-12-08", 12, 0)
    h.repo.finalizeMissedDays(dec8)
    assertNull(h.logDao.getByItemAndDate(id, LocalDate.of(2026, 12, 5)))

    h.repo.setDailyChecklistEnabled(true, dec8)
    h.repo.finalizeMissedDays(dec8)
    assertNull(h.logDao.getByItemAndDate(id, LocalDate.of(2026, 12, 6)))
    assertNull(h.logDao.getByItemAndDate(id, LocalDate.of(2026, 12, 7)))
  }

  @Test
  fun reviewSweepNotifiesOnlyWhenOpenTasksExist() = runTest {
    val h = createHarness()
    val now = epoch("2026-12-20", 20, 30)
    h.repo.setDailyChecklistEnabled(true, now)
    val id = h.repo.createItem("Medication", null, ChecklistCadenceType.DAILY, 1, 1, nowMs = now)

    h.repo.handleReviewSweepFired(now)
    assertEquals(listOf(1), h.notifications.shownReviewCounts)

    h.repo.markDone(id, now)
    h.repo.handleReviewSweepFired(now)
    assertEquals(listOf(1), h.notifications.shownReviewCounts) // suppressed!
  }

  @Test
  fun reviewSweepExcludesTasksWithFutureReminderToday() = runTest {
    val h = createHarness()
    val sweep7Pm = epoch("2026-12-20", 19, 0)
    h.repo.setDailyChecklistEnabled(true, sweep7Pm)

    // Only task left has a 9:30 PM reminder -> 7:00 PM sweep should not fire
    h.repo.createItem(
      title = "Brush teeth",
      note = null,
      cadenceType = ChecklistCadenceType.DAILY,
      intervalMinDays = 1,
      intervalMaxDays = 1,
      nudgeTimeMinutes = 21 * 60 + 30,
      nowMs = sweep7Pm,
    )
    h.repo.handleReviewSweepFired(sweep7Pm)
    assertTrue(h.notifications.shownReviewCounts.isEmpty())

    // Adding a task with no nudge (or a past nudge) triggers sweep with count 1 (still excludes 9:30 PM task)
    h.repo.createItem(
      title = "Water plants",
      note = null,
      cadenceType = ChecklistCadenceType.ELASTIC,
      intervalMinDays = 2,
      intervalMaxDays = 2,
      nudgeTimeMinutes = null,
      nowMs = sweep7Pm,
    )
    h.repo.handleReviewSweepFired(sweep7Pm)
    assertEquals(listOf(1), h.notifications.shownReviewCounts)
  }

  @Test
  fun everydayTasksCannotBeDeferred() = runTest {
    val h = createHarness()
    val now = epoch("2026-12-20", 12, 0)
    h.repo.setDailyChecklistEnabled(true, now)

    val dailyId = h.repo.createItem("Brush teeth", null, ChecklistCadenceType.DAILY, 1, 1, nowMs = now)
    val elastic1Id = h.repo.createItem("Vitamins", null, ChecklistCadenceType.ELASTIC, 1, 1, nowMs = now)

    h.repo.markDeferred(dailyId, now)
    h.repo.markDeferred(elastic1Id, now)

    assertNull(h.logDao.getByItemAndDate(dailyId, LocalDate.of(2026, 12, 20)))
    assertNull(h.logDao.getByItemAndDate(elastic1Id, LocalDate.of(2026, 12, 20)))
    assertEquals(2, h.repo.observeOpenTasks(LocalDate.of(2026, 12, 20)).first().size)
  }

  @Test
  fun reorderingMovesItemsUpAndDown() = runTest {
    val h = createHarness()
    val now = epoch("2026-12-20", 12, 0)
    h.repo.setDailyChecklistEnabled(true, now)
    val a = h.repo.createItem("A", null, ChecklistCadenceType.DAILY, 1, 1, nowMs = now)
    val b = h.repo.createItem("B", null, ChecklistCadenceType.DAILY, 1, 1, nowMs = now)
    val c = h.repo.createItem("C", null, ChecklistCadenceType.DAILY, 1, 1, nowMs = now)

    h.repo.moveItemUp(c)
    assertEquals(listOf(a, c, b), h.itemDao.getAllActive().map { it.id })

    h.repo.moveItemDown(a)
    assertEquals(listOf(c, a, b), h.itemDao.getAllActive().map { it.id })
  }
}
