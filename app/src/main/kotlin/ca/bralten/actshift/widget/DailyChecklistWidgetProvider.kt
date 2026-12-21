package ca.bralten.actshift.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import ca.bralten.actshift.ActShiftApplication
import ca.bralten.actshift.MainActivity
import ca.bralten.actshift.R
import ca.bralten.actshift.domain.ChecklistScheduler
import ca.bralten.actshift.notifications.AlarmReceiver
import ca.bralten.actshift.notifications.DeepLinkContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DailyChecklistWidgetProvider : AppWidgetProvider() {

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    val app = context.applicationContext as? ActShiftApplication ?: return
    val pendingResult = goAsync()

    CoroutineScope(Dispatchers.IO).launch {
      try {
        val prefs = app.container.preferencesRepository.getCurrent()
        val enabled = prefs.dailyChecklistEnabled
        val openCount: Int
        val activeCount: Int

        if (enabled) {
          val today = ChecklistScheduler.logicalDateFor(System.currentTimeMillis(), prefs.checklistRolloverHour)
          val activeItems =
            app.container.database
              .checklistItemDao()
              .getAllActive()
              .map { it.toDomain() }
          activeCount = activeItems.size
          openCount = activeItems.count { ChecklistScheduler.isOpenAndVisible(it, today) }
        } else {
          activeCount = 0
          openCount = 0
        }

        for (widgetId in appWidgetIds) {
          val views = buildRemoteViews(context, widgetId, enabled, activeCount, openCount)
          appWidgetManager.updateAppWidget(widgetId, views)
        }
        @Suppress("DEPRECATION")
        appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.checklist_widget_list)
      } finally {
        pendingResult.finish()
      }
    }
  }

  private fun buildRemoteViews(
    context: Context,
    widgetId: Int,
    enabled: Boolean,
    activeCount: Int,
    openCount: Int,
  ): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_daily_checklist)

    // Header tap opens the Checklist tab (or Settings/Today if disabled)
    val headerIntent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(DeepLinkContract.EXTRA_DESTINATION, DeepLinkContract.DEST_CHECKLIST)
      }
    val headerPendingIntent =
      PendingIntent.getActivity(
        context,
        HEADER_REQUEST_CODE_BASE + widgetId,
        headerIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    views.setOnClickPendingIntent(R.id.checklist_widget_header, headerPendingIntent)

    if (!enabled) {
      views.setTextViewText(R.id.checklist_widget_count, "Off")
      views.setViewVisibility(R.id.checklist_widget_list, View.GONE)
      views.setViewVisibility(R.id.checklist_widget_empty, View.VISIBLE)
      views.setTextViewText(R.id.checklist_widget_empty, "Daily Checklist is off.\nEnable it in Settings.")
      views.setOnClickPendingIntent(R.id.checklist_widget_empty, headerPendingIntent)
      return views
    }

    views.setTextViewText(R.id.checklist_widget_count, openCount.toString())

    val serviceIntent =
      Intent(context, DailyChecklistWidgetService::class.java).apply {
        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
      }
    @Suppress("DEPRECATION")
    views.setRemoteAdapter(R.id.checklist_widget_list, serviceIntent)
    views.setEmptyView(R.id.checklist_widget_list, R.id.checklist_widget_empty)

    val emptyText =
      if (activeCount == 0) {
        "No tasks yet.\nOpen Checklist to add some."
      } else {
        "All clear for today"
      }
    views.setTextViewText(R.id.checklist_widget_empty, emptyText)
    views.setOnClickPendingIntent(R.id.checklist_widget_empty, headerPendingIntent)

    // Template broadcast pending intent for checking off any row directly in the widget
    val doneTemplateIntent =
      Intent(context, AlarmReceiver::class.java).apply {
        action = AlarmReceiver.ACTION_CHECKLIST_DONE
      }
    val doneTemplatePendingIntent =
      PendingIntent.getBroadcast(
        context,
        DONE_TEMPLATE_REQUEST_CODE_BASE + widgetId,
        doneTemplateIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
      )
    views.setPendingIntentTemplate(R.id.checklist_widget_list, doneTemplatePendingIntent)

    return views
  }

  companion object {
    private const val HEADER_REQUEST_CODE_BASE = 950_000
    private const val DONE_TEMPLATE_REQUEST_CODE_BASE = 960_000

    fun requestUpdate(context: Context) {
      val appContext = context.applicationContext
      val manager = AppWidgetManager.getInstance(appContext)
      val component = ComponentName(appContext, DailyChecklistWidgetProvider::class.java)
      val ids = manager.getAppWidgetIds(component)
      if (ids.isEmpty()) return

      val intent =
        Intent(appContext, DailyChecklistWidgetProvider::class.java).apply {
          action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
          putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        }
      appContext.sendBroadcast(intent)
    }

    fun isPinWidgetSupported(context: Context): Boolean =
      AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

    fun requestPinWidget(context: Context): Boolean {
      val manager = AppWidgetManager.getInstance(context)
      if (!manager.isRequestPinAppWidgetSupported) return false
      val component = ComponentName(context, DailyChecklistWidgetProvider::class.java)
      return manager.requestPinAppWidget(component, null, null)
    }
  }
}
