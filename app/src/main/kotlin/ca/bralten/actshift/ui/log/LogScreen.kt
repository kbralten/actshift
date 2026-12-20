package ca.bralten.actshift.ui.log

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ca.bralten.actshift.data.export.TherapistExportManager
import ca.bralten.actshift.domain.model.ActivityWithLog
import ca.bralten.actshift.ui.components.ReflectionNoteDialog
import ca.bralten.actshift.ui.components.TherapistExportSheet
import ca.bralten.actshift.ui.history.HistoryContent
import ca.bralten.actshift.ui.history.HistoryViewModel
import ca.bralten.actshift.ui.insights.InsightsContent
import ca.bralten.actshift.ui.insights.InsightsViewModel
import kotlinx.coroutines.launch

enum class LogTab(val label: String) {
  INSIGHTS("Insights"),
  ACTIVITY_LOG("Activity Log"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogScreen(
  insightsViewModel: InsightsViewModel,
  historyViewModel: HistoryViewModel,
  exportManager: TherapistExportManager,
  onOpenSettings: () -> Unit,
  initialTab: LogTab = LogTab.INSIGHTS,
  modifier: Modifier = Modifier,
) {
  val insightsState by insightsViewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
  var showExportSheet by remember { mutableStateOf(false) }
  var editingItem by remember { mutableStateOf<ActivityWithLog?>(null) }

  editingItem?.let { target ->
    ReflectionNoteDialog(
      activityTitle = target.activity.title,
      initialNote = target.log?.reflectionNote.orEmpty(),
      onDismiss = { editingItem = null },
      onSave = { updatedNote ->
        historyViewModel.updateReflectionNote(target.activity.id, updatedNote)
        editingItem = null
      },
    )
  }

  if (showExportSheet) {
    TherapistExportSheet(
      allCompletedLogs = insightsState.allCompletedLogs,
      initialRange = insightsState.selectedRange,
      countBothInFunAndAchievement = insightsState.countBothInFunAndAchievement,
      exportManager = exportManager,
      onDismiss = { showExportSheet = false },
      onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
    )
  }

  Scaffold(
    modifier = modifier,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = { Text("Log") },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
        actions = {
          if (insightsState.allCompletedLogs.isNotEmpty()) {
            IconButton(onClick = { showExportSheet = true }) {
              Icon(Icons.Default.Share, contentDescription = "Export for therapist")
            }
          }
          IconButton(onClick = onOpenSettings) {
            Icon(Icons.Default.Settings, contentDescription = "Settings")
          }
        },
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      SingleChoiceSegmentedButtonRow(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 4.dp),
      ) {
        LogTab.entries.forEachIndexed { index, tab ->
          SegmentedButton(
            selected = selectedTab == tab,
            onClick = { selectedTab = tab },
            shape = SegmentedButtonDefaults.itemShape(index, LogTab.entries.size),
            label = { Text(tab.label) },
          )
        }
      }

      when (selectedTab) {
        LogTab.INSIGHTS -> {
          InsightsContent(
            viewModel = insightsViewModel,
            onOpenSettings = onOpenSettings,
            onRequestExport = { showExportSheet = true },
            modifier = Modifier.fillMaxSize(),
          )
        }
        LogTab.ACTIVITY_LOG -> {
          HistoryContent(
            viewModel = historyViewModel,
            onEditReflection = { editingItem = it },
            modifier = Modifier.fillMaxSize(),
          )
        }
      }
    }
  }
}
