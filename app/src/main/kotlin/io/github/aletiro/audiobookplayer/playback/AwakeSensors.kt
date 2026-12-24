package io.github.aletiro.audiobookplayer.playback

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.content.ContextCompat
import io.github.aletiro.audiobookplayer.core.MoveDetector
import io.github.aletiro.audiobookplayer.data.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Watches for the phone being turned or shaken, and for steps, only while a sleep timer runs. */
class AwakeSensors(private val context: Context, private val engine: PlaybackEngine) {
    private val sensors = context.getSystemService(SensorManager::class.java)

    fun start(scope: CoroutineScope, settings: Flow<AppSettings>) {
        scope.launch {
            combine(engine.state, settings) { s, set ->
                val timing = s.playing && s.timer != null
                (timing && set.shake) to (timing && set.walking)
            }.distinctUntilChanged().collect { (shake, walk) ->
                sensors.unregisterListener(shakes)
                sensors.unregisterListener(steps)
                if (shake) listen(shakes, Sensor.TYPE_ACCELEROMETER)
                if (walk && mayCountSteps(context)) listen(steps, Sensor.TYPE_STEP_DETECTOR)
            }
        }
    }

    private fun listen(listener: SensorEventListener, type: Int) {
        val sensor = sensors.getDefaultSensor(type) ?: return
        sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    private val shakes = object : SensorEventListener {
        private val detector = MoveDetector()
        override fun onSensorChanged(e: SensorEvent) {
            val g = SensorManager.GRAVITY_EARTH
            val moved = detector.onSample(e.timestamp / 1_000_000, e.values[0] / g, e.values[1] / g, e.values[2] / g)
            // The short buzz confirms it with closed eyes.
            if (moved && engine.awake()) {
                context.getSystemService(Vibrator::class.java)
                    ?.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val steps = object : SensorEventListener {
        private val recent = ArrayDeque<Long>()
        override fun onSensorChanged(e: SensorEvent) {
            val now = e.timestamp / 1_000_000
            recent.addLast(now)
            while (now - recent.first() > STEPS_WITHIN_MS) recent.removeFirst()
            if (recent.size >= STEPS) {
                recent.clear()
                engine.awake()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    companion object {
        private const val STEPS = 15
        private const val STEPS_WITHIN_MS = 20_000L

        fun mayCountSteps(context: Context) = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACTIVITY_RECOGNITION,
        ) == PackageManager.PERMISSION_GRANTED
    }
}
