package com.noma.vrchatosc

import android.app.*
import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.os.*
import androidx.core.app.NotificationCompat
import com.illposed.osc.OSCMessage
import com.illposed.osc.OSCSerializerFactory
import com.illposed.osc.argument.handler.*
import com.illposed.osc.transport.udp.OSCPortOut
import com.noma.vrchatosc.util.ErrorReporter
import com.noma.vrchatosc.util.Metrics
import kotlinx.coroutines.*
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.ArrayList

class OscService : Service() {

    companion object {
        const val ACTION_START = "com.noma.vrchatosc.START"
        const val ACTION_STOP = "com.noma.vrchatosc.STOP"
        const val EXTRA_MESSAGES = "extra_messages"
        const val EXTRA_SELECTED_OPTIONS = "extra_selected_options"
        const val EXTRA_DESTINATION = "extra_destination"
        const val EXTRA_INTERVAL = "extra_interval"
        const val EXTRA_APP_OPEN_TIME = "extra_app_open_time"

        private const val CHANNEL_ID = "osc_service_channel"
        private const val NOTIFICATION_ID = 1
    }

    private var serviceJob: Job? = null
    private var oscPort: OSCPortOut? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStart(intent)
            ACTION_STOP -> stopService()
        }
        return START_NOT_STICKY
    }

    private fun handleStart(intent: Intent) {
        val messages = intent.getStringArrayListExtra(EXTRA_MESSAGES) ?: arrayListOf()
        val selectedOptions = intent.getStringArrayListExtra(EXTRA_SELECTED_OPTIONS) ?: arrayListOf()
        val destination = intent.getStringExtra(EXTRA_DESTINATION) ?: "127.0.0.1:9000"
        val interval = intent.getLongExtra(EXTRA_INTERVAL, 5000L)
        val appOpenTime = intent.getLongExtra(EXTRA_APP_OPEN_TIME, SystemClock.elapsedRealtime())

        createNotificationChannel()
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("VRChat OSC Service")
            .setContentText("Transmitting metrics to $destination")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .build()

        startForeground(NOTIFICATION_ID, notification)

        serviceJob?.cancel()
        serviceJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                val parts = destination.split(":")
                val host = parts[0]
                val port = parts.getOrNull(1)?.toInt() ?: 9000

                val factory = createSafeSerializerFactory()
                oscPort = OSCPortOut(factory, InetSocketAddress(host, port))

                var lastTx = TrafficStats.getTotalTxBytes()
                var lastRx = TrafficStats.getTotalRxBytes()
                var lastTime = SystemClock.elapsedRealtime()
                
                var lastCpuTick = readCpuTick()
                
                var messageIndex = 0

                while (isActive) {
                    val now = SystemClock.elapsedRealtime()
                    val tx = TrafficStats.getTotalTxBytes()
                    val rx = TrafficStats.getTotalRxBytes()
                    val dt = (now - lastTime) / 1000.0

                    val txSpeed = if (dt > 0) ((tx - lastTx) / dt).toLong().coerceAtLeast(0) else 0L
                    val rxSpeed = if (dt > 0) ((rx - lastRx) / dt).toLong().coerceAtLeast(0) else 0L

                    val currentCpuTick = readCpuTick()
                    val cpuUsage = calculateCpuUsage(lastCpuTick, currentCpuTick)
                    lastCpuTick = currentCpuTick

                    val currentMsg = if (messages.isNotEmpty()) messages[messageIndex % messages.size] else ""
                    if (messages.isNotEmpty()) messageIndex++

                    val elapsedMillis = now - appOpenTime

                    val statusText = buildStatusText(
                        currentMsg,
                        selectedOptions,
                        txSpeed,
                        rxSpeed,
                        cpuUsage,
                        elapsedMillis
                    )

                    if (statusText.isNotEmpty()) {
                        sendMessage(statusText)
                    }

                    lastTx = tx
                    lastRx = rx
                    lastTime = now

                    delay(interval)
                }
            } catch (e: Exception) {
                ErrorReporter.reportError("OSC Error: ${e.message}")
                stopSelf()
            }
        }
    }

    private fun buildStatusText(
        currentMessage: String,
        selectedOptions: List<String>,
        txSpeed: Long,
        rxSpeed: Long,
        cpuUsage: Double,
        elapsedMillis: Long
    ): String {
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        return Metrics.ORDER
            .filter { selectedOptions.contains(it) }
            .mapNotNull { option ->
                val value = when (option) {
                    "My Time" -> Metrics.currentTime()
                    "Time Played" -> Metrics.elapsed(elapsedMillis)
                    "Custom Message" -> currentMessage.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    "Recording" -> "🔴"
                    "RAM Usage" -> Metrics.ram(memInfo.totalMem - memInfo.availMem, memInfo.totalMem)
                    "Network Speed" -> Metrics.network(txSpeed, rxSpeed)
                    "CPU Usage" -> String.format("%.1f%%", cpuUsage * 100)
                    else -> return@mapNotNull null
                }
                if (option == "Custom Message") "| $value |" else "| $option: $value |"
            }
            .joinToString("\n")
    }

    private fun sendMessage(text: String) {
        try {
            val message = OSCMessage("/chatbox/input", listOf(text, true, false))
            oscPort?.send(message)
        } catch (e: Exception) {
            ErrorReporter.reportError("Send Error: ${e.message}")
        }
    }

    private fun stopService() {
        serviceJob?.cancel()
        oscPort?.close()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopService()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "VRChat OSC Service Channel",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(serviceChannel)
        }
    }

    private fun createSafeSerializerFactory(): OSCSerializerFactory {
        val factory = OSCSerializerFactory.createEmptyFactory()
        factory.registerArgumentHandler(StringArgumentHandler())
        factory.registerArgumentHandler(BooleanTrueArgumentHandler.INSTANCE)
        factory.registerArgumentHandler(BooleanFalseArgumentHandler.INSTANCE)
        factory.registerArgumentHandler(IntegerArgumentHandler.INSTANCE)
        factory.registerArgumentHandler(FloatArgumentHandler.INSTANCE)
        factory.registerArgumentHandler(LongArgumentHandler.INSTANCE)
        factory.registerArgumentHandler(DoubleArgumentHandler.INSTANCE)
        factory.registerArgumentHandler(BlobArgumentHandler.INSTANCE)
        factory.registerArgumentHandler(CharArgumentHandler.INSTANCE)
        return factory
    }

    private data class CpuTick(val idle: Long, val total: Long)

    private fun readCpuTick(): CpuTick {
        return try {
            val reader = RandomAccessFile("/proc/stat", "r")
            val line = reader.readLine()
            reader.close()
            if (line == null) return CpuTick(0, 0)
            val parts = line.split("\\s+".toRegex())
            val idle = parts[4].toLong()
            val total = parts.drop(1).filter { it.isNotEmpty() }.sumOf { it.toLong() }
            CpuTick(idle, total)
        } catch (e: Exception) {
            CpuTick(0, 0)
        }
    }

    private fun calculateCpuUsage(before: CpuTick, after: CpuTick): Double {
        val idleDiff = after.idle - before.idle
        val totalDiff = after.total - before.total
        return if (totalDiff > 0) 1.0 - (idleDiff.toDouble() / totalDiff) else 0.0
    }
}
