package ca.bralten.actshift.ui.checklist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ca.bralten.actshift.domain.model.ChecklistCadenceType
import ca.bralten.actshift.domain.model.ChecklistItem
import ca.bralten.actshift.ui.components.TimeFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChecklistItemEditorDialog(
  initialItem: ChecklistItem?,
  enableNudgeControls: Boolean = false,
  onDismiss: () -> Unit,
  onSave: (
    title: String,
    note: String?,
    cadenceType: ChecklistCadenceType,
    minDays: Int,
    maxDays: Int,
    nudgeTimeMinutes: Int?,
  ) -> Unit,
) {
  var title by remember(initialItem) { mutableStateOf(initialItem?.title.orEmpty()) }
  var note by remember(initialItem) { mutableStateOf(initialItem?.note.orEmpty()) }
  var cadenceType by remember(initialItem) {
    mutableStateOf(initialItem?.cadenceType ?: ChecklistCadenceType.DAILY)
  }
  var minDaysText by remember(initialItem) {
    mutableStateOf((initialItem?.intervalMinDays?.coerceAtLeast(1) ?: 2).toString())
  }
  var maxDaysText by remember(initialItem) {
    mutableStateOf((initialItem?.intervalMaxDays?.coerceAtLeast(1) ?: 3).toString())
  }
  var nudgeEnabled by remember(initialItem) {
    mutableStateOf(initialItem?.nudgeTimeMinutes != null)
  }
  var nudgeMinutes by remember(initialItem) {
    mutableIntStateOf(initialItem?.nudgeTimeMinutes ?: (14 * 60)) // default 2:00 PM
  }
  var showNudgeTimePicker by remember { mutableStateOf(false) }

  val parsedMin = minDaysText.toIntOrNull()
  val parsedMax = maxDaysText.toIntOrNull()
  val elasticValid =
    cadenceType == ChecklistCadenceType.DAILY ||
      (parsedMin != null && parsedMin >= 1 && parsedMax != null && parsedMax >= parsedMin)
  val canSave = title.isNotBlank() && elasticValid

  if (showNudgeTimePicker) {
    val pickerState =
      rememberTimePickerState(
        initialHour = nudgeMinutes / 60,
        initialMinute = nudgeMinutes % 60,
      )
    AlertDialog(
      onDismissRequest = { showNudgeTimePicker = false },
      title = { Text("Daytime nudge time") },
      text = {
        Box(
          modifier = Modifier.fillMaxWidth(),
          contentAlignment = Alignment.Center,
        ) {
          TimePicker(state = pickerState)
        }
      },
      confirmButton = {
        Button(
          onClick = {
            nudgeMinutes = pickerState.hour * 60 + pickerState.minute
            showNudgeTimePicker = false
          },
        ) {
          Text("Set time")
        }
      },
      dismissButton = {
        TextButton(onClick = { showNudgeTimePicker = false }) {
          Text("Cancel")
        }
      },
    )
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (initialItem == null) "Add Checklist Task" else "Edit Checklist Task") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text("Task title") },
          placeholder = { Text("e.g., Brush teeth, Exercise") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
          value = note,
          onValueChange = { note = it },
          label = { Text("Short note / cue (optional)") },
          placeholder = { Text("e.g., Even 10 mins counts") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Cadence", style = MaterialTheme.typography.labelLarge)
          SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            ChecklistCadenceType.entries.forEachIndexed { index, type ->
              SegmentedButton(
                selected = cadenceType == type,
                onClick = { cadenceType = type },
                shape = SegmentedButtonDefaults.itemShape(index, ChecklistCadenceType.entries.size),
                label = {
                  Text(
                    text = if (type == ChecklistCadenceType.DAILY) "Every Day" else "Elastic",
                    maxLines = 1,
                  )
                },
              )
            }
          }
          if (cadenceType == ChecklistCadenceType.DAILY) {
            Text(
              text = "Re-opens on the next logical day after Done or Skip.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            Text(
              text = "After Done or Skip, waits a random number of days between Min and Max. Set Min = Max for a fixed interval.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedTextField(
                value = minDaysText,
                onValueChange = { minDaysText = it.filter(Char::isDigit).take(3) },
                label = { Text("Min days") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                isError = parsedMin == null || parsedMin < 1,
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = maxDaysText,
                onValueChange = { maxDaysText = it.filter(Char::isDigit).take(3) },
                label = { Text("Max days") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                isError = parsedMax == null || (parsedMin != null && parsedMax < parsedMin),
                modifier = Modifier.weight(1f),
              )
            }
          }
        }

        if (enableNudgeControls) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Daytime nudge", style = MaterialTheme.typography.bodyMedium)
              Text(
                text = "Optional low-pressure reminder if still open.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = nudgeEnabled,
              onCheckedChange = { nudgeEnabled = it },
            )
          }
          if (nudgeEnabled) {
            OutlinedButton(
              onClick = { showNudgeTimePicker = true },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Nudge at ${TimeFormatters.formatMinutesSinceMidnight(nudgeMinutes)}")
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val minDays = if (cadenceType == ChecklistCadenceType.DAILY) 1 else (parsedMin ?: 1).coerceAtLeast(1)
          val maxDays = if (cadenceType == ChecklistCadenceType.DAILY) 1 else (parsedMax ?: minDays).coerceAtLeast(minDays)
          val savedNudge =
            if (enableNudgeControls) {
              if (nudgeEnabled) nudgeMinutes else null
            } else {
              initialItem?.nudgeTimeMinutes
            }
          onSave(
            title.trim(),
            note.trim().takeIf { it.isNotEmpty() },
            cadenceType,
            minDays,
            maxDays,
            savedNudge,
          )
        },
        enabled = canSave,
      ) {
        Text(if (initialItem == null) "Add" else "Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}
