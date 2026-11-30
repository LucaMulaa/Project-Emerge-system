package it.unibo.demo

import it.nicolasfarabegoli.mktt.MkttClient
import it.unibo.core.aggregate.AggregateOrchestrator
import it.unibo.core.flock.Vector
import it.unibo.core.flock.flock
import it.unibo.core.loop.EnvironmentProvider
import it.unibo.core.loop.updateLoop
import it.unibo.core.program.formationCommandOf
import it.unibo.core.robot.MotorCommand
import it.unibo.core.robot.Point
import it.unibo.core.robot.goTo
import it.unibo.core.world.RobotPose
import it.unibo.core.world.WorldSnapshot
import it.unibo.mqtt.MqttEnvironmentProvider
import it.unibo.mqtt.MqttMotorsActuator
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

private const val BROKER_PORT = 1883
private const val STOP_SPEED = 0.15
private const val FORMATION_TOPIC = "/config/formation"
private const val DEFAULT_X = 5.0
private const val DEFAULT_Y = 3.0
private val ROUND_TIME = 100.milliseconds

/** Waits for the program chosen in the dashboard: "flock" moves the robots, anything else stops them. */
fun main(): Unit = runBlocking {
    val client = MkttClient {
        brokerUrl = "localhost"
        port = BROKER_PORT
    }
    client.connect()
    val provider = MqttEnvironmentProvider(client)
    val subscriptions = provider.start(this)
    val motors = MqttMotorsActuator(client)
    var flockJob: Job? = null
    try {
        client.subscribe(FORMATION_TOPIC).collect { message ->
            val command = formationCommandOf(message.payloadAsString())
            flockJob?.cancelAndJoin()
            motors.stopAll()
            if (command?.program == "flock") {
                val waypoint = Point(command.params["waypointX"] ?: DEFAULT_X, command.params["waypointY"] ?: DEFAULT_Y)
                println("Flock towards $waypoint")
                flockJob = this@runBlocking.launch { runFlock(provider, motors, waypoint) }
            } else {
                println("Not a Collektive program, the robots stay still: ${command?.program}")
            }
        }
    } finally {
        withContext(NonCancellable) {
            flockJob?.cancelAndJoin()
            motors.stopAll()
            client.unsubscribe(FORMATION_TOPIC)
            client.unsubscribe("/neighbors/+")
            client.unsubscribe("/pose/+")
            subscriptions.forEach { it.cancelAndJoin() }
            client.disconnect()
        }
    }
}

/** Runs the flock towards [waypoint] on the update loop, until it is cancelled. */
private suspend fun runFlock(provider: EnvironmentProvider, motors: MqttMotorsActuator, waypoint: Point) {
    var current = WorldSnapshot(emptyMap(), emptyMap())
    val orchestrator = AggregateOrchestrator(
        neighborsOf = { id -> current.neighborsOf(id) },
        program = { flock(current.poses.getValue(localId), waypoint) },
    )
    updateLoop(
        period = ROUND_TIME,
        provider = provider,
        tick = { world ->
            current = world
            orchestrator.tick(world.robots).mapValues { (id, velocity) ->
                toCommand(world.poses.getValue(id), velocity)
            }
        },
        actuator = motors,
    )
}

/** Turns the [velocity] of the flock into a motor command: go to where the velocity points. */
private fun toCommand(pose: RobotPose, velocity: Vector): MotorCommand =
    goTo(pose, Point(pose.x + velocity.x, pose.y + velocity.y), STOP_SPEED)
