package jp.ac.edogawa.buswidget

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import jp.ac.edogawa.buswidget.data.ScheduleSyncWorker
import jp.ac.edogawa.buswidget.widget.BusWidgetProvider
import jp.ac.edogawa.buswidget.widget.ScreenUnlockReceiver
import java.util.concurrent.TimeUnit

class BusApplication : Application() {

    private var tickReceiver: ScreenUnlockReceiver? = null

    override fun onCreate() {
        super.onCreate()
        scheduleWeeklySync()
        registerMinuteAndScreenReceiver()
        BusWidgetProvider.updateAllWidgets(this)
    }

    private fun registerMinuteAndScreenReceiver() {
        if (tickReceiver != null) return
        val receiver = ScreenUnlockReceiver()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        tickReceiver = receiver
    }

    private fun scheduleWeeklySync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val weeklyRequest = PeriodicWorkRequestBuilder<ScheduleSyncWorker>(
            7, TimeUnit.DAYS
        )
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "edogawa_bus_weekly_sync",
            ExistingPeriodicWorkPolicy.KEEP,
            weeklyRequest
        )
    }
}
