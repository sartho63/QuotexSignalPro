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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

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
                    Text("● OFFLINE DATA", color = Mint, fontSize = 9.sp, fontWeight = FontWeight.Bold)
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
                        MiniMetric("CONFIDENCE", "—")
                        MiniMetric("EXPIRY", "1 MIN")
                        MiniMetric("DATA QUALITY", "NOT READY")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("SMART PAIR SCANNER", color = White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.weight(1f))
                Text("AUTO RANKING", color = Muted, fontSize = 9.sp)
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(pairs) { pair ->
                    Row(
                        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp))
                            .border(1.dp, Color(0xFF1B2A3D), RoundedCornerShape(14.dp))
                            .padding(horizontal = 13.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(30.dp).background(Panel2, CircleShape), contentAlignment = Alignment.Center) {
                            Text(pair.symbol.take(1), color = Mint, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(pair.symbol, color = White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
                            modifier = Modifier.weight(1f))
                        Text("WAITING", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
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
            if (selectedTab != "Scanner") {
                Text(
                    when (selectedTab) {
                        "Indicators" -> "EMA • RSI • MACD • ADX • DMI • ATR • Bollinger • Stochastic • CCI • VWAP • SAR • Supertrend • Ichimoku • Williams %R"
                        "History" -> "Signal history will appear after verified market data is connected."
                        else -> "Sound: ${if (soundOn) "On" else "Off"}  •  Vibration: ${if (vibrationOn) "On" else "Off"}"
                    },
                    color = Muted, fontSize = 10.sp, modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }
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
