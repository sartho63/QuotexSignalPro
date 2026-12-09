package com.example.quotexsignalpro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

data class Candle(val time: Long, val open: Double, val high: Double, val low: Double, val close: Double, val complete: Boolean)
data class Market(val symbol: String, val name: String, val live: Boolean)
data class Signal(val side: String, val confidence: Int, val reason: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { SignalScreen() } }
    }
}

private fun getJson(path: String): JSONObject {
    val connection = (URL("https://otcfeed.com$path").openConnection() as HttpURLConnection)
    connection.connectTimeout = 10000
    connection.readTimeout = 12000
    connection.requestMethod = "GET"
    return try {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream.bufferedReader().use { it.readText() }
        if (code !in 200..299) throw IllegalStateException("Provider HTTP $code: $body")
        JSONObject(body)
    } finally { connection.disconnect() }
}

private suspend fun loadMarkets(): List<Market> = withContext(Dispatchers.IO) {
    val json = getJson("/v1/symbols")
    val array = json.optJSONArray("symbols") ?: return@withContext emptyList()
    buildList {
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val broker = item.optString("broker", "quotex")
            if (broker.equals("quotex", true) || item.optString("symbol").endsWith("_otc")) {
                add(Market(item.optString("symbol"), item.optString("name", item.optString("symbol")), item.optBoolean("live")))
            }
        }
    }.distinctBy { it.symbol }.sortedBy { it.symbol }
}

private suspend fun loadCandles(symbol: String): List<Candle> = withContext(Dispatchers.IO) {
    val json = getJson("/v1/candles?symbol=$symbol&tf=1m&limit=120")
    val array = json.optJSONArray("candles") ?: return@withContext emptyList()
    buildList {
        for (i in 0 until array.length()) {
            val c = array.getJSONObject(i)
            add(Candle(c.optLong("time"), c.optDouble("open"), c.optDouble("high"),
                c.optDouble("low"), c.optDouble("close"), c.optBoolean("complete", true)))
        }
    }.filter { it.complete }.sortedBy { it.time }
}

private fun ema(values: List<Double>, period: Int): Double? {
    if (values.size < period) return null
    val alpha = 2.0 / (period + 1)
    var result = values.take(period).average()
    for (v in values.drop(period)) result = alpha * v + (1 - alpha) * result
    return result
}

private fun rsi(values: List<Double>, period: Int = 14): Double? {
    if (values.size <= period) return null
    val changes = values.zipWithNext { a, b -> b - a }
    val recent = changes.takeLast(period)
    val gain = recent.filter { it > 0 }.sum() / period
    val loss = recent.filter { it < 0 }.sumOf { abs(it) } / period
    if (loss == 0.0) return 100.0
    return 100.0 - (100.0 / (1.0 + gain / loss))
}

private fun analyze(candles: List<Candle>): Signal {
    if (candles.size < 35) return Signal("NO TRADE", 0, "Not enough completed candles")
    val closes = candles.map { it.close }
    val fast = ema(closes, 9) ?: return Signal("NO TRADE", 0, "EMA data unavailable")
    val slow = ema(closes, 21) ?: return Signal("NO TRADE", 0, "EMA data unavailable")
    val r = rsi(closes) ?: return Signal("NO TRADE", 0, "RSI data unavailable")
    val bullish = fast > slow && r in 52.0..70.0 && closes.last() > closes[closes.lastIndex - 1]
    val bearish = fast < slow && r in 30.0..48.0 && closes.last() < closes[closes.lastIndex - 1]
    return when {
        bullish -> Signal("BUY", 65, "EMA 9 above EMA 21; RSI ${"%.1f".format(r)}; last close rising")
        bearish -> Signal("SELL", 65, "EMA 9 below EMA 21; RSI ${"%.1f".format(r)}; last close falling")
        else -> Signal("NO TRADE", 0, "Indicators are mixed or market is ranging")
    }
}

@Composable
private fun SignalScreen() {
    var markets by remember { mutableStateOf<List<Market>>(emptyList()) }
    var selected by remember { mutableStateOf("") }
    var candles by remember { mutableStateOf<List<Candle>>(emptyList()) }
    var status by remember { mutableStateOf("Connecting to free market-data evaluation feed…") }
    var loading by remember { mutableStateOf(false) }
    val signal = remember(candles) { analyze(candles) }

    LaunchedEffect(Unit) {
        while (true) {
            try {
                markets = loadMarkets()
                if (selected.isBlank() && markets.isNotEmpty()) selected = markets.first().symbol
                status = if (markets.isEmpty()) "No Quotex OTC symbols returned" else "Feed connected · ${markets.size} symbols listed"
            } catch (e: Exception) { status = e.message ?: "Market list unavailable" }
            delay(60_000)
        }
    }
    LaunchedEffect(selected) {
        if (selected.isBlank()) return@LaunchedEffect
        while (true) {
            loading = true
            try {
                candles = loadCandles(selected)
                status = "Updated · ${candles.size} completed 1-minute candles"
            } catch (e: Exception) { status = e.message ?: "Candle data unavailable" }
            loading = false
            delay(20_000)
        }
    }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text("QUOTEX SIGNAL PRO", style = MaterialTheme.typography.headlineSmall)
            Text("Free-feed prototype · 1-minute analysis", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("MARKET", style = MaterialTheme.typography.labelMedium)
                    Text(selected.ifBlank { "Loading…" }, style = MaterialTheme.typography.titleLarge)
                    Text(status, style = MaterialTheme.typography.bodySmall)
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            Spacer(Modifier.height(12.dp))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("SIGNAL", style = MaterialTheme.typography.labelMedium)
                    Text(signal.side, style = MaterialTheme.typography.headlineMedium)
                    Text(if (signal.side == "NO TRADE") "Setup score: —" else "Heuristic setup score: ${signal.confidence}% (not win probability)")
                    Spacer(Modifier.height(6.dp))
                    Text(signal.reason, style = MaterialTheme.typography.bodyMedium)
                    Text("Signals are experimental, not a guarantee of profit.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Available OTC pairs (${markets.size})", style = MaterialTheme.typography.titleMedium)
            LazyColumn {
                items(markets) { market ->
                    ListItem(
                        headlineContent = { Text(market.name) },
                        supportingContent = { Text(market.symbol + if (market.live) " · live" else " · not marked live") },
                        modifier = Modifier.clickable { selected = market.symbol }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}
