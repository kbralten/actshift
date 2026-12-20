package ca.bralten.actshift.ui.checklist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import ca.bralten.actshift.data.prefs.UserPreferencesRepository
import ca.bralten.actshift.data.repository.ActivationRepository
import ca.bralten.actshift.data.repository.ChecklistRepository
import ca.bralten.actshift.domain.ChecklistScheduler
import ca.bralten.actshift.domain.model.ActivityCategory
import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistItem
import ca.bralten.actshift.domain.model.ChecklistStarterTemplate
import ca.bralten.actshift.domain.model.HandledChecklistEntry
import ca.bralten.actshift.domain.model.RecurrenceType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class ChecklistUiState(
  val logicalDate: LocalDate = LocalDate.now(),
  val openTasks: List<ChecklistItem> = emptyList(),
  val handledToday: List<HandledChecklistEntry> = emptyList(),
  val totalActiveCount: Int = 0,
  val handledExpanded: Boolean = false,
  val snackbarMessage: String? = null,
  val lastActedItemId: Long? = null,
  val lastActedLabel: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChecklistViewModel(
  private val checklistRepository: ChecklistRepository,
  private val preferencesRepository: UserPreferencesRepository,
  private val activationRepository: ActivationRepository? = null,
) : ViewModel() {

  private val nowTrigger = MutableStateFlow(System.currentTimeMillis())
  private val handledExpanded = MutableStateFlow(false)
  private val feedbackState = MutableStateFlow<Triple<String, Long?, String?>?>(null)

  private val currentLogicalDateFlow =
    combine(
      preferencesRepository.preferences.map { it.checklistRolloverHour }.distinctUntilChanged(),
      nowTrigger,
    ) { rolloverHour, nowMs ->
      ChecklistScheduler.logicalDateFor(nowMs, rolloverHour)
    }.distinctUntilChanged()

  val uiState: StateFlow<ChecklistUiState> =
    currentLogicalDateFlow
      .flatMapLatest { logicalDate ->
        combine(
          checklistRepository.observeOpenTasks(logicalDate),
          checklistRepository.observeHandledToday(logicalDate),
          checklistRepository.observeAllItems(),
          handledExpanded,
          feedbackState,
        ) { open, handled, all, expanded, feedback ->
          ChecklistUiState(
            logicalDate = logicalDate,
            openTasks = open,
            handledToday = handled,
            totalActiveCount = all.count { it.isActive },
            handledExpanded = expanded,
            snackbarMessage = feedback?.first,
            lastActedItemId = feedback?.second,
            lastActedLabel = feedback?.third,
          )
        }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChecklistUiState(),
      )

  fun onScreenVisible(nowMs: Long = System.currentTimeMillis()) {
    nowTrigger.value = nowMs
    viewModelScope.launch {
      checklistRepository.finalizeMissedDays(nowMs)
    }
  }

  fun toggleHandledExpanded() {
    handledExpanded.value = !handledExpanded.value
  }

  fun markDone(item: ChecklistItem) {
    viewModelScope.launch {
      checklistRepository.markDone(item.id)
      feedbackState.value = Triple("Done: \"${item.title}\"", item.id, "Undo")
    }
  }

  fun markSkipped(item: ChecklistItem) {
    viewModelScope.launch {
      checklistRepository.markSkipped(item.id)
      feedbackState.value = Triple("Skipped: \"${item.title}\"", item.id, "Undo")
    }
  }

  fun markDeferred(item: ChecklistItem) {
    viewModelScope.launch {
      checklistRepository.markDeferred(item.id)
      feedbackState.value = Triple("Deferred \"${item.title}\" to tomorrow", item.id, "Undo")
    }
  }

  fun undoTodayAction(itemId: Long) {
    viewModelScope.launch {
      checklistRepository.undoTodayAction(itemId)
    }
  }

  fun addTask(
    title: String,
    note: String?,
    cadenceType: ChecklistCadenceType,
    minDays: Int,
    maxDays: Int,
    nudgeTimeMinutes: Int?,
  ) {
    viewModelScope.launch {
      checklistRepository.createItem(
        title = title,
        note = note,
        cadenceType = cadenceType,
        intervalMinDays = minDays,
        intervalMaxDays = maxDays,
        nudgeTimeMinutes = nudgeTimeMinutes,
      )
    }
  }

  fun addStarterTemplate(template: ChecklistStarterTemplate) {
    viewModelScope.launch {
      checklistRepository.addStarterTemplate(template)
    }
  }

  fun updateTask(
    itemId: Long,
    title: String,
    note: String?,
    cadenceType: ChecklistCadenceType,
    minDays: Int,
    maxDays: Int,
    nudgeTimeMinutes: Int?,
  ) {
    viewModelScope.launch {
      checklistRepository.updateItem(
        itemId = itemId,
        title = title,
        note = note,
        cadenceType = cadenceType,
        intervalMinDays = minDays,
        intervalMaxDays = maxDays,
        nudgeTimeMinutes = nudgeTimeMinutes,
      )
    }
  }

  fun archiveTask(item: ChecklistItem) {
    viewModelScope.launch {
      checklistRepository.archiveItem(item.id)
      feedbackState.value = Triple("Archived \"${item.title}\"", null, null)
    }
  }

  fun startAsBaActivityNow(
    item: ChecklistItem,
    durationMinutes: Int,
    category: ActivityCategory,
    onNavigateToPreCheckIn: (Long) -> Unit,
  ) {
    val repo = activationRepository ?: return
    viewModelScope.launch {
      val activityId =
        repo.createActivity(
          title = item.title,
          category = category,
          durationMinutes = durationMinutes,
          startEpochMs = System.currentTimeMillis(),
          recurrenceType = RecurrenceType.ONCE,
          linkedChecklistItemId = item.id,
        )
      onNavigateToPreCheckIn(activityId)
    }
  }

  fun clearFeedback() {
    feedbackState.value = null
  }

  companion object {
    fun factory(
      checklistRepository: ChecklistRepository,
      preferencesRepository: UserPreferencesRepository,
      activationRepository: ActivationRepository? = null,
    ): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          ChecklistViewModel(
            checklistRepository = checklistRepository,
            preferencesRepository = preferencesRepository,
            activationRepository = activationRepository,
          ) as T
      }
  }
}
