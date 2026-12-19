package com.argaming.app.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/**
 * Keeps the placed set roughly where it was put, using the phone's rotation sensors.
 *
 * This is not world locking. It cancels the part of the movement that comes from turning the
 * phone: yaw and pitch away from the position where the set was placed. It cannot see translation,
 * so walking sideways or leaning in still moves the set across the screen, and it drifts slowly
 * over minutes because it integrates the gyroscope. What it does stop is the set swinging across
 * the screen every time the phone is tilted a few degrees, which is the common case while rolling
 * a ball.
 */
class MotionStabilizer(context: Context) : SensorEventListener {

    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    val available: Boolean get() = sensor != null

    private val rotationMatrix = FloatArray(9)
    private val angles = FloatArray(3)

    /** degrees the phone has turned since the reference was set */
    var yawDegrees = 0f
        private set
    var pitchDegrees = 0f
        private set

    private var currentYaw = 0f
    private var currentPitch = 0f
    private var referenceYaw = 0f
    private var referencePitch = 0f
    private var hasReading = false

    fun start() {
        sensor?.let { manager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        manager?.unregisterListener(this)
    }

    /** Call when the set is placed: everything is measured from here. */
    fun setReference() {
        referenceYaw = currentYaw
        referencePitch = currentPitch
        yawDegrees = 0f
        pitchDegrees = 0f
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        SensorManager.getOrientation(rotationMatrix, angles)
        currentYaw = angles[0]
        currentPitch = angles[1]
        if (!hasReading) {
            hasReading = true
            referenceYaw = currentYaw
            referencePitch = currentPitch
            return
        }
        yawDegrees = Math.toDegrees(shortestAngle(currentYaw - referenceYaw).toDouble()).toFloat()
        pitchDegrees = Math.toDegrees((currentPitch - referencePitch).toDouble()).toFloat()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun shortestAngle(delta: Float): Float {
        var d = delta
        while (d > Math.PI) d -= (2 * Math.PI).toFloat()
        while (d < -Math.PI) d += (2 * Math.PI).toFloat()
        return d
    }
}
