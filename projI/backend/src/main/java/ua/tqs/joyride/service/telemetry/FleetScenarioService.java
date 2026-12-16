package ua.tqs.joyride.service.telemetry;

import java.util.List;
import java.util.Objects;
import java.util.SortedSet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.service.telemetry.ScenarioVehicle.ScenarioHub;

/**
 * Gives the fleet simulator the vehicles JoyRide adds (SCRUM-429). Every
 * {@code joyride.telemetry.scenario.sync-interval} it compares the platform's vehicles with the simulator's scenario;
 * when one is missing, and as soon as the whole fleet is parked and locked ({@link FleetScenarioRules#canRestart}), it
 * gives the simulator a new scenario with every vehicle at its last known energy level, hub and fault, so the restart
 * changes nothing but the new vehicles. A vehicle with no position and no hub with one cannot be placed, so it waits
 * until its hub has a position.
 *
 * <p>{@link FleetScenarioTrigger} also runs it right after a vehicle is registered or edited; one run at a time. It
 * holds no transaction: the fleet comes in one query, with what the scenario needs loaded, so no database connection
 * stays open while the scenario is read or written.
 *
 * <p>With the telemetry off, or no file set for the scenario, there is no {@link FleetScenarioPort} and it does
 * nothing. A scenario that cannot be read or written is logged and tried again at the next run.
 */
@Service
public class FleetScenarioService {

    private static final Logger log = LoggerFactory.getLogger(FleetScenarioService.class);

    private final VehicleRepository vehicles;
    private final ObjectProvider<FleetScenarioPort> port;
    /** The vehicles last logged as waiting, so the log says it once, not at every run. */
    private SortedSet<String> waiting;

    public FleetScenarioService(VehicleRepository vehicles, ObjectProvider<FleetScenarioPort> port) {
        this.vehicles = vehicles;
        this.port = port;
    }

    @Scheduled(initialDelayString = "${joyride.telemetry.scenario.sync-interval:PT30S}",
            fixedDelayString = "${joyride.telemetry.scenario.sync-interval:PT30S}")
    public synchronized void sync() {
        FleetScenarioPort scenario = port.getIfAvailable();
        if (scenario == null) {
            return;
        }
        try {
            List<Vehicle> fleet = vehicles.findAllWithCodeForScenario().stream()
                    .filter(vehicle -> FleetScenarioRules.isSimulatorId(vehicle.getCode())).toList();
            List<ScenarioVehicle> simulated = fleet.stream().map(FleetScenarioService::toScenario)
                    .filter(ScenarioVehicle::canBePlaced).toList();
            SortedSet<String> missing = FleetScenarioRules.missing(scenario.vehicleCodes(),
                    simulated.stream().map(ScenarioVehicle::code).toList());
            if (missing.isEmpty()) {
                waiting = null;
                return;
            }
            if (!FleetScenarioRules.canRestart(fleet)) {
                if (!missing.equals(waiting)) {
                    log.info("Vehicles {} wait for the fleet simulator: a vehicle is on a trip or unlocked", missing);
                    waiting = missing;
                }
                return;
            }
            scenario.publish(simulated);
            waiting = null;
            log.info("Fleet simulator given a new scenario with the vehicles {}", missing);
        } catch (RuntimeException e) {
            log.warn("Fleet simulator's scenario not updated ({}: {})", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    private static ScenarioVehicle toScenario(Vehicle vehicle) {
        Hub hub = vehicle.getHub();
        ScenarioHub scenarioHub = hub == null ? null
                : new ScenarioHub(Objects.toString(hub.getId()), hub.getName(), hub.getLatitude(), hub.getLongitude());
        return new ScenarioVehicle(vehicle.getCode(), vehicle.getEnergyLevel(), vehicle.getLatitude(),
                vehicle.getLongitude(), scenarioHub, vehicle.getFaultCode(), vehicle.getFaultSince());
    }
}
