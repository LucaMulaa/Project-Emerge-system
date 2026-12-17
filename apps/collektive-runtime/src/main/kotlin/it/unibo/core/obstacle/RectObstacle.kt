package it.unibo.core.obstacle

import it.unibo.core.flock.Vector

private const val EPSILON = 1e-9

/**
 * An obstacle seen by the cameras: an ArUco marker at its [center], turned by [heading] (radians,
 * counterclockwise), with the [width] x [height] written by hand for its marker id.
 */
data class RectObstacle(val center: Vector, val width: Double, val height: Double, val heading: Double = 0.0) {
    /** The four corners, clockwise, starting from (+width/2, +height/2) before turning. */
    fun corners(): List<Vector> = listOf(
        center + Vector(width / 2, height / 2).rotated(heading),
        center + Vector(width / 2, -height / 2).rotated(heading),
        center - Vector(width / 2, height / 2).rotated(heading),
        center + Vector(-width / 2, +height / 2).rotated(heading),
    )

    /** This obstacle grown by [margin] on every side: half the robot plus some room. */
    fun inflated(margin: Double): RectObstacle = RectObstacle(center, width + margin * 2, height + margin * 2, heading)

    /** [point] as seen from this obstacle: its center in (0, 0) and its sides along the axes. */
    fun toLocal(point: Vector): Vector = (point - center).rotated(-heading)

    /** Whether the segment from [a] to [b] goes inside this obstacle (touching its border is fine). */
    fun crosses(a: Vector, b: Vector): Boolean {
        val localA = toLocal(a)
        val localB = toLocal(b)
        val delta = localB - localA
        val inX = slab(localA.x, delta.x, width / 2 - EPSILON)
        val inY = slab(localA.y, delta.y, height / 2 - EPSILON)
        if (inX == null || inY == null) return false
        val enter = maxOf(0.0, inX.first, inY.first)
        val exit = minOf(1.0, inX.second, inY.second)
        return enter < exit
    }
}

/**
 * The values of t, as (enter, exit), for which start + t * delta stays strictly between -half and half,
 * or null if it never does.
 */
private fun slab(start: Double, delta: Double, half: Double): Pair<Double, Double>? = if (delta == 0.0) {
    if (-half < start && start < half) {
        Pair(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY)
    } else {
        null
    }
} else {
    val tLeft = (-half - start) / delta
    val tRight = (half - start) / delta
    Pair(minOf(tLeft, tRight), maxOf(tLeft, tRight))
}
