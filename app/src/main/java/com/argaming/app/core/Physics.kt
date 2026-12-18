package com.argaming.app.core

import kotlin.math.hypot
import kotlin.math.max

/** One target standing on the table. Positions are table-plane metres. */
class Target(
    val homeX: Float,
    val homeZ: Float,
    val radius: Float,
    val height: Float
) {
    var x: Float = homeX
    var z: Float = homeZ
    /** true once the target has been knocked over or shattered */
    var down: Boolean = false
    /** 0 = standing, 1 = flat on the table */
    var topple: Float = 0f
    /** direction the target fell, radians */
    var toppleDir: Float = 0f
    /** seconds since the break, negative while standing */
    var breakAge: Float = -1f

    fun reset() {
        x = homeX; z = homeZ; down = false; topple = 0f; breakAge = -1f
    }
}

data class Hit(val index: Int, val speed: Float)

/**
 * Ball against target collision. The real ball is tracked from the camera, so this
 * only decides *when* a target breaks, it does not move the ball.
 */
class Physics(val ballRadius: Float = 0.025f) {

    /** Targets hit this step. */
    fun step(targets: List<Target>, ballX: Float, ballZ: Float, vx: Float, vz: Float): List<Hit> {
        val speed = hypot(vx, vz)
        val hits = ArrayList<Hit>(2)
        for (i in targets.indices) {
            val t = targets[i]
            if (t.down) continue
            val d = hypot(ballX - t.x, ballZ - t.z)
            if (d <= ballRadius + t.radius) {
                hits.add(Hit(i, speed))
            }
        }
        return hits
    }

    /** Applies a hit: shatter sets go down at once, topple sets lean over. */
    fun apply(target: Target, style: BreakStyle, dirX: Float, dirZ: Float) {
        if (target.down) return
        target.down = true
        target.breakAge = 0f
        target.toppleDir = kotlin.math.atan2(dirZ, dirX)
    }

    /** Advances break animations. Returns true while anything is still moving. */
    fun animate(targets: List<Target>, dt: Float): Boolean {
        var moving = false
        for (t in targets) {
            if (!t.down) continue
            if (t.breakAge < 0f) continue
            t.breakAge += dt
            if (t.topple < 1f) {
                t.topple = kotlin.math.min(1f, t.topple + dt * 3.2f)
                moving = true
            }
        }
        return moving
    }

    /** Straight-line prediction used to draw the aim hint. */
    fun predictPath(x: Float, z: Float, vx: Float, vz: Float, steps: Int, dt: Float): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>(steps)
        var px = x; var pz = z
        for (i in 0 until steps) {
            px += vx * dt
            pz += vz * dt
            out.add(px to pz)
        }
        return out
    }

    /** Speed left after a hit, so one roll can chain through a rack but not forever. */
    fun dampedSpeed(speed: Float, remaining: Int): Float =
        max(0f, speed * 0.55f - 0.02f * remaining)
}
