package ua.tqs.joyride.adapter.telemetry;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import ua.tqs.joyride.service.telemetry.VehicleCommand;

/**
 * The commands sent to the simulator that wait for a reply, and what their replies said (SCRUM-429 AC7). A reply only
 * gets logged and counted: the vehicle's readings, not the reply, show its state. A reply to a command this backend
 * did not send, or no longer waits for, is ignored.
 *
 * <p>The counter {@code joyride.telemetry.command.replies} (docs/OBSERVABILITY.md) counts the replies by
 * {@code command} ({@code lock}, {@code unlock}) and {@code status} ({@code completed}, {@code rejected},
 * {@code failed}), every pair registered at 0.
 */
public class CommandReplies {

    public static final String METRIC = "joyride.telemetry.command.replies";
    private static final String[] STATUSES = {"COMPLETED", "REJECTED", "FAILED"};

    private static final Logger log = LoggerFactory.getLogger(CommandReplies.class);

    private final Map<UUID, Sent> waiting = new ConcurrentHashMap<>();
    private final Map<String, Counter> counters = new ConcurrentHashMap<>();
    private final Duration keepFor;
    private final Clock clock;

    /**
     * @param keepFor how long a command waits for its reply; one that comes later is ignored
     */
    public CommandReplies(MeterRegistry meters, Duration keepFor, Clock clock) {
        this.keepFor = keepFor;
        this.clock = clock;
        for (VehicleCommand command : VehicleCommand.values()) {
            String name = SimulatorMessages.commandName(command);
            for (String status : STATUSES) {
                counters.put(key(name, status), Counter.builder(METRIC)
                        .description("Replies of the fleet simulator to the backend's commands, by command and status")
                        .tag("command", name)
                        .tag("status", status.toLowerCase(Locale.ROOT))
                        .register(meters));
            }
        }
    }

    /** The command was sent and waits for its reply. Commands that waited too long are forgotten. */
    public void sent(UUID commandId, String vehicleCode, VehicleCommand command) {
        Instant now = clock.instant();
        waiting.values().removeIf(sent -> expired(sent, now));
        waiting.put(commandId, new Sent(vehicleCode, SimulatorMessages.commandName(command), now));
    }

    /** The command could not be sent: no reply will come. */
    public void notSent(UUID commandId) {
        waiting.remove(commandId);
    }

    /**
     * Logs and counts a reply. Returns false when it answers no command this backend waits for, or one that waited
     * longer than {@code keepFor}: it is ignored.
     */
    public boolean received(CommandReply reply) {
        Sent sent = waiting.get(reply.commandId());
        if (sent != null && expired(sent, clock.instant())) {
            waiting.remove(reply.commandId());
            log.debug("Late reply {} to command {} ignored", reply.status(), reply.commandId());
            return false;
        }
        if (sent == null || !sent.command().equals(reply.command()) || !sent.vehicleCode().equals(reply.vehicleId())) {
            log.debug("Reply {} to an unknown command {} ignored", reply.status(), reply.commandId());
            return false;
        }
        waiting.remove(reply.commandId());
        counters.get(key(sent.command(), reply.status())).increment();
        if (reply.completed()) {
            log.debug("Command {} {} of vehicle {} completed", sent.command(), reply.commandId(), sent.vehicleCode());
        } else {
            log.warn("Command {} {} of vehicle {} {}: {}", sent.command(), reply.commandId(), sent.vehicleCode(),
                    reply.status(), reply.reason());
        }
        return true;
    }

    /** How many commands wait for a reply. */
    int waiting() {
        return waiting.size();
    }

    private boolean expired(Sent sent, Instant now) {
        return sent.at().plus(keepFor).isBefore(now);
    }

    private static String key(String command, String status) {
        return command + "/" + status;
    }

    private record Sent(String vehicleCode, String command, Instant at) {
    }
}
