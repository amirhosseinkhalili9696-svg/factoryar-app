package com.example.core.util

import java.math.BigDecimal
import java.math.RoundingMode

enum class SaleUnit(val persianLabel: String, val shortLabel: String) {
    KILOGRAM("کیلوگرم", "کیلو"),
    GRAM("گرم", "گرم"),
    PIECE("عدد", "عدد");

    companion object {
        fun fromName(name: String): SaleUnit =
            entries.firstOrNull { it.name == name } ?: PIECE
    }
}

data class InvoiceLineDraft(
    val localKey: String,
    val productId: Long?,
    val productName: String,
    val unit: SaleUnit,
    val quantity: BigDecimal,
    val unitPrice: Long
) {
    val lineTotal: Long
        get() = PriceCalculator.calculateLineTotal(unit, quantity, unitPrice)
}

object PriceCalculator {

    private val THOUSAND = BigDecimal.valueOf(1000L)
    private const val GRAM_INTERMEDIATE_SCALE = 12
    val MAX_QUANTITY: BigDecimal = BigDecimal("999999999.999999")

    /**
     * Calculates exact line total in Rials without floating-point errors:
     * - KILOGRAM: quantity (kg) * unitPrice (Rial per kg)
     * - GRAM: (quantity (g) * unitPrice (Rial per kg)) / 1000
     * - PIECE: quantity (count) * unitPrice (Rial per piece)
     * Uses HALF_UP rounding only once at the final Rial conversion and throws
     * ArithmeticException on Long overflow.
     */
    fun calculateLineTotal(unit: SaleUnit, quantity: BigDecimal, unitPricePerUnit: Long): Long {
        if (quantity <= BigDecimal.ZERO) {
            throw IllegalArgumentException("مقدار کالا باید بزرگ‌تر از صفر باشد.")
        }
        if (quantity > MAX_QUANTITY) {
            throw ArithmeticException("مقدار کالا از حداکثر مقدار مجاز بیشتر است.")
        }
        if (unitPricePerUnit < 0L) {
            throw IllegalArgumentException("قیمت واحد نمی‌تواند منفی باشد.")
        }
        val priceBd = BigDecimal.valueOf(unitPricePerUnit)
        val rawTotal = when (unit) {
            SaleUnit.KILOGRAM, SaleUnit.PIECE -> quantity.multiply(priceBd)
            SaleUnit.GRAM -> quantity.multiply(priceBd)
                .divide(THOUSAND, GRAM_INTERMEDIATE_SCALE, RoundingMode.HALF_UP)
        }
        return try {
            rawTotal.setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (e: ArithmeticException) {
            throw ArithmeticException("مبلغ محاسبه‌شده از حداکثر مقدار مجاز بیشتر است (سرریز محاسباتی).")
        }
    }

    fun calculateLineTotalResult(
        unit: SaleUnit,
        quantity: BigDecimal,
        unitPricePerUnit: Long
    ): Result<Long> = runCatching {
        calculateLineTotal(unit, quantity, unitPricePerUnit)
    }

    fun sumLineTotals(totals: Iterable<Long>): Long =
        PersianNumberUtils.safeSum(totals)

    /**
     * Merges a newly added item into existing invoice lines:
     * Merges ONLY when productId, productName, unit, AND unitPrice all match.
     * Validates both merged quantity and resulting line total + invoice total against overflow.
     */
    fun addOrMergeItem(
        currentLines: List<InvoiceLineDraft>,
        productId: Long?,
        productName: String,
        unit: SaleUnit,
        quantityToAdd: BigDecimal,
        unitPrice: Long,
        newKeyProvider: () -> String
    ): List<InvoiceLineDraft> {
        if (quantityToAdd <= BigDecimal.ZERO) {
            throw IllegalArgumentException("مقدار کالا باید بزرگ‌تر از صفر باشد.")
        }
        if (unitPrice < 0L) {
            throw IllegalArgumentException("قیمت واحد نمی‌تواند منفی باشد.")
        }

        val matchIndex = currentLines.indexOfFirst {
            it.productId == productId &&
                it.productName == productName &&
                it.unit == unit &&
                it.unitPrice == unitPrice
        }

        val updated = if (matchIndex >= 0) {
            currentLines.mapIndexed { index, item ->
                if (index == matchIndex) {
                    val summedQty = item.quantity.add(quantityToAdd).normalized()
                    // Validate merged line total does not overflow
                    calculateLineTotal(unit, summedQty, unitPrice)
                    item.copy(quantity = summedQty)
                } else {
                    item
                }
            }
        } else {
            val cleanQty = quantityToAdd.normalized()
            calculateLineTotal(unit, cleanQty, unitPrice)
            currentLines + InvoiceLineDraft(
                localKey = newKeyProvider(),
                productId = productId,
                productName = productName,
                unit = unit,
                quantity = cleanQty,
                unitPrice = unitPrice
            )
        }

        // Validate total invoice amount does not overflow Long
        sumLineTotals(updated.map { it.lineTotal })
        return updated
    }

    /**
     * Aggregates items across multiple invoices for a Consolidated Invoice.
     * Merges rows with identical (productId, productName, unit, unitPrice).
     * Keeps rows with differing unitPrice separate.
     * Throws ArithmeticException if any quantity, line total, or grand total overflows.
     */
    fun aggregateItems(items: List<AggregatableItem>): List<AggregatedLine> {
        data class GroupKey(
            val productId: Long?,
            val productName: String,
            val unit: SaleUnit,
            val unitPrice: Long
        )

        val grouped = linkedMapOf<GroupKey, BigDecimal>()
        for (item in items) {
            if (item.quantity <= BigDecimal.ZERO) {
                throw IllegalArgumentException("مقدار کالا باید بزرگ‌تر از صفر باشد.")
            }
            if (item.unitPrice < 0L) {
                throw IllegalArgumentException("قیمت واحد نمی‌تواند منفی باشد.")
            }
            val key = GroupKey(
                productId = item.productId,
                productName = item.productName,
                unit = item.unit,
                unitPrice = item.unitPrice
            )
            val prev = grouped[key] ?: BigDecimal.ZERO
            val sumQty = prev.add(item.quantity).normalized()
            if (sumQty > MAX_QUANTITY) {
                throw ArithmeticException("مجموع مقدار تجمیعی از حد مجاز بیشتر است.")
            }
            grouped[key] = sumQty
        }

        val lines = grouped.entries.map { (key, totalQtyBd) ->
            val total = calculateLineTotal(key.unit, totalQtyBd, key.unitPrice)
            AggregatedLine(
                productId = key.productId,
                productName = key.productName,
                unit = key.unit,
                quantity = totalQtyBd,
                unitPrice = key.unitPrice,
                lineTotal = total
            )
        }
        sumLineTotals(lines.map { it.lineTotal })
        return lines
    }

    data class AggregatableItem(
        val productId: Long?,
        val productName: String,
        val unit: SaleUnit,
        val quantity: BigDecimal,
        val unitPrice: Long
    )

    data class AggregatedLine(
        val productId: Long?,
        val productName: String,
        val unit: SaleUnit,
        val quantity: BigDecimal,
        val unitPrice: Long,
        val lineTotal: Long
    )
}
