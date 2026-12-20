package ca.bralten.actshift.ui.checklist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ca.bralten.actshift.domain.model.ChecklistItem
import ca.bralten.actshift.ui.components.TimeFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChecklistManageScreen(
  viewModel: ChecklistManageViewModel,
  onNavigateBack: () -> Unit,
  enableNudgeControls: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  var showAddDialog by remember { mutableStateOf(false) }
  var editingItem by remember { mutableStateOf<ChecklistItem?>(null) }
  var deletingItem by remember { mutableStateOf<ChecklistItem?>(null) }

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

  deletingItem?.let { target ->
    AlertDialog(
      onDismissRequest = { deletingItem = null },
      title = { Text("Delete \"${target.title}\"?") },
      text = {
        Text("This permanently deletes the task and its past log history. Archive instead if you want to keep its column in exports.")
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.delete(target.id)
            deletingItem = null
          },
        ) {
          Text("Delete")
        }
      },
      dismissButton = {
        TextButton(onClick = { deletingItem = null }) {
          Text("Cancel")
        }
      },
    )
  }

  Scaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        title = { Text("Manage Checklist") },
        navigationIcon = {
          IconButton(onClick = onNavigateBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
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
      if (uiState.activeItems.isEmpty()) {
        item {
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(20.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text("No active checklist tasks", style = MaterialTheme.typography.titleMedium)
              Text(
                text = "Tap + Add Task to create a routine maintenance item.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      } else {
        itemsIndexed(uiState.activeItems, key = { _, item -> "active_${item.id}" }) { index, item ->
          ManageActiveTaskCard(
            item = item,
            canMoveUp = index > 0,
            canMoveDown = index < uiState.activeItems.lastIndex,
            onMoveUp = { viewModel.moveUp(item.id) },
            onMoveDown = { viewModel.moveDown(item.id) },
            onEdit = { editingItem = item },
            onArchive = { viewModel.archive(item.id) },
          )
        }
      }

      if (uiState.archivedItems.isNotEmpty()) {
        item {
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
                  text = "Archived (${uiState.archivedItems.size})",
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(onClick = viewModel::toggleArchivedExpanded) {
                  Icon(
                    imageVector = if (uiState.archivedExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (uiState.archivedExpanded) "Collapse archived" else "Expand archived",
                  )
                }
              }
              AnimatedVisibility(visible = uiState.archivedExpanded) {
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, bottom = 10.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  uiState.archivedItems.forEach { archived ->
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(archived.title, style = MaterialTheme.typography.bodyLarge)
                        Text(
                          text = archived.cadenceSummary(),
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                      IconButton(onClick = { viewModel.restore(archived.id) }) {
                        Icon(Icons.Default.Restore, contentDescription = "Restore task")
                      }
                      IconButton(onClick = { deletingItem = archived }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete task")
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ManageActiveTaskCard(
  item: ChecklistItem,
  canMoveUp: Boolean,
  canMoveDown: Boolean,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onEdit: () -> Unit,
  onArchive: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 1.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(text = item.title, style = MaterialTheme.typography.titleMedium)
        val metaParts =
          buildList {
            add(item.cadenceSummary())
            item.nudgeTimeMinutes?.let { add("Nudge ${TimeFormatters.formatMinutesSinceMidnight(it)}") }
          }
        Text(
          text = metaParts.joinToString(" · "),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val note = item.note
        if (!note.isNullOrBlank()) {
          Text(
            text = note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      IconButton(onClick = onMoveUp, enabled = canMoveUp) {
        Icon(Icons.Default.ArrowUpward, contentDescription = "Move up")
      }
      IconButton(onClick = onMoveDown, enabled = canMoveDown) {
        Icon(Icons.Default.ArrowDownward, contentDescription = "Move down")
      }
      IconButton(onClick = onEdit) {
        Icon(Icons.Default.Edit, contentDescription = "Edit task")
      }
      IconButton(onClick = onArchive) {
        Icon(Icons.Default.Archive, contentDescription = "Archive task")
      }
    }
  }
}
