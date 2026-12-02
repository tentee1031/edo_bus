package jp.ac.edogawa.buswidget.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.regex.Pattern

class BusRepository(context: Context) {

    private val prefs = context.getSharedPreferences("edogawa_bus_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_CALENDAR_JSON = "calendar_json"
        private const val KEY_PATTERNS_JSON = "patterns_json"
        private const val KEY_PDF_LINKS_JSON = "pdf_links_json"
        private const val KEY_LAST_SYNC_TIME = "last_sync_time"
        private const val KEY_SELECTED_DIRECTION = "selected_direction"
        private const val KEY_LAST_SYNC_ATTEMPT_EPOCH = "last_sync_attempt_epoch"
        private const val KEY_REALTIME_SERVICE_ENABLED = "realtime_service_enabled"
    }

    fun isRealtimeServiceEnabled(): Boolean {
        return prefs.getBoolean(KEY_REALTIME_SERVICE_ENABLED, true)
    }

    fun setRealtimeServiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REALTIME_SERVICE_ENABLED, enabled).apply()
    }

    fun getSelectedDirection(): Direction {
        return Direction.fromKey(prefs.getString(KEY_SELECTED_DIRECTION, Direction.FROM_STATION.key))
    }

    fun setSelectedDirection(direction: Direction) {
        prefs.edit().putString(KEY_SELECTED_DIRECTION, direction.key).apply()
    }

    fun getLastSyncTimeText(): String {
        return prefs.getString(KEY_LAST_SYNC_TIME, "初期データ内蔵済み") ?: "初期データ内蔵済み"
    }

    fun hasCalendarEntryFor(date: LocalDate): Boolean {
        val dateKey = PresetTimetables.formatDateKey(date)
        val calendar = loadCalendarMap()
        return calendar.containsKey(dateKey)
    }

    fun shouldTriggerAutoSync(date: LocalDate): Boolean {
        if (hasCalendarEntryFor(date)) return false
        val lastAttempt = prefs.getLong(KEY_LAST_SYNC_ATTEMPT_EPOCH, 0L)
        val now = System.currentTimeMillis()
        // Prevent hammering if offline or website hasn't published next month yet (retry max once per 6 hours)
        return (now - lastAttempt) > 6 * 60 * 60 * 1000L
    }

    fun getPatternForDate(date: LocalDate): TimetablePattern {
        val dateKey = PresetTimetables.formatDateKey(date)
        val calendar = loadCalendarMap()
        val patternId = calendar[dateKey] ?: fallbackPatternIdByDayOfWeek(date)

        if (patternId.startsWith("SPECIAL_UNKNOWN:")) {
            val rawName = patternId.removePrefix("SPECIAL_UNKNOWN:")
            val pdfLinks = loadPdfLinksMap()
            return TimetablePattern(
                id = patternId,
                name = rawName,
                isSuspended = false,
                note = "公式ページの特別ダイヤPDFをご確認ください",
                pdfUrl = pdfLinks[rawName] ?: PresetTimetables.OFFICIAL_URL
            )
        }

        val customPatterns = loadCustomPatterns()
        return customPatterns[patternId]
            ?: PresetTimetables.DEFAULT_PATTERNS[patternId]
            ?: PresetTimetables.PATTERN_A
    }

    private fun fallbackPatternIdByDayOfWeek(date: LocalDate): String {
        return when (date.dayOfWeek) {
            DayOfWeek.SUNDAY -> "SUSPENDED"
            DayOfWeek.SATURDAY -> "B"
            else -> "A"
        }
    }

    private fun loadCalendarMap(): Map<String, String> {
        val merged = PresetTimetables.DEFAULT_CALENDAR.toMutableMap()
        val savedJson = prefs.getString(KEY_CALENDAR_JSON, null) ?: return merged
        try {
            val obj = JSONObject(savedJson)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                merged[k] = obj.getString(k)
            }
        } catch (_: Exception) {
        }
        return merged
    }

    private fun loadPdfLinksMap(): Map<String, String> {
        val savedJson = prefs.getString(KEY_PDF_LINKS_JSON, null) ?: return emptyMap()
        val map = mutableMapOf<String, String>()
        try {
            val obj = JSONObject(savedJson)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.getString(k)
            }
        } catch (_: Exception) {
        }
        return map
    }

    private fun loadCustomPatterns(): Map<String, TimetablePattern> {
        val savedJson = prefs.getString(KEY_PATTERNS_JSON, null) ?: return emptyMap()
        val result = mutableMapOf<String, TimetablePattern>()
        try {
            val root = JSONObject(savedJson)
            val keys = root.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val pObj = root.getJSONObject(id)
                val name = pObj.getString("name")
                val stationMap = parseHourlyJson(pObj.getJSONObject("fromStation"))
                val campusMap = parseHourlyJson(pObj.getJSONObject("fromCampus"))
                if (stationMap.isNotEmpty() || campusMap.isNotEmpty()) {
                    result[id] = TimetablePattern(
                        id = id,
                        name = name,
                        fromStation = stationMap,
                        fromCampus = campusMap
                    )
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun parseHourlyJson(obj: JSONObject): Map<Int, List<BusDeparture>> {
        val map = mutableMapOf<Int, List<BusDeparture>>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val hourStr = keys.next()
            val hour = hourStr.toIntOrNull() ?: continue
            val arr = obj.getJSONArray(hourStr)
            val list = mutableListOf<BusDeparture>()
            for (i in 0 until arr.length()) {
                list.add(BusDeparture(hour, arr.getInt(i), false))
            }
            map[hour] = list
        }
        return map
    }

    /**
     * Fetches https://www.edogawa-u.ac.jp/koutuu/ and parses:
     * 1. Monthly operating schedule tables (YYYY年M月 -> day -> A/B/C/Special/Suspended)
     * 2. Standard timetable tables (A/B/C) if updated on the page
     */
    fun syncFromOfficialSite(): Result<String> {
        prefs.edit().putLong(KEY_LAST_SYNC_ATTEMPT_EPOCH, System.currentTimeMillis()).apply()
        return try {
            val doc = Jsoup.connect(PresetTimetables.OFFICIAL_URL)
                .userAgent("Mozilla/5.0 (Android; EdogawaBusWidget)")
                .timeout(15000)
                .get()

            val parsedCalendar = mutableMapOf<String, String>()
            val parsedPdfLinks = mutableMapOf<String, String>()
            val yearMonthPattern = Pattern.compile("(20\\d{2})年(\\d{1,2})月")

            // Parse monthly schedule tables
            val tables = doc.select("table")
            for (table in tables) {
                val contextText = buildString {
                    var prev = table.previousElementSibling()
                    var steps = 0
                    while (prev != null && steps < 4) {
                        append(prev.text()).append(" ")
                        prev = prev.previousElementSibling()
                        steps++
                    }
                    append(table.select("caption, th").text())
                }

                val matcher = yearMonthPattern.matcher(contextText)
                if (matcher.find()) {
                    val year = matcher.group(1)?.toIntOrNull() ?: continue
                    val month = matcher.group(2)?.toIntOrNull() ?: continue

                    val rows = table.select("tr")
                    for (row in rows) {
                        val cells = row.select("td, th")
                        if (cells.size >= 3) {
                            val dayText = cells[0].text().trim().replace("日", "")
                            val day = dayText.toIntOrNull()
                            if (day != null && day in 1..31) {
                                val statusCell = cells[2]
                                val statusText = statusCell.text().trim()
                                if (statusText.isNotEmpty()) {
                                    val dateStr = String.format("%04d-%02d-%02d", year, month, day)
                                    val patternId = PresetTimetables.mapLabelToPatternId(statusText)
                                    parsedCalendar[dateStr] = patternId

                                    val link = statusCell.selectFirst("a[href]")
                                    if (link != null) {
                                        val absUrl = link.absUrl("href")
                                        if (absUrl.isNotEmpty()) {
                                            parsedPdfLinks[statusText] = absUrl
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Parse standard A/B/C timetables from page tables if present
            val parsedPatternsJson = JSONObject()
            for (table in tables) {
                val headerText = buildString {
                    var prev = table.previousElementSibling()
                    var steps = 0
                    while (prev != null && steps < 3) {
                        append(prev.text()).append(" ")
                        prev = prev.previousElementSibling()
                        steps++
                    }
                    append(table.select("caption, thead").text())
                }

                val targetId = when {
                    headerText.contains("Aダイヤ") && headerText.contains("流山おおたかの森") -> "A"
                    headerText.contains("Bダイヤ") && headerText.contains("流山おおたかの森") -> "B"
                    headerText.contains("Cダイヤ") && headerText.contains("流山おおたかの森") -> "C"
                    else -> null
                }

                if (targetId != null) {
                    val stationJson = JSONObject()
                    val campusJson = JSONObject()
                    for (row in table.select("tr")) {
                        val cells = row.select("td, th")
                        if (cells.size >= 3) {
                            val hour = cells[1].text().trim().toIntOrNull()
                            if (hour != null && hour in 6..23) {
                                val stMins = extractMinutes(cells[0].text())
                                val cpMins = extractMinutes(cells[2].text())
                                if (stMins.isNotEmpty()) stationJson.put(hour.toString(), JSONArray(stMins))
                                if (cpMins.isNotEmpty()) campusJson.put(hour.toString(), JSONArray(cpMins))
                            }
                        }
                    }
                    if (stationJson.length() > 0 || campusJson.length() > 0) {
                        val pObj = JSONObject()
                        pObj.put("name", "${targetId}ダイヤ")
                        pObj.put("fromStation", stationJson)
                        pObj.put("fromCampus", campusJson)
                        parsedPatternsJson.put(targetId, pObj)
                    }
                }
            }

            val editor = prefs.edit()
            if (parsedCalendar.isNotEmpty()) {
                val mergedCal = loadCalendarMap().toMutableMap()
                mergedCal.putAll(parsedCalendar)
                val calJson = JSONObject()
                mergedCal.forEach { (k, v) -> calJson.put(k, v) }
                editor.putString(KEY_CALENDAR_JSON, calJson.toString())
            }
            if (parsedPdfLinks.isNotEmpty()) {
                val pdfJson = JSONObject()
                parsedPdfLinks.forEach { (k, v) -> pdfJson.put(k, v) }
                editor.putString(KEY_PDF_LINKS_JSON, pdfJson.toString())
            }
            if (parsedPatternsJson.length() > 0) {
                editor.putString(KEY_PATTERNS_JSON, parsedPatternsJson.toString())
            }

            val nowStr = LocalDateTime.now().format(DateTimeFormatter.ofPattern("M/d HH:mm"))
            editor.putString(KEY_LAST_SYNC_TIME, "$nowStr 公式同期済")
            editor.apply()

            Result.success("公式予定表を更新しました（${parsedCalendar.size}日分取得）")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun extractMinutes(text: String): List<Int> {
        return text.trim()
            .split(Regex("\\s+"))
            .mapNotNull { it.toIntOrNull() }
            .filter { it in 0..59 }
    }
}
