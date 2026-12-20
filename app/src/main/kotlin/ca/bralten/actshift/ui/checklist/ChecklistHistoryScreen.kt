package ca.bralten.actshift.ui.checklist

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ca.bralten.actshift.data.export.ChecklistExportManager
import ca.bralten.actshift.domain.ChecklistHistoryRange
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChecklistHistoryScreen(
  viewModel: ChecklistHistoryViewModel,
  exportManager: ChecklistExportManager,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  var showExportSheet by remember { mutableStateOf(false) }

  val matrix = uiState.matrix
  val hScroll = rememberScrollState()
  val dateFormatter = remember { DateTimeFormatter.ofPattern("EEE MMM d", Locale.getDefault()) }

  if (showExportSheet) {
    ChecklistExportSheet(
      matrix = matrix,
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
        title = { Text("Checklist History") },
        navigationIcon = {
          IconButton(onClick = onNavigateBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          IconButton(onClick = { showExportSheet = true }) {
            Icon(Icons.Default.Share, contentDescription = "Export PDF")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        ChecklistHistoryRange.entries.forEachIndexed { index, range ->
          SegmentedButton(
            selected = uiState.selectedRange == range,
            onClick = { viewModel.selectRange(range) },
            shape = SegmentedButtonDefaults.itemShape(index, ChecklistHistoryRange.entries.size),
            label = { Text(range.label) },
          )
        }
      }

      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        FlowRow(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text("blank: Resting", style = MaterialTheme.typography.labelSmall)
          Text("□ Ignored", style = MaterialTheme.typography.labelSmall)
          Text("■ Done", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
          Text("• Deferred", style = MaterialTheme.typography.labelSmall)
          Text("✕ Skipped", style = MaterialTheme.typography.labelSmall)
        }
      }

      if (matrix.columns.isEmpty()) {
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
            Text("No checklist tasks yet", style = MaterialTheme.typography.titleMedium)
            Text(
              text = "Once you add routine tasks, their quiet daily matrix will appear here and can be exported as a landscape PDF.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else {
        // Sticky header row
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier = Modifier
              .width(86.dp)
              .height(48.dp)
              .padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterStart,
          ) {
            Text("Date", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
          }
          Row(
            modifier = Modifier.horizontalScroll(hScroll),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            matrix.columns.forEach { item ->
              Box(
                modifier = Modifier
                  .width(72.dp)
                  .height(48.dp)
                  .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = item.title,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  textAlign = TextAlign.Center,
                )
              }
            }
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(modifier = Modifier.weight(1f)) {
          itemsIndexed(matrix.rows, key = { _, row -> row.logicalDate.toString() }) { index, row ->
            val bg =
              if (index % 2 == 1) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
              } else {
                MaterialTheme.colorScheme.background
              }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .background(bg),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(
                modifier = Modifier
                  .width(86.dp)
                  .height(34.dp)
                  .padding(horizontal = 6.dp),
                contentAlignment = Alignment.CenterStart,
              ) {
                Text(
                  text = row.logicalDate.format(dateFormatter),
                  style = MaterialTheme.typography.bodySmall,
                  maxLines = 1,
                )
              }
              Row(
                modifier = Modifier.horizontalScroll(hScroll),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                row.cells.forEach { status ->
                  Box(
                    modifier = Modifier
                      .width(72.dp)
                      .height(34.dp),
                    contentAlignment = Alignment.Center,
                  ) {
                    Text(
                      text = status?.symbol.orEmpty(),
                      style = MaterialTheme.typography.bodyMedium,
                      color =
                        if (status == ca.bralten.actshift.domain.model.ChecklistLogStatus.DONE) {
                          MaterialTheme.colorScheme.primary
                        } else {
                          MaterialTheme.colorScheme.onSurfaceVariant
                        },
                      textAlign = TextAlign.Center,
                    )
                  }
                }
              }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
          }
        }
      }
    }
  }
}
