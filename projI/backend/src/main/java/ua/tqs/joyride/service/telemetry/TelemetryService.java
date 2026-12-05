package ua.tqs.joyride.service.telemetry;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.repository.operator.VehicleRepository;

/**
 * Updates each vehicle from its telemetry (SCRUM-264): energy level, lock state, position, time of the last reading and
 * current fault. A fault is only recorded, for the operator to see: the vehicle keeps its state and no maintenance
 * ticket is opened. The vehicle's hub is the operator's choice and never changes here.
 *
 * <p>Metrics (docs/OBSERVABILITY.md): {@code joyride.telemetry.messages} counts the messages by {@code kind}
 * ({@code reading}, {@code fault_event}) and {@code outcome}; {@code joyride.telemetry.delay} times how long a reading
 * took from the vehicle to its state on the platform (SLO2: under 5 s).
 */
@Service
public class TelemetryService implements TelemetryPort {

    public static final String MESSAGES_METRIC = "joyride.telemetry.messages";
    public static final String DELAY_METRIC = "joyride.telemetry.delay";

    private static final Logger log = LoggerFactory.getLogger(TelemetryService.class);

    private final VehicleRepository vehicles;
    private final Clock clock;
    private final MeterRegistry meters;
    private final Timer delay;

    public TelemetryService(VehicleRepository vehicles, Clock clock, MeterRegistry meters) {
        this.vehicles = vehicles;
        this.clock = clock;
        this.meters = meters;
        this.delay = Timer.builder(DELAY_METRIC)
                .description("Time from a vehicle's reading to its state on the platform (SLO2)")
                .publishPercentileHistogram()
                .serviceLevelObjectives(Duration.ofSeconds(5))
                .register(meters);
    }

    @Override
    @Transactional
    public TelemetryOutcome record(VehicleReading reading) {
        Optional<Vehicle> found = vehicleWithCode(reading.vehicleCode());
        if (found.isEmpty()) {
            return counted("reading", TelemetryOutcome.UNKNOWN_VEHICLE, reading.vehicleCode());
        }
        Vehicle vehicle = found.get();
        if (!TelemetryRules.isNewer(vehicle.getLastTelemetryAt(), reading.at())) {
            return counted("reading", TelemetryOutcome.STALE, reading.vehicleCode());
        }
        vehicle.setEnergyLevel(reading.energyLevel());
        vehicle.setLocked(reading.locked());
        if (reading.hasPosition()) {
            vehicle.setLatitude(reading.latitude());
            vehicle.setLongitude(reading.longitude());
        }
        vehicle.setLastTelemetryAt(reading.at());
        apply(vehicle, TelemetryRules.afterReading(faultOf(vehicle), reading.faultCode(), reading.at()));

        Duration sinceReading = Duration.between(reading.at(), clock.instant());
        if (!sinceReading.isNegative()) {
            delay.record(sinceReading);
        }
        return counted("reading", TelemetryOutcome.APPLIED, reading.vehicleCode());
    }

    @Override
    @Transactional
    public TelemetryOutcome record(VehicleFaultEvent event) {
        Optional<Vehicle> found = vehicleWithCode(event.vehicleCode());
        if (found.isEmpty()) {
            return counted("fault_event", TelemetryOutcome.UNKNOWN_VEHICLE, event.vehicleCode());
        }
        Vehicle vehicle = found.get();
        FaultState before = faultOf(vehicle);
        FaultState after = TelemetryRules.afterEvent(before, event, vehicle.getLastTelemetryAt());
        if (after.equals(before)) {
            return counted("fault_event", TelemetryOutcome.STALE, event.vehicleCode());
        }
        apply(vehicle, after);
        if (after.isNone()) {
            log.info("Vehicle {} fault {} cleared", vehicle.getCode(), event.faultCode());
        } else if (!after.code().equals(before.code())) {
            log.info("Vehicle {} reported fault {} ({})", vehicle.getCode(), after.code(), after.severity());
        }
        return counted("fault_event", TelemetryOutcome.APPLIED, event.vehicleCode());
    }

    /** No vehicle when two have the code (only the service keeps it unique): which one is meant is unknown. */
    private Optional<Vehicle> vehicleWithCode(String code) {
        List<Vehicle> found = vehicles.findAllByCodeIgnoreCase(code);
        if (found.size() > 1) {
            log.warn("Telemetry of vehicle {} ignored: {} vehicles have that code", code, found.size());
        }
        return found.size() == 1 ? Optional.of(found.getFirst()) : Optional.empty();
    }

    private static FaultState faultOf(Vehicle vehicle) {
        return vehicle.getFaultCode() == null ? FaultState.NONE
                : new FaultState(vehicle.getFaultCode(), vehicle.getFaultSeverity(), vehicle.getFaultSince());
    }

    private static void apply(Vehicle vehicle, FaultState fault) {
        vehicle.setFault(fault.code(), fault.severity(), fault.since());
    }

    private TelemetryOutcome counted(String kind, TelemetryOutcome outcome, String vehicleCode) {
        if (outcome != TelemetryOutcome.APPLIED) {
            log.debug("Telemetry {} of vehicle {} ignored: {}", kind, vehicleCode, outcome);
        }
        Counter.builder(MESSAGES_METRIC)
                .description("Telemetry messages received, by kind and outcome")
                .tag("kind", kind)
                .tag("outcome", outcome.name().toLowerCase(Locale.ROOT))
                .register(meters)
                .increment();
        return outcome;
    }
}
