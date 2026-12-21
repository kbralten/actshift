package ca.bralten.actshift.widget

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import ca.bralten.actshift.ActShiftApplication
import ca.bralten.actshift.R
import ca.bralten.actshift.domain.ChecklistScheduler
import ca.bralten.actshift.domain.model.ChecklistItem
import ca.bralten.actshift.notifications.AlarmReceiver
import kotlinx.coroutines.runBlocking

class DailyChecklistWidgetService : RemoteViewsService() {
  override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
    DailyChecklistRemoteViewsFactory(applicationContext)
}

private class DailyChecklistRemoteViewsFactory(
  private val context: Context,
) : RemoteViewsService.RemoteViewsFactory {

  private var items: List<ChecklistItem> = emptyList()

  override fun onCreate() = Unit

  override fun onDataSetChanged() {
    val app = context.applicationContext as? ActShiftApplication ?: run {
      items = emptyList()
      return
    }
    items =
      runBlocking {
        val prefs = app.container.preferencesRepository.getCurrent()
        if (!prefs.dailyChecklistEnabled) {
          emptyList()
        } else {
          val today = ChecklistScheduler.logicalDateFor(System.currentTimeMillis(), prefs.checklistRolloverHour)
          app.container.database
            .checklistItemDao()
            .getAllActive()
            .map { it.toDomain() }
            .filter { ChecklistScheduler.isOpenAndVisible(it, today) }
        }
      }
  }

  override fun onDestroy() {
    items = emptyList()
  }

  override fun getCount(): Int = items.size

  override fun getViewAt(position: Int): RemoteViews? {
    val item = items.getOrNull(position) ?: return null
    val views = RemoteViews(context.packageName, R.layout.widget_checklist_item)
    views.setTextViewText(R.id.checklist_item_title, item.title)

    val note = item.note?.trim()?.takeIf { it.isNotEmpty() }
    if (note != null) {
      views.setTextViewText(R.id.checklist_item_subtitle, note)
      views.setViewVisibility(R.id.checklist_item_subtitle, View.VISIBLE)
    } else {
      views.setViewVisibility(R.id.checklist_item_subtitle, View.GONE)
    }

    val fillInIntent =
      Intent().apply {
        putExtra(AlarmReceiver.EXTRA_CHECKLIST_ITEM_ID, item.id)
      }
    views.setOnClickFillInIntent(R.id.checklist_item_row, fillInIntent)
    views.setOnClickFillInIntent(R.id.checklist_item_check, fillInIntent)

    return views
  }

  override fun getLoadingView(): RemoteViews? = null

  override fun getViewTypeCount(): Int = 1

  override fun getItemId(position: Int): Long = items.getOrNull(position)?.id ?: position.toLong()

  override fun hasStableIds(): Boolean = true
}
