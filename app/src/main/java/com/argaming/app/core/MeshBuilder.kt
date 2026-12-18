package com.argaming.app.core

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Procedural geometry. Everything is built at runtime so the APK carries no model
 * files, and so a set's shape and its physics radius always agree.
 * Vertex layout: x, y, z, nx, ny, nz (6 floats per vertex).
 */
object MeshBuilder {

    const val STRIDE = 6

    /** Revolves a profile of (radius, height) points around the y axis. */
    fun lathe(profile: List<Pair<Float, Float>>, segments: Int, closeTop: Boolean = false): FloatArray {
        require(profile.size >= 2) { "profile needs at least two points" }
        require(segments >= 3) { "segments must be at least 3" }
        val verts = ArrayList<Float>()
        for (i in 0 until profile.size - 1) {
            val (r0, y0) = profile[i]
            val (r1, y1) = profile[i + 1]
            val dr = r1 - r0
            val dy = y1 - y0
            val len = sqrt(dr * dr + dy * dy)
            // profile normal, pointing away from the axis
            val nr = if (len == 0f) 1f else dy / len
            val ny = if (len == 0f) 0f else -dr / len
            for (s in 0 until segments) {
                val a0 = 2.0 * Math.PI * s / segments
                val a1 = 2.0 * Math.PI * (s + 1) / segments
                val c0 = cos(a0).toFloat(); val s0 = sin(a0).toFloat()
                val c1 = cos(a1).toFloat(); val s1 = sin(a1).toFloat()
                // two triangles: (0,1,2) and (2,1,3)
                verts.addAll(listOf(r0 * c0, y0, r0 * s0, nr * c0, ny, nr * s0))
                verts.addAll(listOf(r1 * c0, y1, r1 * s0, nr * c0, ny, nr * s0))
                verts.addAll(listOf(r0 * c1, y0, r0 * s1, nr * c1, ny, nr * s1))
                verts.addAll(listOf(r0 * c1, y0, r0 * s1, nr * c1, ny, nr * s1))
                verts.addAll(listOf(r1 * c0, y1, r1 * s0, nr * c0, ny, nr * s0))
                verts.addAll(listOf(r1 * c1, y1, r1 * s1, nr * c1, ny, nr * s1))
            }
        }
        if (closeTop) {
            val (rTop, yTop) = profile.last()
            for (s in 0 until segments) {
                val a0 = 2.0 * Math.PI * s / segments
                val a1 = 2.0 * Math.PI * (s + 1) / segments
                verts.addAll(listOf(0f, yTop, 0f, 0f, 1f, 0f))
                verts.addAll(listOf(rTop * cos(a0).toFloat(), yTop, rTop * sin(a0).toFloat(), 0f, 1f, 0f))
                verts.addAll(listOf(rTop * cos(a1).toFloat(), yTop, rTop * sin(a1).toFloat(), 0f, 1f, 0f))
            }
        }
        return verts.toFloatArray()
    }

    fun cylinder(radius: Float, height: Float, segments: Int = 24): FloatArray =
        lathe(listOf(radius to 0f, radius to height), segments, closeTop = true)

    fun sphere(radius: Float, rings: Int = 16, segments: Int = 24): FloatArray {
        val verts = ArrayList<Float>()
        for (r in 0 until rings) {
            val p0 = Math.PI * r / rings
            val p1 = Math.PI * (r + 1) / rings
            for (s in 0 until segments) {
                val a0 = 2.0 * Math.PI * s / segments
                val a1 = 2.0 * Math.PI * (s + 1) / segments
                fun v(phi: Double, theta: Double): List<Float> {
                    val x = (sin(phi) * cos(theta)).toFloat()
                    val y = cos(phi).toFloat()
                    val z = (sin(phi) * sin(theta)).toFloat()
                    return listOf(x * radius, y * radius, z * radius, x, y, z)
                }
                verts.addAll(v(p0, a0)); verts.addAll(v(p1, a0)); verts.addAll(v(p0, a1))
                verts.addAll(v(p0, a1)); verts.addAll(v(p1, a0)); verts.addAll(v(p1, a1))
            }
        }
        return verts.toFloatArray()
    }

    /** Flat quad on the table plane, used for contact shadows and the plane grid. */
    fun quadY(halfX: Float, halfZ: Float, y: Float = 0f): FloatArray = floatArrayOf(
        -halfX, y, -halfZ, 0f, 1f, 0f,
        halfX, y, -halfZ, 0f, 1f, 0f,
        -halfX, y, halfZ, 0f, 1f, 0f,
        -halfX, y, halfZ, 0f, 1f, 0f,
        halfX, y, -halfZ, 0f, 1f, 0f,
        halfX, y, halfZ, 0f, 1f, 0f
    )

    fun vertexCount(mesh: FloatArray): Int = mesh.size / STRIDE
}
