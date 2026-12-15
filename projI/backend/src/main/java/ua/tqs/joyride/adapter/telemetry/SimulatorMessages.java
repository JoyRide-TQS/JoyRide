package ua.tqs.joyride.adapter.telemetry;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.regex.Pattern;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.entity.operator.FaultSeverity;
import ua.tqs.joyride.service.telemetry.FaultChange;
import ua.tqs.joyride.service.telemetry.VehicleFaultEvent;
import ua.tqs.joyride.service.telemetry.VehicleReading;

/**
 * Reads the fleet simulator's messages (contract 1.x of github.com/o-reis/tqs-telemetry-simulator, SCRUM-264) into the
 * platform's {@link VehicleReading} and {@link VehicleFaultEvent}. Only this class knows the simulator's format.
 *
 * <p>It is a tolerant reader: unknown fields, event types and severities are ignored. A message that breaks the
 * contract (not JSON, another major version, a topic that does not match the payload, a missing or out-of-range field)
 * throws {@link InvalidTelemetryMessageException}.
 */
public class SimulatorMessages {

    /** {@code fleet/{fleetId}/vehicles/{vehicleId}/telemetry} and {@code .../events}. */
    public static final String TELEMETRY = "telemetry";
    public static final String EVENTS = "events";

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    /** Fault codes are UPPER_SNAKE_CASE; 64 characters fit {@code vehicle.fault_code}. */
    private static final Pattern FAULT_CODE = Pattern.compile("[A-Z0-9_]{1,64}");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final JsonMapper json;
    private final String fleetId;

    public SimulatorMessages(JsonMapper json, String fleetId) {
        this.json = json;
        this.fleetId = fleetId;
    }

    /** The topics to subscribe to: every vehicle's telemetry and events in the fleet. */
    public String[] subscriptions() {
        return new String[] {topicOf("+", TELEMETRY), topicOf("+", EVENTS)};
    }

    public String topicOf(String vehicleId, String kind) {
        return "fleet/" + fleetId + "/vehicles/" + vehicleId + "/" + kind;
    }

    /** The kind of message a topic carries ({@link #TELEMETRY} or {@link #EVENTS}), or empty for any other topic. */
    public Optional<String> kindOf(String topic) {
        String[] levels = topic.split("/", -1);
        if (levels.length != 5 || !"fleet".equals(levels[0]) || !fleetId.equals(levels[1])
                || !"vehicles".equals(levels[2])) {
            return Optional.empty();
        }
        return TELEMETRY.equals(levels[4]) || EVENTS.equals(levels[4]) ? Optional.of(levels[4]) : Optional.empty();
    }

    /** A telemetry message, published on {@code .../telemetry}. */
    public VehicleReading reading(String topic, byte[] payload) {
        Envelope envelope = envelope(topic, payload, "telemetry");
        JsonNode data = envelope.data();
        BigDecimal battery = batteryPercent(data);
        boolean locked = locked(data);
        Position position = position(data);
        return new VehicleReading(envelope.vehicleId(), envelope.timestamp(), battery, locked,
                position.latitude(), position.longitude(), faultCode(data, true));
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
