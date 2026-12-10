package com.example.quotexsignalpro

import kotlin.math.abs

enum class SetupSide { CALL, PUT, NONE }

data class SmartMoneyAnalysis(
    val side: SetupSide,
    val score: Int,
    val structure: String,
    val bos: Boolean,
    val choch: Boolean,
    val liquiditySweep: String,
    val fvgRetest: String,
    val zoneRetest: String,
    val emaTrend: String,
    val higherTimeframeBias: String,
    val rsi: Double?,
    val reasons: List<String>,
    val note: String
)

/**
 * Rule-based SMC/price-action research engine for completed 1-minute candles.
 *
 * Scores are confluence points, NOT win probabilities. Outputs are research candidates
 * only and must be backtested/forward-tested before any live trading use.
 */
class SmartMoneyAnalyzer {
    private data class Pivot(val index: Int, val price: Double)
    private data class Zone(val low: Double, val high: Double, val side: SetupSide)

    fun analyze(input: List<OtcCandle>): SmartMoneyAnalysis {
        val candles = input.filter { it.complete }.sortedBy { it.time }.takeLast(120)
        if (candles.size < 60) return unavailable("At least 60 completed 1-minute candles are required.")

        val last = candles.last()
        val highs = findPivots(candles, high = true)
        val lows = findPivots(candles, high = false)
        val lastHighs = highs.takeLast(2)
        val lastLows = lows.takeLast(2)

        val bullishStructure = lastHighs.size == 2 && lastLows.size == 2 &&
            lastHighs[1].price > lastHighs[0].price && lastLows[1].price > lastLows[0].price
        val bearishStructure = lastHighs.size == 2 && lastLows.size == 2 &&
            lastHighs[1].price < lastHighs[0].price && lastLows[1].price < lastLows[0].price
        val structure = when {
            bullishStructure -> "BULLISH HH/HL"
            bearishStructure -> "BEARISH LH/LL"
            else -> "RANGING / UNCLEAR"
        }

        val protectedHigh = highs.lastOrNull()?.price
        val protectedLow = lows.lastOrNull()?.price
        val bullishBreak = protectedHigh != null && last.close > protectedHigh
        val bearishBreak = protectedLow != null && last.close < protectedLow
        val bullishChoch = bearishStructure && bullishBreak
        val bearishChoch = bullishStructure && bearishBreak
        val bullishBos = bullishBreak && !bullishChoch
        val bearishBos = bearishBreak && !bearishChoch

        val bullishSweep = protectedLow != null && last.low < protectedLow && last.close > protectedLow
        val bearishSweep = protectedHigh != null && last.high > protectedHigh && last.close < protectedHigh
        val sweep = when {
            bullishSweep -> "SELL-SIDE SWEPT"
            bearishSweep -> "BUY-SIDE SWEPT"
            else -> "NONE"
        }

        val bullishFvg = findRecentFvg(candles, SetupSide.CALL)
        val bearishFvg = findRecentFvg(candles, SetupSide.PUT)
        val bullZone = findRecentOrderBlock(candles, SetupSide.CALL)
        val bearZone = findRecentOrderBlock(candles, SetupSide.PUT)
        val bullFvgRetest = bullishFvg?.let { wasRetested(candles, it) } == true
        val bearFvgRetest = bearishFvg?.let { wasRetested(candles, it) } == true
        val bullZoneRetest = bullZone?.let { wasRetested(candles, it) } == true
        val bearZoneRetest = bearZone?.let { wasRetested(candles, it) } == true

        val ema9 = ema(candles.map { it.close }, 9)
        val ema21 = ema(candles.map { it.close }, 21)
        val emaBull = ema9 != null && ema21 != null && ema9 > ema21 && last.close > ema9
        val emaBear = ema9 != null && ema21 != null && ema9 < ema21 && last.close < ema9
        val rsi = rsi(candles.map { it.close }, 14)

        val fiveMinute = candles.groupBy { it.time / 300L }.toSortedMap().values\n            .filter { group -> group.size == 5 && group.last().time - group.first().time == 240L }\n            .map { group ->
            OtcCandle(
                time = group.first().time,
                open = group.first().open,
                high = group.maxOf { it.high },
                low = group.minOf { it.low },
                close = group.last().close,
                complete = group.all { it.complete }
            )
        }.filter { it.complete }
        val htfFast = ema(fiveMinute.map { it.close }, 5)
        val htfSlow = ema(fiveMinute.map { it.close }, 9)
        val htfBull = htfFast != null && htfSlow != null && htfFast > htfSlow
        val htfBear = htfFast != null && htfSlow != null && htfFast < htfSlow
        val htfBias = when {
            htfBull -> "5M BULLISH"
            htfBear -> "5M BEARISH"
            else -> "5M NEUTRAL"
        }

        val callReasons = mutableListOf<String>()
        val putReasons = mutableListOf<String>()
        var callScore = 0
        var putScore = 0

        if (htfBull) { callScore += 15; callReasons += "5-minute bias bullish" }
        if (htfBear) { putScore += 15; putReasons += "5-minute bias bearish" }
        if (bullishStructure) { callScore += 15; callReasons += "Bullish HH/HL structure" }
        if (bearishStructure) { putScore += 15; putReasons += "Bearish LH/LL structure" }
        if (bullishBos || bullishChoch) {
            callScore += 15
            callReasons += if (bullishChoch) "Bullish CHoCH" else "Bullish BOS"
        }
        if (bearishBos || bearishChoch) {
            putScore += 15
            putReasons += if (bearishChoch) "Bearish CHoCH" else "Bearish BOS"
        }
        if (bullishSweep) { callScore += 20; callReasons += "Sell-side liquidity sweep" }
        if (bearishSweep) { putScore += 20; putReasons += "Buy-side liquidity sweep" }
        if (bullFvgRetest) { callScore += 15; callReasons += "Bullish FVG retest" }
        if (bearFvgRetest) { putScore += 15; putReasons += "Bearish FVG retest" }
        if (bullZoneRetest) { callScore += 10; callReasons += "Demand/order-block retest" }
        if (bearZoneRetest) { putScore += 10; putReasons += "Supply/order-block retest" }
        if (emaBull) { callScore += 10; callReasons += "EMA 9/21 bullish confirmation" }
        if (emaBear) { putScore += 10; putReasons += "EMA 9/21 bearish confirmation" }
        if (rsi != null && rsi in 50.0..68.0) { callScore += 5; callReasons += "RSI supports bullish momentum" }
        if (rsi != null && rsi in 32.0..50.0) { putScore += 5; putReasons += "RSI supports bearish momentum" }

        // Strict research gate: score alone is insufficient. Require aligned 5M bias,
        // a liquidity event or structure shift, a retest, and EMA direction agreement.
        val callEligible = callScore >= 70 && htfBull &&
            (bullishSweep || bullishChoch || bullishBos) &&
            (bullFvgRetest || bullZoneRetest) && emaBull
        val putEligible = putScore >= 70 && htfBear &&
            (bearishSweep || bearishChoch || bearishBos) &&
            (bearFvgRetest || bearZoneRetest) && emaBear

        val side = when {
            callEligible && !putEligible -> SetupSide.CALL
            putEligible && !callEligible -> SetupSide.PUT
            else -> SetupSide.NONE
        }
        val score = when (side) {
            SetupSide.CALL -> callScore
            SetupSide.PUT -> putScore
            SetupSide.NONE -> maxOf(callScore, putScore)
        }
        val reasons = when (side) {
            SetupSide.CALL -> callReasons
            SetupSide.PUT -> putReasons
            SetupSide.NONE -> listOf("Strict confirmation rules are not all satisfied.")
        }

        return SmartMoneyAnalysis(
            side = side,
            score = score.coerceIn(0, 100),
            structure = structure,
            bos = bullishBos || bearishBos,
            choch = bullishChoch || bearishChoch,
            liquiditySweep = sweep,
            fvgRetest = when {
                bullFvgRetest -> "BULLISH FVG RETEST"
                bearFvgRetest -> "BEARISH FVG RETEST"
                else -> "NONE"
            },
            zoneRetest = when {
                bullZoneRetest -> "DEMAND RETEST"
                bearZoneRetest -> "SUPPLY RETEST"
                else -> "NONE"
            },
            emaTrend = when {
                emaBull -> "BULLISH"
                emaBear -> "BEARISH"
                else -> "NEUTRAL"
            },
            higherTimeframeBias = htfBias,
            rsi = rsi,
            reasons = reasons,
            note = if (side == SetupSide.NONE) {
                "NO TRADE: strict confluence not found."
            } else {
                "RESEARCH CANDIDATE ONLY. Not a live trading instruction or win probability."
            }
        )
    }

    private fun findPivots(candles: List<OtcCandle>, high: Boolean): List<Pivot> {
        val result = mutableListOf<Pivot>()
        for (i in 2 until candles.size - 2) {
            val value = if (high) candles[i].high else candles[i].low
            val left = candles.subList(i - 2, i)
            val right = candles.subList(i + 1, i + 3)
            val isPivot = if (high) {
                left.all { value > it.high } && right.all { value >= it.high }
            } else {
                left.all { value < it.low } && right.all { value <= it.low }
            }
            if (isPivot) result += Pivot(i, value)
        }
        return result
    }

    private fun findRecentFvg(candles: List<OtcCandle>, side: SetupSide): Zone? {
        val start = (candles.size - 14).coerceAtLeast(2)
        for (i in candles.lastIndex - 1 downTo start) {
            val older = candles[i - 2]
            val newer = candles[i]
            val zone = when (side) {
                SetupSide.CALL -> if (newer.low > older.high) Zone(older.high, newer.low, side) else null
                SetupSide.PUT -> if (newer.high < older.low) Zone(newer.high, older.low, side) else null
                SetupSide.NONE -> null
            } ?: continue
            if (wasRetested(candles, zone, fromIndex = i + 1)) return zone
        }
        return null
    }

    private fun findRecentOrderBlock(candles: List<OtcCandle>, side: SetupSide): Zone? {
        val start = (candles.size - 10).coerceAtLeast(1)
        val averageBody = candles.takeLast(20).map { abs(it.close - it.open) }.average()
        for (i in candles.lastIndex - 2 downTo start) {
            val candle = candles[i]
            val next = candles[i + 1]
            val impulse = abs(next.close - next.open) >= averageBody * 1.25
            val opposing = when (side) {
                SetupSide.CALL -> candle.close < candle.open && next.close > next.open
                SetupSide.PUT -> candle.close > candle.open && next.close < next.open
                SetupSide.NONE -> false
            }
            if (impulse && opposing) {
                val zone = Zone(candle.low, candle.high, side)
                if (wasRetested(candles, zone, fromIndex = i + 2)) return zone
            }
        }
        return null
    }

    private fun wasRetested(candles: List<OtcCandle>, zone: Zone, fromIndex: Int = 0): Boolean {
        val start = fromIndex.coerceAtLeast(0).coerceAtMost(candles.lastIndex)
        for (i in start..candles.lastIndex) {
            val candle = candles[i]
            val intersects = candle.low <= zone.high && candle.high >= zone.low
            if (!intersects) continue
            if (zone.side == SetupSide.CALL && candle.close > (zone.low + zone.high) / 2.0) return true
            if (zone.side == SetupSide.PUT && candle.close < (zone.low + zone.high) / 2.0) return true
        }
        return false
    }

    private fun ema(values: List<Double>, period: Int): Double? {
        if (values.size < period) return null
        val multiplier = 2.0 / (period + 1.0)
        var result = values.take(period).average()
        for (value in values.drop(period)) result = (value - result) * multiplier + result
        return result
    }

    private fun rsi(values: List<Double>, period: Int): Double? {
        if (values.size <= period) return null
        var gains = 0.0
        var losses = 0.0
        for (i in values.size - period until values.size) {
            val change = values[i] - values[i - 1]
            if (change > 0) gains += change else losses -= change
        }
        if (losses == 0.0) return if (gains == 0.0) 50.0 else 100.0
        val relativeStrength = (gains / period) / (losses / period)
        return 100.0 - (100.0 / (1.0 + relativeStrength))
    }

    private fun unavailable(message: String) = SmartMoneyAnalysis(
        side = SetupSide.NONE,
        score = 0,
        structure = "UNAVAILABLE",
        bos = false,
        choch = false,
        liquiditySweep = "UNAVAILABLE",
        fvgRetest = "UNAVAILABLE",
        zoneRetest = "UNAVAILABLE",
        emaTrend = "UNAVAILABLE",
        higherTimeframeBias = "UNAVAILABLE",
        rsi = null,
        reasons = listOf(message),
        note = "NO TRADE: market data is insufficient."
    )
}
