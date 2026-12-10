package com.example.quotexsignalpro

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.launch

private val Bg = Color(0xFF080E18)
private val Panel = Color(0xFF111C2B)
private val Panel2 = Color(0xFF172538)
private val Mint = Color(0xFF36D6A0)
private val Red = Color(0xFFFF647C)
private val Muted = Color(0xFF91A2B8)
private val White = Color(0xFFF3F7FC)
private const val CHANNEL_ID = "signal_alerts"

class MainActivity : ComponentActivity() {
    private val requestPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannel()
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { SignalProApp(this) }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Trading signal alerts", NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "Alerts when a verified high-confidence signal is available" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

data class PairRow(val symbol: String, val status: String = "Waiting for verified data")

@Composable
fun SignalProApp(context: Context) {
    var soundOn by remember { mutableStateOf(true) }
    var vibrationOn by remember { mutableStateOf(true) }
    var selectedTab by remember { mutableStateOf("Scanner") }
    var lastAlert by remember { mutableStateOf("No verified signal yet") }
    var scanRunning by remember { mutableStateOf(false) }
    var scanMessage by remember { mutableStateOf("Connect your OTCFeed key, then start a manual scan.") }
    var scanResults by remember { mutableStateOf<List<PairScanResult>>(emptyList()) }
    var analysisResults by remember { mutableStateOf<Map<String, SmartMoneyAnalysis>>(emptyMap()) }
    var scanTotal by remember { mutableStateOf(0) }
    var scannedCount by remember { mutableStateOf(0) }
    val scanScope = rememberCoroutineScope()
    val keyStore = remember(context) { SecureApiKeyStore(context) }
    val dailyQuota = remember(context) { OtcDailyQuota(context) }
    var quotaStatus by remember { mutableStateOf(dailyQuota.status()) }
    val selectionPrefs = remember(context) {
        context.getSharedPreferences("pair_selection", Context.MODE_PRIVATE)
    }
    var selectedPairIds by remember {
        mutableStateOf(selectionPrefs.getStringSet("selected_symbols", emptySet())?.toSet() ?: emptySet())
    }
    var availableSymbols by remember { mutableStateOf<List<OtcSymbol>>(emptyList()) }
    var showPairPicker by remember { mutableStateOf(false) }
    var loadingSymbols by remember { mutableStateOf(false) }
    val pairs = remember {
        listOf("EUR/USD OTC", "GBP/USD OTC", "USD/JPY OTC", "AUD/USD OTC",
            "USD/CAD OTC", "EUR/GBP OTC", "NZD/USD OTC", "EUR/JPY OTC")
            .map { PairRow(it) }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Bg, surface = Panel, primary = Mint,
            onBackground = White, onSurface = White
        )
    ) {
        Column(
            Modifier.fillMaxSize().background(Bg).statusBarsPadding()
                .navigationBarsPadding().padding(horizontal = 18.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).background(Mint.copy(alpha = .14f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center) {
                    Text("QP", color = Mint, fontWeight = FontWeight.Black, fontSize = 17.sp)
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text("QUOTEX SIGNAL PRO", color = White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("ADVANCED • STRICT MODE", color = Muted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                }
                Box(Modifier.background(Color(0xFF17372F), CircleShape).padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text("● OTC DATA", color = Mint, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard("MARKET", "OTC", Modifier.weight(1f))
                StatCard("TIMEFRAME", "1 MIN", Modifier.weight(1f))
                StatCard("MODE", "STRICT", Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = Panel),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("BEST OPPORTUNITY", color = Muted, fontSize = 10.sp, letterSpacing = 1.3.sp,
                            modifier = Modifier.weight(1f))
                        Text("● SCANNER READY", color = Mint, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(15.dp))
                    Text("NO TRADE", color = White, fontSize = 29.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(5.dp))
                    Text("Waiting for verified OTC candle data", color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(color = Color(0xFF26364B))
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MiniMetric("CONFLUENCE", "—")
                        MiniMetric("EXPIRY", "1 MIN")
                        MiniMetric("DATA QUALITY", "NOT READY")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (selectedTab == "Settings") "API CONNECTION" else "SMART PAIR SCANNER",
                    color = White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                if (selectedTab != "Settings") Text("AUTO RANKING", color = Muted, fontSize = 9.sp)
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (selectedTab == "Settings") {
                    item { ApiSettingsPanel(context, dailyQuota) { quotaStatus = dailyQuota.status() } }
                } else if (selectedTab == "Indicators") {
                    item {
                        Text(
                            "Active research checks: EMA 9/21, RSI 14, 1-minute market structure, BOS, CHoCH, liquidity sweeps, FVG retests, order-block retests and derived 5-minute bias. MACD, ADX and other indicators are not implemented yet.",
                            color = Muted, fontSize = 11.sp,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                        )
                    }
                } else if (selectedTab == "History") {
                    item {
                        Text(
                            "Signal history will appear after verified market data is connected.",
                            color = Muted, fontSize = 11.sp,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                        )
                    }
                } else {
                    item {
                        Column(
                            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("LIVE DATA SCAN", color = White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text(
                                        if (scanTotal > 0) "$scannedCount / $scanTotal pairs checked"
                                        else "Manual scan, one request at a time",
                                        color = Muted, fontSize = 10.sp
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (!scanRunning) {
                                            val savedKey = keyStore.read()
                                            if (savedKey.isNullOrBlank()) {
                                                scanMessage = "API key missing. Open Settings and save your OTCFeed key."
                                            } else {
                                                scanRunning = true
                                                scanResults = emptyList()
                                                analysisResults = emptyMap()
                                                scannedCount = 0
                                                scanTotal = 0
                                                scanMessage = "Loading the active Quotex pair list..."
                                                scanScope.launch {
                                                    try {
                                                        val analyzer = SmartMoneyAnalyzer()
                                                        val scanner = OtcRotationScanner(OtcFeedApi(savedKey, dailyQuota)) { result ->
                                                            scanResults = scanResults.filterNot {
                                                                it.symbol.symbol == result.symbol.symbol
                                                            } + result
                                                            if (result.state == ScanDataState.READY && result.snapshot != null) {
                                                                analysisResults = analysisResults +
                                                                    (result.symbol.symbol to analyzer.analyze(result.snapshot.candles))
                                                            }
                                                            scannedCount = scanResults.size
                                                        }
                                                        val rankedSymbols = scanner.refreshSymbols()
                                                        val chosenSymbols = if (selectedPairIds.isEmpty()) {
                                                            rankedSymbols.take(OtcDailyQuota.DAILY_LIMIT)
                                                        } else {
                                                            rankedSymbols.filter { it.symbol in selectedPairIds }
                                                        }
                                                        val symbols = chosenSymbols
                                                            .filterNot { dailyQuota.hasUsed(it.symbol) }
                                                            .take(dailyQuota.status().remaining)
                                                        scanTotal = symbols.size
                                                        if (dailyQuota.status().remaining == 0) {
                                                            scanMessage = "Daily Free Plan chart limit reached (5/5). New charts will be available after the provider daily reset."
                                                        } else if (symbols.isEmpty()) {
                                                            scanMessage = "No unused active Quotex pairs are available today."
                                                        } else {
                                                            scanMessage = "Scanning your selected ${symbols.size.coerceAtMost(5)} pairs sequentially. No more than five new charts will be requested today."
                                                            scanner.scanRound(symbols)
                                                            val ready = scanResults.count { it.state == ScanDataState.READY }
                                                            val candidates = analysisResults.values.count { it.side != SetupSide.NONE }
                                                            quotaStatus = dailyQuota.status()
                                                            scanMessage = "Scan complete: $ready data-ready, $candidates SMC research candidates. Daily charts used: ${quotaStatus.used}/5. Research only."
                                                        }
                                                    } catch (error: Exception) {
                                                        scanMessage = error.message ?: "Scan failed. Check your connection and API plan."
                                                    } finally {
                                                        quotaStatus = dailyQuota.status()
                                                        scanRunning = false
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    enabled = !scanRunning,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    if (scanRunning) {
                                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                    } else {
                                        Text("SCAN PAIRS", fontSize = 10.sp)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(
                                    onClick = {
                                        val savedKey = keyStore.read()
                                        if (savedKey.isNullOrBlank()) {
                                            scanMessage = "Save your OTCFeed API key in Settings first."
                                        } else {
                                            loadingSymbols = true
                                            scanScope.launch {
                                                try {
                                                    val ranked = OtcRotationScanner(OtcFeedApi(savedKey, dailyQuota)).refreshSymbols()
                                                    availableSymbols = ranked
                                                    if (selectedPairIds.isEmpty()) {
                                                        selectedPairIds = ranked.take(OtcDailyQuota.DAILY_LIMIT).map { it.symbol }.toSet()
                                                        selectionPrefs.edit().putStringSet("selected_symbols", selectedPairIds).apply()
                                                    }
                                                    showPairPicker = true
                                                } catch (error: Exception) {
                                                    scanMessage = error.message ?: "Could not load Quotex pairs."
                                                } finally {
                                                    loadingSymbols = false
                                                }
                                            }
                                        }
                                    },
                                    enabled = !loadingSymbols && !scanRunning,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    if (loadingSymbols) CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp)
                                    else Text("SELECT PAIRS", fontSize = 10.sp)
                                }
                                Text("Selected: ${selectedPairIds.size.coerceAtMost(5)}/5", color = Muted, fontSize = 10.sp)
                            }
                            if (scanRunning && scanTotal > 0) {
                                LinearProgressIndicator(
                                    progress = { scannedCount.toFloat() / scanTotal.toFloat() },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Text(scanMessage, color = Muted, fontSize = 10.sp)
                            Text("OTCFeed daily charts: ${quotaStatus.used}/5 used • ${quotaStatus.remaining} left (UTC counter)", color = if (quotaStatus.remaining > 0) Mint else Red, fontSize = 10.sp)
                        }
                    }
                    if (scanResults.isEmpty()) {
                        items(pairs) { pair ->
                            PairStatusRow(pair.symbol, "NOT SCANNED", Muted)
                        }
                    } else {
                        items(scanResults, key = { it.symbol.symbol }) { result ->
                            val status = when (result.state) {
                                ScanDataState.READY -> "DATA READY"
                                ScanDataState.CLOSED -> "CLOSED"
                                ScanDataState.STALE -> "STALE"
                                ScanDataState.INSUFFICIENT_DATA -> "NOT ENOUGH DATA"
                                ScanDataState.ERROR -> "ERROR"
                            }
                            val tint = if (result.state == ScanDataState.READY) Mint else Muted
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                PairStatusRow(result.symbol.name, status, tint)
                                if (result.state == ScanDataState.ERROR) {
                                    Text(
                                        result.message ?: "Unknown data error. Check connection and OTCFeed plan.",
                                        color = Red,
                                        fontSize = 10.sp,
                                        modifier = Modifier.padding(start = 42.dp, end = 8.dp)
                                    )
                                }
                                if (result.state == ScanDataState.READY) {
                                    analysisResults[result.symbol.symbol]?.let { analysis ->
                                        AnalysisSummaryRow(analysis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SettingPill("🔔 Sound", soundOn, Modifier.weight(1f)) { soundOn = !soundOn }
                SettingPill("📳 Vibration", vibrationOn, Modifier.weight(1f)) { vibrationOn = !vibrationOn }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("Scanner", "Indicators", "History", "Settings").forEach { tab ->
                    Text(
                        tab, color = if (selectedTab == tab) Mint else Muted,
                        fontSize = 11.sp, fontWeight = if (selectedTab == tab) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.clickable { selectedTab = tab }.padding(7.dp)
                    )
                }
            }
            if (showPairPicker) {
                AlertDialog(
                    onDismissRequest = { showPairPicker = false },
                    title = { Text("Choose up to 5 OTC pairs") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Only selected pairs will be scanned. Each new chart uses one of your five daily Free Plan requests.",
                                color = Muted, fontSize = 11.sp
                            )
                            Text("Selected: ${selectedPairIds.size}/5", color = Mint, fontWeight = FontWeight.Bold)
                            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                                items(availableSymbols, key = { it.symbol }) { symbol ->
                                    val checked = symbol.symbol in selectedPairIds
                                    Row(
                                        Modifier.fillMaxWidth().clickable {
                                            selectedPairIds = if (checked) {
                                                selectedPairIds - symbol.symbol
                                            } else if (selectedPairIds.size < OtcDailyQuota.DAILY_LIMIT) {
                                                selectedPairIds + symbol.symbol
                                            } else {
                                                selectedPairIds
                                            }
                                            selectionPrefs.edit().putStringSet("selected_symbols", selectedPairIds).apply()
                                        }.padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { next ->
                                                selectedPairIds = if (next && selectedPairIds.size < OtcDailyQuota.DAILY_LIMIT) {
                                                    selectedPairIds + symbol.symbol
                                                } else if (!next) {
                                                    selectedPairIds - symbol.symbol
                                                } else selectedPairIds
                                                selectionPrefs.edit().putStringSet("selected_symbols", selectedPairIds).apply()
                                            }
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(symbol.name, color = White, fontSize = 12.sp)
                                            Text(
                                                "Payout: ${symbol.payout?.value?.let { String.format("%.0f", it) + "%" } ?: "N/A"}",
                                                color = Muted, fontSize = 10.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showPairPicker = false }) { Text("DONE") }
                    }
                )
            }
            if (selectedTab == "Scanner") {
                Text(
                    "Sound: ${if (soundOn) "On" else "Off"}  •  Vibration: ${if (vibrationOn) "On" else "Off"}",
                    color = Muted, fontSize = 10.sp, modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }
    }
}



@Composable
private fun ApiSettingsPanel(context: Context, dailyQuota: OtcDailyQuota, onQuotaChanged: () -> Unit) {
    val keyStore = remember(context) { SecureApiKeyStore(context) }
    val scope = rememberCoroutineScope()
    var apiKeyInput by remember { mutableStateOf("") }
    var hasSavedKey by remember { mutableStateOf(keyStore.read() != null) }
    var isTesting by remember { mutableStateOf(false) }
    var isTestingCandles by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("Add your OTCFeed API key to test the connection.") }
    var isConnected by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp))
            .border(1.dp, Color(0xFF26364B), RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("OTCFEED API KEY", color = White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text("Free Plan chart quota: ${dailyQuota.status().used}/5 used, ${dailyQuota.status().remaining} remaining today (UTC counter).", color = Mint, fontSize = 11.sp)
        Text(
            "Your key is encrypted on this Android device using Android Keystore. It is never shown after saving.",
            color = Muted, fontSize = 11.sp
        )
        OutlinedTextField(
            value = apiKeyInput,
            onValueChange = { apiKeyInput = it; isConnected = false },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Paste API key") },
            placeholder = { Text("OTCFeed API key") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password),
            enabled = !isTesting
        )
        if (hasSavedKey) {
            Text("A key is saved on this device.", color = Mint, fontSize = 11.sp)
        } else {
            Text("No API key saved yet.", color = Muted, fontSize = 11.sp)
        }
        Button(
            onClick = {
                val value = apiKeyInput.trim()
                if (value.isBlank()) {
                    statusMessage = "Enter your API key first."
                    isConnected = false
                } else {
                    try {
                        keyStore.save(value)
                        apiKeyInput = ""
                        hasSavedKey = true
                        isConnected = false
                        statusMessage = "API key saved securely on this device."
                    } catch (error: Exception) {
                        statusMessage = error.message ?: "Could not save API key."
                        isConnected = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isTesting && apiKeyInput.isNotBlank()
        ) { Text("Save API Key") }

        OutlinedButton(
            onClick = {
                val savedKey = keyStore.read()
                if (savedKey.isNullOrBlank()) {
                    statusMessage = "Save your API key before testing the connection."
                    isConnected = false
                } else {
                    isTesting = true
                    isConnected = false
                    statusMessage = "Connecting to OTCFeed..."
                    scope.launch {
                        try {
                            val symbols = OtcFeedApi(savedKey, dailyQuota).getSymbols()
                            isConnected = true
                            statusMessage = "Connected. ${symbols.size} Quotex symbols received."
                        } catch (error: Exception) {
                            isConnected = false
                            statusMessage = error.message ?: "Connection test failed."
                        } finally {
                            isTesting = false
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = hasSavedKey && !isTesting
        ) {
            if (isTesting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = Mint
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(if (isTesting) "Testing..." else "Test Connection")
        }

        OutlinedButton(
            onClick = {
                val savedKey = keyStore.read()
                if (savedKey.isNullOrBlank()) {
                    statusMessage = "Save your API key before testing candle data."
                } else {
                    isTestingCandles = true
                    statusMessage = "Checking one Quotex symbol's candle data..."
                    scope.launch {
                        try {
                            val api = OtcFeedApi(savedKey, dailyQuota)
                            if (dailyQuota.status().remaining <= 0) {
                                throw OtcFeedException(403, "Daily Free Plan chart limit reached (5/5).")
                            }
                            val symbol = api.getSymbols().firstOrNull { it.live != false && !dailyQuota.hasUsed(it.symbol) }
                                ?: throw OtcFeedException(null, "No unused active chart is available today.")
                            val snapshot = api.getCandles(symbol.symbol, limit = 120)
                            val completed = snapshot.candles.filter { it.complete }
                            val latest = completed.lastOrNull()
                            val ageSeconds = latest?.let {
                                System.currentTimeMillis() / 1000L - (it.time + 60L)
                            }
                            statusMessage = when {
                                snapshot.candles.isEmpty() ->
                                    "Candle endpoint responded, but no valid OHLC candles were parsed."
                                completed.size < 60 ->
                                    "Candle data received for ${symbol.name}, but only ${completed.size} completed candles were found. Need 60+."
                                latest == null || ageSeconds == null || ageSeconds !in 0..120 ->
                                    "Candles received for ${symbol.name}, but the latest completed candle is stale."
                                else ->
                                    "Candle test passed: ${symbol.name}. ${snapshot.candles.size} candles received, ${completed.size} completed. Latest completed candle age: ${ageSeconds}s."
                            }
                        } catch (error: Exception) {
                            statusMessage = error.message ?: "Candle data test failed."
                        } finally {
                            onQuotaChanged()
                            isTestingCandles = false
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = hasSavedKey && !isTesting && !isTestingCandles
        ) {
            if (isTestingCandles) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = Mint
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(if (isTestingCandles) "Testing Candle Data..." else "Test Candle Data")
        }

        Text(
            statusMessage,
            color = if (isConnected) Mint else Muted,
            fontSize = 11.sp
        )

        TextButton(
            onClick = {
                keyStore.clear()
                apiKeyInput = ""
                hasSavedKey = false
                isConnected = false
                statusMessage = "Saved API key removed from this device."
            },
            enabled = hasSavedKey && !isTesting,
            modifier = Modifier.align(Alignment.End)
        ) {
            Text("Remove Saved Key", color = Red)
        }

        Text(
            "Test Connection checks only the symbol list. Test Candle Data consumes one of your five daily charts. The scanner automatically skips charts already requested today.",
            color = Muted, fontSize = 10.sp
        )
    }
}

@Composable
private fun PairStatusRow(symbol: String, status: String, tint: Color) {
    Row(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp))
            .border(1.dp, Color(0xFF1B2A3D), RoundedCornerShape(14.dp))
            .padding(horizontal = 13.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(30.dp).background(Panel2, CircleShape), contentAlignment = Alignment.Center) {
            Text(symbol.take(1), color = Mint, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Text(symbol, color = White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
            modifier = Modifier.weight(1f))
        Text(status, color = tint, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}


@Composable
private fun AnalysisSummaryRow(analysis: SmartMoneyAnalysis) {
    val sideLabel = when (analysis.side) {
        SetupSide.CALL -> "CALL RESEARCH CANDIDATE"
        SetupSide.PUT -> "PUT RESEARCH CANDIDATE"
        SetupSide.NONE -> "NO TRADE"
    }
    val sideColor = when (analysis.side) {
        SetupSide.CALL -> Mint
        SetupSide.PUT -> Red
        SetupSide.NONE -> Muted
    }
    Column(
        Modifier.fillMaxWidth().padding(start = 42.dp)
            .background(Panel2, RoundedCornerShape(12.dp)).padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(sideLabel, color = sideColor, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            Text("CONFLUENCE ${analysis.score}/100", color = White, fontSize = 9.sp)
        }
        Text(
            "${analysis.structure} • ${analysis.higherTimeframeBias} • EMA ${analysis.emaTrend}",
            color = Muted, fontSize = 9.sp
        )
        Text(
            "Liquidity: ${analysis.liquiditySweep} • FVG: ${analysis.fvgRetest}",
            color = Muted, fontSize = 9.sp
        )
        Text(
            analysis.reasons.take(3).joinToString(" • "),
            color = White, fontSize = 9.sp
        )
        Text(
            "Research only. Score is not a win probability.",
            color = Red, fontSize = 8.sp
        )
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.background(Panel, RoundedCornerShape(13.dp)).padding(11.dp)) {
        Text(label, color = Muted, fontSize = 8.sp, letterSpacing = 1.sp)
        Spacer(Modifier.height(5.dp))
        Text(value, color = White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
private fun MiniMetric(label: String, value: String) {
    Column {
        Text(label, color = Muted, fontSize = 8.sp)
        Spacer(Modifier.height(4.dp))
        Text(value, color = White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    }
}

@Composable
private fun SettingPill(label: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.background(if (enabled) Color(0xFF17372F) else Panel, RoundedCornerShape(12.dp))
            .clickable { onClick() }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(label, color = if (enabled) Mint else Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

/*
 * Signal engine integration contract:
 * Never emit BUY/SELL without verified OHLC candle data.
 * A real feed adapter and out-of-sample validation must be added before enabling signals.
 * A score is not a calibrated probability and must never be labelled as a win probability.
 */
