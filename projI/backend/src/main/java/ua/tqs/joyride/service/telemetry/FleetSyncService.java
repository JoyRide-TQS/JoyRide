package ua.tqs.joyride.service.telemetry;

import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.service.telemetry.SimulatedVehicle.SimulatedHub;

/**
 * Gives the fleet simulator the platform's vehicles (SCRUM-432), through the {@link FleetSyncPort}: every
 * {@code joyride.telemetry.fleet-sync-interval}, and at once when a vehicle is registered or edited or the simulator
 * starts ({@link FleetSyncTrigger}). Each vehicle goes with its last known energy level, position and fault, and its
 * hub; the simulator adds those it does not have, removes those not given (a retired vehicle leaves at the next run)
 * and keeps the others as they are. A vehicle with no position and no hub with one cannot be placed, so it waits until
 * its hub has a position.
 *
 * <p>With the telemetry off there is no {@link FleetSyncPort} and it does nothing. A fleet that cannot be sent is
 * logged and sent again at the next run. One run at a time.
 */
@Service
public class FleetSyncService {

    private static final Logger log = LoggerFactory.getLogger(FleetSyncService.class);

    private final VehicleRepository vehicles;
    private final ObjectProvider<FleetSyncPort> port;
    /** How many vehicles were last handed to the broker, so the log says when that changes, not at every run. */
    private int lastSent = -1;

    public FleetSyncService(VehicleRepository vehicles, ObjectProvider<FleetSyncPort> port) {
        this.vehicles = vehicles;
        this.port = port;
    }

    @Scheduled(initialDelayString = "${joyride.telemetry.fleet-sync-interval:PT30S}",
            fixedDelayString = "${joyride.telemetry.fleet-sync-interval:PT30S}")
    @Transactional(readOnly = true)
    public synchronized void sync() {
        FleetSyncPort simulator = port.getIfAvailable();
        if (simulator == null) {
            return;
        }
        try {
            List<SimulatedVehicle> fleet = vehicles.findAllWithCodeForFleetSync().stream()
                    .filter(FleetSyncRules::isSimulated)
                    .map(FleetSyncService::toSimulated)
                    .filter(SimulatedVehicle::canBePlaced)
                    .toList();
            // A fleet the adapter dropped (broker down) is not logged as given, and goes again at the next run
            if (simulator.publish(fleet) && fleet.size() != lastSent) {
                log.info("Fleet simulator given {} vehicles", fleet.size());
                lastSent = fleet.size();
            }
        } catch (RuntimeException e) {
            log.warn("Fleet not sent to the simulator ({}: {})", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    private static SimulatedVehicle toSimulated(Vehicle vehicle) {
        Hub hub = vehicle.getHub();
        SimulatedHub simulatedHub = hub == null ? null
                : new SimulatedHub(Objects.toString(hub.getId()), hub.getLatitude(), hub.getLongitude());
        String energyType = vehicle.getEnergyType() == null ? null : vehicle.getEnergyType().name();
        return new SimulatedVehicle(vehicle.getCode(), energyType, vehicle.getEnergyLevel(), vehicle.getLatitude(),
                vehicle.getLongitude(), simulatedHub, vehicle.getFaultCode());
    }
}
