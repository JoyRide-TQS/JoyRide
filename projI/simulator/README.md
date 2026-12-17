# Fleet simulator

JoyRide's own fleet simulator (SCRUM-432). It stands for the vehicles: every `tick` (10 s) it publishes each
vehicle's energy level, position, lock state and fault to the MQTT broker (RabbitMQ), and it answers the platform's
lock and unlock commands. A vehicle unlocked for a trip rides the trip's route, stop by stop, then goes back to its hub.

It replaces the image Group 11 published for the course, whose `unlock` carried no route (its vehicles rode to a hub
it chose at random) and which only read its vehicles at start-up. The message contract keeps that image's 1.0.0 one,
which the backend reads, and adds to it (1.1.0 and 1.2.0 below).

Java 21 and Spring Boot, without a web server: it only talks MQTT (Eclipse Paho).

## Run it

Docker Compose builds and starts it with the rest of the application (`projI/docker-compose.yaml`, service
`simulator`). On its own, with a broker on localhost:

```bash
cd projI/simulator
SIMULATOR_MQTT_USERNAME=<user> SIMULATOR_MQTT_PASSWORD=<password> ./mvnw spring-boot:run
```

Tests: `./mvnw test` (unit tests, no Docker) and `./mvnw verify` (also the integration tests against RabbitMQ in
Testcontainers, and the coverage check, 80 % of lines).

## Settings

Each one also comes from the environment, as in the second column.

| Setting | Environment | Default | Meaning |
|---|---|---|---|
| `simulator.mqtt.host`, `.port` | `SIMULATOR_MQTT_HOST`, `SIMULATOR_MQTT_PORT` | `localhost`, `1883` | The broker |
| `simulator.mqtt.username`, `.password` | `SIMULATOR_MQTT_USERNAME`, `SIMULATOR_MQTT_PASSWORD` | none | The broker's user (`RABBITMQ_USER`, `RABBITMQ_PASSWORD` in `projI/.env`); never committed |
| `simulator.mqtt.client-id` | `SIMULATOR_MQTT_CLIENT_ID` | `joyride-simulator` | Unique on the broker |
| `simulator.mqtt.reconnect-interval` | `SIMULATOR_MQTT_RECONNECTINTERVAL` | `PT5S` | Wait before trying the first connection, or a subscription that failed or the broker refused, again; Paho reconnects by itself after that |
| `simulator.fleet-id` | `SIMULATOR_FLEET_ID` | `joyride` | Must equal the backend's `joyride.telemetry.fleet-id` |
| `simulator.tick` | `SIMULATOR_TICK` | `PT10S` | How often every vehicle moves on and reports. The admin's system health shows the simulator down after a minute with no message |
| `simulator.ride-speed-kmh` | `SIMULATOR_RIDE_SPEED_KMH` | `15` | How fast a vehicle rides |
| `simulator.drain-percent-per-minute` | `SIMULATOR_DRAIN_PERCENT_PER_MINUTE` | `1` | Energy used per minute while riding |
| `simulator.charge-percent-per-minute` | `SIMULATOR_CHARGE_PERCENT_PER_MINUTE` | `2` | Energy gained per minute while parked at its hub, for an electric or hybrid vehicle |
| `simulator.fault-probability` | `SIMULATOR_FAULT_PROBABILITY` | `0` | Chance per tick that a vehicle without a fault gets one (`FLAT_TIRE`, `BRAKE_WEAR` warnings; `BATTERY_OVERHEAT` critical) |
| `simulator.fault-duration` | `SIMULATOR_FAULT_DURATION` | `PT10M` | How long a fault lasts before it clears by itself |
| `simulator.hub-radius-metres` | `SIMULATOR_HUB_RADIUS_METRES` | `25` | How close to its hub a vehicle is at the hub |
| `simulator.seed` | `SIMULATOR_SEED` | a new one each run | The same seed gives the same random faults |

A setting out of range stops it from starting.

## How the vehicles behave

The platform gives the fleet (see `fleet` below): the simulator adds each vehicle it does not have yet, parked and
locked at its last position (or else at its hub), with its last energy level (or else 100 %) and its current fault. It
keeps simulating the vehicles it has as they are; nothing restarts. A vehicle the fleet no longer has (retired, or its
code changed) is removed and stops reporting. A vehicle with neither a position nor a hub is left out. A parked vehicle
whose hub changed is taken to the new one. A vehicle added while it is on a trip (the simulator restarted during it:
its `route`) rides on along the route, from the stop nearest to it, then back to its hub.

| State | Reports | Energy |
|---|---|---|
| Parked | `locked`; its hub's `hubId` when within `hub-radius-metres` of it, else `null`; speed 0 | Charges at its hub, if electric or hybrid |
| Riding | `unlocked`, `hubId` `null`, speed `ride-speed-kmh` | Drains; with none left it stops and waits where it is |
| Waiting | `unlocked`, its hub's `hubId` when at its hub; speed 0 | Does not change |

| Command | Parked | Riding | Waiting |
|---|---|---|---|
| `unlock` | With a route: rides its points in order, then back to its hub, and waits there. With none: waits where it is. A vehicle with a fault is `REJECTED` with `VEHICLE_FAULT` | With the route of the trip it rides (a repeated message), or none: `COMPLETED`, nothing changes. With another route, or after a refused `lock` (its trip ended): rides the new route, as when parked | Same as riding |
| `lock` | `COMPLETED`, nothing changes | `REJECTED` with `NOT_AT_HUB`: the trip is over, so it leaves the rest of its route, goes straight back to its hub and locks itself as soon as it stops (at the hub, or wherever its energy runs out). One with no hub is locked where it is, `COMPLETED` | Locked where it is, `COMPLETED` |
| `ping` | `COMPLETED` | `COMPLETED` | `COMPLETED` |
| `repair` | Clears its fault (`FAULT_CLEARED`), `COMPLETED` | Same | Same |

Any command is `REJECTED` with `EXPIRED` (and not applied) when it arrives after its `expiresAt` (exactly at it is on
time), and with `UNKNOWN_VEHICLE` for a vehicle the simulator does not have. A message that breaks the contract, or an
unknown command, is logged and dropped, with no reply.

Commands, the fleet and ticks run on one thread, in the order they arrive: a command never runs during a tick.

## Message contract 1.2.0

QoS 1 everywhere; nothing is retained. Every message has the same envelope:

| Field | Meaning |
|---|---|
| `schemaVersion` | `1.2.0`. A reader only rejects another major version, and ignores fields it does not know |
| `messageId` | A new UUID |
| `type` | `telemetry`, `event`, `command`, `response`, `fleet` or `hello` |
| `timestamp` | UTC, ISO 8601, e.g. `2026-12-15T17:00:00Z` |
| `fleetId` | The fleet, equal to the topic's |
| `vehicleId` | The vehicle, equal to the topic's: 1 to 64 letters, digits, `-` or `_`. Not in `fleet` and `hello` |
| `data` | Depends on `type` |

| Topic | From → to | `type` | `data` |
|---|---|---|---|
| `fleet/{fleetId}/vehicles/{vehicleId}/telemetry` | simulator → backend | `telemetry` | `batteryPercent` (0 to 100), `lockState` (`locked`, `unlocked`), `position` (`{lat, lon}`), `hubId` (or `null` away from its hub), `speedKmh`, `faultCode` (or `null`) |
| `fleet/{fleetId}/vehicles/{vehicleId}/events` | simulator → backend | `event` | `eventType` (`FAULT_RAISED`, `FAULT_CLEARED`), `faultCode`, `severity` (`INFO`, `WARNING`, `CRITICAL`), `lockState` (`null`) |
| `fleet/{fleetId}/vehicles/{vehicleId}/commands/{lock\|unlock\|ping\|repair}` | backend → simulator | `command` | `commandId` (UUID), `expiresAt` (optional, UTC), and for `unlock` the optional `route` (1.1.0): `[{lat, lon}, ...]`, the trip's stops in order |
| `fleet/{fleetId}/vehicles/{vehicleId}/responses` | simulator → backend | `response` | `commandId`, `command`, `status` (`COMPLETED`, `REJECTED`, `FAILED`), `reason` (`null` when completed) |
| `fleet/{fleetId}/simulator/fleet` (1.1.0) | backend → simulator | `fleet` | `vehicles`: `[{vehicleId, energyType, batteryPercent, position, hub: {id, lat, lon}, faultCode, route}, ...]`, each value `null` when not known; `route` (1.2.0, optional) is the stops of its trip in progress, `[{lat, lon}, ...]`, absent when it is on no trip. The whole fleet: a vehicle not in it is removed. A vehicle that breaks the contract is left out, not the others |
| `fleet/{fleetId}/simulator/hello` (1.1.0) | simulator → backend | `hello` | `{}`. Sent on every connection, and on every tick while it has no vehicles (so the backend knows it is working): the backend answers with the fleet |

Example of an `unlock` with a route:

```json
{
  "schemaVersion": "1.2.0",
  "messageId": "c3a1f8d0-6a24-4f67-b1d2-9e3e4a5b6c03",
  "type": "command",
  "timestamp": "2026-12-15T17:00:00Z",
  "fleetId": "joyride",
  "vehicleId": "RT-TUK-01",
  "data": {
    "commandId": "e5b2a9c1-0d3f-4a8e-8b77-1c2d3e4f5a04",
    "expiresAt": "2026-12-15T17:00:30Z",
    "route": [{"lat": 40.6411, "lon": -8.6536}, {"lat": 40.6125, "lon": -8.7492}]
  }
}
```
