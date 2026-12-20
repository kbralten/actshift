package ca.bralten.actshift.ui.checklist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ca.bralten.actshift.domain.model.ActivityCategory
import ca.bralten.actshift.domain.model.ChecklistItem

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PromoteToBaSheet(
  item: ChecklistItem,
  onDismiss: () -> Unit,
  onStartNow: (durationMinutes: Int, category: ActivityCategory) -> Unit,
  onScheduleLater: (durationMinutes: Int, category: ActivityCategory) -> Unit,
) {
  var selectedDuration by remember { mutableIntStateOf(10) }
  var isCustomDuration by remember { mutableStateOf(false) }
  var customDurationText by remember { mutableStateOf("20") }
  var selectedCategory by remember { mutableStateOf(ActivityCategory.ACHIEVEMENT) }

  val effectiveDuration =
    if (isCustomDuration) {
      customDurationText.toIntOrNull() ?: 0
    } else {
      selectedDuration
    }
  val validDuration = effectiveDuration in 1..240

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
          text = "Do as BA Activity",
          style = MaterialTheme.typography.headlineSmall,
        )
        Text(
          text = "\"${item.title}\" — completing the Before/After check-in will automatically mark this checklist task Done.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Duration", style = MaterialTheme.typography.labelLarge)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf(5, 10, 15).forEach { minutes ->
            FilterChip(
              selected = !isCustomDuration && selectedDuration == minutes,
              onClick = {
                selectedDuration = minutes
                isCustomDuration = false
              },
              label = { Text("${minutes}m") },
            )
          }
          FilterChip(
            selected = isCustomDuration,
            onClick = { isCustomDuration = true },
            label = { Text("Custom") },
          )
        }
        if (isCustomDuration) {
          OutlinedTextField(
            value = customDurationText,
            onValueChange = { customDurationText = it.filter(Char::isDigit).take(3) },
            label = { Text("Minutes (1–240)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            isError = !validDuration,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Category", style = MaterialTheme.typography.labelLarge)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          ActivityCategory.entries.forEach { category ->
            FilterChip(
              selected = selectedCategory == category,
              onClick = { selectedCategory = category },
              label = { Text(category.label) },
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = { onScheduleLater(effectiveDuration, selectedCategory) },
          enabled = validDuration,
          modifier = Modifier.weight(1f),
        ) {
          Text("Schedule Later")
        }
        Button(
          onClick = { onStartNow(effectiveDuration, selectedCategory) },
          enabled = validDuration,
          modifier = Modifier.weight(1f),
        ) {
          Text("Start Now")
        }
      }
    }
  }
}
