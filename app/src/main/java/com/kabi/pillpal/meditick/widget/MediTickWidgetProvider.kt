package com.kabi.pillpal.meditick.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.widget.RemoteViews
import com.kabi.pillpal.meditick.MainActivity
import com.kabi.pillpal.meditick.R
import com.kabi.pillpal.meditick.data.AppRepository
import com.kabi.pillpal.meditick.data.SettingsStore
import com.kabi.pillpal.meditick.formatPercent
import com.kabi.pillpal.meditick.model.DoseEngine
import com.kabi.pillpal.meditick.model.DoseState
import java.util.Date

class MediTickWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { manager.updateAppWidget(it, buildViews(context)) }
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, MediTickWidgetProvider::class.java)
            manager.getAppWidgetIds(component).forEach { manager.updateAppWidget(it, buildViews(context)) }
        }

        private fun buildViews(context: Context): RemoteViews {
            val repository = AppRepository.get(context)
            val doses = repository.doses(System.currentTimeMillis())
            val stats = DoseEngine.stats(doses)
            // `taken ÷ scheduled`, matching the app's ring and the caption two
            // lines down. `completionRatio` counts a skip as progress, which is
            // exactly what the adherence rule says must not raise the figure.
            // Not `Stats.ratio` — that answers 1.0 for an empty denominator,
            // which would show a full ring on a day with nothing scheduled.
            val percent = if (stats.scheduled == 0) 0 else (stats.taken * 100) / stats.scheduled
            val next = doses.firstOrNull { it.state == DoseState.DUE || it.state == DoseState.UPCOMING }
            val views = RemoteViews(context.packageName, R.layout.widget_meditick)
            views.setTextViewText(R.id.widget_progress_value, formatPercent(percent))
            views.setProgressBar(R.id.widget_progress, 100, percent, false)
            views.setTextViewText(R.id.widget_summary, context.getString(R.string.widget_doses_ticked, stats.taken, stats.scheduled))
            // This widget is offered on the keyguard, which is exactly what
            // "Keep drug names off the Lock Screen" is about — so it stands in
            // the same generic label the notifications use.
            val nextName = next?.let {
                if (SettingsStore.get(context).hideMedicationNames) context.getString(R.string.notif_hidden_medication)
                else it.medication.name
            }
            views.setTextViewText(R.id.widget_next_name, nextName
                ?: context.getString(if (doses.isEmpty()) R.string.widget_no_doses_today else R.string.widget_all_done_today))
            // Respects the device's 12h/24h setting and the active locale, unlike a fixed "h:mm a".
            views.setTextViewText(R.id.widget_next_time, next?.let { DateFormat.getTimeFormat(context).format(Date(it.time)) }
                ?: context.getString(R.string.widget_all_caught_up))
            val open = PendingIntent.getActivity(context, 100, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_root, open)
            return views
        }
    }
}
