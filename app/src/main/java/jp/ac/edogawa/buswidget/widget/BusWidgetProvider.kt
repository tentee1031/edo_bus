package jp.ac.edogawa.buswidget.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import jp.ac.edogawa.buswidget.MainActivity
import jp.ac.edogawa.buswidget.R
import jp.ac.edogawa.buswidget.data.BusRepository
import jp.ac.edogawa.buswidget.data.Direction
import jp.ac.edogawa.buswidget.data.PresetTimetables
import jp.ac.edogawa.buswidget.data.ScheduleSyncWorker
import java.time.LocalDate
import java.time.LocalTime
import java.util.Calendar

class BusWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_TOGGLE_DIRECTION = "jp.ac.edogawa.buswidget.ACTION_TOGGLE_DIRECTION"
        const val ACTION_TICK_UPDATE = "jp.ac.edogawa.buswidget.ACTION_TICK_UPDATE"
        const val EXTRA_DIRECTION = "extra_direction"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, BusWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                for (id in ids) {
                    updateSingleWidget(context, manager, id)
                }
                scheduleNextMinuteTick(context)
            }
        }

        fun updateSingleWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val repo = BusRepository(context)
            val today = LocalDate.now()
            val now = LocalTime.now()

            if (repo.shouldTriggerAutoSync(today)) {
                val request = OneTimeWorkRequestBuilder<ScheduleSyncWorker>().build()
                WorkManager.getInstance(context).enqueue(request)
            }

            val pattern = repo.getPatternForDate(today)
            val direction = repo.getSelectedDirection()
            val result = PresetTimetables.calculateNextBuses(pattern, direction, now)

            val views = RemoteViews(context.packageName, R.layout.widget_bus)

            // Header: Pattern badge & Open App button
            views.setTextViewText(R.id.tv_widget_pattern, pattern.name)
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPending = PendingIntent.getActivity(
                context,
                100,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.btn_open_timetable, openAppPending)
            views.setOnClickPendingIntent(R.id.header_bar, openAppPending)

            // Direction tabs (50/50 split)
            val isStation = direction == Direction.FROM_STATION
            views.setInt(
                R.id.tab_station,
                "setBackgroundResource",
                if (isStation) R.drawable.bg_tab_active else R.drawable.bg_tab_inactive
            )
            views.setTextColor(
                R.id.tab_station,
                context.getColor(if (isStation) R.color.royal_blue else R.color.text_muted)
            )

            views.setInt(
                R.id.tab_campus,
                "setBackgroundResource",
                if (!isStation) R.drawable.bg_tab_active else R.drawable.bg_tab_inactive
            )
            views.setTextColor(
                R.id.tab_campus,
                context.getColor(if (!isStation) R.color.royal_blue else R.color.text_muted)
            )

            views.setOnClickPendingIntent(
                R.id.tab_station,
                createDirectionPendingIntent(context, Direction.FROM_STATION, 201)
            )
            views.setOnClickPendingIntent(
                R.id.tab_campus,
                createDirectionPendingIntent(context, Direction.FROM_CAMPUS, 202)
            )

            // Body content based on pattern state
            if (pattern.isSuspended) {
                views.setViewVisibility(R.id.layout_buses, View.GONE)
                views.setViewVisibility(R.id.layout_status_message, View.VISIBLE)
                views.setTextViewText(R.id.tv_status_title, "本日は運休です")
                views.setTextViewText(R.id.tv_status_sub, "運行予定表をご確認ください")
                views.setOnClickPendingIntent(R.id.layout_status_message, openAppPending)
            } else if (pattern.id.startsWith("SPECIAL_UNKNOWN:")) {
                views.setViewVisibility(R.id.layout_buses, View.GONE)
                views.setViewVisibility(R.id.layout_status_message, View.VISIBLE)
                views.setTextViewText(R.id.tv_status_title, "${pattern.name} 運行日")
                views.setTextViewText(R.id.tv_status_sub, "タップして公式時刻表PDFを確認")
                val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(pattern.pdfUrl ?: PresetTimetables.OFFICIAL_URL))
                val webPending = PendingIntent.getActivity(
                    context,
                    105,
                    webIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.layout_status_message, webPending)
            } else if (result.nextBus == null) {
                views.setViewVisibility(R.id.layout_buses, View.GONE)
                views.setViewVisibility(R.id.layout_status_message, View.VISIBLE)
                views.setTextViewText(R.id.tv_status_title, "本日の運行は終了しました")
                val firstStr = result.firstBusOfDay?.formattedTime ?: "--:--"
                views.setTextViewText(R.id.tv_status_sub, "始発は $firstStr です")
                views.setOnClickPendingIntent(R.id.layout_status_message, openAppPending)
            } else {
                views.setViewVisibility(R.id.layout_buses, View.VISIBLE)
                views.setViewVisibility(R.id.layout_status_message, View.GONE)

                // Next Bus
                val next = result.nextBus
                val nextDiff = result.nextDiffMinutes ?: 0
                views.setTextViewText(R.id.tv_next_time, next.formattedTime)
                views.setTextViewText(
                    R.id.tv_next_countdown,
                    if (nextDiff == 0) "まもなく発車" else "あと ${nextDiff} 分"
                )
                views.setViewVisibility(
                    R.id.tv_next_staff_badge,
                    if (next.staffOnly) View.VISIBLE else View.GONE
                )

                // Second Bus
                val second = result.secondBus
                if (second != null) {
                    val secDiff = result.secondDiffMinutes ?: 0
                    views.setTextViewText(R.id.tv_second_time, second.formattedTime)
                    views.setTextViewText(R.id.tv_second_countdown, "あと ${secDiff} 分")
                    views.setViewVisibility(
                        R.id.tv_second_staff_badge,
                        if (second.staffOnly) View.VISIBLE else View.GONE
                    )
                } else {
                    views.setTextViewText(R.id.tv_second_time, "--:--")
                    views.setTextViewText(R.id.tv_second_countdown, "最終便です")
                    views.setViewVisibility(R.id.tv_second_staff_badge, View.GONE)
                }
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun createDirectionPendingIntent(
            context: Context,
            direction: Direction,
            requestCode: Int
        ): PendingIntent {
            val intent = Intent(context, BusWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_DIRECTION
                putExtra(EXTRA_DIRECTION, direction.key)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun scheduleNextMinuteTick(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, BusWidgetProvider::class.java).apply {
                action = ACTION_TICK_UPDATE
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                300,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val calendar = Calendar.getInstance().apply {
                add(Calendar.MINUTE, 1)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 250)
            }

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, pendingIntent)
                } else {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, pendingIntent)
                }
            } catch (_: SecurityException) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, pendingIntent)
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, id)
        }
        scheduleNextMinuteTick(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetUpdateService.stop(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TOGGLE_DIRECTION -> {
                val dirKey = intent.getStringExtra(EXTRA_DIRECTION)
                val repo = BusRepository(context)
                repo.setSelectedDirection(Direction.fromKey(dirKey))
                updateAllWidgets(context)
            }
            ACTION_TICK_UPDATE,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                updateAllWidgets(context)
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                updateAllWidgets(context)
                if (BusRepository(context).isRealtimeServiceEnabled()) {
                    WidgetUpdateService.start(context)
                }
            }
        }
    }
}
