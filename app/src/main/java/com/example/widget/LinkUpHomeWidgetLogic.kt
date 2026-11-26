package com.example.widget

import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

enum class DigitSlot {
    H1, H2, M1, M2, S1, S2
}

data class ClockDigits(
    val h1: Int,
    val h2: Int,
    val m1: Int,
    val m2: Int,
    val s1: Int,
    val s2: Int
) {
    fun digitFor(slot: DigitSlot): Int = when (slot) {
        DigitSlot.H1 -> h1
        DigitSlot.H2 -> h2
        DigitSlot.M1 -> m1
        DigitSlot.M2 -> m2
        DigitSlot.S1 -> s1
        DigitSlot.S2 -> s2
    }

    fun toFormattedTime(): String = "$h1$h2:$m1$m2:$s1$s2"
}

data class ClockWidgetSnapshot(
    val digits: ClockDigits,
    val amPmLabel: String,
    val is24HourFormat: Boolean,
    val formattedDate: String,
    val localDayKey: String,
    val wisdomPeriodId: Long,
    val isEvenSecond: Boolean
)

data class WisdomSelection(
    val periodId: Long,
    val quoteIndex: Int,
    val quoteEntry: WisdomQuoteEntry,
    val activeFlipperSlot: Int,
    val changedFromPrevious: Boolean
)

object LinkUpHomeWidgetLogic {

    private const val MILLIS_PER_DAY = 86_400_000L

    fun getWisdomQuotes(): List<String> = LinkUpWisdomCatalog.quotes.map { it.text }

    fun getWisdomQuoteEntries(): List<WisdomQuoteEntry> = LinkUpWisdomCatalog.quotes

    /**
     * Fixed local daily 8-hour periods:
     * 00:00–07:59 -> period 0
     * 08:00–15:59 -> period 1
     * 16:00–23:59 -> period 2
     */
    fun computeWisdomPeriodSlotInDay(hourOfDay: Int): Int {
        return (hourOfDay.coerceIn(0, 23)) / 8
    }

    fun computeWisdomPeriodId(
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val localCal = Calendar.getInstance(timeZone, Locale.US).apply {
            timeInMillis = nowMillis
        }
        val year = localCal.get(Calendar.YEAR)
        val month = localCal.get(Calendar.MONTH)
        val dayOfMonth = localCal.get(Calendar.DAY_OF_MONTH)
        val hourOfDay = localCal.get(Calendar.HOUR_OF_DAY)

        val utcDayCal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            clear()
            set(year, month, dayOfMonth, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val epochLocalDay = utcDayCal.timeInMillis / MILLIS_PER_DAY
        return epochLocalDay * 3L + computeWisdomPeriodSlotInDay(hourOfDay)
    }

    fun formatClockWidgetSnapshot(
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault(),
        is24HourFormat: Boolean = true
    ): ClockWidgetSnapshot {
        val calendar = Calendar.getInstance(timeZone, locale).apply {
            timeInMillis = nowMillis
        }
        val hourOfDay = calendar.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
        val minute = calendar.get(Calendar.MINUTE).coerceIn(0, 59)
        val second = calendar.get(Calendar.SECOND).coerceIn(0, 59)

        val displayHour = if (is24HourFormat) {
            hourOfDay
        } else {
            val h12 = hourOfDay % 12
            if (h12 == 0) 12 else h12
        }
        val amPmLabel = if (is24HourFormat) {
            ""
        } else if (hourOfDay < 12) {
            "AM"
        } else {
            "PM"
        }

        val digits = ClockDigits(
            h1 = displayHour / 10,
            h2 = displayHour % 10,
            m1 = minute / 10,
            m2 = minute % 10,
            s1 = second / 10,
            s2 = second % 10
        )

        val pattern = DateFormat.getBestDateTimePattern(locale, "EEEEMMMMdyyyy")
        val dateFormat = SimpleDateFormat(pattern, locale).apply {
            this.timeZone = timeZone
        }
        val formattedDate = dateFormat.format(calendar.time)

        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val localDayKey = "%04d-%02d-%02d".format(Locale.US, year, month, day)

        return ClockWidgetSnapshot(
            digits = digits,
            amPmLabel = amPmLabel,
            is24HourFormat = is24HourFormat,
            formattedDate = formattedDate,
            localDayKey = localDayKey,
            wisdomPeriodId = computeWisdomPeriodId(nowMillis, timeZone),
            isEvenSecond = (second % 2) == 0
        )
    }

    fun computeChangedDigitSlots(previous: ClockDigits?, current: ClockDigits): Set<DigitSlot> {
        if (previous == null) return DigitSlot.entries.toSet()
        val changed = LinkedHashSet<DigitSlot>(6)
        if (previous.h1 != current.h1) changed.add(DigitSlot.H1)
        if (previous.h2 != current.h2) changed.add(DigitSlot.H2)
        if (previous.m1 != current.m1) changed.add(DigitSlot.M1)
        if (previous.m2 != current.m2) changed.add(DigitSlot.M2)
        if (previous.s1 != current.s1) changed.add(DigitSlot.S1)
        if (previous.s2 != current.s2) changed.add(DigitSlot.S2)
        return changed
    }

    fun resolveWisdomForPeriod(
        periodId: Long,
        previousPeriodId: Long,
        previousQuoteIndex: Int,
        previousFlipperSlot: Int
    ): WisdomSelection {
        val entries = LinkUpWisdomCatalog.quotes
        if (previousPeriodId == periodId && previousQuoteIndex in entries.indices) {
            return WisdomSelection(
                periodId = periodId,
                quoteIndex = previousQuoteIndex,
                quoteEntry = entries[previousQuoteIndex],
                activeFlipperSlot = previousFlipperSlot.coerceIn(0, 1),
                changedFromPrevious = false
            )
        }

        val size = entries.size
        var candidateIndex = abs((periodId % size).toInt())
        if (size > 1 && previousQuoteIndex in entries.indices && candidateIndex == previousQuoteIndex) {
            candidateIndex = (candidateIndex + 1) % size
        }

        val nextSlot = if (previousPeriodId < 0L) {
            0
        } else if (previousFlipperSlot == 0) {
            1
        } else {
            0
        }

        return WisdomSelection(
            periodId = periodId,
            quoteIndex = candidateIndex,
            quoteEntry = entries[candidateIndex],
            activeFlipperSlot = nextSlot,
            changedFromPrevious = previousPeriodId >= 0L && previousQuoteIndex in entries.indices
        )
    }

    fun computeNextMidnightMillis(
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 50)
        }
        return cal.timeInMillis.coerceAtLeast(nowMillis + 1_000L)
    }

    /**
     * Computes exact next local boundary among 00:00, 08:00, and 16:00.
     */
    fun computeNextWisdomBoundaryMillis(
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
        }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val nextBoundaryHour = when {
            hour < 8 -> 8
            hour < 16 -> 16
            else -> 24
        }
        cal.apply {
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 50)
            if (nextBoundaryHour == 24) {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
            } else {
                set(Calendar.HOUR_OF_DAY, nextBoundaryHour)
            }
        }
        return cal.timeInMillis.coerceAtLeast(nowMillis + 1_000L)
    }
}
