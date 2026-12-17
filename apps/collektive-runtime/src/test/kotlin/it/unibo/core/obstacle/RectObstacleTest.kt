package it.unibo.core.obstacle

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import it.unibo.core.flock.Vector
import kotlin.math.PI

private const val TOLERANCE = 1e-9

/** Checks that [actual] has the same points as [expected], in the same order, up to rounding errors. */
private fun shouldBeCloseTo(actual: List<Vector>, expected: List<Vector>) {
    actual shouldHaveSize expected.size
    actual.zip(expected).forEach { (a, e) ->
        a.x shouldBe (e.x plusOrMinus TOLERANCE)
        a.y shouldBe (e.y plusOrMinus TOLERANCE)
    }
}

class RectObstacleTest : StringSpec({
    "the corners of a straight rectangle, clockwise from the top right" {
        val wall = RectObstacle(center = Vector(0.0, 0.0), width = 2.0, height = 1.0)
        shouldBeCloseTo(
            wall.corners(),
            listOf(Vector(1.0, 0.5), Vector(1.0, -0.5), Vector(-1.0, -0.5), Vector(-1.0, 0.5)),
        )
    }

    "a rectangle turned by 90 degrees has every corner turned to the left" {
        val wall = RectObstacle(center = Vector(0.0, 0.0), width = 2.0, height = 1.0, heading = PI / 2)
        shouldBeCloseTo(
            wall.corners(),
            listOf(Vector(-0.5, 1.0), Vector(0.5, 1.0), Vector(0.5, -1.0), Vector(-0.5, -1.0)),
        )
    }

    "a rectangle away from the origin has its corners moved by its center" {
        val wall = RectObstacle(center = Vector(2.0, 3.0), width = 2.0, height = 1.0)
        shouldBeCloseTo(
            wall.corners(),
            listOf(Vector(3.0, 3.5), Vector(3.0, 2.5), Vector(1.0, 2.5), Vector(1.0, 3.5)),
        )
    }

    "a rectangle turned and away from the origin turns around its own center" {
        val wall = RectObstacle(center = Vector(2.0, 3.0), width = 2.0, height = 1.0, heading = PI / 2)
        shouldBeCloseTo(
            wall.corners(),
            listOf(Vector(1.5, 4.0), Vector(2.5, 4.0), Vector(2.5, 2.0), Vector(1.5, 2.0)),
        )
    }

    "an inflated rectangle grows by the margin on both sides and keeps its center and heading" {
        val wall = RectObstacle(center = Vector(2.0, 3.0), width = 2.0, height = 1.0, heading = 0.3)
        val grown = wall.inflated(0.1)
        grown.center shouldBe wall.center
        grown.heading shouldBe wall.heading
        grown.width shouldBe (2.2 plusOrMinus TOLERANCE)
        grown.height shouldBe (1.2 plusOrMinus TOLERANCE)
    }

    // A straight wall from (-1, -0.5) to (1, 0.5).
    val wall = RectObstacle(center = Vector(0.0, 0.0), width = 2.0, height = 1.0)

    "a segment through the middle crosses the wall, in both directions" {
        wall.crosses(Vector(-3.0, 0.0), Vector(3.0, 0.0)) shouldBe true
        wall.crosses(Vector(3.0, 0.0), Vector(-3.0, 0.0)) shouldBe true
    }

    "a vertical segment crosses the wall only if it is between its sides" {
        wall.crosses(Vector(0.0, -3.0), Vector(0.0, 3.0)) shouldBe true
        wall.crosses(Vector(2.0, -3.0), Vector(2.0, 3.0)) shouldBe false
    }

    "a segment above the wall does not cross it" {
        wall.crosses(Vector(-3.0, 2.0), Vector(3.0, 2.0)) shouldBe false
    }

    "a segment running along a side only touches the wall, so it does not cross it" {
        wall.crosses(Vector(-3.0, 0.5), Vector(3.0, 0.5)) shouldBe false
    }

    "a segment leaving from a corner and going away does not cross the wall" {
        wall.crosses(Vector(1.0, 0.5), Vector(3.0, 3.0)) shouldBe false
    }

    "the diagonal from corner to corner goes inside the wall" {
        wall.crosses(Vector(-1.0, -0.5), Vector(1.0, 0.5)) shouldBe true
    }

    "a segment that stops before the wall does not cross it" {
        wall.crosses(Vector(-3.0, 0.0), Vector(-2.0, 0.0)) shouldBe false
    }

    "a segment inside the wall crosses it" {
        wall.crosses(Vector(0.0, 0.0), Vector(0.2, 0.1)) shouldBe true
    }

    "a segment that misses the straight wall can hit the same wall turned by 45 degrees" {
        val turned = wall.copy(heading = PI / 4)
        wall.crosses(Vector(-3.0, 0.8), Vector(3.0, 0.8)) shouldBe false
        turned.crosses(Vector(-3.0, 0.8), Vector(3.0, 0.8)) shouldBe true
    }

    "rotated turns a vector counterclockwise" {
        val turned = Vector(1.0, 0.0).rotated(PI / 2)
        turned.x shouldBe (0.0 plusOrMinus TOLERANCE)
        turned.y shouldBe (1.0 plusOrMinus TOLERANCE)
    }
})
