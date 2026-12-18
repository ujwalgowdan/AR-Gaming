package com.argaming.app.core

/** What happens to a target when the ball reaches it. */
enum class BreakStyle { SHATTER, TOPPLE, KNOCK, SPILL }

/**
 * A playable set. Everything the arena needs to lay a set out on the table
 * lives here, so adding a set is a data change, not a code change.
 */
enum class GameSet(
    val id: String,
    val title: String,
    val blurb: String,
    val style: BreakStyle,
    /** collision radius of one target, metres */
    val targetRadius: Float,
    /** height of one target, metres */
    val targetHeight: Float,
    /** how many targets are placed */
    val count: Int
) {
    TUMBLERS("tumblers", "Tumblers", "Shatters on impact", BreakStyle.SHATTER, 0.042f, 0.115f, 3),
    PINS("pins", "Bowling pins", "Topples and rolls", BreakStyle.TOPPLE, 0.055f, 0.19f, 5),
    CANS("cans", "Cans", "Dents and flies", BreakStyle.KNOCK, 0.033f, 0.115f, 4),
    BOTTLES("bottles", "Bottles", "Smashes and spills", BreakStyle.SPILL, 0.038f, 0.24f, 3);

    /**
     * Layout in metres, relative to the placement anchor, +z pointing away from the
     * player. Sets are laid out like a real rack so the ball has something to hit.
     */
    fun layout(): List<Pair<Float, Float>> = when (this) {
        TUMBLERS -> listOf(-0.13f to 0f, 0f to 0.02f, 0.13f to 0f)
        PINS -> listOf(
            -0.14f to 0.0f, 0.0f to 0.0f, 0.14f to 0.0f,
            -0.07f to 0.16f, 0.07f to 0.16f
        )
        CANS -> listOf(
            -0.11f to 0.0f, 0.11f to 0.0f,
            -0.11f to 0.15f, 0.11f to 0.15f
        )
        BOTTLES -> listOf(-0.12f to 0.0f, 0f to 0.05f, 0.12f to 0.0f)
    }
}

/**
 * Whether a detected surface is big enough for a set. The set is laid out around the tap
 * point, so the surface has to reach the furthest target plus a little room to roll.
 */
object SurfaceFit {
    /** radius the set needs, in metres, from the placement point */
    fun requiredRadius(set: GameSet): Float {
        val furthest = set.layout().maxOfOrNull { kotlin.math.hypot(it.first, it.second) } ?: 0f
        return furthest + set.targetRadius + 0.16f
    }

    /** plane extents from ARCore are half-extents; keep a margin so nothing hangs off an edge */
    fun fits(set: GameSet, planeHalfExtentX: Float, planeHalfExtentZ: Float): Boolean {
        val need = requiredRadius(set)
        return planeHalfExtentX >= need && planeHalfExtentZ >= need
    }
}
