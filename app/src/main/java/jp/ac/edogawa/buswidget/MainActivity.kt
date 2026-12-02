package jp.ac.edogawa.buswidget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.app.AlarmManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import jp.ac.edogawa.buswidget.data.BusRepository
import jp.ac.edogawa.buswidget.data.Direction
import jp.ac.edogawa.buswidget.data.PresetTimetables
import jp.ac.edogawa.buswidget.widget.BusWidgetProvider
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var repo: BusRepository
    private var currentDirection: Direction = Direction.FROM_STATION
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tickRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repo = BusRepository(this)
        currentDirection = repo.getSelectedDirection()

        findViewById<TextView>(R.id.btn_tab_station).setOnClickListener {
            currentDirection = Direction.FROM_STATION
            repo.setSelectedDirection(currentDirection)
            BusWidgetProvider.updateAllWidgets(this)
            renderScreen()
        }

        findViewById<TextView>(R.id.btn_tab_campus).setOnClickListener {
            currentDirection = Direction.FROM_CAMPUS
            repo.setSelectedDirection(currentDirection)
            BusWidgetProvider.updateAllWidgets(this)
            renderScreen()
        }

        findViewById<Button>(R.id.btn_sync_now).setOnClickListener {
            syncOfficialData(manual = true)
        }

        findViewById<Button>(R.id.btn_open_official).setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(PresetTimetables.OFFICIAL_URL))
            startActivity(intent)
        }

        findViewById<Button>(R.id.btn_add_widget).setOnClickListener {
            requestPinWidget()
        }

        findViewById<Button>(R.id.btn_alarm_perm).setOnClickListener {
            openExactAlarmSettings()
        }

        // Auto-sync if today's date isn't cached yet
        if (repo.shouldTriggerAutoSync(LocalDate.now())) {
            syncOfficialData(manual = false)
        }
    }

    override fun onResume() {
        super.onResume()
        currentDirection = repo.getSelectedDirection()
        renderScreen()
        BusWidgetProvider.updateAllWidgets(this)
        startMinuteRefresh()
    }

    override fun onPause() {
        super.onPause()
        tickRunnable?.let { mainHandler.removeCallbacks(it) }
    }

    private fun startMinuteRefresh() {
        tickRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = object : Runnable {
            override fun run() {
                renderScreen()
                mainHandler.postDelayed(this, 30_000L)
            }
        }
        tickRunnable = runnable
        mainHandler.postDelayed(runnable, 30_000L)
    }

    private fun syncOfficialData(manual: Boolean) {
        val syncBtn = findViewById<Button>(R.id.btn_sync_now)
        syncBtn.isEnabled = false
        syncBtn.text = "同期中..."

        executor.execute {
            val result = repo.syncFromOfficialSite()
            mainHandler.post {
                syncBtn.isEnabled = true
                syncBtn.text = "公式同期"
                if (result.isSuccess) {
                    if (manual) {
                        Toast.makeText(this, result.getOrNull() ?: "更新しました", Toast.LENGTH_SHORT).show()
                    }
                    BusWidgetProvider.updateAllWidgets(this)
                    renderScreen()
                } else if (manual) {
                    Toast.makeText(this, "取得に失敗しました（ネット接続を確認してください）", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (alarmManager.canScheduleExactAlarms()) {
                Toast.makeText(this, "正確な時刻更新はすでに許可されています", Toast.LENGTH_SHORT).show()
            } else {
                try {
                    val intent = Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(this, "この端末では画面点灯時・毎分クロックで自動更新されます", Toast.LENGTH_LONG).show()
                }
            }
        } else {
            Toast.makeText(this, "このAndroidバージョンでは追加許可は不要です", Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestPinWidget() {
        val appWidgetManager = AppWidgetManager.getInstance(this)
        val myProvider = ComponentName(this, BusWidgetProvider::class.java)
        if (appWidgetManager.isRequestPinAppWidgetSupported) {
            appWidgetManager.requestPinAppWidget(myProvider, null, null)
        } else {
            Toast.makeText(
                this,
                "ホーム画面の空きスペースを長押し →「ウィジェット」から追加できます",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun renderScreen() {
        val today = LocalDate.now()
        val now = LocalTime.now()
        val pattern = repo.getPatternForDate(today)
        val nextResult = PresetTimetables.calculateNextBuses(pattern, currentDirection, now)

        val dateFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日 (E)", Locale.JAPANESE)
        findViewById<TextView>(R.id.tv_today_date).text = today.format(dateFormatter)
        findViewById<TextView>(R.id.tv_today_pattern).text = pattern.name
        findViewById<TextView>(R.id.tv_sync_status).text = "データ状態: ${repo.getLastSyncTimeText()}（週1回自動更新）"

        val noteView = findViewById<TextView>(R.id.tv_pattern_note)
        if (!pattern.note.isNullOrEmpty()) {
            noteView.visibility = View.VISIBLE
            noteView.text = pattern.note
        } else {
            noteView.visibility = View.GONE
        }

        // Tabs styling
        val isStation = currentDirection == Direction.FROM_STATION
        val tabStation = findViewById<TextView>(R.id.btn_tab_station)
        val tabCampus = findViewById<TextView>(R.id.btn_tab_campus)

        tabStation.setBackgroundResource(if (isStation) R.drawable.bg_tab_active else R.drawable.bg_tab_inactive)
        tabStation.setTextColor(ContextCompat.getColor(this, if (isStation) R.color.royal_blue else R.color.text_muted))

        tabCampus.setBackgroundResource(if (!isStation) R.drawable.bg_tab_active else R.drawable.bg_tab_inactive)
        tabCampus.setTextColor(ContextCompat.getColor(this, if (!isStation) R.color.royal_blue else R.color.text_muted))

        // Summary Next 2 Buses Card
        val nextTimeView = findViewById<TextView>(R.id.tv_app_next_time)
        val nextDiffView = findViewById<TextView>(R.id.tv_app_next_diff)
        val secTimeView = findViewById<TextView>(R.id.tv_app_second_time)
        val secDiffView = findViewById<TextView>(R.id.tv_app_second_diff)

        if (pattern.isSuspended) {
            nextTimeView.text = "運休"
            nextDiffView.text = "本日は運行なし"
            secTimeView.text = "--:--"
            secDiffView.text = "-"
        } else if (nextResult.nextBus == null) {
            nextTimeView.text = "終了"
            nextDiffView.text = "始発 ${nextResult.firstBusOfDay?.formattedTime ?: "--:--"}"
            secTimeView.text = "--:--"
            secDiffView.text = "-"
        } else {
            val n = nextResult.nextBus
            val nDiff = nextResult.nextDiffMinutes ?: 0
            nextTimeView.text = n.formattedTime + if (n.staffOnly) " (関係者)" else ""
            nextDiffView.text = if (nDiff == 0) "まもなく発車" else "あと ${nDiff} 分"

            val s = nextResult.secondBus
            if (s != null) {
                val sDiff = nextResult.secondDiffMinutes ?: 0
                secTimeView.text = s.formattedTime + if (s.staffOnly) " (関係者)" else ""
                secDiffView.text = "あと ${sDiff} 分"
            } else {
                secTimeView.text = "--:--"
                secDiffView.text = "最終便です"
            }
        }

        // Render Full Hourly Timetable
        val container = findViewById<LinearLayout>(R.id.timetable_container)
        container.removeAllViews()

        if (pattern.isSuspended || pattern.id.startsWith("SPECIAL_UNKNOWN:")) {
            val emptyTv = TextView(this).apply {
                text = if (pattern.isSuspended) {
                    "本日はスクールバス運休日です。"
                } else {
                    "この特別ダイヤは公式ページのPDFをご確認ください。"
                }
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding(dp(12), dp(24), dp(12), dp(24))
                gravity = Gravity.CENTER
            }
            container.addView(emptyTv)
            return
        }

        val hourlyMap = pattern.getHourlyMap(currentDirection)
        val nowMinutes = now.hour * 60 + now.minute
        val nextTotal = nextResult.nextBus?.totalMinutes
        val secondTotal = nextResult.secondBus?.totalMinutes

        for (hour in 8..20) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(R.drawable.bg_timetable_row)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = dp(4)
                layoutParams = lp
                gravity = Gravity.CENTER_VERTICAL
            }

            val hourTv = TextView(this).apply {
                text = "${hour}時"
                width = dp(46)
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.navy_dark))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTypeface(null, Typeface.BOLD)
            }
            rowLayout.addView(hourTv)

            val minutesContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val departures = hourlyMap[hour].orEmpty()
            if (departures.isEmpty()) {
                val noneTv = TextView(this).apply {
                    text = "運行なし"
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_light_gray))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                }
                minutesContainer.addView(noneTv)
            } else {
                // Chunk into rows of max 6 chips so nothing wraps off-screen
                val chunks = departures.chunked(6)
                for ((chunkIdx, chunk) in chunks.withIndex()) {
                    val lineLayout = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        if (chunkIdx > 0) {
                            val lp = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            )
                            lp.topMargin = dp(6)
                            layoutParams = lp
                        }
                    }

                    for (dep in chunk) {
                        val isNext = dep.totalMinutes == nextTotal
                        val isSecond = dep.totalMinutes == secondTotal
                        val isPast = dep.totalMinutes < nowMinutes

                        val chip = TextView(this).apply {
                            text = String.format("%02d", dep.minute) + if (dep.staffOnly) "*" else ""
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                            setPadding(dp(8), dp(4), dp(8), dp(4))
                            val lp = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            )
                            lp.marginEnd = dp(6)
                            layoutParams = lp

                            when {
                                isNext -> {
                                    setBackgroundResource(R.drawable.bg_chip_next)
                                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.white))
                                    setTypeface(null, Typeface.BOLD)
                                }
                                isSecond -> {
                                    setBackgroundResource(R.drawable.bg_chip_second)
                                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.royal_blue))
                                    setTypeface(null, Typeface.BOLD)
                                }
                                isPast -> {
                                    setBackgroundResource(R.drawable.bg_chip_past)
                                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_light_gray))
                                }
                                else -> {
                                    setBackgroundResource(R.drawable.bg_chip_normal)
                                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.navy_dark))
                                }
                            }
                        }
                        lineLayout.addView(chip)
                    }
                    minutesContainer.addView(lineLayout)
                }
            }

            rowLayout.addView(minutesContainer)
            container.addView(rowLayout)
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
