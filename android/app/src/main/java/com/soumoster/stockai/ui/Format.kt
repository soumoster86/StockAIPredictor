package com.soumoster.stockai.ui

import com.soumoster.stockai.data.IndiaTime
import com.soumoster.stockai.data.Stock
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val India = Locale.forLanguageTag("en-IN")
const val MISSING = "–"

/** ₹1,23,456.50 for Indian listings, a plain number otherwise. */
fun Stock.money(value: Double?): String {
    if (value == null) return MISSING
    val number = NumberFormat.getNumberInstance(India).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }.format(value)
    return if (isIndian) "₹$number" else number
}

/** 1,23,457 */
fun wholeNumber(value: Double): String =
    NumberFormat.getNumberInstance(India).apply { maximumFractionDigits = 0 }.format(value)

fun wholeRupees(value: Double): String = "₹${wholeNumber(value)}"

/** Like [money], for totals where paise are noise. */
fun Stock.wholeMoney(value: Double): String = if (isIndian) wholeRupees(value) else wholeNumber(value)

fun percent(value: Double?, decimals: Int = 1): String =
    if (value == null) MISSING else String.format(India, "%.${decimals}f%%", value * 100)

/** "+0.64%" / "−0.74%" */
fun signedPercent(value: Double?, decimals: Int = 2): String {
    if (value == null) return MISSING
    val text = percent(kotlin.math.abs(value), decimals)
    return when {
        text == percent(0.0, decimals) -> text
        value > 0 -> "+$text"
        else -> "−$text"
    }
}

fun decimal(value: Double?, decimals: Int = 1): String =
    if (value == null) MISSING else String.format(India, "%.${decimals}f", value)

fun crore(value: Double?): String = if (value == null) MISSING else "₹${decimal(value)} Cr"

/** "24 Dec, 12:30 pm" in the phone's time zone. */
fun timestamp(instant: Instant): String =
    DateTimeFormatter.ofPattern("d MMM, h:mm a", India).withZone(ZoneId.systemDefault()).format(instant)

/** "3:30 pm" in the phone's time zone. */
fun clock(instant: Instant): String =
    DateTimeFormatter.ofPattern("h:mm a", India).withZone(ZoneId.systemDefault()).format(instant)

/** The trading day, "24 Dec". */
fun date(instant: Instant): String = date(instant.atZone(IndiaTime).toLocalDate())

/** "24 Dec 2026" */
fun fullDate(instant: Instant): String =
    DateTimeFormatter.ofPattern("d MMM yyyy", India).withZone(IndiaTime).format(instant)

/** "24 Dec" */
fun date(day: LocalDate): String = DateTimeFormatter.ofPattern("d MMM", India).format(day)

/** 1–3 Low, up to 7 Medium, above that High — the same bands as model.py. */
fun riskLevel(score: Double): String = when {
    score <= 3 -> "Low"
    score <= 7 -> "Medium"
    else -> "High"
}
