package ca.bralten.actshift.ui.checklist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import ca.bralten.actshift.data.prefs.UserPreferencesRepository
import ca.bralten.actshift.data.repository.ChecklistRepository
import ca.bralten.actshift.domain.ChecklistHistoryRange
import ca.bralten.actshift.domain.ChecklistMatrixBuilder
import ca.bralten.actshift.domain.ChecklistMatrixData
import ca.bralten.actshift.domain.ChecklistScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class ChecklistHistoryUiState(
  val selectedRange: ChecklistHistoryRange = ChecklistHistoryRange.LAST_30_DAYS,
  val matrix: ChecklistMatrixData =
    ChecklistMatrixData(
      columns = emptyList(),
      rows = emptyList(),
      startDate = LocalDate.now(),
      endDate = LocalDate.now(),
      range = ChecklistHistoryRange.LAST_30_DAYS,
    ),
)

class ChecklistHistoryViewModel(
  private val checklistRepository: ChecklistRepository,
  preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

  private val selectedRange = MutableStateFlow(ChecklistHistoryRange.LAST_30_DAYS)

  val uiState: StateFlow<ChecklistHistoryUiState> =
    combine(
      checklistRepository.observeAllItems(),
      checklistRepository.observeAllLogs(),
      preferencesRepository.preferences,
      selectedRange,
    ) { items, logs, prefs, range ->
      val today = ChecklistScheduler.logicalDateFor(System.currentTimeMillis(), prefs.checklistRolloverHour)
      val matrix = ChecklistMatrixBuilder.build(items, logs, range, today)
      ChecklistHistoryUiState(selectedRange = range, matrix = matrix)
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = ChecklistHistoryUiState(),
    )

  init {
    viewModelScope.launch {
      checklistRepository.finalizeMissedDays()
    }
  }

  fun selectRange(range: ChecklistHistoryRange) {
    selectedRange.value = range
  }

  companion object {
    fun factory(
      checklistRepository: ChecklistRepository,
      preferencesRepository: UserPreferencesRepository,
    ): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          ChecklistHistoryViewModel(checklistRepository, preferencesRepository) as T
      }
  }
}
