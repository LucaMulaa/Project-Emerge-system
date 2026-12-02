package it.unibo.demo

import it.nicolasfarabegoli.mktt.MkttClient
import it.unibo.core.aggregate.AggregateOrchestrator
import it.unibo.core.aggregate.countRobotsPerIsland
import it.unibo.core.flock.flock
import it.unibo.core.loop.EnvironmentProvider
import it.unibo.core.loop.updateLoop
import it.unibo.core.navgrad.navGrad
import it.unibo.core.program.formationCommandOf
import it.unibo.core.robot.Point
import it.unibo.core.robot.toCommand
import it.unibo.core.world.WorldSnapshot
import it.unibo.mqtt.MqttAggregateActuator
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
private const val FORMATION_TOPIC = "/config/formation"
private const val DEFAULT_X = 5.0
private const val DEFAULT_Y = 3.0
private val ROUND_TIME = 100.milliseconds
private const val DEFAULT_MOVERS = 3.0
private const val DEFAULT_ARRIVAL = 1.0
private const val ROUNDS_PER_LOG = 50

/**
 * Waits for the program chosen in the dashboard: "flock" moves all the robots towards a waypoint,
 * "navGrad" moves some of them towards the chosen robot, anything else stops them.
 * The robot counter always runs, so the dashboard shows how many robots are in each island.
 */
fun main(): Unit = runBlocking {
    val client = MkttClient {
        brokerUrl = "localhost"
        port = BROKER_PORT
    }
    client.connect()
    val provider = MqttEnvironmentProvider(client)
    val subscriptions = provider.start(this)
    val motors = MqttMotorsActuator(client)
    val counterJob = launch { runCounter(provider, client) }
    var programJob: Job? = null
    try {
        client.subscribe(FORMATION_TOPIC).collect { message ->
            val command = formationCommandOf(message.payloadAsString())
            programJob?.cancelAndJoin()
            motors.stopAll()
            if (command?.program == "flock") {
                val waypoint = Point(command.params["waypointX"] ?: DEFAULT_X, command.params["waypointY"] ?: DEFAULT_Y)
                println("Flock towards $waypoint")
                programJob = this@runBlocking.launch { runFlock(provider, motors, waypoint) }
            } else if (command?.program == "navGrad") {
                val source = command.leaderId
                if (source == null) {
                    println("navGrad without a source: pick a leader in the dashboard")
                } else {
                    val movers = command.params["movers"]?.toInt() ?: DEFAULT_MOVERS.toInt()
                    val arrival = command.params["arrivalRadius"] ?: DEFAULT_ARRIVAL
                    println("navGrad towards $source with $movers movers")
                    programJob = this@runBlocking.launch { runNavGrad(provider, motors, source, movers, arrival) }
                }
            } else {
                println("Not a Collektive program, the robots stay still: ${command?.program}")
            }
        }
    } finally {
        withContext(NonCancellable) {
            counterJob.cancelAndJoin()
            programJob?.cancelAndJoin()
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

/** Runs the navigation gradient towards [source] on the update loop, until it is cancelled. */
private suspend fun runNavGrad(
    provider: EnvironmentProvider,
    motors: MqttMotorsActuator,
    source: String,
    moversCount: Int,
    arrivalRadius: Double,
) {
    var current = WorldSnapshot(emptyMap(), emptyMap())
    var movers = emptySet<String>()
    val orchestrator = AggregateOrchestrator(
        neighborsOf = { id -> current.neighborsOf(id) },
        program = {
            navGrad(
                pose = current.poses.getValue(localId),
                isSource = localId == source,
                isMover = localId in movers,
                arrivalRadius = arrivalRadius,
            )
        },
    )
    updateLoop(
        period = ROUND_TIME,
        provider = provider,
        tick = { world ->
            current = world
            movers = world.robots.filter { it != source }.sorted().takeLast(moversCount).toSet()
            orchestrator.tick(world.robots).mapValues { (id, velocity) ->
                toCommand(world.poses.getValue(id), velocity)
            }
        },
        actuator = motors,
    )
}

/**
 * Counts the robots of each island on the update loop and
 * publishes the count on /aggregate/<id>, until it is cancelled.
 */
private suspend fun runCounter(provider: EnvironmentProvider, client: MkttClient) {
    var current = WorldSnapshot(emptyMap(), emptyMap())
    val orchestrator = AggregateOrchestrator(
        neighborsOf = { id -> current.neighborsOf(id) },
        program = { countRobotsPerIsland() },
    )
    var round = 0
    updateLoop(
        period = ROUND_TIME,
        provider = provider,
        tick = { world ->
            current = world
            orchestrator.tick(world.robots)
        },
        actuator = MqttAggregateActuator(client, program = "counter"),
        boundary = { world ->
            if (round % ROUNDS_PER_LOG == 0) println("round $round: ${world.robots.size} robots")
            round++
        },
    )
}
