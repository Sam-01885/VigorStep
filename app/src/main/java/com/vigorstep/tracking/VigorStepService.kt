package com.vigorstep.tracking

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.vigorstep.MainActivity
import com.vigorstep.R
import com.vigorstep.data.VigorStepRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class VigorStepService : Service(), SensorEventListener {
    private lateinit var sensorManager: SensorManager
    private lateinit var repository: VigorStepRepository
    private var pollingJob: Job? = null
    private var lastMovementTime = System.currentTimeMillis()
    private var lastReminderTime = 0L
    private var lastAccelerometerMagnitude = 0f
    private var lastStepTime = 0L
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
        if (intent?.action == ACTION_TEST_REMINDER) {
            showReminderNotification(
                "Your reminder sound is ready. Time for a little movement.",
                TEST_NOTIFICATION_ID
            )
        }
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACTIVITY_RECOGNITION
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            repository.setActiveStepSensor("Activity recognition permission required")
            return
        }

        val stepCounter = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        val stepDetector = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        val activeSensor = when {
            stepCounter != null &&
                sensorManager.registerListener(this, stepCounter, SensorManager.SENSOR_DELAY_NORMAL) ->
                "Step counter"
            stepDetector != null &&
                sensorManager.registerListener(this, stepDetector, SensorManager.SENSOR_DELAY_NORMAL) ->
                "Step detector"
            accelerometer != null &&
                sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_NORMAL) ->
                "Accelerometer"
            else -> "No compatible motion sensor"
        }
        repository.setActiveStepSensor(activeSensor)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                val value = event.values[0]
                val stored = repository.getRecord().steps
                val baseline = repository.stepCounterBaseline()
                if (baseline == null || value < baseline) {
                    repository.saveStepCounterBaseline(value - stored)
                    return
                }
                val counted = StepCalculator.stepsSinceBaseline(value, baseline)
                if (counted > stored) {
                    repository.setSteps(counted)
                    lastMovementTime = System.currentTimeMillis()
                }
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                repository.addSteps(1)
                lastMovementTime = System.currentTimeMillis()
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val magnitude = kotlin.math.sqrt(x * x + y * y + z * z)
                val isStep = StepCalculator.isStepFromAccelerometer(lastAccelerometerMagnitude, magnitude)
                if (lastAccelerometerMagnitude == 0f) {
                    lastAccelerometerMagnitude = magnitude
                    return
                }
                lastAccelerometerMagnitude = magnitude
                if (isStep) {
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
                showReminderNotification(
                    "You have been inactive. Stand up and take a short walk.",
                    REMINDER_NOTIFICATION_ID
                )
            }
        } else {
            lastReminderTime = 0
            NotificationManagerCompat.from(this).cancel(REMINDER_NOTIFICATION_ID)
        }
    }

    private fun showReminderNotification(text: String, notificationId: Int) {
        val notificationManager = NotificationManagerCompat.from(this)
        if (!notificationManager.areNotificationsEnabled() ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED)
        ) {
            return
        }
        notificationManager.notify(
            notificationId,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Time to move")
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(activityPendingIntent())
                .setSound(reminderSoundUri())
                .setVibrate(longArrayOf(0, 350, 180, 350))
                .build()
        )
    }

    private fun archiveAndResetIfNeeded() {
        val lastDate = getSharedPreferences("vigorstep", MODE_PRIVATE)
            .getString("last_service_date", repository.today())
        if (lastDate != repository.today()) {
            lastMovementTime = System.currentTimeMillis()
            getSharedPreferences("vigorstep", MODE_PRIVATE).edit()
                .putString("last_service_date", repository.today())
                .apply()
        }
    }

    private fun trackingNotification(text: String): Notification {
        return NotificationCompat.Builder(this, TRACKING_CHANNEL_ID)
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

    private fun reminderSoundUri(): Uri =
        Uri.parse("android.resource://$packageName/${R.raw.ring}")

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val trackingChannel = NotificationChannel(
                TRACKING_CHANNEL_ID,
                getString(R.string.tracking_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.tracking_channel_description)
                setSound(null, null)
                enableVibration(false)
            }
            val reminderChannel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.notification_channel_description)
                setSound(
                    reminderSoundUri(),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 350, 180, 350)
            }
            getSystemService(NotificationManager::class.java).apply {
                createNotificationChannel(trackingChannel)
                createNotificationChannel(reminderChannel)
            }
        }
    }

    override fun onDestroy() {
        pollingJob?.cancel()
        sensorManager.unregisterListener(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "move_reminders_sound_v2"
        const val ACTION_TEST_REMINDER = "com.vigorstep.action.TEST_REMINDER"
        private const val TRACKING_CHANNEL_ID = "activity_tracking_silent_v1"
        private const val REMINDER_NOTIFICATION_ID = 1002
        private const val TEST_NOTIFICATION_ID = 1003
    }
}
