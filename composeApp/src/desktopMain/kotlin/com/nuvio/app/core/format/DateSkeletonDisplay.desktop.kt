package com.nuvio.app.core.format

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.chrono.IsoChronology
import java.time.temporal.WeekFields
import java.util.Locale

internal actual fun formatDateSkeleton(isoDate: String, localeTag: String, skeleton: String): String {
    val locale = Locale.forLanguageTag(localeTag)
    val localized = DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.LONG, null, IsoChronology.INSTANCE, locale)
    val order = Regex("'[^']*'|[yYu]+|[ML]+|d+").findAll(localized)
        .filterNot { it.value.startsWith("'") }.map { it.value.first() }.toList()
    val monthFirst = order.indexOfFirst { it == 'M' || it == 'L' } < order.indexOf('d')
    val yearFirst = order.firstOrNull() in listOf('y', 'Y', 'u')
    val pattern = when (skeleton) {
        "EEEMMMd" -> if (monthFirst) "EEE, MMM d" else "EEE, d MMM"
        "EEEEMMMMd" -> if (monthFirst) "EEEE, MMMM d" else "EEEE, d MMMM"
        "MMMMy" -> when (locale.language) {
            "ja", "zh" -> "y'年'M'月'"
            "ko" -> "y'년' M'월'"
            else -> if (yearFirst) "y LLLL" else "LLLL y"
        }
        "MMM" -> "LLL"
        else -> skeleton
    }
    return DateTimeFormatter.ofPattern(pattern, locale).format(LocalDate.parse(isoDate))
}

internal actual fun firstDayOfWeek(): Int = WeekFields.of(Locale.getDefault()).firstDayOfWeek.value
