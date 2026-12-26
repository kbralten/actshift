package ca.bralten.actshift.ui.checklist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ca.bralten.actshift.domain.ChecklistStarterLibrary
import ca.bralten.actshift.domain.model.ChecklistItem
import ca.bralten.actshift.domain.model.HandledChecklistEntry
import ca.bralten.actshift.ui.components.TimeFormatters
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChecklistScreen(
  viewModel: ChecklistViewModel,
  onOpenManageTasks: () -> Unit,
  onOpenSettings: () -> Unit,
  enableNudgeControls: Boolean = false,
  onPromoteToBa: ((ChecklistItem) -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  var showAddDialog by remember { mutableStateOf(false) }
  var editingItem by remember { mutableStateOf<ChecklistItem?>(null) }

  LaunchedEffect(Unit) {
    viewModel.onScreenVisible()
    while (true) {
      delay(60_000L)
      viewModel.onScreenVisible()
    }
  }
  LifecycleResumeEffect(Unit) {
    viewModel.onScreenVisible()
    onPauseOrDispose {}
  }

  LaunchedEffect(uiState.snackbarMessage, uiState.lastActedItemId) {
    val msg = uiState.snackbarMessage ?: return@LaunchedEffect
    val undoItemId = uiState.lastActedItemId
    val result =
      snackbarHostState.showSnackbar(
        message = msg,
        actionLabel = uiState.lastActedLabel,
        duration = SnackbarDuration.Short,
      )
    if (result == SnackbarResult.ActionPerformed && undoItemId != null) {
      viewModel.undoTodayAction(undoItemId)
    }
    viewModel.clearFeedback()
  }

  if (showAddDialog) {
    ChecklistItemEditorDialog(
      initialItem = null,
      enableNudgeControls = enableNudgeControls,
      onDismiss = { showAddDialog = false },
      onSave = { title, note, cadenceType, minDays, maxDays, nudgeMinutes ->
        viewModel.addTask(title, note, cadenceType, minDays, maxDays, nudgeMinutes)
        showAddDialog = false
      },
    )
  }

  editingItem?.let { target ->
    ChecklistItemEditorDialog(
      initialItem = target,
      enableNudgeControls = enableNudgeControls,
      onDismiss = { editingItem = null },
      onSave = { title, note, cadenceType, minDays, maxDays, nudgeMinutes ->
        viewModel.updateTask(target.id, title, note, cadenceType, minDays, maxDays, nudgeMinutes)
        editingItem = null
      },
    )
  }

  Scaffold(
    modifier = modifier,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = { Text("Checklist") },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
        actions = {
          IconButton(onClick = onOpenManageTasks) {
            Icon(Icons.Default.Tune, contentDescription = "Manage tasks")
          }
          IconButton(onClick = onOpenSettings) {
            Icon(Icons.Default.Settings, contentDescription = "Settings")
          }
        },
      )
    },
    floatingActionButton = {
      ExtendedFloatingActionButton(
        onClick = { showAddDialog = true },
        icon = { Icon(Icons.Default.Add, contentDescription = null) },
        text = { Text("Add Task") },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (uiState.totalActiveCount == 0) {
        item {
          EmptyChecklistCard(
            onAddStarter = { viewModel.addStarterTemplate(it) },
          )
        }
      } else if (uiState.openTasks.isEmpty()) {
        item {
          AllClearChecklistCard()
        }
      } else {
        items(uiState.openTasks, key = { it.id }) { item ->
          ChecklistTaskCard(
            item = item,
            onDone = { viewModel.markDone(item) },
            onDefer = { viewModel.markDeferred(item) },
            onSkip = { viewModel.markSkipped(item) },
            onEdit = { editingItem = item },
            onArchive = { viewModel.archiveTask(item) },
            onPromoteToBa = onPromoteToBa?.let { callback -> { callback(item) } },
          )
        }
      }

      if (uiState.handledToday.isNotEmpty()) {
        item {
          HandledTodayFooter(
            entries = uiState.handledToday,
            expanded = uiState.handledExpanded,
            onToggleExpanded = viewModel::toggleHandledExpanded,
            onUndo = { viewModel.undoTodayAction(it) },
          )
        }
      }
    }
  }
}

@Composable
private fun ChecklistTaskCard(
  item: ChecklistItem,
  onDone: () -> Unit,
  onDefer: () -> Unit,
  onSkip: () -> Unit,
  onEdit: () -> Unit,
  onArchive: () -> Unit,
  onPromoteToBa: (() -> Unit)?,
) {
  var menuExpanded by remember { mutableStateOf(false) }

  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 1.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 6.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Checkbox(
        checked = false,
        onCheckedChange = { if (it) onDone() },
        modifier = Modifier.size(48.dp),
      )

      Column(
        modifier = Modifier
          .weight(1f)
          .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = item.title,
          style = MaterialTheme.typography.titleMedium,
        )
        val note = item.note
        if (!note.isNullOrBlank()) {
          Text(
            text = note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        val nudge = item.nudgeTimeMinutes
        if (nudge != null) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Default.NotificationsNone,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(14.dp),
            )
            Text(
              text = TimeFormatters.formatMinutesSinceMidnight(nudge),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      if (item.canDefer) {
        IconButton(onClick = onDefer) {
          Icon(
            imageVector = Icons.Outlined.Schedule,
            contentDescription = "Defer to tomorrow",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      IconButton(onClick = onSkip) {
        Icon(
          imageVector = Icons.Outlined.Close,
          contentDescription = "Skip this cycle",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Box {
        IconButton(onClick = { menuExpanded = true }) {
          Icon(
            imageVector = Icons.Default.MoreVert,
            contentDescription = "More actions",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        DropdownMenu(
          expanded = menuExpanded,
          onDismissRequest = { menuExpanded = false },
        ) {
          if (onPromoteToBa != null) {
            DropdownMenuItem(
              text = { Text("Do as BA Activity") },
              onClick = {
                menuExpanded = false
                onPromoteToBa()
              },
            )
          }
          DropdownMenuItem(
            text = { Text("Edit") },
            onClick = {
              menuExpanded = false
              onEdit()
            },
          )
          DropdownMenuItem(
            text = { Text("Archive") },
            onClick = {
              menuExpanded = false
              onArchive()
            },
          )
        }
      }
    }
  }
}

@Composable
private fun HandledTodayFooter(
  entries: List<HandledChecklistEntry>,
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  onUndo: (Long) -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Handled today (${entries.size})",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IconButton(
          onClick = onToggleExpanded,
          modifier = Modifier.size(32.dp),
        ) {
          Icon(
            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = if (expanded) "Collapse handled tasks" else "Expand handled tasks",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      AnimatedVisibility(visible = expanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, bottom = 10.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          entries.forEachIndexed { index, entry ->
            if (index > 0) {
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = entry.item.title,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = entry.log.status.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              TextButton(onClick = { onUndo(entry.item.id) }) {
                Text("Undo")
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChecklistCard(
  onAddStarter: (ca.bralten.actshift.domain.model.ChecklistStarterTemplate) -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 1.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = "A calm pool for routine tasks",
        style = MaterialTheme.typography.titleLarge,
      )
      Text(
        text = "Tasks stay open without piling up as duplicates. Elastic intervals reset from when you close them — no overdue guilt, no streaks.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = "Quick starters",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        ChecklistStarterLibrary.starterTemplates.forEach { template ->
          SuggestionChip(
            onClick = { onAddStarter(template) },
            label = { Text("+ ${template.title}") },
          )
        }
      }
    }
  }
}

@Composable
private fun AllClearChecklistCard() {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.secondaryContainer,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = "Nothing left to review right now",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
      )
      Text(
        text = "Tasks resting on an interval or deferred to tomorrow will reappear here automatically when it's time.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
      )
    }
  }
}
