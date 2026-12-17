package com.example.core.util

import java.util.Calendar
import java.util.TimeZone

data class JalaliDate(
    val year: Int,
    val month: Int,
    val day: Int
) : Comparable<JalaliDate> {

    override fun compareTo(other: JalaliDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    fun toStandardString(): String {
        val y = year.toString().padStart(4, '0')
        val m = month.toString().padStart(2, '0')
        val d = day.toString().padStart(2, '0')
        return "$y/$m/$d"
    }

    fun toPersianString(): String = PersianNumberUtils.toPersianDigits(toStandardString())

    fun toFullPersianString(): String {
        val monthName = JalaliCalendar.monthName(month)
        return "${PersianNumberUtils.toPersianDigits(day.toString())} $monthName ${PersianNumberUtils.toPersianDigits(year.toString())}"
    }

    fun toEpochDay(): Long = JalaliCalendar.jalaliToEpochDay(year, month, day)
}

object JalaliCalendar {

    private val monthNames = listOf(
        "فروردین", "اردیبهشت", "خرداد",
        "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر",
        "دی", "بهمن", "اسفند"
    )

    // Day of week starting Saturday (شنبه = 0 ... جمعه = 6)
    val weekDayShortNames = listOf("ش", "ی", "د", "س", "چ", "پ", "ج")

    // Exact Jalaali break years matching official Iranian calendar (1178-1635+ SH)
    private val breaks = intArrayOf(
        -61, 9, 38, 199, 426, 686, 756, 818, 1111, 1181,
        1210, 1635, 2060, 2097, 2192, 2262, 2324, 2394, 2456, 3178
    )

    private data class JalCalResult(val leap: Int, val gy: Int, val march: Int)

    private fun jalCal(jy: Int): JalCalResult {
        val gy = jy + 621
        var leapJ = -14
        var jp = breaks[0]
        var jump = 0
        for (i in 1 until breaks.size) {
            val jm = breaks[i]
            jump = jm - jp
            if (jy < jm) break
            leapJ += (jump / 33) * 8 + ((jump % 33) / 4)
            jp = jm
        }
        var n = jy - jp
        leapJ += (n / 33) * 8 + (((n % 33) + 3) / 4)
        if ((jump % 33) == 4 && (jump - n) == 4) {
            leapJ += 1
        }
        val leapG = (gy / 4) - ((((gy / 100) + 1) * 3) / 4) - 150
        val march = 20 + leapJ - leapG
        if (jump - n < 6) {
            n = n - jump + ((jump + 4) / 33) * 33
        }
        var leap = (((n + 1) % 33) - 1) % 4
        if (leap == -1) leap = 4
        return JalCalResult(leap, gy, march)
    }

    private fun g2d(gy: Int, gm: Int, gd: Int): Long {
        var d = ((gy + ((gm - 8) / 6) + 100100) * 1461L) / 4L +
            (153L * ((gm + 9) % 12) + 2L) / 5L +
            gd - 34840408L
        d = d - ((((gy + 100100 + ((gm - 8) / 6)) / 100L) * 3L) / 4L) + 752L
        return d
    }

    private data class GregorianDate(val year: Int, val month: Int, val day: Int)

    private fun d2g(jdn: Long): GregorianDate {
        var j = 4L * jdn + 139361631L
        j += (((4L * jdn + 183187720L) / 146097L) * 3L) / 4L * 4L - 3908L
        val i = ((j % 1461L) / 4L) * 5L + 308L
        val gd = ((i % 153L) / 5L + 1L).toInt()
        val gm = (((i / 153L) % 12L) + 1L).toInt()
        val gy = (j / 1461L - 100100L + (8 - gm) / 6L).toInt()
        return GregorianDate(gy, gm, gd)
    }

    fun monthName(month: Int): String =
        monthNames.getOrElse(month - 1) { "" }

    fun isLeapYear(jy: Int): Boolean = jalCal(jy).leap == 0

    fun daysInMonth(jy: Int, jm: Int): Int = when (jm) {
        in 1..6 -> 31
        in 7..11 -> 30
        12 -> if (isLeapYear(jy)) 30 else 29
        else -> 0
    }

    fun isValid(jy: Int, jm: Int, jd: Int): Boolean {
        if (jy < 1300 || jy > 1550) return false
        if (jm !in 1..12) return false
        return jd in 1..daysInMonth(jy, jm)
    }

    fun jalaliToJdn(jy: Int, jm: Int, jd: Int): Long {
        val r = jalCal(jy)
        return g2d(r.gy, 3, r.march) + (jm - 1) * 31L - (jm / 7) * (jm - 7).toLong() + jd - 1L
    }

    fun jdnToJalali(jdn: Long): JalaliDate {
        val gy = d2g(jdn).year
        var jy = gy - 621
        val r = jalCal(jy)
        val jdn1f = g2d(gy, 3, r.march)
        var k = (jdn - jdn1f).toInt()
        if (k >= 0) {
            if (k <= 185) {
                val jm = 1 + (k / 31)
                val jd = (k % 31) + 1
                return JalaliDate(jy, jm, jd)
            } else {
                k -= 186
            }
        } else {
            jy -= 1
            k += 179
            if (r.leap == 1) k += 1
        }
        val jm = 7 + (k / 30)
        val jd = (k % 30) + 1
        return JalaliDate(jy, jm, jd)
    }

    // Unix epoch 1970-01-01 corresponds to JDN 2440588
    private const val UNIX_EPOCH_JDN = 2440588L

    fun jalaliToEpochDay(jy: Int, jm: Int, jd: Int): Long =
        jalaliToJdn(jy, jm, jd) - UNIX_EPOCH_JDN

    fun epochDayToJalali(epochDay: Long): JalaliDate =
        jdnToJalali(epochDay + UNIX_EPOCH_JDN)

    fun gregorianToJalali(gy: Int, gm: Int, gd: Int): JalaliDate =
        jdnToJalali(g2d(gy, gm, gd))

    fun today(): JalaliDate {
        val cal = Calendar.getInstance()
        return gregorianToJalali(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun todayEpochDay(): Long = today().toEpochDay()

    fun timestampToJalali(millis: Long): JalaliDate {
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply { timeInMillis = millis }
        return gregorianToJalali(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    /**
     * Returns 0 for Saturday (شنبه) ... 6 for Friday (جمعه).
     */
    fun dayOfWeekSaturdayFirst(jalaliDate: JalaliDate): Int {
        // 1970-01-01 (epochDay = 0) was Thursday.
        // In Saturday=0 indexing: Sat=0, Sun=1, Mon=2, Tue=3, Wed=4, Thu=5, Fri=6.
        val epochDay = jalaliDate.toEpochDay()
        return (((epochDay + 5) % 7 + 7) % 7).toInt()
    }

    fun startOfCurrentWeekEpochDay(reference: JalaliDate = today()): Long {
        val offsetFromSaturday = dayOfWeekSaturdayFirst(reference)
        return reference.toEpochDay() - offsetFromSaturday
    }

    fun startOfCurrentMonthEpochDay(reference: JalaliDate = today()): Long =
        JalaliDate(reference.year, reference.month, 1).toEpochDay()

    fun parseJalali(input: String): JalaliDate? {
        val normalized = PersianNumberUtils.toEnglishDigits(input)
            .replace("-", "/")
            .trim()
        val parts = normalized.split("/")
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        return if (isValid(y, m, d)) JalaliDate(y, m, d) else null
    }
}
