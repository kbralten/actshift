package ca.bralten.actshift.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ca.bralten.actshift.domain.ChecklistScheduler
import ca.bralten.actshift.domain.model.ScheduleTimeGranularity
import ca.bralten.actshift.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.actShiftDataStore: DataStore<Preferences> by preferencesDataStore(name = "actshift_prefs")

data class UserPreferences(
  val onboardingCompleted: Boolean = false,
  val dedicatedCalendarId: Long? = null,
  val calendarSyncEnabled: Boolean = false,
  val themeMode: ThemeMode = ThemeMode.SYSTEM,
  val useDynamicColor: Boolean = false,
  val countBothInFunAndAchievement: Boolean = true,
  val scheduleTimeGranularity: ScheduleTimeGranularity = ScheduleTimeGranularity.HOUR,
  val starterIdeasSeeded: Boolean = false,
  val dailyChecklistEnabled: Boolean = false,
  val checklistRolloverHour: Int = ChecklistScheduler.DEFAULT_ROLLOVER_HOUR,
  val checklistReviewEnabled: Boolean = true,
  val checklistReviewTimeMinutes: Int = ChecklistScheduler.DEFAULT_REVIEW_TIME_MINUTES,
  val checklistLastRolloverDate: String? = null,
)

class UserPreferencesRepository(private val dataStore: DataStore<Preferences>) {
  constructor(context: Context) : this(context.applicationContext.actShiftDataStore)

  private object Keys {
    val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    val DEDICATED_CALENDAR_ID = longPreferencesKey("dedicated_calendar_id")
    val CALENDAR_SYNC_ENABLED = booleanPreferencesKey("calendar_sync_enabled")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
    val COUNT_BOTH_IN_FUN_AND_ACHIEVEMENT = booleanPreferencesKey("count_both_in_fun_and_achievement")
    val SCHEDULE_TIME_GRANULARITY = stringPreferencesKey("schedule_time_granularity")
    val STARTER_IDEAS_SEEDED = booleanPreferencesKey("starter_ideas_seeded")
    val DAILY_CHECKLIST_ENABLED = booleanPreferencesKey("daily_checklist_enabled")
    val CHECKLIST_ROLLOVER_HOUR = intPreferencesKey("checklist_rollover_hour")
    val CHECKLIST_REVIEW_ENABLED = booleanPreferencesKey("checklist_review_enabled")
    val CHECKLIST_REVIEW_TIME_MINUTES = intPreferencesKey("checklist_review_time_minutes")
    val CHECKLIST_LAST_ROLLOVER_DATE = stringPreferencesKey("checklist_last_rollover_date")
  }

  val preferences: Flow<UserPreferences> =
    dataStore.data.map { prefs ->
      UserPreferences(
        onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
        dedicatedCalendarId = prefs[Keys.DEDICATED_CALENDAR_ID],
        calendarSyncEnabled = prefs[Keys.CALENDAR_SYNC_ENABLED] ?: false,
        themeMode = prefs[Keys.THEME_MODE]?.let { raw ->
          ThemeMode.entries.firstOrNull { it.name == raw }
        } ?: ThemeMode.SYSTEM,
        useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: false,
        countBothInFunAndAchievement = prefs[Keys.COUNT_BOTH_IN_FUN_AND_ACHIEVEMENT] ?: true,
        scheduleTimeGranularity = prefs[Keys.SCHEDULE_TIME_GRANULARITY]?.let { raw ->
          ScheduleTimeGranularity.entries.firstOrNull { it.name == raw }
        } ?: ScheduleTimeGranularity.HOUR,
        starterIdeasSeeded = prefs[Keys.STARTER_IDEAS_SEEDED] ?: false,
        dailyChecklistEnabled = prefs[Keys.DAILY_CHECKLIST_ENABLED] ?: false,
        checklistRolloverHour = (prefs[Keys.CHECKLIST_ROLLOVER_HOUR] ?: ChecklistScheduler.DEFAULT_ROLLOVER_HOUR)
          .coerceIn(ChecklistScheduler.MIN_ROLLOVER_HOUR, ChecklistScheduler.MAX_ROLLOVER_HOUR),
        checklistReviewEnabled = prefs[Keys.CHECKLIST_REVIEW_ENABLED] ?: true,
        checklistReviewTimeMinutes = (prefs[Keys.CHECKLIST_REVIEW_TIME_MINUTES] ?: ChecklistScheduler.DEFAULT_REVIEW_TIME_MINUTES)
          .coerceIn(0, 1439),
        checklistLastRolloverDate = prefs[Keys.CHECKLIST_LAST_ROLLOVER_DATE],
      )
    }

  suspend fun getCurrent(): UserPreferences = preferences.first()

  suspend fun setOnboardingCompleted(completed: Boolean) {
    dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
  }

  suspend fun setDedicatedCalendar(calendarId: Long?, syncEnabled: Boolean) {
    dataStore.edit { prefs ->
      if (calendarId != null) {
        prefs[Keys.DEDICATED_CALENDAR_ID] = calendarId
      } else {
        prefs.remove(Keys.DEDICATED_CALENDAR_ID)
      }
      prefs[Keys.CALENDAR_SYNC_ENABLED] = syncEnabled
    }
  }

  suspend fun setCalendarSyncEnabled(enabled: Boolean) {
    dataStore.edit { it[Keys.CALENDAR_SYNC_ENABLED] = enabled }
  }

  suspend fun setThemeMode(mode: ThemeMode) {
    dataStore.edit { it[Keys.THEME_MODE] = mode.name }
  }

  suspend fun setUseDynamicColor(enabled: Boolean) {
    dataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = enabled }
  }

  suspend fun setCountBothInFunAndAchievement(enabled: Boolean) {
    dataStore.edit { it[Keys.COUNT_BOTH_IN_FUN_AND_ACHIEVEMENT] = enabled }
  }

  suspend fun setScheduleTimeGranularity(granularity: ScheduleTimeGranularity) {
    dataStore.edit { it[Keys.SCHEDULE_TIME_GRANULARITY] = granularity.name }
  }

  suspend fun setStarterIdeasSeeded(seeded: Boolean) {
    dataStore.edit { it[Keys.STARTER_IDEAS_SEEDED] = seeded }
  }

  suspend fun setDailyChecklistEnabled(enabled: Boolean) {
    dataStore.edit { it[Keys.DAILY_CHECKLIST_ENABLED] = enabled }
  }

  suspend fun setChecklistRolloverHour(hour: Int) {
    val safe = hour.coerceIn(ChecklistScheduler.MIN_ROLLOVER_HOUR, ChecklistScheduler.MAX_ROLLOVER_HOUR)
    dataStore.edit { it[Keys.CHECKLIST_ROLLOVER_HOUR] = safe }
  }

  suspend fun setChecklistReviewEnabled(enabled: Boolean) {
    dataStore.edit { it[Keys.CHECKLIST_REVIEW_ENABLED] = enabled }
  }

  suspend fun setChecklistReviewTimeMinutes(minutesSinceMidnight: Int) {
    val safe = minutesSinceMidnight.coerceIn(0, 1439)
    dataStore.edit { it[Keys.CHECKLIST_REVIEW_TIME_MINUTES] = safe }
  }

  suspend fun setChecklistLastRolloverDate(isoDate: String?) {
    dataStore.edit { prefs ->
      if (isoDate != null) {
        prefs[Keys.CHECKLIST_LAST_ROLLOVER_DATE] = isoDate
      } else {
        prefs.remove(Keys.CHECKLIST_LAST_ROLLOVER_DATE)
      }
    }
  }
}
