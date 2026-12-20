package ca.bralten.actshift.ui.checklist

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ca.bralten.actshift.data.export.ChecklistExportManager
import ca.bralten.actshift.domain.ChecklistMatrixData
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChecklistExportSheet(
  matrix: ChecklistMatrixData,
  exportManager: ChecklistExportManager,
  onDismiss: () -> Unit,
  onMessage: (String) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var isExporting by remember { mutableStateOf(false) }

  val savePdfLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult
      isExporting = true
      scope.launch {
        try {
          exportManager.exportToUri(uri, matrix)
          onMessage("Saved checklist PDF.")
          onDismiss()
        } catch (e: Exception) {
          onMessage(e.message ?: "Could not save PDF.")
        } finally {
          isExporting = false
        }
      }
    }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = "Export Checklist PDF",
          style = MaterialTheme.typography.headlineSmall,
        )
        Text(
          text = "Landscape columnar matrix · ${matrix.range.label} · ${matrix.columns.size} task(s) · ${matrix.rows.size} day(s).",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = { savePdfLauncher.launch(exportManager.buildFileName(matrix.range)) },
          enabled = !isExporting,
          modifier = Modifier.weight(1f),
        ) {
          Text("Save to Device")
        }
        Button(
          onClick = {
            isExporting = true
            scope.launch {
              try {
                val uri = exportManager.exportToCacheForShare(matrix)
                context.startActivity(exportManager.createShareIntent(uri))
                onDismiss()
              } catch (e: Exception) {
                onMessage(e.message ?: "Could not share PDF.")
              } finally {
                isExporting = false
              }
            }
          },
          enabled = !isExporting,
          modifier = Modifier.weight(1f),
        ) {
          Text("Share")
        }
      }
    }
  }
}
