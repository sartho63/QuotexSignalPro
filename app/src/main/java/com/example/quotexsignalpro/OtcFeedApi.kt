
package com.example.quotexsignalpro

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class OtcSymbol(
    val symbol: String,
    val name: String,
    val broker: String
)

data class OtcCandle(
    val time: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val complete: Boolean
)

class OtcFeedApi(
    private val apiKey: String
) {
    private val baseUrl = "https://otcfeed.com"

    private suspend fun get(path: String): JSONObject =
        withContext(Dispatchers.IO) {
            val connection =
                (URL("$baseUrl$path").openConnection() as HttpURLConnection)

            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
              if (apiKey.isNotBlank()) {
    connection.setRequestProperty(
        "Authorization", "Bearer $apiKey"
    )
}
                connection.setRequestProperty(
                    "Accept", "application/json"
                )

                val code = connection.responseCode
                val stream = if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }

                val body = stream.bufferedReader().use { it.readText() }

                if (code !in 200..299) {
                    throw Exception("OTCFeed HTTP $code: $body")
                }

                JSONObject(body)
            } finally {
                connection.disconnect()
            }
        }

    suspend fun getSymbols(): List<OtcSymbol> {
        val json = get("/v1/symbols")
        val array = json.optJSONArray("symbols")
            ?: throw Exception("Symbols data unavailable")

        return buildList {
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val broker = item.optString("broker", "")

                if (broker.equals("quotex", ignoreCase = true)) {
                    val symbol = item.optString("symbol", "")
                    if (symbol.isNotBlank()) {
                        add(
                            OtcSymbol(
                                symbol = symbol,
                                name = item.optString("name", symbol),
                                broker = broker
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun getCandles(
        symbol: String,
        limit: Int = 200
    ): List<OtcCandle> {
        require(symbol.matches(Regex("[A-Za-z0-9_.-]+"))) {
            "Invalid symbol"
        }

        val safeLimit = limit.coerceIn(1, 5000)
        val json = get(
            "/v1/candles?symbol=$symbol&tf=1m&limit=$safeLimit"
        )

        val array = json.optJSONArray("candles")
            ?: throw Exception("Candle data unavailable for $symbol")

        return buildList {
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)

                add(
                    OtcCandle(
                        time = item.optLong("time"),
                        open = item.optDouble("open", Double.NaN),
                        high = item.optDouble("high", Double.NaN),
                        low = item.optDouble("low", Double.NaN),
                        close = item.optDouble("close", Double.NaN),
                        complete = item.optBoolean("complete", false)
                    )
                )
            }
        }
    }
}
