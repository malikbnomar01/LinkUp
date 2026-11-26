package com.example.widget

import android.content.Context

data class StoredWidgetState(
    val digits: ClockDigits?,
    val dayKey: String?,
    val wisdomPeriodId: Long,
    val wisdomQuoteIndex: Int,
    val wisdomFlipperSlot: Int,
    val partialUpdateCount: Int
)

class LinkUpHomeWidgetStateStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun loadState(): StoredWidgetState {
        val hasDigits = prefs.getBoolean(KEY_HAS_DIGITS, false)
        val digits = if (hasDigits) {
            ClockDigits(
                h1 = prefs.getInt(KEY_H1, 0).coerceIn(0, 9),
                h2 = prefs.getInt(KEY_H2, 0).coerceIn(0, 9),
                m1 = prefs.getInt(KEY_M1, 0).coerceIn(0, 9),
                m2 = prefs.getInt(KEY_M2, 0).coerceIn(0, 9),
                s1 = prefs.getInt(KEY_S1, 0).coerceIn(0, 9),
                s2 = prefs.getInt(KEY_S2, 0).coerceIn(0, 9)
            )
        } else {
            null
        }
        return StoredWidgetState(
            digits = digits,
            dayKey = prefs.getString(KEY_DAY_KEY, null),
            wisdomPeriodId = prefs.getLong(KEY_WISDOM_PERIOD_ID, -1L),
            wisdomQuoteIndex = prefs.getInt(KEY_WISDOM_QUOTE_INDEX, -1),
            wisdomFlipperSlot = prefs.getInt(KEY_WISDOM_FLIPPER_SLOT, 0).coerceIn(0, 1),
            partialUpdateCount = prefs.getInt(KEY_PARTIAL_UPDATE_COUNT, 0).coerceAtLeast(0)
        )
    }

    @Synchronized
    fun saveState(
        digits: ClockDigits,
        dayKey: String,
        wisdomPeriodId: Long,
        wisdomQuoteIndex: Int,
        wisdomFlipperSlot: Int,
        partialUpdateCount: Int
    ) {
        prefs.edit()
            .putBoolean(KEY_HAS_DIGITS, true)
            .putInt(KEY_H1, digits.h1)
            .putInt(KEY_H2, digits.h2)
            .putInt(KEY_M1, digits.m1)
            .putInt(KEY_M2, digits.m2)
            .putInt(KEY_S1, digits.s1)
            .putInt(KEY_S2, digits.s2)
            .putString(KEY_DAY_KEY, dayKey)
            .putLong(KEY_WISDOM_PERIOD_ID, wisdomPeriodId)
            .putInt(KEY_WISDOM_QUOTE_INDEX, wisdomQuoteIndex)
            .putInt(KEY_WISDOM_FLIPPER_SLOT, wisdomFlipperSlot)
            .putInt(KEY_PARTIAL_UPDATE_COUNT, partialUpdateCount)
            .apply()
    }

    @Synchronized
    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "linkup_home_widget_prefs"
        private const val KEY_HAS_DIGITS = "has_digits"
        private const val KEY_H1 = "digit_h1"
        private const val KEY_H2 = "digit_h2"
        private const val KEY_M1 = "digit_m1"
        private const val KEY_M2 = "digit_m2"
        private const val KEY_S1 = "digit_s1"
        private const val KEY_S2 = "digit_s2"
        private const val KEY_DAY_KEY = "day_key"
        private const val KEY_WISDOM_PERIOD_ID = "wisdom_period_id"
        private const val KEY_WISDOM_QUOTE_INDEX = "wisdom_quote_index"
        private const val KEY_WISDOM_FLIPPER_SLOT = "wisdom_flipper_slot"
        private const val KEY_PARTIAL_UPDATE_COUNT = "partial_update_count"
    }
}
