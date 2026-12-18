package com.argaming.app.core

import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Turns a ball blob seen in the camera image into a point on the table.
 *
 * The camera gives us a pixel centroid and an apparent radius. The radius, plus the
 * known real diameter of the ball, gives the distance along the ray; the ray comes
 * from the camera intrinsics and the ARCore camera pose.
 */
object BallMath {

    /** distance from the camera to the ball, in metres */
    fun distanceForPixelRadius(focalPx: Float, diameterM: Float, radiusPx: Float): Float {
        if (radiusPx <= 0.5f || focalPx <= 0f || diameterM <= 0f) return -1f
        return focalPx * diameterM / (2f * radiusPx)
    }

    /** unit direction in camera space for an image pixel; camera looks down -z, y up */
    fun rayInCameraSpace(u: Float, v: Float, fx: Float, fy: Float, cx: Float, cy: Float): FloatArray {
        val x = (u - cx) / fx
        val y = -(v - cy) / fy
        val z = -1f
        val len = sqrt(x * x + y * y + z * z)
        return floatArrayOf(x / len, y / len, z / len)
    }

    /** rotates a vector by a quaternion (x, y, z, w) */
    fun rotate(q: FloatArray, v: FloatArray): FloatArray {
        val qx = q[0]; val qy = q[1]; val qz = q[2]; val qw = q[3]
        val tx = 2f * (qy * v[2] - qz * v[1])
        val ty = 2f * (qz * v[0] - qx * v[2])
        val tz = 2f * (qx * v[1] - qy * v[0])
        return floatArrayOf(
            v[0] + qw * tx + (qy * tz - qz * ty),
            v[1] + qw * ty + (qz * tx - qx * tz),
            v[2] + qw * tz + (qx * ty - qy * tx)
        )
    }

    /** camera-space point to world, given the camera pose */
    fun toWorld(camTranslation: FloatArray, camRotation: FloatArray, dir: FloatArray, distance: Float): FloatArray {
        val w = rotate(camRotation, dir)
        return floatArrayOf(
            camTranslation[0] + w[0] * distance,
            camTranslation[1] + w[1] * distance,
            camTranslation[2] + w[2] * distance
        )
    }

    /** where a table point sits on the image, used by the unit tests */
    fun projectToPixel(
        point: FloatArray, camTranslation: FloatArray, camRotation: FloatArray,
        fx: Float, fy: Float, cx: Float, cy: Float
    ): FloatArray {
        val d = floatArrayOf(
            point[0] - camTranslation[0],
            point[1] - camTranslation[1],
            point[2] - camTranslation[2]
        )
        val inv = floatArrayOf(-camRotation[0], -camRotation[1], -camRotation[2], camRotation[3])
        val c = rotate(inv, d)
        val z = -c[2]
        if (z <= 0f) return floatArrayOf(-1f, -1f)
        return floatArrayOf(cx + fx * c[0] / z, cy - fy * c[1] / z)
    }

    /** exponential smoothing that does not depend on the frame rate */
    fun smooth(previous: Float, next: Float, dt: Float, rate: Float = 12f): Float {
        val a = 1f - kotlin.math.exp(-rate * dt)
        return previous + (next - previous) * a
    }

    fun distance2d(ax: Float, az: Float, bx: Float, bz: Float): Float = hypot(ax - bx, az - bz)
}
