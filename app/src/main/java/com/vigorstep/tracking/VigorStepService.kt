package com.vigorstep.tracking

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.vigorstep.MainActivity
import com.vigorstep.R
import com.vigorstep.data.VigorStepRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sqrt

class VigorStepService : Service(), SensorEventListener {
    private lateinit var sensorManager: SensorManager
    private lateinit var repository: VigorStepRepository
    private var pollingJob: Job? = null
    private var lastMovementTime = System.currentTimeMillis()
    private var lastReminderTime = 0L
    private var lastAccelerometerMagnitude = 0f
    private var lastStepTime = 0L
    private var counterBaseline: Float? = null
    private var lastActiveMinuteTime = System.currentTimeMillis()

    override fun onCreate() {
        super.onCreate()
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        repository = VigorStepRepository(this)
        createNotificationChannel()
        startForeground(1001, trackingNotification("VigorStep is tracking activity"))
        registerSensors()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        pollingJob?.cancel()
        pollingJob = CoroutineScope(Dispatchers.Default).launch {
            while (true) {
                checkInactivity()
                archiveAndResetIfNeeded()
                delay(15_000)
            }
        }
        return START_STICKY
    }

    private fun registerSensors() {
        val stepCounter = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        val stepDetector = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (stepCounter != null) {
            sensorManager.registerListener(this, stepCounter, SensorManager.SENSOR_DELAY_NORMAL)
        } else if (accelerometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_NORMAL)
        } else if (stepDetector != null) {
            sensorManager.registerListener(this, stepDetector, SensorManager.SENSOR_DELAY_NORMAL)
        }

        if (stepCounter == null && stepDetector != null) {
            sensorManager.registerListener(this, stepDetector, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                val value = event.values[0]
                if (counterBaseline == null) counterBaseline = value
                val counted = ((value - (counterBaseline ?: value)).toInt()).coerceAtLeast(0)
                val stored = repository.getRecord().steps
                if (counted > stored) repository.setSteps(counted)
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                repository.addSteps(1)
                lastMovementTime = System.currentTimeMillis()
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val magnitude = sqrt(x * x + y * y + z * z)
                val delta = kotlin.math.abs(magnitude - lastAccelerometerMagnitude)
                if (lastAccelerometerMagnitude == 0f) {
                    lastAccelerometerMagnitude = magnitude
                    return
                }
                lastAccelerometerMagnitude = magnitude
                if (delta > 1.8f) {
                    lastMovementTime = System.currentTimeMillis()
                    val now = System.currentTimeMillis()
                    if (now - lastStepTime > 350) {
                        repository.addSteps(1)
                        lastStepTime = now
                    }
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun checkInactivity() {
        val now = System.currentTimeMillis()
        if (now - lastMovementTime < 60_000 &&
            now - lastActiveMinuteTime >= 60_000
        ) {
            val record = repository.getRecord()
            repository.setActiveMinutes(record.activeMinutes + 1)
            lastActiveMinuteTime = now
        }

        if (!repository.remindersEnabled()) return
        val inactiveMillis = now - lastMovementTime
        val thresholdMillis = repository.inactivityMinutes() * 60_000L
        if (inactiveMillis >= thresholdMillis) {
            if (now - lastReminderTime >= thresholdMillis) {
                lastReminderTime = now
                NotificationManagerCompat.from(this).notify(
                    1002,
                    NotificationCompat.Builder(this, CHANNEL_ID)
                        .setSmallIcon(R.mipmap.ic_launcher)
                        .setContentTitle("Time to move")
                        .setContentText("You have been inactive. Stand up and take a short walk.")
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setAutoCancel(true)
                        .setContentIntent(activityPendingIntent())
                        .build()
                )
            }
        } else {
            lastReminderTime = 0
            NotificationManagerCompat.from(this).cancel(1002)
        }
    }

    private fun archiveAndResetIfNeeded() {
        val lastDate = getSharedPreferences("vigorstep", MODE_PRIVATE)
            .getString("last_service_date", repository.today())
        if (lastDate != repository.today()) {
            counterBaseline = null
            lastMovementTime = System.currentTimeMillis()
            getSharedPreferences("vigorstep", MODE_PRIVATE).edit()
                .putString("last_service_date", repository.today())
                .apply()
        }
    }

    private fun trackingNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("VigorStep")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(activityPendingIntent())
            .build()
    }

    private fun activityPendingIntent(): PendingIntent =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.notification_channel_description)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        pollingJob?.cancel()
        sensorManager.unregisterListener(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "move_reminders"
    }
}
