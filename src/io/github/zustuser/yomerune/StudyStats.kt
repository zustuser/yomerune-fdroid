package io.github.zustuser.yomerune

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The numbers behind the home widget and the study page (prototype v38, docs/PLAN.md 4.15). Pure: no Android, so the JVM checks cover it.
 * A "day" is a study day number (days since 1970-01-01, see [Scheduler.today]); the calendar here is the proleptic Gregorian one, so a day number
 * maps to a date without a time zone.
 */
object StudyStats {
    /** The colours of the widget: the 단어장 is lime green, the 타자연습 blue, both in equal measure cyan (prototype v43). */
    @JvmField val GREEN = intArrayOf(128, 204, 38)
    @JvmField val CYAN = intArrayOf(36, 210, 222)
    @JvmField val BLUE = intArrayOf(40, 110, 255)

    /** {min, max, step} of the daily goals that set how deep a day is coloured. */
    @JvmField val R_GOAL_VOCAB = intArrayOf(1, 500, 5)
    @JvmField val R_GOAL_TYPING = intArrayOf(1, 300, 5)

    @JvmField val WEEKDAYS = listOf("일", "월", "화", "수", "목", "금", "토")

    /** The five steps of how well a word is known, from the Leitner box (docs/PLAN.md 4.8): new, 1 day or less, 3-7 days, 14 days, 30 days or more. */
    @JvmField val LEVELS = listOf("새 단어", "학습 중 (1일 이하)", "3~7일 간격", "14일 간격", "숙련 (30일 이상)")
    @JvmField val LEVEL_COLORS = intArrayOf(0xFF9AA5B4.toInt(), 0xFFE5A33A.toInt(), 0xFFC7C443.toInt(), 0xFF6CBF5C.toInt(), 0xFF1E9E5A.toInt())

    const val RANGE_WEEK = "week"
    const val RANGE_MONTH = "month"
    const val RANGE_YEAR = "year"
    const val CHART_MONTH = "month"
    const val CHART_WEEK = "week"
    const val CHART_WEEKDAY = "weekday"

    /** How long a typing log is kept (the year widget). */
    const val KEEP_DAYS = 400

    class Ymd(@JvmField val y: Int, @JvmField val m: Int, @JvmField val d: Int)

    /** The counts per study day: reviews of the 단어장 and sentences typed right. */
    class History(@JvmField val vocab: Map<Int, Int>, @JvmField val typing: Map<Int, Int>) {
        fun v(day: Int): Int = vocab[day] ?: 0

        fun t(day: Int): Int = typing[day] ?: 0
    }

    class Month(@JvmField val y: Int, @JvmField val m: Int, @JvmField val start: Int, @JvmField val end: Int)

    class Series(@JvmField val labels: List<String>, @JvmField val v: List<Double>, @JvmField val t: List<Double>)

    /** A saved word as the mastery graphs see it: its review state and the study day it was saved on. */
    class MasteryRow(@JvmField val reps: Int, @JvmField val box: Int, @JvmField val createdDay: Int)

    class Mastery(
        /** Words per step of [LEVELS]. */
        @JvmField val counts: IntArray,
        /** Words saved in each of the last 12 months, and how many of them are at 30 days or more now. */
        @JvmField val added: IntArray,
        @JvmField val addedMature: IntArray,
        @JvmField val months: List<Month>
    )

    // ---------------------------------------------------------------- calendar
    /** 0 = Sunday … 6 = Saturday (day 0, 1970-01-01, was a Thursday). */
    @JvmStatic
    fun weekday(day: Int): Int = Math.floorMod(day + 4, 7)

    @JvmStatic
    fun sunday(day: Int): Int = day - weekday(day)

    /** The date of a day number (days_from_civil / civil_from_days, after H. Hinnant). */
    @JvmStatic
    fun date(day: Int): Ymd {
        val z = day + 719468
        val era = Math.floorDiv(z, 146097)
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = if (mp < 10) mp + 3 else mp - 9
        return Ymd(yoe + era * 400 + (if (m <= 2) 1 else 0), m, d)
    }

    @JvmStatic
    fun dayOf(year: Int, month: Int, day: Int): Int {
        val y = if (month <= 2) year - 1 else year
        val era = Math.floorDiv(y, 400)
        val yoe = y - era * 400
        val mp = if (month > 2) month - 3 else month + 9
        val doy = (153 * mp + 2) / 5 + day - 1
        return era * 146097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719468
    }

    /** The `n` months ending with the one of `today` (oldest first). */
    @JvmStatic
    fun months(today: Int, n: Int): List<Month> {
        val d = date(today)
        val out = ArrayList<Month>()
        for (i in n - 1 downTo 0) {
            var mm = d.m - i
            var yy = d.y
            while (mm < 1) {
                mm += 12
                yy--
            }
            val next = if (mm == 12) dayOf(yy + 1, 1, 1) else dayOf(yy, mm + 1, 1)
            out.add(Month(yy, mm, dayOf(yy, mm, 1), next - 1))
        }
        return out
    }

    // ---------------------------------------------------------------- colours
    /** How much of the daily goal was done, in four steps: 0 (nothing), then 0.25, 0.5, 0.75, 1. */
    @JvmStatic
    fun level(n: Int, goal: Int): Double {
        if (n <= 0) return 0.0
        val x = if (goal > 0) min(1.0, n.toDouble() / goal) else 1.0
        return max(0.25, ceil(x * 4) / 4)
    }

    /**
     * The hue for the share `r` of the typing in the whole of the day's study: 0 = only 단어장 (lime green), 0.5 = equal (cyan), 1 = only
     * typing (blue). In between it moves step by step, so the more one of the two leads, the further the colour is from cyan.
     */
    @JvmStatic
    fun hue(r: Double): DoubleArray {
        val lo = r <= 0.5
        val a = if (lo) GREEN else CYAN
        val b = if (lo) CYAN else BLUE
        val f = if (lo) r * 2 else (r - 0.5) * 2
        return DoubleArray(3) { a[it] + (b[it] - a[it]) * f }
    }

    /**
     * The colour of a day as an opaque ARGB int: the hue comes from the share of the two ([hue]), the depth from the total progress
     * (the bigger one plus half of the smaller one, at most 1: doing both adds up), blended from the `empty` colour. Nothing done gives `empty`.
     */
    @JvmStatic
    fun mix(v: Double, t: Double, empty: Int): Int {
        val s = v + t
        if (s <= 0.0) return empty or (0xFF shl 24)
        val p = min(1.0, max(v, t) + min(v, t) / 2)
        val a = 0.28 + 0.72 * p
        val h = hue(t / s)
        var rgb = 0xFF shl 24
        for (i in 0..2) {
            val e = (empty shr (16 - 8 * i)) and 0xFF
            rgb = rgb or (Math.round(e + (h[i] - e) * a).toInt() shl (16 - 8 * i))
        }
        return rgb
    }

    // ---------------------------------------------------------------- the line chart
    /** The totals (or, for a weekday, the average of the last 12 weeks) the line chart shows. */
    @JvmStatic
    fun series(kind: String, today: Int, h: History): Series {
        val labels = ArrayList<String>()
        val sv = ArrayList<Double>()
        val st = ArrayList<Double>()
        fun sum(a: Int, b: Int): IntArray {
            var v = 0
            var t = 0
            for (x in a..min(b, today)) {
                v += h.v(x)
                t += h.t(x)
            }
            return intArrayOf(v, t)
        }
        when (kind) {
            CHART_MONTH -> for (mo in months(today, 12)) {
                val s = sum(mo.start, mo.end)
                labels.add("${mo.m}월")
                sv.add(s[0].toDouble())
                st.add(s[1].toDouble())
            }
            CHART_WEEK -> for (i in 11 downTo 0) {
                val w0 = sunday(today) - 7 * i
                val s = sum(w0, w0 + 6)
                val d = date(w0)
                labels.add("${d.m}/${d.d}")
                sv.add(s[0].toDouble())
                st.add(s[1].toDouble())
            }
            else -> {
                val tv = IntArray(7)
                val tt = IntArray(7)
                for (i in 0 until 84) {
                    val w = weekday(today - i)
                    tv[w] += h.v(today - i)
                    tt[w] += h.t(today - i)
                }
                for (i in 0..6) {
                    labels.add(WEEKDAYS[i])
                    sv.add(Math.round(tv[i] / 12.0 * 10) / 10.0)
                    st.add(Math.round(tt[i] / 12.0 * 10) / 10.0)
                }
            }
        }
        return Series(labels, sv, st)
    }

    @JvmStatic
    fun average(a: List<Double>): Double = if (a.isEmpty()) 0.0 else a.sum() / a.size

    /** The top of the y axis: 1, 2, 5 or 10 times a power of ten. */
    @JvmStatic
    fun niceMax(x: Double): Double {
        val p = Math.pow(10.0, floor(Math.log10(x)))
        val m = x / p
        return (if (m <= 1) 1 else if (m <= 2) 2 else if (m <= 5) 5 else 10) * p
    }

    /** A number for an axis or a label: no decimals from 10 up, one below, no trailing ".0". */
    @JvmStatic
    fun fmt(x: Double): String {
        if (x >= 10) return Math.round(x).toString()
        val r = Math.round(x * 10) / 10.0
        return if (r == floor(r)) r.toInt().toString() else r.toString()
    }

    // ---------------------------------------------------------------- the rest of the study page
    /** Days in a row (up to and including today, or up to yesterday while today is still empty) with any study. */
    @JvmStatic
    fun streak(today: Int, h: History): Int {
        var n = 0
        var d = today
        if (h.v(d) + h.t(d) == 0) d--
        while (n < 3700 && h.v(d) + h.t(d) > 0) {
            n++
            d--
        }
        return n
    }

    /** The step of [LEVELS] a word is at. */
    @JvmStatic
    fun bucket(reps: Int, box: Int): Int = if (reps == 0) 0 else if (box <= 1) 1 else if (box <= 3) 2 else if (box == 4) 3 else 4

    @JvmStatic
    fun mastery(rows: List<MasteryRow>, today: Int): Mastery {
        val counts = IntArray(5)
        val months = months(today, 12)
        val added = IntArray(12)
        val mature = IntArray(12)
        val first = months[0].y * 12 + months[0].m
        for (r in rows) {
            val b = bucket(r.reps, r.box)
            counts[b]++
            val d = date(r.createdDay)
            val k = d.y * 12 + d.m - first
            if (k in 0..11) {
                added[k]++
                if (b == 4) mature[k]++
            }
        }
        return Mastery(counts, added, mature, months)
    }

    /** How much of today's quota is done: cards done today / (cards done today + cards still in today's queue); null without any card. */
    @JvmStatic
    fun todayPercent(done: Int, left: Int): Int? = if (done + left == 0) null else Math.round(100.0 * done / (done + left)).toInt()
}
