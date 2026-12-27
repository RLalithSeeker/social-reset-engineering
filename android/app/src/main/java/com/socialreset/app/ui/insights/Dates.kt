package com.socialreset.app.ui.insights

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

// The app speaks English, whatever language the phone is set to.
private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)
private val DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)
private val FULL_DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
private val WEEKDAY_NUMBER = DateTimeFormatter.ofPattern("EEEE d", Locale.ENGLISH)

internal fun dayName(date: LocalDate): String = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
internal fun dayShort(date: LocalDate): String = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)

/** "22 December", with the year when it is not the year of [today]. */
internal fun dayMonth(date: LocalDate, today: LocalDate = LocalDate.now()): String =
    date.format(if (date.year == today.year) DAY_MONTH else DAY_MONTH_YEAR)

/** "Tuesday 22 December" */
internal fun fullDay(date: LocalDate): String = date.format(FULL_DAY)

/** "Sunday 6", for a day inside a month that is already named. */
internal fun weekdayAndNumber(date: LocalDate): String = date.format(WEEKDAY_NUMBER)

internal fun monthName(date: LocalDate): String = date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
