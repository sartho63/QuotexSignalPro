package com.example.quotexsignalpro

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

data class DailyQuotaStatus(
    val used: Int,
    val limit: Int,
    val resetAtMillis: Long,
    val exhaustedByProvider: Boolean
) {
    val remaining: Int get() = (limit - used).coerceAtLeast(0)
}

sealed class QuotaReservation {
    data class Reserved(val status: DailyQuotaStatus) : QuotaReservation()
    data class AlreadyUsed(val status: DailyQuotaStatus) : QuotaReservation()
    data class LimitReached(val status: DailyQuotaStatus) : QuotaReservation()
}

/**
 * Local safety guard for OTCFeed's documented five-chart Free Plan.
 * Counts each distinct candle-chart request attempt once per UTC day.
 * The provider remains authoritative; a provider-side 403 locks the quota early.
 */
class OtcDailyQuota(context: Context) {
    companion object {
        const val DAILY_LIMIT = 5
        private const val PREFS = "otc_daily_quota"
        private const val KEY_DAY = "utc_day"
        private const val KEY_USED = "used"
        private const val KEY_SYMBOLS = "symbols"
        private const val KEY_PROVIDER_LOCK = "provider_lock"
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    private fun rollDayIfNeeded() {
        val today = LocalDate.now(ZoneOffset.UTC).toString()
        if (prefs.getString(KEY_DAY, null) != today) {
            prefs.edit()
                .putString(KEY_DAY, today)
                .putInt(KEY_USED, 0)
                .putStringSet(KEY_SYMBOLS, emptySet())
                .putBoolean(KEY_PROVIDER_LOCK, false)
                .apply()
        }
    }

    @Synchronized
    fun status(): DailyQuotaStatus {
        rollDayIfNeeded()
        val tomorrowUtc = LocalDate.now(ZoneOffset.UTC).plusDays(1)
            .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        return DailyQuotaStatus(
            used = prefs.getInt(KEY_USED, 0).coerceIn(0, DAILY_LIMIT),
            limit = DAILY_LIMIT,
            resetAtMillis = tomorrowUtc,
            exhaustedByProvider = prefs.getBoolean(KEY_PROVIDER_LOCK, false)
        )
    }

    @Synchronized
    fun usedSymbols(): Set<String> {
        rollDayIfNeeded()
        return prefs.getStringSet(KEY_SYMBOLS, emptySet())?.toSet() ?: emptySet()
    }

    @Synchronized
    fun hasUsed(symbol: String): Boolean = usedSymbols().contains(symbol)

    @Synchronized
    fun reserve(symbol: String): QuotaReservation {
        rollDayIfNeeded()
        val current = status()
        if (current.exhaustedByProvider || current.remaining <= 0) {
            return QuotaReservation.LimitReached(current)
        }
        val symbols = prefs.getStringSet(KEY_SYMBOLS, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (symbol in symbols) return QuotaReservation.AlreadyUsed(current)
        symbols += symbol
        prefs.edit()
            .putStringSet(KEY_SYMBOLS, symbols)
            .putInt(KEY_USED, (current.used + 1).coerceAtMost(DAILY_LIMIT))
            .apply()
        return QuotaReservation.Reserved(status())
    }

    @Synchronized
    fun markProviderLimitReached() {
        rollDayIfNeeded()
        prefs.edit()
            .putInt(KEY_USED, DAILY_LIMIT)
            .putBoolean(KEY_PROVIDER_LOCK, true)
            .apply()
    }
}
