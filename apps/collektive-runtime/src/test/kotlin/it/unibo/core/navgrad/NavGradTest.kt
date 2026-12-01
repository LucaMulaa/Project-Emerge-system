package it.unibo.core.navgrad

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.doubles.shouldBeLessThan
import io.kotest.matchers.shouldBe
import it.unibo.core.aggregate.AggregateOrchestrator
import it.unibo.core.flock.Vector.Companion.ZERO
import it.unibo.core.world.RobotPose

class NavGradTest : StringSpec({

    "The gradient points towards the neighbour closer to the source" {
        val me = RobotPose(0.0, 0.0, 0.0)
        val neighbors = listOf(
            NeighborValue(RobotPose(1.0, 0.0, 0.0), 4.0), // closer to the source
            NeighborValue(RobotPose(-1.0, 0.0, 0.0), 6.0), // farther from the source
        )
        val g = gradient(me, 5.0, neighbors)
        g.x shouldBe (1.0 plusOrMinus 1e-9)
        g.y shouldBe (0.0 plusOrMinus 1e-9)
    }

    "Without neighbours there is no gradient" {
        gradient(RobotPose(0.0, 0.0, 0.0), 5.0, emptyList()) shouldBe ZERO
    }

    "A neighbour with an infinite value is ignored" {
        val me = RobotPose(0.0, 0.0, 0.0)
        val neighbors = listOf(NeighborValue(RobotPose(1.0, 0.0, 0.0), Double.POSITIVE_INFINITY))
        gradient(me, 5.0, neighbors) shouldBe ZERO
    }

    "A mover goes towards the source through the relays" {
        val poses = mapOf(
            "000000" to RobotPose(0.0, 0.0, 0.0), // source
            "000001" to RobotPose(1.0, 0.0, 0.0), // relay
            "000002" to RobotPose(0.0, 1.0, 0.0), // relay
            "000003" to RobotPose(1.0, 1.0, 0.0), // relay
            "000004" to RobotPose(3.0, 3.0, 0.0), // mover
        )
        val orchestrator = AggregateOrchestrator(
            neighborsOf = { id -> poses.keys - id },
            program = {
                navGrad(
                    pose = poses.getValue(localId),
                    isSource = localId == "000000",
                    isMover = localId == "000004",
                    arrivalRadius = 0.5,
                )
            },
        )
        val velocities = (1..5).map { orchestrator.tick(poses.keys) }.last()
        velocities.getValue("000004").x shouldBeLessThan 0.0
        velocities.getValue("000004").y shouldBeLessThan 0.0
        velocities.getValue("000001") shouldBe ZERO
    }
})
