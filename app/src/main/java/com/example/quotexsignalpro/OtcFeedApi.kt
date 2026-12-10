package com.example.quotexsignalpro

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.util.concurrent.atomic.AtomicLong

data class OtcPayout(
    val value: Double?,
    val active: Boolean?,
    val at: Long?
)

data class OtcSymbol(
    val symbol: String,
    val name: String,
    val broker: String,
    val live: Boolean?,
    val payout: OtcPayout?
)

data class OtcCandle(
    val time: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val complete: Boolean
)

data class OtcMarketSnapshot(
    val symbol: String,
    val candles: List<OtcCandle>,
    val payout: OtcPayout?,
    val receivedAtMillis: Long
)

class OtcFeedException(val httpCode: Int?, message: String) : Exception(message)

class OtcFeedApi(private val apiKey: String, private val dailyQuota: OtcDailyQuota) {
    private val baseUrl = "https://otcfeed.com"
    private val lastRequestAt = AtomicLong(0L)

    // 1.25 seconds spaces requests at no more than 48/minute, below the free-plan cap.
    private suspend fun paceRequests() {
        val minimumSpacing = 1_250L
        val now = System.currentTimeMillis()
        val previous = lastRequestAt.getAndSet(now)
        val wait = minimumSpacing - (now - previous)
        if (previous > 0L && wait > 0L) delay(wait)
        lastRequestAt.set(System.currentTimeMillis())
    }

    private suspend fun get(path: String): JSONObject {
        paceRequests()
        return withContext(Dispatchers.IO) {
            val connection = URL("$baseUrl$path").openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = 10_000
                connection.readTimeout = 12_000
                connection.setRequestProperty("Accept", "application/json")
                if (apiKey.isNotBlank()) {
                    connection.setRequestProperty("Authorization", "Bearer $apiKey")
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    val safeBody = body
                        .replace(apiKey, "[redacted]")
                        .replace(Regex("\\s+"), " ")
                        .take(240)
                    val message = when (code) {
                        401 -> "API key invalid or expired. Check your OTCFeed key."
                        429 -> "OTCFeed rate limit reached. Scanner will pause before retrying."
                        400 -> "OTCFeed rejected the request: $safeBody"
                        403 -> if (safeBody.isNotBlank()) "OTCFeed access denied (403): $safeBody" else "OTCFeed access denied (403)."
                        else -> if (safeBody.isNotBlank()) "OTCFeed server error ($code): $safeBody" else "OTCFeed server error ($code)."
                    }
                    throw OtcFeedException(code, message)
                }

                val json = try {
                    JSONObject(body)
                } catch (_: Exception) {
                    throw OtcFeedException(code, "OTCFeed returned invalid JSON.")
                }
                if (json.has("ok") && !json.optBoolean("ok", true)) {
                    throw OtcFeedException(code, json.optString("error", "OTCFeed request failed."))
                }
                json
            } catch (error: OtcFeedException) {
                throw error
            } catch (error: Exception) {
                throw OtcFeedException(null, error.message ?: "Could not connect to OTCFeed.")
            } finally {
                connection.disconnect()
            }
        }
    }

    suspend fun getSymbols(): List<OtcSymbol> {
        val json = get("/v1/symbols")
        val array = json.optJSONArray("symbols")
            ?: throw OtcFeedException(null, "Symbols list is missing from OTCFeed response.")

        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val broker = item.optString("broker", "")
                val symbol = item.optString("symbol", "")
                if (broker.equals("quotex", ignoreCase = true) && symbol.isNotBlank()) {
                    add(
                        OtcSymbol(
                            symbol = symbol,
                            name = item.optString("name", symbol),
                            broker = broker,
                            live = if (item.has("live")) item.optBoolean("live") else null,
                            payout = item.optJSONObject("payout")?.toPayout()
                        )
                    )
                }
            }
        }.distinctBy { it.symbol }.sortedBy { it.name }
    }

    suspend fun getCandles(symbol: String, limit: Int = 120): OtcMarketSnapshot {
        require(symbol.matches(Regex("[A-Za-z0-9_.-]+"))) { "Invalid OTC symbol." }
        when (val reservation = dailyQuota.reserve(symbol)) {
            is QuotaReservation.AlreadyUsed -> throw OtcFeedException(
                null, "This chart was already requested today. It will not be requested again."
            )
            is QuotaReservation.LimitReached -> throw OtcFeedException(
                403, "OTCFeed daily chart quota is exhausted (${reservation.status.used}/${reservation.status.limit})."
            )
            is QuotaReservation.Reserved -> Unit
        }
        val safeLimit = limit.coerceIn(60, 500)
        val encodedSymbol = URLEncoder.encode(symbol, Charsets.UTF_8.name())
        val json = try {
            get("/v1/candles?symbol=$encodedSymbol&tf=1m&limit=$safeLimit")
        } catch (error: OtcFeedException) {
            val detail = error.message.orEmpty()
            if (error.httpCode == 403 &&
                (detail.contains("charts a day", ignoreCase = true) ||
                 detail.contains("free plan", ignoreCase = true) && detail.contains("chart", ignoreCase = true))
            ) {
                dailyQuota.markProviderLimitReached()
            }
            throw error
        }
        val array = json.optJSONArray("candles")
            ?: throw OtcFeedException(null, "Candle data is missing for $symbol.")

        val candles = buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val candle = OtcCandle(
                    time = item.optLong("time", 0L),
                    open = item.optDouble("open", Double.NaN),
                    high = item.optDouble("high", Double.NaN),
                    low = item.optDouble("low", Double.NaN),
                    close = item.optDouble("close", Double.NaN),
                    complete = item.optBoolean("complete", false)
                )
                if (candle.time > 0L && candle.open.isFinite() && candle.high.isFinite() &&
                    candle.low.isFinite() && candle.close.isFinite() &&
                    candle.high >= maxOf(candle.open, candle.close) &&
                    candle.low <= minOf(candle.open, candle.close) && candle.high >= candle.low
                ) add(candle)
            }
        }.sortedBy { it.time }.distinctBy { it.time }

        return OtcMarketSnapshot(
            symbol = json.optString("symbol", symbol),
            candles = candles,
            payout = json.optJSONObject("payout")?.toPayout(),
            receivedAtMillis = System.currentTimeMillis()
        )
    }

    private fun JSONObject.toPayout() = OtcPayout(
        value = if (has("value") && !isNull("value")) optDouble("value") else null,
        active = if (has("active")) optBoolean("active") else null,
        at = if (has("at") && !isNull("at")) optLong("at") else null
    )
}
