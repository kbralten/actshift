package ca.bralten.actshift.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ca.bralten.actshift.MainActivity
import ca.bralten.actshift.R
import ca.bralten.actshift.data.local.entity.ScheduledActivityEntity
import ca.bralten.actshift.domain.model.ChecklistItem
import ca.bralten.actshift.ui.components.TimeFormatters

object DeepLinkContract {
  const val EXTRA_DESTINATION = "extra_destination"
  const val EXTRA_ACTIVITY_ID = "extra_activity_id"
  const val DEST_PRE_CHECKIN = "pre_checkin"
  const val DEST_POST_CHECKIN = "post_checkin"
  const val DEST_ACTIVE_TIMER = "active_timer"
  const val DEST_QUICK_PICK = "quick_pick"
  const val DEST_NEW_ACTIVITY = "new_activity"
  const val DEST_CHECKLIST = "checklist"
}

open class NotificationHelper(private val context: Context) {

  fun ensureChannels() {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    val startChannel =
      NotificationChannel(
        CHANNEL_START_REMINDERS,
        "Activity Reminders",
        NotificationManager.IMPORTANCE_HIGH,
      ).apply {
        description = "Gentle start prompts for your scheduled Behavioural Activation activities"
      }
    val completionChannel =
      NotificationChannel(
        CHANNEL_COMPLETION_REMINDERS,
        "Check-in Prompts",
        NotificationManager.IMPORTANCE_DEFAULT,
      ).apply {
        description = "Post-activity check-in prompts to capture how your mood shifted"
      }
    val activeTimerChannel =
      NotificationChannel(
        CHANNEL_ACTIVE_TIMER,
        "Active Activity Timer",
        NotificationManager.IMPORTANCE_LOW,
      ).apply {
        description = "Ongoing countdown timer while an activity is in progress"
        setShowBadge(false)
      }
    val checklistReviewChannel =
      NotificationChannel(
        CHANNEL_CHECKLIST_REVIEW,
        "Daily Checklist Review",
        NotificationManager.IMPORTANCE_DEFAULT,
      ).apply {
        description = "Single evening reminder when checklist tasks are still open"
      }
    val checklistNudgesChannel =
      NotificationChannel(
        CHANNEL_CHECKLIST_NUDGES,
        "Daily Checklist Nudges",
        NotificationManager.IMPORTANCE_DEFAULT,
      ).apply {
        description = "Optional daytime nudges for individual checklist tasks"
      }
    manager.createNotificationChannel(startChannel)
    manager.createNotificationChannel(completionChannel)
    manager.createNotificationChannel(activeTimerChannel)
    manager.createNotificationChannel(checklistReviewChannel)
    manager.createNotificationChannel(checklistNudgesChannel)
  }

  fun hasNotificationPermission(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      true
    }

  open fun showStartNotification(activity: ScheduledActivityEntity) {
    if (!hasNotificationPermission()) return
    ensureChannels()

    val contentIntent =
      createMainActivityIntent(
        destination = DeepLinkContract.DEST_PRE_CHECKIN,
        activityId = activity.id,
        requestCode = startNotificationId(activity.id),
      )

    val snoozeIntent =
      PendingIntent.getBroadcast(
        context,
        startNotificationId(activity.id) + 10_000,
        Intent(context, AlarmReceiver::class.java).apply {
          action = AlarmReceiver.ACTION_SNOOZE_30M
          putExtra(AlarmReceiver.EXTRA_ACTIVITY_ID, activity.id)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val tomorrowIntent =
      PendingIntent.getBroadcast(
        context,
        startNotificationId(activity.id) + 20_000,
        Intent(context, AlarmReceiver::class.java).apply {
          action = AlarmReceiver.ACTION_MOVE_TOMORROW
          putExtra(AlarmReceiver.EXTRA_ACTIVITY_ID, activity.id)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val notification =
      NotificationCompat.Builder(context, CHANNEL_START_REMINDERS)
        .setSmallIcon(R.drawable.ic_stat_actshift)
        .setContentTitle("Time for ${activity.durationMinutes}m: ${activity.title}")
        .setContentText("Tap to check in before you start.")
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setAutoCancel(true)
        .setContentIntent(contentIntent)
        .addAction(0, "Snooze 30m", snoozeIntent)
        .addAction(0, "Move to Tomorrow", tomorrowIntent)
        .build()

    notifyIfPermitted(startNotificationId(activity.id), notification)
  }

  open fun showActiveTimerNotification(
    activity: ScheduledActivityEntity,
    timerEndEpochMs: Long,
  ) {
    if (!hasNotificationPermission()) return
    ensureChannels()

    val notificationId = activeTimerNotificationId(activity.id)
    val contentIntent =
      createMainActivityIntent(
        destination = DeepLinkContract.DEST_ACTIVE_TIMER,
        activityId = activity.id,
        requestCode = notificationId,
      )

    val extendIntent =
      PendingIntent.getBroadcast(
        context,
        notificationId + 30_000,
        Intent(context, AlarmReceiver::class.java).apply {
          action = AlarmReceiver.ACTION_EXTEND_TIMER_5M
          putExtra(AlarmReceiver.EXTRA_ACTIVITY_ID, activity.id)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val doneIntent =
      createMainActivityIntent(
        destination = DeepLinkContract.DEST_POST_CHECKIN,
        activityId = activity.id,
        requestCode = notificationId + 40_000,
      )

    val notification =
      NotificationCompat.Builder(context, CHANNEL_ACTIVE_TIMER)
        .setSmallIcon(R.drawable.ic_stat_actshift)
        .setContentTitle("In progress: ${activity.title}")
        .setContentText("Tap to open timer")
        .setUsesChronometer(true)
        .setChronometerCountDown(true)
        .setWhen(timerEndEpochMs)
        .setShowWhen(true)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setContentIntent(contentIntent)
        .addAction(0, "+5m", extendIntent)
        .addAction(0, "I'm Done", doneIntent)
        .build()

    notifyIfPermitted(notificationId, notification)
  }

  fun showPausedTimerNotification(
    activity: ScheduledActivityEntity,
    remainingSeconds: Long,
  ) {
    if (!hasNotificationPermission()) return
    ensureChannels()

    val notificationId = activeTimerNotificationId(activity.id)
    val contentIntent =
      createMainActivityIntent(
        destination = DeepLinkContract.DEST_ACTIVE_TIMER,
        activityId = activity.id,
        requestCode = notificationId,
      )

    val doneIntent =
      createMainActivityIntent(
        destination = DeepLinkContract.DEST_POST_CHECKIN,
        activityId = activity.id,
        requestCode = notificationId + 40_000,
      )

    val notification =
      NotificationCompat.Builder(context, CHANNEL_ACTIVE_TIMER)
        .setSmallIcon(R.drawable.ic_stat_actshift)
        .setContentTitle("Paused: ${activity.title}")
        .setContentText("${TimeFormatters.formatCountdown(remainingSeconds)} left · tap to resume")
        .setUsesChronometer(false)
        .setShowWhen(false)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setContentIntent(contentIntent)
        .addAction(0, "I'm Done", doneIntent)
        .build()

    notifyIfPermitted(notificationId, notification)
  }

  open fun showCompletionNotification(activity: ScheduledActivityEntity) {
    if (!hasNotificationPermission()) return
    ensureChannels()

    val notification =
      NotificationCompat.Builder(context, CHANNEL_COMPLETION_REMINDERS)
        .setSmallIcon(R.drawable.ic_stat_actshift)
        .setContentTitle("Wrapped up ${activity.title}?")
        .setContentText("Log how you feel now.")
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setAutoCancel(true)
        .setContentIntent(
          createMainActivityIntent(
            destination = DeepLinkContract.DEST_POST_CHECKIN,
            activityId = activity.id,
            requestCode = completionNotificationId(activity.id),
          ),
        )
        .build()

    notifyIfPermitted(completionNotificationId(activity.id), notification)
  }

  open fun showChecklistReviewNotification(openCount: Int) {
    if (openCount <= 0 || !hasNotificationPermission()) return
    ensureChannels()

    val taskWord = if (openCount == 1) "task" else "tasks"
    val notification =
      NotificationCompat.Builder(context, CHANNEL_CHECKLIST_REVIEW)
        .setSmallIcon(R.drawable.ic_stat_actshift)
        .setContentTitle("$openCount checklist $taskWord left to review today.")
        .setContentText("Tap to mark Done, Defer, or Skip.")
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setAutoCancel(true)
        .setContentIntent(
          createMainActivityIntent(
            destination = DeepLinkContract.DEST_CHECKLIST,
            activityId = -1L,
            requestCode = CHECKLIST_REVIEW_NOTIFICATION_ID,
          ),
        )
        .build()

    notifyIfPermitted(CHECKLIST_REVIEW_NOTIFICATION_ID, notification)
  }

  open fun cancelChecklistReviewNotification() {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    manager.cancel(CHECKLIST_REVIEW_NOTIFICATION_ID)
  }

  open fun showChecklistNudgeNotification(item: ChecklistItem) {
    if (!hasNotificationPermission()) return
    ensureChannels()

    val notificationId = checklistNudgeNotificationId(item.id)
    val contentIntent =
      createMainActivityIntent(
        destination = DeepLinkContract.DEST_CHECKLIST,
        activityId = -1L,
        requestCode = notificationId,
      )

    val doneIntent =
      PendingIntent.getBroadcast(
        context,
        CHECKLIST_DONE_ACTION_BASE + item.id.toInt(),
        Intent(context, AlarmReceiver::class.java).apply {
          action = AlarmReceiver.ACTION_CHECKLIST_DONE
          putExtra(AlarmReceiver.EXTRA_CHECKLIST_ITEM_ID, item.id)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val deferIntent =
      PendingIntent.getBroadcast(
        context,
        CHECKLIST_DEFER_ACTION_BASE + item.id.toInt(),
        Intent(context, AlarmReceiver::class.java).apply {
          action = AlarmReceiver.ACTION_CHECKLIST_DEFER
          putExtra(AlarmReceiver.EXTRA_CHECKLIST_ITEM_ID, item.id)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val bodyText = item.note?.takeIf { it.isNotBlank() } ?: "Gentle nudge — open when you're ready."
    val builder =
      NotificationCompat.Builder(context, CHANNEL_CHECKLIST_NUDGES)
        .setSmallIcon(R.drawable.ic_stat_actshift)
        .setContentTitle(item.title)
        .setContentText(bodyText)
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setAutoCancel(true)
        .setContentIntent(contentIntent)
        .addAction(0, "Done", doneIntent)
    if (item.canDefer) {
      builder.addAction(0, "Defer", deferIntent)
    }

    notifyIfPermitted(notificationId, builder.build())
  }

  open fun cancelChecklistNudgeNotification(itemId: Long) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    manager.cancel(checklistNudgeNotificationId(itemId))
  }

  private fun notifyIfPermitted(notificationId: Int, notification: Notification) {
    if (
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
          PackageManager.PERMISSION_GRANTED
    ) {
      return
    }
    try {
      NotificationManagerCompat.from(context).notify(notificationId, notification)
    } catch (_: SecurityException) {
      // Notification permission was revoked between check and notify.
    }
  }

  open fun cancelActiveTimerNotification(activityId: Long) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    manager.cancel(activeTimerNotificationId(activityId))
  }

  open fun cancelNotificationsForActivity(activityId: Long) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    manager.cancel(startNotificationId(activityId))
    manager.cancel(completionNotificationId(activityId))
    manager.cancel(activeTimerNotificationId(activityId))
  }

  private fun createMainActivityIntent(
    destination: String,
    activityId: Long,
    requestCode: Int,
  ): PendingIntent {
    val intent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(DeepLinkContract.EXTRA_DESTINATION, destination)
        putExtra(DeepLinkContract.EXTRA_ACTIVITY_ID, activityId)
      }
    return PendingIntent.getActivity(
      context,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun startNotificationId(activityId: Long): Int =
    (activityId * 3L).toInt() + 1000

  private fun completionNotificationId(activityId: Long): Int =
    (activityId * 3L).toInt() + 1001

  private fun activeTimerNotificationId(activityId: Long): Int =
    (activityId * 3L).toInt() + 1002

  private fun checklistNudgeNotificationId(itemId: Long): Int =
    CHECKLIST_NUDGE_NOTIFICATION_BASE + itemId.toInt()

  companion object {
    const val CHANNEL_START_REMINDERS = "actshift_start_reminders"
    const val CHANNEL_COMPLETION_REMINDERS = "actshift_completion_reminders"
    const val CHANNEL_ACTIVE_TIMER = "actshift_active_timer"
    const val CHANNEL_CHECKLIST_REVIEW = "actshift_checklist_review"
    const val CHANNEL_CHECKLIST_NUDGES = "actshift_checklist_nudges"
    const val CHECKLIST_REVIEW_NOTIFICATION_ID = 900_001
    private const val CHECKLIST_NUDGE_NOTIFICATION_BASE = 910_000
    private const val CHECKLIST_DONE_ACTION_BASE = 920_000
    private const val CHECKLIST_DEFER_ACTION_BASE = 930_000
  }
}
