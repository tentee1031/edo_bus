package jp.ac.edogawa.buswidget.data

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

enum class Direction(val key: String, val label: String) {
    FROM_STATION("station", "流山おおたかの森駅発"),
    FROM_CAMPUS("campus", "江戸川大学発");

    fun toggle(): Direction = if (this == FROM_STATION) FROM_CAMPUS else FROM_STATION

    companion object {
        fun fromKey(key: String?): Direction =
            if (key == FROM_CAMPUS.key) FROM_CAMPUS else FROM_STATION
    }
}

data class BusDeparture(
    val hour: Int,
    val minute: Int,
    val staffOnly: Boolean = false
) {
    val totalMinutes: Int get() = hour * 60 + minute
    val formattedTime: String get() = String.format("%02d:%02d", hour, minute)
}

data class TimetablePattern(
    val id: String,
    val name: String,
    val isSuspended: Boolean = false,
    val note: String? = null,
    val pdfUrl: String? = null,
    val fromStation: Map<Int, List<BusDeparture>> = emptyMap(),
    val fromCampus: Map<Int, List<BusDeparture>> = emptyMap()
) {
    fun getDepartures(direction: Direction): List<BusDeparture> {
        val map = if (direction == Direction.FROM_STATION) fromStation else fromCampus
        return map.keys.sorted().flatMap { hour ->
            map[hour].orEmpty().sortedBy { it.minute }
        }
    }

    fun getHourlyMap(direction: Direction): Map<Int, List<BusDeparture>> {
        return if (direction == Direction.FROM_STATION) fromStation else fromCampus
    }
}

data class NextBusesResult(
    val pattern: TimetablePattern,
    val direction: Direction,
    val nextBus: BusDeparture?,
    val nextDiffMinutes: Int?,
    val secondBus: BusDeparture?,
    val secondDiffMinutes: Int?,
    val firstBusOfDay: BusDeparture?
)

object PresetTimetables {
    const val OFFICIAL_URL = "https://www.edogawa-u.ac.jp/koutuu/"

    private fun parseMap(raw: Map<Int, List<Int>>, staffOnlyHours: Map<Int, Set<Int>> = emptyMap()): Map<Int, List<BusDeparture>> {
        return raw.mapValues { (hour, mins) ->
            val staffSet = staffOnlyHours[hour].orEmpty()
            mins.map { m -> BusDeparture(hour, m, staffSet.contains(m)) }
        }
    }

    val PATTERN_A = TimetablePattern(
        id = "A",
        name = "Aダイヤ",
        fromStation = parseMap(
            mapOf(
                8 to listOf(0, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55),
                9 to listOf(0, 5, 15, 35, 55),
                10 to listOf(5, 10, 15, 25, 30, 35, 45, 50, 55),
                11 to listOf(5, 25, 45),
                12 to listOf(5, 25, 35, 45, 55),
                13 to listOf(15, 35, 55),
                14 to listOf(15, 25, 35, 45, 55),
                15 to listOf(5, 15, 25, 45),
                16 to listOf(5, 25, 35, 45, 55),
                17 to listOf(5, 15, 40),
                18 to listOf(0, 20, 40, 50),
                19 to listOf(10, 30, 50),
                20 to listOf(10, 30)
            )
        ),
        fromCampus = parseMap(
            mapOf(
                8 to listOf(10, 20, 25, 30, 35, 40, 45, 50, 55),
                9 to listOf(5, 25, 45),
                10 to listOf(5, 15, 20, 25, 35, 40, 45, 55),
                11 to listOf(15, 35, 55),
                12 to listOf(15, 25, 35, 45, 55),
                13 to listOf(5, 25, 45),
                14 to listOf(5, 15, 25, 35, 45, 55),
                15 to listOf(5, 15, 25, 35, 55),
                16 to listOf(15, 25, 35, 45, 55),
                17 to listOf(5, 15, 30, 50),
                18 to listOf(10, 30, 40, 50),
                19 to listOf(0, 20, 40),
                20 to listOf(0, 20, 40)
            )
        )
    )

    val PATTERN_B = TimetablePattern(
        id = "B",
        name = "Bダイヤ",
        fromStation = parseMap(
            mapOf(
                8 to listOf(5, 20, 40),
                9 to listOf(15, 35),
                10 to listOf(0, 20, 40),
                12 to listOf(10, 40),
                13 to listOf(0),
                14 to listOf(30, 50),
                15 to listOf(10, 40),
                16 to listOf(0, 20),
                17 to listOf(0, 30)
            )
        ),
        fromCampus = parseMap(
            mapOf(
                8 to listOf(30),
                9 to listOf(5, 25, 50),
                10 to listOf(10, 30),
                12 to listOf(0, 30, 50),
                13 to listOf(10),
                14 to listOf(20, 40),
                15 to listOf(0, 30, 50),
                16 to listOf(10, 50),
                17 to listOf(20, 40),
                18 to listOf(0, 40)
            )
        )
    )

    val PATTERN_C = TimetablePattern(
        id = "C",
        name = "Cダイヤ",
        fromStation = parseMap(
            mapOf(
                8 to listOf(10, 30, 35, 50, 55),
                9 to listOf(10, 15, 30, 35, 50, 55),
                10 to listOf(10, 15, 30, 35, 55),
                11 to listOf(15, 35, 55),
                12 to listOf(10, 30, 50),
                13 to listOf(10, 30, 35, 50, 55),
                14 to listOf(10, 15, 30, 35, 50),
                15 to listOf(10, 30, 55),
                16 to listOf(15, 35, 55),
                17 to listOf(15, 35, 55)
            )
        ),
        fromCampus = parseMap(
            mapOf(
                8 to listOf(20, 40, 45),
                9 to listOf(0, 5, 20, 25, 40, 45),
                10 to listOf(0, 5, 20, 25, 45),
                11 to listOf(5, 25, 45),
                12 to listOf(0, 20, 40),
                13 to listOf(0, 20, 25, 40, 45),
                14 to listOf(0, 5, 20, 25, 40, 45),
                15 to listOf(0, 20, 45),
                16 to listOf(5, 25, 45),
                17 to listOf(5, 25, 45),
                18 to listOf(5)
            )
        )
    )

    val PATTERN_SPECIAL_1 = TimetablePattern(
        id = "SPECIAL_1",
        name = "特別ダイヤ1",
        note = "総合型選抜 / 公開講座",
        fromStation = parseMap(
            mapOf(
                8 to listOf(5, 20, 40),
                9 to listOf(0, 15, 35, 40),
                10 to listOf(0, 20, 40),
                11 to listOf(0, 10),
                12 to listOf(10, 40),
                13 to listOf(0, 10),
                14 to listOf(30, 50),
                15 to listOf(0, 10, 40),
                16 to listOf(0, 20),
                17 to listOf(0, 30)
            )
        ),
        fromCampus = parseMap(
            mapOf(
                8 to listOf(30),
                9 to listOf(5, 25, 50),
                10 to listOf(10, 30, 40, 50),
                12 to listOf(0, 30, 40, 50),
                13 to listOf(10),
                14 to listOf(20, 40, 50),
                15 to listOf(0, 30, 50),
                16 to listOf(10, 40),
                17 to listOf(40),
                18 to listOf(0, 40)
            )
        )
    )

    val PATTERN_SPECIAL_2 = TimetablePattern(
        id = "SPECIAL_2",
        name = "特別ダイヤ2",
        note = "総合型選抜",
        fromStation = parseMap(
            mapOf(
                8 to listOf(5, 20, 40),
                9 to listOf(0, 15, 35),
                10 to listOf(0, 20, 40),
                11 to listOf(0, 10),
                12 to listOf(10, 40),
                13 to listOf(0, 10),
                14 to listOf(30, 50),
                15 to listOf(0, 10, 40),
                16 to listOf(0, 20),
                17 to listOf(0, 30)
            )
        ),
        fromCampus = parseMap(
            mapOf(
                8 to listOf(30),
                9 to listOf(5, 25, 50),
                10 to listOf(10, 30, 40, 50),
                12 to listOf(0, 30, 40, 50),
                13 to listOf(10),
                14 to listOf(20, 40, 50),
                15 to listOf(0, 30, 50),
                16 to listOf(10, 40),
                17 to listOf(40),
                18 to listOf(0, 40)
            )
        )
    )

    val PATTERN_SPECIAL_3 = TimetablePattern(
        id = "SPECIAL_3",
        name = "特別ダイヤ3",
        note = "学園祭（※駅発9:15までは大学関係者専用）",
        fromStation = parseMap(
            raw = mapOf(
                8 to listOf(5, 10, 15, 25, 30, 35, 45, 55),
                9 to listOf(5, 15, 35, 55),
                10 to listOf(10, 20, 30, 40, 50),
                11 to listOf(5, 20, 40),
                12 to listOf(0, 5, 16, 25, 30, 35, 45, 50),
                13 to listOf(0, 10, 20, 30, 40, 50),
                14 to listOf(10, 30, 40),
                15 to listOf(3, 19, 35, 51),
                16 to listOf(7, 10, 15, 23, 30, 33, 42, 50, 55),
                17 to listOf(10, 20, 30, 40, 50),
                18 to listOf(0, 10, 20, 30, 40, 50)
            ),
            staffOnlyHours = mapOf(
                8 to setOf(5, 10, 15, 25, 30, 35, 45, 55),
                9 to setOf(5, 15)
            )
        ),
        fromCampus = parseMap(
            mapOf(
                8 to listOf(15, 35, 55),
                9 to listOf(5, 25, 45),
                10 to listOf(0, 10, 20, 30, 40, 55),
                11 to listOf(10, 30, 50),
                12 to listOf(8, 20, 25, 35, 40, 47),
                13 to listOf(0, 10, 20, 30, 40),
                14 to listOf(0, 20, 30, 55),
                15 to listOf(11, 27, 43, 59),
                16 to listOf(2, 5, 15, 20, 25, 33, 40, 45, 53),
                17 to listOf(0, 10, 20, 30, 40, 50),
                18 to listOf(0, 10, 20, 30, 40, 50),
                19 to listOf(0, 10, 20, 30),
                20 to listOf(0, 15, 30)
            )
        )
    )

    val PATTERN_SPECIAL_4 = TimetablePattern(
        id = "SPECIAL_4",
        name = "特別ダイヤ4",
        note = "学校推薦型選抜",
        fromStation = parseMap(
            mapOf(
                8 to listOf(10, 25, 35, 45, 55),
                9 to listOf(5, 15, 25, 35, 45),
                10 to listOf(0, 10, 20, 40),
                11 to listOf(0, 20, 30, 50),
                12 to listOf(10, 40),
                13 to listOf(0),
                14 to listOf(20, 40),
                15 to listOf(0, 20),
                16 to listOf(10, 30, 50)
            )
        ),
        fromCampus = parseMap(
            mapOf(
                8 to listOf(35),
                9 to listOf(5, 25, 50),
                10 to listOf(10, 30),
                11 to listOf(20, 30, 40, 50),
                12 to listOf(0, 20, 30, 40),
                13 to listOf(10),
                14 to listOf(20, 30),
                15 to listOf(10, 30),
                16 to listOf(0, 20, 40),
                17 to listOf(0, 20, 40),
                18 to listOf(20)
            )
        )
    )

    val PATTERN_SUSPENDED = TimetablePattern(
        id = "SUSPENDED",
        name = "運休",
        isSuspended = true,
        note = "本日のスクールバス運行はありません"
    )

    val DEFAULT_PATTERNS: Map<String, TimetablePattern> = mapOf(
        "A" to PATTERN_A,
        "B" to PATTERN_B,
        "C" to PATTERN_C,
        "SPECIAL_1" to PATTERN_SPECIAL_1,
        "SPECIAL_2" to PATTERN_SPECIAL_2,
        "SPECIAL_3" to PATTERN_SPECIAL_3,
        "SPECIAL_4" to PATTERN_SPECIAL_4,
        "SUSPENDED" to PATTERN_SUSPENDED
    )

    // Built-in fallback calendar (Nov - Dec 2026 from official schedule)
    val DEFAULT_CALENDAR: Map<String, String> = mapOf(
        // Nov 2026
        "2026-11-01" to "A",
        "2026-11-02" to "SPECIAL_3",
        "2026-11-03" to "SPECIAL_3",
        "2026-11-04" to "B",
        "2026-11-05" to "SUSPENDED",
        "2026-11-06" to "B",
        "2026-11-07" to "B",
        "2026-11-08" to "SUSPENDED",
        "2026-11-09" to "A",
        "2026-11-10" to "A",
        "2026-11-11" to "A",
        "2026-11-12" to "A",
        "2026-11-13" to "A",
        "2026-11-14" to "B",
        "2026-11-15" to "SUSPENDED",
        "2026-11-16" to "A",
        "2026-11-17" to "A",
        "2026-11-18" to "A",
        "2026-11-19" to "A",
        "2026-11-20" to "A",
        "2026-11-21" to "SPECIAL_4",
        "2026-11-22" to "SUSPENDED",
        "2026-11-23" to "A",
        "2026-11-24" to "A",
        "2026-11-25" to "A",
        "2026-11-26" to "A",
        "2026-11-27" to "A",
        "2026-11-28" to "SPECIAL_2",
        "2026-11-29" to "SUSPENDED",
        "2026-11-30" to "A",
        // Dec 2026
        "2026-12-01" to "A",
        "2026-12-02" to "A",
        "2026-12-03" to "A",
        "2026-12-04" to "A",
        "2026-12-05" to "SPECIAL_2",
        "2026-12-06" to "SUSPENDED",
        "2026-12-07" to "A",
        "2026-12-08" to "A",
        "2026-12-09" to "A",
        "2026-12-10" to "A",
        "2026-12-11" to "A",
        "2026-12-12" to "SPECIAL_3",
        "2026-12-13" to "SUSPENDED",
        "2026-12-14" to "A",
        "2026-12-15" to "A",
        "2026-12-16" to "A",
        "2026-12-17" to "A",
        "2026-12-18" to "A",
        "2026-12-19" to "B",
        "2026-12-20" to "SPECIAL_1",
        "2026-12-21" to "A",
        "2026-12-22" to "A",
        "2026-12-23" to "A",
        "2026-12-24" to "A",
        "2026-12-25" to "A",
        "2026-12-26" to "B",
        "2026-12-27" to "SUSPENDED",
        "2026-12-28" to "A",
        "2026-12-29" to "SUSPENDED",
        "2026-12-30" to "SUSPENDED",
        "2026-12-31" to "SUSPENDED"
    )

    fun mapLabelToPatternId(rawLabel: String): String {
        val cleaned = rawLabel.trim().replace("　", "")
        return when {
            cleaned.contains("運休") -> "SUSPENDED"
            cleaned.contains("特別ダイヤ1") || cleaned.contains("特別1") -> "SPECIAL_1"
            cleaned.contains("特別ダイヤ2") || cleaned.contains("特別2") -> "SPECIAL_2"
            cleaned.contains("特別ダイヤ3") || cleaned.contains("特別3") -> "SPECIAL_3"
            cleaned.contains("特別ダイヤ4") || cleaned.contains("特別4") -> "SPECIAL_4"
            cleaned.contains("特別") -> "SPECIAL_UNKNOWN:$cleaned"
            cleaned.contains("Aダイヤ") -> "A"
            cleaned.contains("Bダイヤ") -> "B"
            cleaned.contains("Cダイヤ") -> "C"
            else -> "A"
        }
    }

    fun calculateNextBuses(
        pattern: TimetablePattern,
        direction: Direction,
        now: LocalTime
    ): NextBusesResult {
        if (pattern.isSuspended) {
            return NextBusesResult(pattern, direction, null, null, null, null, null)
        }
        val departures = pattern.getDepartures(direction)
        val firstBus = departures.firstOrNull()
        val nowMinutes = now.hour * 60 + now.minute

        val upcoming = departures.filter { it.totalMinutes >= nowMinutes }
        val next = upcoming.getOrNull(0)
        val second = upcoming.getOrNull(1)

        return NextBusesResult(
            pattern = pattern,
            direction = direction,
            nextBus = next,
            nextDiffMinutes = next?.let { it.totalMinutes - nowMinutes },
            secondBus = second,
            secondDiffMinutes = second?.let { it.totalMinutes - nowMinutes },
            firstBusOfDay = firstBus
        )
    }

    fun formatDateKey(date: LocalDate): String =
        date.format(DateTimeFormatter.ISO_LOCAL_DATE)
}
