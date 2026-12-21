package com.nuvio.app.core.format

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.chrono.IsoChronology
import java.time.temporal.WeekFields
import java.util.Locale
import nuvio.forkfeatures.language.DateSkeleton

internal actual fun formatDateSkeleton(isoDate: String, localeTag: String, skeleton: String): String {
    val locale = Locale.forLanguageTag(localeTag)
    val localized = DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.LONG, null, IsoChronology.INSTANCE, locale)
    // The field order and skeleton patterns are shared with the other forks (shared/nuvio-fork-features).
    val pattern = DateSkeleton.pattern(skeleton, locale.language, DateSkeleton.fieldOrder(localized))
    return DateTimeFormatter.ofPattern(pattern, locale).format(LocalDate.parse(isoDate))
}

internal actual fun firstDayOfWeek(): Int = WeekFields.of(Locale.getDefault()).firstDayOfWeek.value
