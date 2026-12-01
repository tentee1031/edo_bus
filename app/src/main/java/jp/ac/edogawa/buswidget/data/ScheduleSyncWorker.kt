package jp.ac.edogawa.buswidget.data

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import jp.ac.edogawa.buswidget.widget.BusWidgetProvider

class ScheduleSyncWorker(
    private val appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        val repo = BusRepository(appContext)
        val syncResult = repo.syncFromOfficialSite()
        BusWidgetProvider.updateAllWidgets(appContext)
        return if (syncResult.isSuccess) Result.success() else Result.retry()
    }
}
