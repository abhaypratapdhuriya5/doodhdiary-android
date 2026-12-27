package com.example.utilities

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Exact financial & milk quantity precision engine.
 * Never uses Float or Double as primary financial representation.
 * - Quantity: Integer millilitres (1 L = 1000 mL)
 * - Rate: Integer paise per litre (₹1.00 = 100 paise)
 * - Amount: Integer paise (₹1.00 = 100 paise)
 * - Rounding: RoundingMode.HALF_UP
 */
object MoneyMath {
    private val THOUSAND = BigDecimal(1000)
    private val HUNDRED = BigDecimal(100)

    /**
     * Exact formula: Amount (paise) = round_HALF_UP((quantityMl * ratePaisePerLitre) / 1000)
     * Verification: 2.29 L (2290 mL) * ₹57.42/L (5742 paise/L) = 13149.18 -> 13149 paise = ₹131.49
     */
    fun calculateAmountPaise(quantityMl: Long, ratePaisePerLitre: Long): Long {
        if (quantityMl <= 0L || ratePaisePerLitre <= 0L) return 0L
        val exact = BigDecimal.valueOf(quantityMl)
            .multiply(BigDecimal.valueOf(ratePaisePerLitre))
            .divide(THOUSAND, 0, RoundingMode.HALF_UP)
        return exact.longValueExact()
    }

    /**
     * Weighted average rate in paise/L = round_HALF_UP((totalEarningsPaise * 1000) / totalMilkMl)
     */
    fun calculateWeightedAverageRatePaise(totalEarningsPaise: Long, totalMilkMl: Long): Long {
        if (totalMilkMl <= 0L || totalEarningsPaise <= 0L) return 0L
        return BigDecimal.valueOf(totalEarningsPaise)
            .multiply(THOUSAND)
            .divide(BigDecimal.valueOf(totalMilkMl), 0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    /**
     * Average millilitres per day using HALF_UP rounding.
     */
    fun calculateAverageMlPerDay(totalMilkMl: Long, dayCount: Int): Long {
        if (totalMilkMl <= 0L || dayCount <= 0) return 0L
        return BigDecimal.valueOf(totalMilkMl)
            .divide(BigDecimal.valueOf(dayCount.toLong()), 0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    /** Parses decimal litre input string (e.g. "2.29") safely into integer millilitres. */
    fun parseLitresToMl(input: String): Long? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            if (bd < BigDecimal.ZERO) return null
            bd.multiply(THOUSAND).setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    /** Parses decimal rupee input string (e.g. "57.42" or "2000") safely into integer paise. */
    fun parseRupeesToPaise(input: String): Long? {
        val cleaned = input.trim().replace("₹", "").replace(",", "")
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            if (bd < BigDecimal.ZERO) return null
            bd.multiply(HUNDRED).setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    /** Formats paise in authentic Indian Rupee numbering (e.g. ₹1,23,456.78 or ₹131.49). */
    fun formatRupees(paise: Long, showDecimalsIfWhole: Boolean = true): String {
        val negative = paise < 0L
        val absPaise = kotlin.math.abs(paise)
        val wholeRupees = absPaise / 100L
        val remPaise = absPaise % 100L
        val formattedWhole = formatIndianInteger(wholeRupees)
        val prefix = if (negative) "-₹" else "₹"
        return if (!showDecimalsIfWhole && remPaise == 0L) {
            "$prefix$formattedWhole"
        } else {
            String.format(Locale.US, "%s%s.%02d", prefix, formattedWhole, remPaise)
        }
    }

    /** Formats paise to plain decimal string for text inputs & CSV (e.g. "57.42"). */
    fun formatPaisePlain(paise: Long): String {
        val bd = BigDecimal.valueOf(paise).divide(HUNDRED, 2, RoundingMode.HALF_UP)
        return bd.toPlainString()
    }

    /** Formats millilitres to litres string (e.g. "2.29 L", "35.50 L"). */
    fun formatLitres(ml: Long, includeUnit: Boolean = true): String {
        val bd = BigDecimal.valueOf(ml).divide(THOUSAND, 3, RoundingMode.HALF_UP)
        val display = if (ml % 10L == 0L) {
            bd.setScale(2, RoundingMode.HALF_UP).toPlainString()
        } else {
            bd.stripTrailingZeros().let {
                if (it.scale() < 2) it.setScale(2, RoundingMode.HALF_UP) else it
            }.toPlainString()
        }
        return if (includeUnit) "$display L" else display
    }

    /** Formats millilitres as plain input string (e.g. "2.29"). */
    fun formatMlForInput(ml: Long): String {
        if (ml <= 0L) return ""
        val bd = BigDecimal.valueOf(ml).divide(THOUSAND, 3, RoundingMode.HALF_UP).stripTrailingZeros()
        return bd.toPlainString()
    }

    /** Indian comma grouping: 1234567 -> 12,34,567 */
    private fun formatIndianInteger(value: Long): String {
        val str = value.toString()
        if (str.length <= 3) return str
        val lastThree = str.substring(str.length - 3)
        val rest = str.substring(0, str.length - 3)
        val sb = StringBuilder()
        var count = 0
        for (i in rest.length - 1 downTo 0) {
            sb.append(rest[i])
            count++
            if (count == 2 && i > 0) {
                sb.append(',')
                count = 0
            }
        }
        return sb.reverse().toString() + "," + lastThree
    }
}
