package ua.tqs.joyride.simulator.mqtt;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import ua.tqs.joyride.simulator.fleet.CommandResult;
import ua.tqs.joyride.simulator.fleet.FaultEvent;
import ua.tqs.joyride.simulator.fleet.FleetEntry;
import ua.tqs.joyride.simulator.fleet.GeoPoint;
import ua.tqs.joyride.simulator.fleet.Hub;
import ua.tqs.joyride.simulator.fleet.Reading;

/**
 * JoyRide's fleet contract 1.2.0 (README.md): the topics, and the messages the simulator writes (telemetry, fault
 * events, replies to commands, hello) and reads (commands, the fleet). Only this class knows the format. It is a
 * tolerant reader: unknown fields are ignored; a message that breaks the contract throws
 * {@link InvalidMessageException}.
 */
public class FleetMessages {

    static final String SCHEMA_VERSION = "1.2.0";
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private final JsonMapper json;
    private final String fleetId;

    public FleetMessages(JsonMapper json, String fleetId) {
        if (fleetId == null || !IDENTIFIER.matcher(fleetId).matches()) {
            throw new IllegalArgumentException("The fleet id must be 1 to 64 letters, digits, - or _");
        }
        this.json = json;
        this.fleetId = fleetId;
    }

    // ----- Topics -----

    /** What the simulator subscribes to: every vehicle's commands, and the fleet. */
    public String[] subscriptions() {
        return new String[] {vehicleTopic("+", "commands/+"), fleetTopic()};
    }

    public String vehicleTopic(String vehicleId, String kind) {
        return "fleet/" + fleetId + "/vehicles/" + vehicleId + "/" + kind;
    }

    public String fleetTopic() {
        return "fleet/" + fleetId + "/simulator/fleet";
    }

    public String helloTopic() {
        return "fleet/" + fleetId + "/simulator/hello";
    }

    public boolean isFleet(String topic) {
        return fleetTopic().equals(topic);
    }

    // ----- Written -----

    public byte[] reading(Reading reading) {
        ObjectNode message = envelope("telemetry", reading.at(), reading.vehicleId());
        ObjectNode data = message.putObject("data");
        data.put("batteryPercent", reading.batteryPercent());
        data.put("lockState", reading.locked() ? "locked" : "unlocked");
        data.putObject("position").put("lat", reading.position().lat()).put("lon", reading.position().lon());
        data.put("hubId", reading.hubId());
        data.put("speedKmh", reading.speedKmh());
        data.put("faultCode", reading.faultCode());
        return json.writeValueAsBytes(message);
    }

    public byte[] event(FaultEvent event) {
        ObjectNode message = envelope("event", event.at(), event.vehicleId());
        ObjectNode data = message.putObject("data");
        data.put("eventType", event.raised() ? "FAULT_RAISED" : "FAULT_CLEARED");
        data.put("faultCode", event.code());
        data.put("severity", event.severity());
        data.putNull("lockState");
        return json.writeValueAsBytes(message);
    }

    public byte[] response(Command command, CommandResult result, Instant now) {
        ObjectNode message = envelope("response", now, command.vehicleId());
        ObjectNode data = message.putObject("data");
        data.put("commandId", command.commandId().toString());
        data.put("command", command.name());
        data.put("status", result.status());
        data.put("reason", result.reason());
        return json.writeValueAsBytes(message);
    }

    /** The simulator started and has no vehicle: the platform answers with the fleet. */
    public byte[] hello(Instant now) {
        ObjectNode message = envelope("hello", now, null);
        message.putObject("data");
        return json.writeValueAsBytes(message);
    }

    private ObjectNode envelope(String type, Instant at, String vehicleId) {
        ObjectNode message = json.createObjectNode();
        message.put("schemaVersion", SCHEMA_VERSION);
        message.put("messageId", UUID.randomUUID().toString());
        message.put("type", type);
        message.put("timestamp", at.toString());
        message.put("fleetId", fleetId);
        if (vehicleId != null) {
            message.put("vehicleId", vehicleId);
        }
        return message;
    }

    // ----- Read -----

    /** A command, on {@code fleet/{fleetId}/vehicles/{vehicleId}/commands/{name}}. */
    public Command command(String topic, byte[] payload) {
        String[] levels = topic.split("/", -1);
        if (levels.length != 6 || !"fleet".equals(levels[0]) || !fleetId.equals(levels[1])
                || !"vehicles".equals(levels[2]) || !"commands".equals(levels[4])) {
            throw new InvalidMessageException("Not a command topic");
        }
        JsonNode message = message(payload, "command");
        String vehicleId = text(message, "vehicleId");
        if (!vehicleId.equals(levels[3]) || !IDENTIFIER.matcher(vehicleId).matches()) {
            throw new InvalidMessageException("Topic and payload do not name the same vehicle");
        }
        JsonNode data = object(message, "data");
        UUID commandId;
        try {
            commandId = UUID.fromString(text(data, "commandId"));
        } catch (IllegalArgumentException e) {
            throw new InvalidMessageException("commandId is not a UUID");
        }
        Instant expiresAt = null;
        JsonNode expires = data.get("expiresAt");
        if (expires != null && !expires.isNull()) {
            expiresAt = instant(expires, "expiresAt");
        }
        return new Command(vehicleId, levels[5], commandId, expiresAt, route(data));
    }

    /** The fleet, on {@link #fleetTopic()}. An entry that breaks the contract is left out. */
    public List<FleetEntry> fleet(byte[] payload) {
        JsonNode data = object(message(payload, "fleet"), "data");
        JsonNode list = data.get("vehicles");
        if (list == null || !list.isArray()) {
            throw new InvalidMessageException("vehicles is not a list");
        }
        List<FleetEntry> entries = new ArrayList<>();
        for (JsonNode vehicle : list) {
            try {
                entries.add(entry(vehicle));
            } catch (InvalidMessageException e) {
                // one bad vehicle does not keep the others out
            }
        }
        return entries;
    }

    private FleetEntry entry(JsonNode vehicle) {
        String vehicleId = text(vehicle, "vehicleId");
        if (!IDENTIFIER.matcher(vehicleId).matches()) {
            throw new InvalidMessageException("vehicleId is not an identifier");
        }
        JsonNode battery = vehicle.get("batteryPercent");
        Double batteryPercent = battery == null || battery.isNull() ? null : number(battery, "batteryPercent");
        if (batteryPercent != null && (batteryPercent < 0 || batteryPercent > 100)) {
            throw new InvalidMessageException("batteryPercent out of 0 to 100");
        }
        JsonNode position = vehicle.get("position");
        JsonNode hub = vehicle.get("hub");
        Hub kept = null;
        if (hub != null && !hub.isNull()) {
            String hubId = text(hub, "id");
            if (!IDENTIFIER.matcher(hubId).matches()) {
                throw new InvalidMessageException("hub id is not an identifier");
            }
            kept = new Hub(hubId, point(hub));
        }
        return new FleetEntry(vehicleId, optionalText(vehicle, "energyType"), batteryPercent,
                position == null || position.isNull() ? null : point(position), kept,
                optionalText(vehicle, "faultCode"), route(vehicle));
    }

    /** The optional {@code route}: a list of {@code {lat, lon}}; none when missing or null. */
    private static List<GeoPoint> route(JsonNode node) {
        List<GeoPoint> route = new ArrayList<>();
        JsonNode points = node.get("route");
        if (points != null && !points.isNull()) {
            if (!points.isArray()) {
                throw new InvalidMessageException("route is not a list");
            }
            for (JsonNode point : points) {
                route.add(point(point));
            }
        }
        return route;
    }

    private JsonNode message(byte[] payload, String type) {
        JsonNode message;
        try {
            message = json.readTree(payload);
        } catch (JacksonException e) {
            throw new InvalidMessageException("Not JSON");
        }
        if (message == null || !message.isObject()) {
            throw new InvalidMessageException("Not a JSON object");
        }
        if (!text(message, "schemaVersion").startsWith("1.")) {
            throw new InvalidMessageException("Unsupported schemaVersion");
        }
        if (!type.equals(text(message, "type"))) {
            throw new InvalidMessageException("type is not " + type);
        }
        if (!fleetId.equals(text(message, "fleetId"))) {
            throw new InvalidMessageException("Another fleet");
        }
        return message;
    }

    private static GeoPoint point(JsonNode node) {
        try {
            return new GeoPoint(number(node.get("lat"), "lat"), number(node.get("lon"), "lon"));
        } catch (IllegalArgumentException e) {
            throw new InvalidMessageException("Position out of range");
        }
    }

    private static JsonNode object(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isObject()) {
            throw new InvalidMessageException(field + " is not an object");
        }
        return value;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || !value.isString()) {
            throw new InvalidMessageException(field + " is not a string");
        }
        return value.stringValue();
    }

    private static String optionalText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : text(node, field);
    }

    private static double number(JsonNode value, String field) {
        if (value == null || !value.isNumber()) {
            throw new InvalidMessageException(field + " is not a number");
        }
        return value.doubleValue();
    }

    private static Instant instant(JsonNode value, String field) {
        if (!value.isString()) {
            throw new InvalidMessageException(field + " is not a time");
        }
        try {
            return Instant.parse(value.stringValue());
        } catch (DateTimeParseException e) {
            throw new InvalidMessageException(field + " is not a UTC time");
        }
    }
}
