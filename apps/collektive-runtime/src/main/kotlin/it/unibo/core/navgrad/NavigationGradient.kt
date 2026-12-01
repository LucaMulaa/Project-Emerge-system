package it.unibo.core.navgrad

import it.unibo.collektive.aggregate.api.Aggregate
import it.unibo.collektive.aggregate.api.neighboring
import it.unibo.collektive.aggregate.values
import it.unibo.collektive.stdlib.spreading.distanceTo
import it.unibo.core.flock.Vector
import it.unibo.core.flock.Vector.Companion.ZERO
import it.unibo.core.robot.MAX_SPEED
import it.unibo.core.robot.SEPARATION_WEIGHT
import it.unibo.core.robot.position
import it.unibo.core.robot.separation
import it.unibo.core.world.RobotPose

private const val NAV_WEIGHT = 1.0

/**
 * A neighbour as this robot sees it.
 *
 * @property pose where the neighbour is.
 * @property distanceToSource how far the neighbour is from the source.
 */
data class NeighborValue(val pose: RobotPose, val distanceToSource: Double)

/**
 * The gradient of the distance from the source as seen by [me], whose distance is [myValue]:
 * the average of the slopes towards each of the [neighbors], pointing to where the distance goes down.
 * Neighbours on the same spot or with an infinite distance are ignored.
 */
fun gradient(me: RobotPose, myValue: Double, neighbors: List<NeighborValue>): Vector {
    if (neighbors.isEmpty()) return ZERO
    val contributions = neighbors.map {
        val dir = it.pose.position - me.position
        val dist = dir.length
        val diff = myValue - it.distanceToSource
        if (dist == 0.0 || !diff.isFinite()) ZERO else dir.normalized() * (diff / dist)
    }
    return contributions.fold(ZERO, Vector::plus) / neighbors.size.toDouble()
}

/**
 * Runs the navigation gradient for this robot and returns its velocity.
 * The source and the relays stay still and build the distance field;
 * the movers go down the gradient and stop within [arrivalRadius] of the source.
 */
fun Aggregate<String>.navGrad(pose: RobotPose, isSource: Boolean, isMover: Boolean, arrivalRadius: Double): Vector {
    val poses = neighboring(pose)

    val metric = poses.mapValues { other -> (other.position - pose.position).length }
    val toSource = distanceTo(isSource, metric)

    val shared = if (isMover) Double.POSITIVE_INFINITY else toSource

    val potential = metric.alignedMapValues(neighboring(shared)) { d, v -> d + v }
    val throughNeighbors = potential.neighbors.values.list.minOrNull() ?: Double.POSITIVE_INFINITY
    val myValue = if (isMover) throughNeighbors else shared

    val neighbors: List<NeighborValue> = poses
        .alignedMapValues(neighboring(myValue)) { p, v -> NeighborValue(p, v) }
        .neighbors.values.list

    if (!isMover || myValue < arrivalRadius) return ZERO

    val nav = gradient(pose, myValue, neighbors).normalized()
    val sep = separation(pose, neighbors.map { it.pose })
    return (nav * NAV_WEIGHT + sep * SEPARATION_WEIGHT).limitedTo(MAX_SPEED)
}
