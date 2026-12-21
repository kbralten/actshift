package ca.bralten.actshift.ui.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ca.bralten.actshift.domain.ChecklistScheduler
import ca.bralten.actshift.domain.model.ScheduleTimeGranularity
import ca.bralten.actshift.domain.model.ThemeMode
import ca.bralten.actshift.ui.components.TimeFormatters
import ca.bralten.actshift.widget.DailyChecklistWidgetProvider
import ca.bralten.actshift.widget.NextActivationWidgetProvider

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
  viewModel: SettingsViewModel,
  onNavigateBack: () -> Unit = {},
  onOpenChecklistManage: () -> Unit = {},
  onOpenChecklistHistory: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  var showReviewTimePicker by remember { mutableStateOf(false) }

  LifecycleResumeEffect(Unit) {
    viewModel.refreshPermissions()
    onPauseOrDispose {}
  }

  LaunchedEffect(uiState.syncMessage) {
    val msg = uiState.syncMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearSyncMessage()
  }

  val calendarPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
      val granted =
        result[Manifest.permission.READ_CALENDAR] == true &&
          result[Manifest.permission.WRITE_CALENDAR] == true
      if (granted) {
        viewModel.connectCalendar()
      } else {
        viewModel.refreshPermissions()
      }
    }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission(),
    ) {
      viewModel.refreshPermissions()
    }

  if (showReviewTimePicker) {
    val initialMinutes = uiState.preferences.checklistReviewTimeMinutes
    val timePickerState =
      rememberTimePickerState(
        initialHour = initialMinutes / 60,
        initialMinute = initialMinutes % 60,
      )
    AlertDialog(
      onDismissRequest = { showReviewTimePicker = false },
      title = { Text("Daily review reminder time") },
      text = {
        Box(
          modifier = Modifier.fillMaxWidth(),
          contentAlignment = Alignment.Center,
        ) {
          TimePicker(state = timePickerState)
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.setChecklistReviewTimeMinutes(timePickerState.hour * 60 + timePickerState.minute)
            showReviewTimePicker = false
          },
        ) {
          Text("Save")
        }
      },
      dismissButton = {
        TextButton(onClick = { showReviewTimePicker = false }) {
          Text("Cancel")
        }
      },
    )
  }

  Scaffold(
    modifier = modifier,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = { Text("Settings") },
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
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(16.dp)
        .verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      SettingsCard(title = "Daily Checklist") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Enable Daily Checklist", style = MaterialTheme.typography.bodyLarge)
            Text(
              text = "Optional low-pressure tab for routine tasks with elastic intervals. Never written to your BA calendar.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = uiState.preferences.dailyChecklistEnabled,
            onCheckedChange = viewModel::setDailyChecklistEnabled,
            modifier = Modifier.testTag("daily_checklist_toggle"),
          )
        }

        if (uiState.preferences.dailyChecklistEnabled) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Logical day rollover hour", style = MaterialTheme.typography.bodyLarge)
            Text(
              text = "Actions logged before ${TimeFormatters.formatRolloverHour(uiState.preferences.checklistRolloverHour)} count toward the previous day.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              for (hour in ChecklistScheduler.MIN_ROLLOVER_HOUR..ChecklistScheduler.MAX_ROLLOVER_HOUR) {
                FilterChip(
                  selected = uiState.preferences.checklistRolloverHour == hour,
                  onClick = { viewModel.setChecklistRolloverHour(hour) },
                  label = { Text(TimeFormatters.formatRolloverHour(hour)) },
                )
              }
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Daily review reminder", style = MaterialTheme.typography.bodyLarge)
              Text(
                text = "One evening sweep if tasks are still open today.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = uiState.preferences.checklistReviewEnabled,
              onCheckedChange = viewModel::setChecklistReviewEnabled,
            )
          }

          if (uiState.preferences.checklistReviewEnabled) {
            OutlinedButton(
              onClick = { showReviewTimePicker = true },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Sweep time: ${TimeFormatters.formatMinutesSinceMidnight(uiState.preferences.checklistReviewTimeMinutes)}")
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          OutlinedButton(
            onClick = onOpenChecklistManage,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Manage Checklist Tasks")
          }

          if (onOpenChecklistHistory != null) {
            OutlinedButton(
              onClick = onOpenChecklistHistory,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("History / Export PDF")
            }
          }

          val canPinChecklistWidget =
            remember(context) { DailyChecklistWidgetProvider.isPinWidgetSupported(context) }
          if (canPinChecklistWidget) {
            OutlinedButton(
              onClick = { DailyChecklistWidgetProvider.requestPinWidget(context) },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Add Checklist Widget to Home Screen")
            }
          }
        }
      }

      SettingsCard(title = "Dedicated Calendar") {
        val connected =
          uiState.hasCalendarPermission &&
            uiState.preferences.dedicatedCalendarId != null &&
            uiState.preferences.calendarSyncEnabled

        Text(
          text =
            if (connected) {
              "Connected to local \"Behavioural Activation\" calendar (ID ${uiState.preferences.dedicatedCalendarId})."
            } else {
              "Disconnected. ActShift is running purely locally in its private database."
            },
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (uiState.hasCalendarPermission && uiState.preferences.dedicatedCalendarId != null) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Sync with dedicated calendar", style = MaterialTheme.typography.bodyLarge)
            Switch(
              checked = uiState.preferences.calendarSyncEnabled,
              onCheckedChange = viewModel::setCalendarSyncEnabled,
            )
          }
          OutlinedButton(
            onClick = viewModel::syncNow,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Sync Now")
          }
        } else {
          Button(
            onClick = {
              if (uiState.hasCalendarPermission) {
                viewModel.connectCalendar()
              } else {
                calendarPermissionLauncher.launch(
                  arrayOf(
                    Manifest.permission.READ_CALENDAR,
                    Manifest.permission.WRITE_CALENDAR,
                  ),
                )
              }
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Connect \"Behavioural Activation\" Calendar")
          }
        }
      }

      SettingsCard(title = "Reminders & Exact Alarms") {
        Text(
          text =
            "Notifications: ${if (uiState.hasNotificationPermission) "Allowed" else "Off"} · " +
              "Exact timing: ${if (uiState.canScheduleExactAlarms) "Allowed" else "Flexible"}",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (!uiState.hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          OutlinedButton(
            onClick = {
              notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Allow Notifications")
          }
        }

        if (!uiState.canScheduleExactAlarms && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          OutlinedButton(
            onClick = {
              context.startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                  data = Uri.parse("package:${context.packageName}")
                },
              )
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Allow Exact Reminder Timing")
          }
        }
      }

      SettingsCard(title = "Scheduling") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Quick-schedule granularity", style = MaterialTheme.typography.bodyLarge)
          SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            ScheduleTimeGranularity.entries.forEachIndexed { index, granularity ->
              SegmentedButton(
                selected = uiState.preferences.scheduleTimeGranularity == granularity,
                onClick = { viewModel.setScheduleTimeGranularity(granularity) },
                shape = SegmentedButtonDefaults.itemShape(index, ScheduleTimeGranularity.entries.size),
                label = { Text(granularity.label) },
              )
            }
          }
          Text(
            text =
              if (uiState.preferences.scheduleTimeGranularity == ScheduleTimeGranularity.HOUR) {
                "Quick Ideas and Schedule shortcuts use 1-hour increments (Next Hour, In 1h)."
              } else {
                "Quick Ideas and Schedule shortcuts use 30-minute increments (Next 30m, In 30m)."
              },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      SettingsCard(title = "Insights & Statistics") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Count 'Both' in Fun & Achievement", style = MaterialTheme.typography.bodyLarge)
            Text(
              text =
                if (uiState.preferences.countBothInFunAndAchievement) {
                  "Both / Mixed activities count in Fun, Achievement, and Both averages (treated as a combination of both)."
                } else {
                  "Both / Mixed activities count only in the Both average (treated as a separate category)."
                },
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = uiState.preferences.countBothInFunAndAchievement,
            onCheckedChange = viewModel::setCountBothInFunAndAchievement,
            modifier = Modifier.testTag("both_category_toggle"),
          )
        }
      }

      SettingsCard(title = "Home Screen Widget") {
        Text(
          text = "Pin your next scheduled activation and one-tap check-in buttons to your home screen.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val canPinWidget = remember(context) { NextActivationWidgetProvider.isPinWidgetSupported(context) }
        if (canPinWidget) {
          OutlinedButton(
            onClick = { NextActivationWidgetProvider.requestPinWidget(context) },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Add Widget to Home Screen")
          }
        } else {
          Text(
            text = "Long-press your home screen → Widgets → ActShift",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      SettingsCard(title = "Appearance") {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          ThemeMode.entries.forEachIndexed { index, mode ->
            SegmentedButton(
              selected = uiState.preferences.themeMode == mode,
              onClick = { viewModel.setThemeMode(mode) },
              shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
              label = { Text(mode.label) },
            )
          }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Use Dynamic Color", style = MaterialTheme.typography.bodyLarge)
              Text(
                text = "Match your device wallpaper palette instead of ActShift's sage theme",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = uiState.preferences.useDynamicColor,
              onCheckedChange = viewModel::setUseDynamicColor,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SettingsCard(
  title: String,
  content: @Composable () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 1.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
      )
      content()
    }
  }
}
