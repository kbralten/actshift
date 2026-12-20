package ca.bralten.actshift.data.prefs

import ca.bralten.actshift.domain.model.ScheduleTimeGranularity
import ca.bralten.actshift.fakes.InMemoryPreferencesDataStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserPreferencesRepositoryTest {

  @Test
  fun countBothInFunAndAchievementDefaultsTrueAndPersistsToggle() = runTest {
    val repo = UserPreferencesRepository(InMemoryPreferencesDataStore())
    assertTrue(repo.getCurrent().countBothInFunAndAchievement)

    repo.setCountBothInFunAndAchievement(false)
    assertFalse(repo.getCurrent().countBothInFunAndAchievement)

    repo.setCountBothInFunAndAchievement(true)
    assertTrue(repo.getCurrent().countBothInFunAndAchievement)
  }

  @Test
  fun scheduleTimeGranularityDefaultsHourAndPersistsHalfHour() = runTest {
    val repo = UserPreferencesRepository(InMemoryPreferencesDataStore())
    assertEquals(ScheduleTimeGranularity.HOUR, repo.getCurrent().scheduleTimeGranularity)

    repo.setScheduleTimeGranularity(ScheduleTimeGranularity.HALF_HOUR)
    assertEquals(ScheduleTimeGranularity.HALF_HOUR, repo.getCurrent().scheduleTimeGranularity)

    repo.setScheduleTimeGranularity(ScheduleTimeGranularity.HOUR)
    assertEquals(ScheduleTimeGranularity.HOUR, repo.getCurrent().scheduleTimeGranularity)
  }

  @Test
  fun checklistPreferencesHaveExpectedDefaultsAndPersist() = runTest {
    val repo = UserPreferencesRepository(InMemoryPreferencesDataStore())
    val initial = repo.getCurrent()
    assertFalse(initial.dailyChecklistEnabled)
    assertEquals(4, initial.checklistRolloverHour)
    assertTrue(initial.checklistReviewEnabled)
    assertEquals(20 * 60 + 30, initial.checklistReviewTimeMinutes)
    assertEquals(null, initial.checklistLastRolloverDate)

    repo.setDailyChecklistEnabled(true)
    repo.setChecklistRolloverHour(2)
    repo.setChecklistReviewEnabled(false)
    repo.setChecklistReviewTimeMinutes(21 * 60 + 15)
    repo.setChecklistLastRolloverDate("2026-12-19")

    val updated = repo.getCurrent()
    assertTrue(updated.dailyChecklistEnabled)
    assertEquals(2, updated.checklistRolloverHour)
    assertFalse(updated.checklistReviewEnabled)
    assertEquals(21 * 60 + 15, updated.checklistReviewTimeMinutes)
    assertEquals("2026-12-19", updated.checklistLastRolloverDate)

    // Rollover hour is clamped to 0..6
    repo.setChecklistRolloverHour(10)
    assertEquals(6, repo.getCurrent().checklistRolloverHour)
    repo.setChecklistRolloverHour(-2)
    assertEquals(0, repo.getCurrent().checklistRolloverHour)
  }
}
