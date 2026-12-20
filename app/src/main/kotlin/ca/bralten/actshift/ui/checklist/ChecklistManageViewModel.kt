package ca.bralten.actshift.ui.checklist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import ca.bralten.actshift.data.repository.ChecklistRepository
import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChecklistManageUiState(
  val activeItems: List<ChecklistItem> = emptyList(),
  val archivedItems: List<ChecklistItem> = emptyList(),
  val archivedExpanded: Boolean = false,
)

class ChecklistManageViewModel(
  private val checklistRepository: ChecklistRepository,
) : ViewModel() {

  private val archivedExpanded = MutableStateFlow(false)

  val uiState: StateFlow<ChecklistManageUiState> =
    combine(
      checklistRepository.observeAllItems(),
      archivedExpanded,
    ) { items, expanded ->
      ChecklistManageUiState(
        activeItems = items.filter { it.isActive },
        archivedItems = items.filterNot { it.isActive },
        archivedExpanded = expanded,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = ChecklistManageUiState(),
    )

  fun toggleArchivedExpanded() {
    archivedExpanded.value = !archivedExpanded.value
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

  fun moveUp(itemId: Long) {
    viewModelScope.launch { checklistRepository.moveItemUp(itemId) }
  }

  fun moveDown(itemId: Long) {
    viewModelScope.launch { checklistRepository.moveItemDown(itemId) }
  }

  fun archive(itemId: Long) {
    viewModelScope.launch { checklistRepository.archiveItem(itemId) }
  }

  fun restore(itemId: Long) {
    viewModelScope.launch { checklistRepository.restoreItem(itemId) }
  }

  fun delete(itemId: Long) {
    viewModelScope.launch { checklistRepository.deleteItem(itemId) }
  }

  companion object {
    fun factory(
      checklistRepository: ChecklistRepository,
    ): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          ChecklistManageViewModel(checklistRepository) as T
      }
  }
}
