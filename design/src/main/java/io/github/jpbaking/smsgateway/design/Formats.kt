package io.github.jpbaking.smsgateway.design

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

// Numbers as people read them. The apps are in English, so none of this follows the device's language.

/** 1,284 or 12.9K. */
fun count(value: Long): String = when {
    value < 10_000 -> "%,d".format(Locale.US, value)
    value < 1_000_000 -> short(value / 1e3) + "K"
    else -> short(value / 1e6) + "M"
}

/** 850 B, 12 kB, 3.4 MB. In steps of 1000, as Android counts. */
fun bytes(value: Long): String = when {
    value < 1_000 -> "$value B"
    value < 1_000_000 -> short(value / 1e3) + " kB"
    value < 1_000_000_000 -> short(value / 1e6) + " MB"
    else -> short(value / 1e9) + " GB"
}

fun percent(value: Double): String = when {
    value <= 0 -> "0%"
    value < 0.1 -> "<0.1%"
    // Two decimals, so half of an axis is still what it says.
    value < 1 -> "%.2f".format(Locale.US, value).trimEnd('0').trimEnd('.') + "%"
    value < 10 -> short(value) + "%"
    else -> "${value.roundToLong()}%"
}

/** One decimal, unless there are enough digits without it. */
private fun short(value: Double) = if (value < 99.95) "%.1f".format(Locale.US, value).removeSuffix(".0") else "${value.roundToLong()}"

/** "1 text", "1,284 texts" */
fun many(value: Long, one: String): String = "${count(value)} $one" + if (value == 1L) "" else "s"

/** The end of an axis for numbers up to [largest]: a plain number, and so is half of it. */
fun axisEnd(largest: Double, whole: Boolean): Double {
    if (largest <= 0) return if (whole) 2.0 else 1.0
    val unit = 10.0.pow(floor(log10(largest)))
    val steps = if (unit < 1) listOf(1.0, 2.0, 5.0, 10.0) else listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 8.0, 10.0)
    val end = steps.first { it * unit >= largest * 0.999999 } * unit
    return if (whole) maxOf(2.0, ceil(end / 2) * 2) else end
}

/** What the statistics can go back to: so many [columns] of an hour or a day, the last of which isn't over yet. */
enum class Range(val title: String, val columns: Int, val unit: ChronoUnit, private val long: String, private val short: String) {
    DAY("24 hours", 24, ChronoUnit.HOURS, "EEE, HH:mm", "HH:mm"),
    WEEK("7 days", 7, ChronoUnit.DAYS, "EEE, MMM d", "EEE"),
    MONTH("30 days", 30, ChronoUnit.DAYS, "EEE, MMM d", "MMM d");

    /** What a column that starts at [time] stands for. [long] names it completely, the short form fits under it. */
    fun nameOf(time: Long, long: Boolean, zone: ZoneId = ZoneId.systemDefault()): String =
        DateTimeFormatter.ofPattern(if (long) this.long else short, Locale.ENGLISH).format(Instant.ofEpochMilli(time).atZone(zone))

    /** When each column starts, oldest first. Days start at midnight, also where the clocks change. */
    fun starts(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Long> {
        val current = Instant.ofEpochMilli(now).atZone(zone).truncatedTo(unit)
        return List(columns) { current.minus((columns - 1L - it), unit).toInstant().toEpochMilli() }
    }
}
