package com.example

import com.example.core.util.InvoiceLineDraft
import com.example.core.util.JalaliCalendar
import com.example.core.util.JalaliDate
import com.example.core.util.PersianNumberUtils
import com.example.core.util.PriceCalculator
import com.example.core.util.SaleUnit
import com.example.core.util.normalized
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class CoreCalculationsAndJalaliTest {

    @Test
    fun `gram to kilogram conversion matches exact decimal arithmetic`() {
        // 450,000 Rial/kg * 250g = 112,500 Rial
        val total = PriceCalculator.calculateLineTotal(SaleUnit.GRAM, BigDecimal("250"), 450_000L)
        assertEquals(112_500L, total)

        // 150g @ 450,000 Rial/kg = 67,500 Rial
        val total150 = PriceCalculator.calculateLineTotal(SaleUnit.GRAM, BigDecimal("150"), 450_000L)
        assertEquals(67_500L, total150)

        // Fractional gram & HALF_UP rounding: 150 * 333,333 / 1000 = 49,999.95 -> 50,000
        val totalRounded = PriceCalculator.calculateLineTotal(SaleUnit.GRAM, BigDecimal("150"), 333_333L)
        assertEquals(50_000L, totalRounded)
    }

    @Test
    fun `kilogram decimal quantities 0_1 0_25 1_125 and 2_375 compute without floating point error`() {
        assertEquals(
            45_000L,
            PriceCalculator.calculateLineTotal(SaleUnit.KILOGRAM, BigDecimal("0.1"), 450_000L)
        )
        assertEquals(
            112_500L,
            PriceCalculator.calculateLineTotal(SaleUnit.KILOGRAM, BigDecimal("0.25"), 450_000L)
        )
        // 1.125 kg * 400,000 = 450,000 exact
        assertEquals(
            450_000L,
            PriceCalculator.calculateLineTotal(SaleUnit.KILOGRAM, BigDecimal("1.125"), 400_000L)
        )
        // 2.375 kg * 400,000 = 950,000 exact
        assertEquals(
            950_000L,
            PriceCalculator.calculateLineTotal(SaleUnit.KILOGRAM, BigDecimal("2.375"), 400_000L)
        )
        assertEquals(
            875_000L,
            PriceCalculator.calculateLineTotal(SaleUnit.PIECE, BigDecimal("7"), 125_000L)
        )
    }

    @Test
    fun `duplicate product merges exact BigDecimal quantities only when unit price matches`() {
        var keyCounter = 0
        var lines = emptyList<InvoiceLineDraft>()

        // 0.1 + 0.2 + 1.125 = 1.425 (no 0.30000000000000004 Double drift!)
        lines = PriceCalculator.addOrMergeItem(
            lines, 1L, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("0.1"), 400_000L
        ) { "k${++keyCounter}" }
        lines = PriceCalculator.addOrMergeItem(
            lines, 1L, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("0.2"), 400_000L
        ) { "k${++keyCounter}" }
        lines = PriceCalculator.addOrMergeItem(
            lines, 1L, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("1.125"), 400_000L
        ) { "k${++keyCounter}" }
        lines = PriceCalculator.addOrMergeItem(
            lines, 1L, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("2.375"), 420_000L
        ) { "k${++keyCounter}" }

        assertEquals(2, lines.size)
        assertEquals(0, BigDecimal("1.425").compareTo(lines[0].quantity))
        assertEquals("1.425", lines[0].quantity.normalized().toPlainString())
        assertEquals(570_000L, lines[0].lineTotal)
        assertEquals(0, BigDecimal("2.375").compareTo(lines[1].quantity))
        assertEquals(997_500L, lines[1].lineTotal)
    }

    @Test
    fun `consolidated aggregation sums decimal quantities accurately and separates differing prices`() {
        val items = listOf(
            PriceCalculator.AggregatableItem(1L, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("0.1"), 300_000L),
            PriceCalculator.AggregatableItem(1L, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("0.25"), 300_000L),
            PriceCalculator.AggregatableItem(1L, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("1.125"), 300_000L),
            PriceCalculator.AggregatableItem(1L, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("2.375"), 350_000L)
        )
        val result = PriceCalculator.aggregateItems(items)
        assertEquals(2, result.size)
        assertEquals("1.475", result[0].quantity.normalized().toPlainString())
        assertEquals(442_500L, result[0].lineTotal)
        assertEquals("2.375", result[1].quantity.normalized().toPlainString())
        assertEquals(831_250L, result[1].lineTotal)
    }

    @Test
    fun `invalid inputs including NaN Infinity negative zero and oversized precision are rejected`() {
        val invalidQuantities = listOf(
            "",
            "   ",
            "0",
            "۰",
            "0.000",
            "-5",
            "-0.5",
            "NaN",
            "nan",
            "Infinity",
            "-Infinity",
            "+Infinity",
            "1e5",
            "1.5E2",
            "abc",
            "1.2.3",
            "0.1234567", // > 6 decimal places
            "1234567890" // > 9 integer digits
        )
        for (raw in invalidQuantities) {
            val res = PersianNumberUtils.parsePositiveQuantity(raw)
            assertTrue("Expected failure for quantity '$raw'", res.isFailure)
        }

        // Valid Persian & Arabic digits with decimal separator
        assertEquals(
            "1.125",
            PersianNumberUtils.parsePositiveQuantity("۱٫۱۲۵").getOrThrow().toPlainString()
        )
        assertEquals(
            "2.375",
            PersianNumberUtils.parsePositiveQuantity("٢.٣٧٥").getOrThrow().toPlainString()
        )
        assertEquals(
            "0.25",
            PersianNumberUtils.parsePositiveQuantity("۰٫۲۵").getOrThrow().toPlainString()
        )

        // Price parsing rejects NaN, Infinity, negative, decimals, huge numbers
        assertTrue(PersianNumberUtils.parseNonNegativeLong("").isFailure)
        assertTrue(PersianNumberUtils.parseNonNegativeLong("-100").isFailure)
        assertTrue(PersianNumberUtils.parseNonNegativeLong("NaN").isFailure)
        assertTrue(PersianNumberUtils.parseNonNegativeLong("Infinity").isFailure)
        assertTrue(PersianNumberUtils.parseNonNegativeLong("99999999999999999999").isFailure)
        assertEquals(0L, PersianNumberUtils.parseNonNegativeLong("۰").getOrThrow())
        assertEquals(450_000L, PersianNumberUtils.parseNonNegativeLong("۴۵۰٬۰۰۰").getOrThrow())
    }

    @Test
    fun `multiplication and summation overflow throw ArithmeticException with Persian error`() {
        val mulResult = PriceCalculator.calculateLineTotalResult(
            SaleUnit.KILOGRAM,
            BigDecimal("999999999"),
            100_000_000_000L
        )
        assertTrue(mulResult.isFailure)
        assertTrue(mulResult.exceptionOrNull() is ArithmeticException)
        assertFalse(mulResult.exceptionOrNull()?.message.isNullOrBlank())

        var threwOnSum = false
        try {
            PriceCalculator.sumLineTotals(listOf(Long.MAX_VALUE - 10L, 50L))
        } catch (e: ArithmeticException) {
            threwOnSum = true
            assertFalse(e.message.isNullOrBlank())
        }
        assertTrue(threwOnSum)
    }

    @Test
    fun `jalali calendar roundtrip and leap years are accurate`() {
        // 1403 SH is a leap year; 1404 & 1405 are common years
        assertTrue(JalaliCalendar.isLeapYear(1403))
        assertFalse(JalaliCalendar.isLeapYear(1404))
        assertFalse(JalaliCalendar.isLeapYear(1405))
        assertEquals(30, JalaliCalendar.daysInMonth(1403, 12))
        assertEquals(29, JalaliCalendar.daysInMonth(1405, 12))

        // 2026-03-21 is 1405/01/01
        val nowruz1405 = JalaliCalendar.gregorianToJalali(2026, 3, 21)
        assertEquals(JalaliDate(1405, 1, 1), nowruz1405)

        val epochDay = nowruz1405.toEpochDay()
        assertEquals(nowruz1405, JalaliCalendar.epochDayToJalali(epochDay))

        // Parse Persian & ASCII digits
        assertEquals(JalaliDate(1405, 1, 15), JalaliCalendar.parseJalali("۱۴۰۵/۰۱/۱۵"))
        assertEquals(JalaliDate(1405, 1, 15), JalaliCalendar.parseJalali("1405/01/15"))
        assertNull(JalaliCalendar.parseJalali("1405/12/30")) // invalid in non-leap year
        assertNotNull(JalaliCalendar.parseJalali("1403/12/30")) // valid in leap year
    }

    @Test
    fun `persian number formatting uses persian digits and thousands separator`() {
        assertEquals("۱۲٬۵۰۰٬۰۰۰ ریال", PersianNumberUtils.formatRial(12_500_000L))
        assertEquals("۱٬۲۵۰٬۰۰۰٬۰۰۰ ریال", PersianNumberUtils.formatRial(1_250_000_000L))
        assertEquals("۱٫۱۲۵", PersianNumberUtils.formatQuantity(BigDecimal("1.125")))
        assertEquals("۲٬۳۷۵٫۵", PersianNumberUtils.formatQuantity(BigDecimal("2375.500")))
        assertEquals("۰۰۰۰۱", PersianNumberUtils.formatInvoiceNumber(1, 5))
        assertEquals("۰۰۰۱", PersianNumberUtils.formatInvoiceNumber(1, 4))
        assertEquals(450_000L, PersianNumberUtils.parseLongOrNull("۴۵۰٬۰۰۰"))
    }
}
