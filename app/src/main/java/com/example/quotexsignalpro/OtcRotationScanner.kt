package com.example.quotexsignalpro

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

enum class ScanDataState {
    READY,
    CLOSED,
    STALE,
    INSUFFICIENT_DATA,
    ERROR
}

data class PairScanResult(
    val symbol: OtcSymbol,
    val state: ScanDataState,
    val snapshot: OtcMarketSnapshot? = null,
    val message: String? = null
)

/**
 * Sequential scanner for the OTCFeed free tier.
 *
 * It deliberately does not emit BUY/SELL. It collects and validates market data first.
 * A separate strategy must pass historical and forward testing before signals are enabled.
 */
class OtcRotationScanner(
    private val api: OtcFeedApi,
    private val onPairResult: (PairScanResult) -> Unit = {}
) {
    suspend fun refreshSymbols(): List<OtcSymbol> = api.getSymbols()
        .filter { it.live != false }
        .sortedByDescending { it.payout?.value ?: -1.0 }

    suspend fun scanOne(symbol: OtcSymbol): PairScanResult {
        if (symbol.live == false || symbol.payout?.active == false) {
            return PairScanResult(symbol, ScanDataState.CLOSED, message = "Pair is not open")
                .also(onPairResult)
        }

        return try {
            val snapshot = api.getCandles(symbol.symbol, limit = 120)
            val completed = snapshot.candles.filter { it.complete }
            val latest = completed.lastOrNull()
            val nowSeconds = System.currentTimeMillis() / 1000L
            val ageSeconds = latest?.let { nowSeconds - (it.time + 60L) }

            val state = when {
                snapshot.payout?.active == false -> ScanDataState.CLOSED
                completed.size < 60 -> ScanDataState.INSUFFICIENT_DATA
                latest == null || ageSeconds == null || ageSeconds !in 0..120 ->
                    ScanDataState.STALE
                else -> ScanDataState.READY
            }
            PairScanResult(
                symbol = symbol,
                state = state,
                snapshot = snapshot,
                message = when (state) {
                    ScanDataState.READY -> "Verified completed candles"
                    ScanDataState.CLOSED -> "Pair is not open for trading"
                    ScanDataState.STALE -> "Latest completed candle is stale"
                    ScanDataState.INSUFFICIENT_DATA -> "Need at least 60 complete candles"
                    ScanDataState.ERROR -> null
                }
            ).also(onPairResult)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            PairScanResult(
                symbol = symbol,
                state = ScanDataState.ERROR,
                message = error.message ?: "Market data unavailable"
            ).also(onPairResult)
        }
    }

    /**
     * One pass through the current Quotex catalogue. Calls are sequential; OtcFeedApi
     * also spaces HTTP requests to stay below the documented free-tier rate ceiling.
     */
    suspend fun scanRound(
        symbols: List<OtcSymbol>,
        pauseBetweenPairsMillis: Long = 0L
    ): List<PairScanResult> {
        val results = mutableListOf<PairScanResult>()
        for ((index, symbol) in symbols.withIndex()) {
            val result = scanOne(symbol)
            results += result
            val providerDailyLimitReached = result.state == ScanDataState.ERROR &&
                result.message.orEmpty().let { message ->
                    message.contains("charts a day", ignoreCase = true) ||
                        message.contains("daily chart quota", ignoreCase = true)
                }
            if (providerDailyLimitReached) break
            if (pauseBetweenPairsMillis > 0L && index < symbols.lastIndex) {
                delay(pauseBetweenPairsMillis)
            }
        }
        return results
    }
}
