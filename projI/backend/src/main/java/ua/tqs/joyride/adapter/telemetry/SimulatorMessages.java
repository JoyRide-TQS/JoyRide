package ua.tqs.joyride.adapter.telemetry;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import ua.tqs.joyride.entity.operator.FaultSeverity;
import ua.tqs.joyride.service.telemetry.FaultChange;
import ua.tqs.joyride.service.telemetry.RoutePoint;
import ua.tqs.joyride.service.telemetry.SimulatedVehicle;
import ua.tqs.joyride.service.telemetry.VehicleCommand;
import ua.tqs.joyride.service.telemetry.VehicleFaultEvent;
import ua.tqs.joyride.service.telemetry.VehicleReading;

/**
 * Reads the fleet simulator's messages (JoyRide's fleet contract 1.x, projI/simulator/README.md; SCRUM-264,
 * SCRUM-432) into the platform's {@link VehicleReading} and {@link VehicleFaultEvent}, the replies to its commands and
 * its {@code hello} when it starts; and writes the lock and unlock commands (SCRUM-429), an unlock with its trip's
 * route, and the fleet the simulator simulates. Only this class knows the simulator's format.
 *
 * <p>It is a tolerant reader: unknown fields, event types and severities are ignored. A message that breaks the
 * contract (not JSON, another major version, a topic that does not match the payload, a missing or out-of-range field)
 * throws {@link InvalidTelemetryMessageException}.
 */
public class SimulatorMessages {

    /** {@code fleet/{fleetId}/vehicles/{vehicleId}/telemetry}, {@code .../events} and {@code .../responses}. */
    public static final String TELEMETRY = "telemetry";
    public static final String EVENTS = "events";
    public static final String RESPONSES = "responses";
    /** {@code fleet/{fleetId}/simulator/hello}: the simulator started and knows no vehicle yet (SCRUM-432). */
    public static final String HELLO = "hello";
    /** The contract version of the messages the backend writes. */
    static final String SCHEMA_VERSION = "1.2.0";

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    /** Fault codes and reasons are UPPER_SNAKE_CASE; 64 characters fit {@code vehicle.fault_code}. */
    private static final Pattern FAULT_CODE = Pattern.compile("[A-Z0-9_]{1,64}");
    private static final Pattern COMMAND = Pattern.compile("[a-z][a-z0-9_]{0,31}");
    private static final Pattern STATUSES = Pattern.compile("COMPLETED|REJECTED|FAILED");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final JsonMapper json;
    private final String fleetId;

    public SimulatorMessages(JsonMapper json, String fleetId) {
        this.json = json;
        this.fleetId = fleetId;
    }

    /** The topics to subscribe to: every vehicle's telemetry, events and replies to commands in the fleet. */
    public String[] subscriptions() {
        return new String[] {topicOf("+", TELEMETRY), topicOf("+", EVENTS), topicOf("+", RESPONSES), helloTopic()};
    }

    /** Where the simulator says it started: {@code fleet/{fleetId}/simulator/hello}. */
    public String helloTopic() {
        return "fleet/" + fleetId + "/simulator/" + HELLO;
    }

    /** Where the fleet goes to the simulator: {@code fleet/{fleetId}/simulator/fleet}. */
    public String fleetTopic() {
        return "fleet/" + fleetId + "/simulator/fleet";
    }

    /** Where a command to a vehicle goes: {@code fleet/{fleetId}/vehicles/{vehicleId}/commands/{lock|unlock}}. */
    public String commandTopic(String vehicleId, VehicleCommand command) {
        return topicOf(vehicleId, "commands/" + commandName(command));
    }

    /** The name of a command in the contract, also in its replies: {@code lock} or {@code unlock}. */
    public static String commandName(VehicleCommand command) {
        return command.name().toLowerCase(Locale.ROOT);
    }

    /**
     * A command message: the simulator rejects it with {@code EXPIRED} if it gets it after {@code expiresAt}, and
     * answers on {@code .../responses} with the {@code commandId}.
     */
    public byte[] command(String vehicleId, UUID messageId, UUID commandId, Instant now, Instant expiresAt,
            List<RoutePoint> route) {
        ObjectNode message = envelopeOf("command", messageId, now);
        message.put("vehicleId", vehicleId);
        ObjectNode data = message.putObject("data");
        data.put("commandId", commandId.toString());
        data.put("expiresAt", expiresAt.toString());
        if (!route.isEmpty()) {
            putRoute(data, route);
        }
        return json.writeValueAsBytes(message);
    }

    private static void putRoute(ObjectNode node, List<RoutePoint> route) {
        ArrayNode points = node.putArray("route");
        route.forEach(point -> points.addObject().put("lat", point.latitude()).put("lon", point.longitude()));
    }

    /**
     * The fleet the simulator simulates (SCRUM-432), on {@link #fleetTopic()}: each vehicle with its last known energy
     * level, position and fault, and its hub; one on a trip also with its trip's stops ({@code route}, 1.2.0). A value
     * not known yet is null.
     */
    public byte[] fleet(List<SimulatedVehicle> vehicles, UUID messageId, Instant now) {
        ObjectNode message = envelopeOf("fleet", messageId, now);
        ArrayNode list = message.putObject("data").putArray("vehicles");
        for (SimulatedVehicle vehicle : vehicles) {
            ObjectNode entry = list.addObject();
            entry.put("vehicleId", vehicle.code());
            entry.put("energyType", vehicle.energyType());
            entry.put("batteryPercent", vehicle.energyLevel());
            if (vehicle.hasPosition()) {
                entry.putObject("position").put("lat", vehicle.latitude()).put("lon", vehicle.longitude());
            } else {
                entry.putNull("position");
            }
            if (vehicle.hub() != null && vehicle.hub().hasPosition()) {
                entry.putObject("hub").put("id", vehicle.hub().id())
                        .put("lat", vehicle.hub().latitude()).put("lon", vehicle.hub().longitude());
            } else {
                entry.putNull("hub");
            }
            entry.put("faultCode", vehicle.faultCode());
            if (!vehicle.route().isEmpty()) {
                putRoute(entry, vehicle.route());
            }
        }
        return json.writeValueAsBytes(message);
    }

    /** A {@code hello} from the simulator, on {@link #helloTopic()}: checked like any message, then nothing to read. */
    public void hello(String topic, byte[] payload) {
        if (!helloTopic().equals(topic)) {
            throw new InvalidTelemetryMessageException("Unexpected topic");
        }
        JsonNode message = jsonObject(payload);
        ensureVersionAndType(message, HELLO);
        if (!fleetId.equals(text(message, "fleetId"))) {
            throw new InvalidTelemetryMessageException("Topic and payload do not name the same fleet");
        }
    }

    private ObjectNode envelopeOf(String type, UUID messageId, Instant now) {
        ObjectNode message = json.createObjectNode();
        message.put("schemaVersion", SCHEMA_VERSION);
        message.put("messageId", messageId.toString());
        message.put("type", type);
        message.put("timestamp", now.toString());
        message.put("fleetId", fleetId);
        return message;
    }

    public String topicOf(String vehicleId, String kind) {
        return "fleet/" + fleetId + "/vehicles/" + vehicleId + "/" + kind;
    }

    /**
     * The kind of message a topic carries ({@link #TELEMETRY}, {@link #EVENTS}, {@link #RESPONSES} or {@link #HELLO}),
     * or empty for any other topic.
     */
    public Optional<String> kindOf(String topic) {
        if (helloTopic().equals(topic)) {
            return Optional.of(HELLO);
        }
        String[] levels = topic.split("/", -1);
        if (levels.length != 5 || !"fleet".equals(levels[0]) || !fleetId.equals(levels[1])
                || !"vehicles".equals(levels[2])) {
            return Optional.empty();
        }
        return TELEMETRY.equals(levels[4]) || EVENTS.equals(levels[4]) || RESPONSES.equals(levels[4])
                ? Optional.of(levels[4]) : Optional.empty();
    }

    /** A telemetry message, published on {@code .../telemetry}. */
    public VehicleReading reading(String topic, byte[] payload) {
        Envelope envelope = envelope(topic, payload, "telemetry");
        JsonNode data = envelope.data();
        BigDecimal battery = batteryPercent(data);
        boolean locked = locked(data);
        Position position = position(data);
        return new VehicleReading(envelope.vehicleId(), envelope.timestamp(), battery, locked,
                position.latitude(), position.longitude(), faultCode(data, true), atHub(data));
    }

    /**
     * A reply to a command, published on {@code .../responses}. Its status is {@code COMPLETED}, {@code REJECTED} or
     * {@code FAILED}, with a reason unless it completed.
     */
    public CommandReply reply(String topic, byte[] payload) {
        Envelope envelope = envelope(topic, payload, "response");
        JsonNode data = envelope.data();
        UUID commandId;
        try {
            commandId = UUID.fromString(text(data, "commandId"));
        } catch (IllegalArgumentException e) {
            throw new InvalidTelemetryMessageException("commandId is not a UUID");
        }
        String command = text(data, "command");
        if (!COMMAND.matcher(command).matches()) {
            throw new InvalidTelemetryMessageException("command is not a command name");
        }
        String status = text(data, "status");
        if (!STATUSES.matcher(status).matches()) {
            throw new InvalidTelemetryMessageException("status is not COMPLETED, REJECTED or FAILED");
        }
        JsonNode reason = data.get("reason");
        String reasonCode = null;
        if (reason != null && !reason.isNull()) {
            if (!reason.isString() || !FAULT_CODE.matcher(reason.stringValue()).matches()) {
                throw new InvalidTelemetryMessageException("reason is not a code");
            }
            reasonCode = reason.stringValue();
        }
        return new CommandReply(envelope.vehicleId(), commandId, command, status, reasonCode);
    }

    /**
     * An event, published on {@code .../events}: a fault that appeared or went away. Other events (such as
     * {@code LOCK_CHANGED}, or a type added by a later minor version) are empty.
     */
    public Optional<VehicleFaultEvent> faultEvent(String topic, byte[] payload) {
        Envelope envelope = envelope(topic, payload, "event");
        JsonNode data = envelope.data();
        FaultChange change = switch (text(data, "eventType")) {
            case "FAULT_RAISED" -> FaultChange.RAISED;
            case "FAULT_CLEARED" -> FaultChange.CLEARED;
            default -> null;
        };
        if (change == null) {
            return Optional.empty();
        }
        return Optional.of(new VehicleFaultEvent(envelope.vehicleId(), envelope.timestamp(), faultCode(data, false),
                severity(data), change));
    }

    private Envelope envelope(String topic, byte[] payload, String type) {
        String[] levels = topic.split("/", -1);
        if (levels.length != 5) {
            throw new InvalidTelemetryMessageException("Unexpected topic");
        }
        JsonNode message = jsonObject(payload);
        ensureVersionAndType(message, type);
        String vehicleId = text(message, "vehicleId");
        if (!fleetId.equals(text(message, "fleetId")) || !fleetId.equals(levels[1])
                || !vehicleId.equals(levels[3]) || !IDENTIFIER.matcher(vehicleId).matches()) {
            throw new InvalidTelemetryMessageException("Topic and payload do not name the same fleet and vehicle");
        }
        Instant timestamp = timestamp(message);
        JsonNode data = message.get("data");
        if (data == null || !data.isObject()) {
            throw new InvalidTelemetryMessageException("data is not an object");
        }
        return new Envelope(vehicleId, timestamp, data);
    }

    private JsonNode jsonObject(byte[] payload) {
        JsonNode message;
        try {
            message = json.readTree(payload);
        } catch (JacksonException e) {
            throw new InvalidTelemetryMessageException("Not JSON");
        }
        if (message == null || !message.isObject()) {
            throw new InvalidTelemetryMessageException("Not a JSON object");
        }
        return message;
    }

    private static void ensureVersionAndType(JsonNode message, String type) {
        String version = text(message, "schemaVersion");
        if (!version.startsWith("1.")) {
            throw new InvalidTelemetryMessageException("Unsupported schemaVersion " + safe(version));
        }
        if (!type.equals(text(message, "type"))) {
            throw new InvalidTelemetryMessageException("type is not " + type);
        }
    }

    private static Instant timestamp(JsonNode message) {
        try {
            return Instant.parse(text(message, "timestamp"));
        } catch (DateTimeParseException e) {
            throw new InvalidTelemetryMessageException("timestamp is not a UTC time");
        }
    }

    private static BigDecimal batteryPercent(JsonNode data) {
        BigDecimal battery = number(data, "batteryPercent");
        if (battery.compareTo(BigDecimal.ZERO) < 0 || battery.compareTo(HUNDRED) > 0) {
            throw new InvalidTelemetryMessageException("batteryPercent out of 0 to 100");
        }
        return battery;
    }

    private static boolean locked(JsonNode data) {
        String lockState = text(data, "lockState");
        if (!"locked".equals(lockState) && !"unlocked".equals(lockState)) {
            throw new InvalidTelemetryMessageException("lockState is neither locked nor unlocked");
        }
        return "locked".equals(lockState);
    }

    /** The vehicle's position; a JSON null (no position known) has null coordinates. */
    private static Position position(JsonNode data) {
        JsonNode position = data.get("position");
        if (position == null) {
            throw new InvalidTelemetryMessageException("position is missing");
        }
        if (position.isNull()) {
            return new Position(null, null);
        }
        BigDecimal latitude = number(position, "lat");
        BigDecimal longitude = number(position, "lon");
        if (latitude.abs().compareTo(BigDecimal.valueOf(90)) > 0
                || longitude.abs().compareTo(BigDecimal.valueOf(180)) > 0) {
            throw new InvalidTelemetryMessageException("position out of range");
        }
        return new Position(latitude, longitude);
    }

    /**
     * Whether the vehicle is at a hub: its {@code hubId}, null while it rides between hubs. A message without the
     * field (it is required) is read as not at a hub, so it never triggers a lock.
     */
    private static boolean atHub(JsonNode data) {
        JsonNode hub = data.get("hubId");
        if (hub == null || hub.isNull()) {
            return false;
        }
        if (!hub.isString() || !IDENTIFIER.matcher(hub.stringValue()).matches()) {
            throw new InvalidTelemetryMessageException("hubId is not an identifier");
        }
        return true;
    }

    private static String faultCode(JsonNode data, boolean nullable) {
        JsonNode code = data.get("faultCode");
        if (code != null && code.isNull() && nullable) {
            return null;
        }
        if (code == null || !code.isString() || !FAULT_CODE.matcher(code.stringValue()).matches()) {
            throw new InvalidTelemetryMessageException("faultCode is not a fault code");
        }
        return code.stringValue();
    }

    /** An unknown severity, from a later minor version, is read as unknown (null). */
    private static FaultSeverity severity(JsonNode data) {
        return switch (text(data, "severity")) {
            case "INFO" -> FaultSeverity.INFO;
            case "WARNING" -> FaultSeverity.WARNING;
            case "CRITICAL" -> FaultSeverity.CRITICAL;
            default -> null;
        };
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isString()) {
            throw new InvalidTelemetryMessageException(field + " is not a string");
        }
        return value.stringValue();
    }

    private static BigDecimal number(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isNumber()) {
            throw new InvalidTelemetryMessageException(field + " is not a number");
        }
        return value.decimalValue();
    }

    /** Only a short, printable part of a value read from the message goes into a log. */
    private static String safe(String value) {
        String printable = value.replaceAll("[^A-Za-z0-9._-]", "?");
        return printable.length() > 20 ? printable.substring(0, 20) : printable;
    }

    private record Envelope(String vehicleId, Instant timestamp, JsonNode data) {
    }

    private record Position(BigDecimal latitude, BigDecimal longitude) {
    }
}
