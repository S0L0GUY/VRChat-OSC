package com.noma.vrchatosc

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.TrafficStats
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.noma.vrchatosc.util.ErrorReporter
import com.noma.vrchatosc.util.Metrics
import kotlinx.coroutines.delay


class MainActivity : ComponentActivity() {

    private val appOpenTime = android.os.SystemClock.elapsedRealtime()
    private val _notificationPermissionRequested = mutableStateOf(false)
    private val _notificationPermissionGranted = mutableStateOf(false)
    private val _isServiceRunning = mutableStateOf(false)

    var notificationPermissionRequested: Boolean
        get() = _notificationPermissionRequested.value
        set(value) { _notificationPermissionRequested.value = value }

    var notificationPermissionGranted: Boolean
        get() = _notificationPermissionGranted.value
        set(value) { _notificationPermissionGranted.value = value }

    var isServiceRunning: Boolean
        get() = _isServiceRunning.value
        set(value) { _isServiceRunning.value = value }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        isServiceRunning = isOscServiceRunning()

        if (!notificationPermissionRequested) {
            notificationPermissionRequested = true
            val permission = Manifest.permission.POST_NOTIFICATIONS
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                val launcher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                    notificationPermissionGranted = granted
                }
                launcher.launch(permission)
            } else {
                notificationPermissionGranted = true
            }
        }

        setContent { VRCOSCApp() }
    }

    @Suppress("DEPRECATION")
    private fun isOscServiceRunning(): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return manager.getRunningServices(Int.MAX_VALUE)
            .any { it.service.className == OscService::class.java.name }
    }

    @Composable
    fun VRCOSCApp() {
        val prefs = getSharedPreferences("vrchatosc_prefs", Context.MODE_PRIVATE)

        var host by remember { mutableStateOf(prefs.getString("host", getString(R.string.osc_default_host)) ?: getString(R.string.osc_default_host)) }
        var port by remember { mutableStateOf(prefs.getString("port", getString(R.string.osc_default_port)) ?: getString(R.string.osc_default_port)) }
        var intervalSeconds by remember { mutableStateOf(prefs.getInt("interval", 5)) }

        val snackbarHostState = remember { SnackbarHostState() }

        // Live stats for preview
        var txSpeed by remember { mutableStateOf(0L) }
        var rxSpeed by remember { mutableStateOf(0L) }
        var elapsedMillis by remember { mutableStateOf(0L) }

        // 1-second ticker: updates clock, elapsed time, CPU, and network in the preview
        LaunchedEffect(Unit) {
            var lastTx = TrafficStats.getTotalTxBytes()
            var lastRx = TrafficStats.getTotalRxBytes()
            var lastTime = SystemClock.elapsedRealtime()

            while (true) {
                delay(1000)

                elapsedMillis = SystemClock.elapsedRealtime() - appOpenTime

                // Network speed
                val now = SystemClock.elapsedRealtime()
                val tx = TrafficStats.getTotalTxBytes()
                val rx = TrafficStats.getTotalRxBytes()
                val dt = (now - lastTime) / 1000.0
                if (dt > 0) {
                    txSpeed = ((tx - lastTx) / dt).toLong().coerceAtLeast(0L)
                    rxSpeed = ((rx - lastRx) / dt).toLong().coerceAtLeast(0L)
                }
                lastTx = tx
                lastRx = rx
                lastTime = now
            }
        }

        LaunchedEffect(Unit) {
            ErrorReporter.errorMessage.collect { error ->
                error?.let { snackbarHostState.showSnackbar(message = it, actionLabel = "Dismiss") }
            }
        }

        val metricsOptions = Metrics.ORDER

        val savedSelected = prefs.getStringSet("selected_options", emptySet()) ?: emptySet()
        val selectedOptions: SnapshotStateMap<String, Boolean> = remember {
            mutableStateMapOf<String, Boolean>().apply {
                metricsOptions.forEach { put(it, savedSelected.contains(it)) }
            }
        }

        // Persist reactively
        LaunchedEffect(host) { prefs.edit().putString("host", host).apply() }
        LaunchedEffect(port) { prefs.edit().putString("port", port).apply() }
        LaunchedEffect(intervalSeconds) { prefs.edit().putInt("interval", intervalSeconds).apply() }
        LaunchedEffect(Unit) {
            snapshotFlow { selectedOptions.toMap() }.collect { snapshot ->
                prefs.edit().putStringSet("selected_options", snapshot.filter { it.value }.keys.toSet()).apply()
            }
        }

        MaterialTheme {
            Box(modifier = Modifier.fillMaxSize()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "VRChat OSC",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "System metrics → VRChat chatbox",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(32.dp))

                        // ── Connection ───────────────────────────────────────
                        SectionLabel("Connection")
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = host,
                                onValueChange = { host = it },
                                label = { Text("Host") },
                                modifier = Modifier.weight(3f),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                enabled = !isServiceRunning
                            )
                            OutlinedTextField(
                                value = port,
                                onValueChange = { port = it.filter { c -> c.isDigit() }.take(5) },
                                label = { Text("Port") },
                                modifier = Modifier.weight(1.5f),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                enabled = !isServiceRunning
                            )
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        // ── Metrics ──────────────────────────────────────────
                        SectionLabel("Metrics")
                        Spacer(modifier = Modifier.height(4.dp))

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(((metricsOptions.size + 1) / 2 * 48).dp),
                            userScrollEnabled = false
                        ) {
                            items(metricsOptions.size) { index ->
                                val option = metricsOptions[index]
                                Row(
                                    modifier = Modifier
                                        .padding(vertical = 2.dp)
                                        .fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = selectedOptions.getOrDefault(option, false),
                                        onCheckedChange = { selectedOptions[option] = it },
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = option,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        // ── Interval ─────────────────────────────────────────
                        SectionLabel("Send interval: ${intervalSeconds}s")
                        Slider(
                            value = intervalSeconds.toFloat(),
                            onValueChange = { intervalSeconds = it.toInt() },
                            valueRange = 1f..30f,
                            steps = 28,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isServiceRunning
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        // ── Live Preview ─────────────────────────────────────
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionLabel("Live Preview")

                        }
                        Spacer(modifier = Modifier.height(8.dp))

                        val previewText = oscPreview(
                            selectedOptions = selectedOptions,
                            txSpeed = txSpeed,
                            rxSpeed = rxSpeed,
                            elapsedMillis = elapsedMillis
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .padding(12.dp)
                        ) {
                            Text(
                                text = previewText.ifEmpty { "Nothing selected" },
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = if (previewText.isEmpty())
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                else
                                    MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Spacer(modifier = Modifier.height(32.dp))

                        // ── Start / Stop ─────────────────────────────────────
                        Button(
                            onClick = {
                                if (isServiceRunning) {
                                    startService(Intent(this@MainActivity, OscService::class.java).apply {
                                        action = OscService.ACTION_STOP
                                    })
                                    isServiceRunning = false
                                } else if (notificationPermissionGranted) {
                                    val selectedList = selectedOptions.filter { it.value }.keys.toMutableList()
                                    ContextCompat.startForegroundService(
                                        this@MainActivity,
                                        Intent(this@MainActivity, OscService::class.java).apply {
                                            action = OscService.ACTION_START
                putStringArrayListExtra(OscService.EXTRA_SELECTED_OPTIONS, ArrayList(selectedList))
                                            putExtra(OscService.EXTRA_DESTINATION, "$host:$port")
                                            putExtra(OscService.EXTRA_INTERVAL, intervalSeconds * 1000L)
                                            putExtra(OscService.EXTRA_APP_OPEN_TIME, appOpenTime)
                                        }
                                    )
                                    isServiceRunning = true
                                }
                            },
                            enabled = notificationPermissionGranted,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isServiceRunning) Color.Red.copy(alpha = 0.12f) else MaterialTheme.colorScheme.primary,
                                contentColor = if (isServiceRunning) Color.Red else MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(
                                text = if (isServiceRunning) "Stop Transmission" else "Start Transmission",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(
                                        color = if (isServiceRunning) Color(0xFF34C759) else Color.Gray.copy(alpha = 0.5f),
                                        shape = RoundedCornerShape(4.dp)
                                    )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isServiceRunning) "Transmitting to $host:$port every ${intervalSeconds}s" else "Idle",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                SnackbarHost(hostState = snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter))
            }
        }
    }

    @Composable
    private fun SectionLabel(text: String) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        )
    }

    private fun oscPreview(
        selectedOptions: Map<String, Boolean>,
        txSpeed: Long,
        rxSpeed: Long,
        elapsedMillis: Long
    ): String {
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        return Metrics.ORDER
            .filter { selectedOptions.getOrDefault(it, false) }
            .mapNotNull { option ->
                val value = when (option) {
                    "My Time" -> Metrics.currentTime()
                    "Time Played" -> Metrics.elapsed(elapsedMillis)
                    "Recording" -> "🔴"
                    "RAM Usage" -> Metrics.ram(memInfo.totalMem - memInfo.availMem, memInfo.totalMem)
                    "Network Speed" -> Metrics.network(txSpeed, rxSpeed)
                    else -> return@mapNotNull null
                }
                "| $option: $value |"
            }
            .joinToString("\n")
    }
}
