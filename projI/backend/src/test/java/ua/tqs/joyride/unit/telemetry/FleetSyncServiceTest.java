package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static ua.tqs.joyride.unit.support.TestEntities.company;
import static ua.tqs.joyride.unit.support.TestEntities.hub;
import static ua.tqs.joyride.unit.support.TestEntities.trip;
import static ua.tqs.joyride.unit.support.TestEntities.vehicle;
import static ua.tqs.joyride.unit.support.TestEntities.vehicleStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.service.telemetry.FleetSyncPort;
import ua.tqs.joyride.service.telemetry.FleetSyncService;
import ua.tqs.joyride.service.telemetry.RoutePoint;
import ua.tqs.joyride.service.telemetry.SimulatedVehicle;
import ua.tqs.joyride.service.telemetry.SimulatedVehicle.SimulatedHub;

/**
 * SCRUM-432: the fleet simulator is given every vehicle it can simulate, each at its last known state, whatever the
 * other vehicles are doing: nothing restarts, so no vehicle has to wait for a trip to end.
 */
@ExtendWith(MockitoExtension.class)
class FleetSyncServiceTest {

    @Mock
    private VehicleRepository vehicles;
    @Mock
    private TripRepository trips;
    @Mock
    private ObjectProvider<FleetSyncPort> provider;
    @Mock
    private FleetSyncPort simulator;
    @Captor
    private ArgumentCaptor<List<SimulatedVehicle>> published;

    private FleetSyncService service;
    private Hub ria;
    private SimulatedHub simulatedRia;
    private Vehicle known;

    @BeforeEach
    void setUp() {
        service = new FleetSyncService(vehicles, trips, provider);
        ria = hub(company(), "Hub Ria");
        ria.setLatitude(new BigDecimal("40.641100"));
        ria.setLongitude(new BigDecimal("-8.653600"));
        simulatedRia = new SimulatedHub(ria.getId().toString(), new BigDecimal("40.641100"),
                new BigDecimal("-8.653600"));
        known = vehicle("RT-MOL-01", VehicleState.AVAILABLE);
        known.setHub(ria);
        known.setEnergyType(EnergyType.ELECTRIC);
        known.setEnergyLevel(new BigDecimal("84.50"));
        known.setLatitude(new BigDecimal("40.614300"));
        known.setLongitude(new BigDecimal("-8.751400"));
        known.setFault("FLAT_TIRE", null, Instant.parse("2026-12-15T10:00:00Z"));
    }

    @Test
    void withTheTelemetryOffNothingIsRead() {
        when(provider.getIfAvailable()).thenReturn(null);

        service.sync();

        verifyNoInteractions(vehicles);
    }

    @Test
    void everyVehicleIsGivenAtItsLastState() {
        Vehicle added = newVehicleAtRia();
        when(provider.getIfAvailable()).thenReturn(simulator);
        when(vehicles.findAllWithCodeForFleetSync()).thenReturn(List.of(known, added));
        when(simulator.publish(anyList())).thenReturn(true);

        service.sync();

        verify(simulator).publish(published.capture());
        assertThat(published.getValue()).containsExactly(
                new SimulatedVehicle("RT-MOL-01", "ELECTRIC", new BigDecimal("84.50"), new BigDecimal("40.614300"),
                        new BigDecimal("-8.751400"), simulatedRia, "FLAT_TIRE"),
                new SimulatedVehicle("RT-MOL-6", null, null, null, null, simulatedRia, null));
    }

    /** Unlike a scenario restart, a vehicle on a trip no longer holds the others back. */
    @Test
    void aVehicleOnATripDoesNotHoldTheOthersBack() {
        known.setStatus(vehicleStatus(VehicleState.IN_USE));
        known.setLocked(false);
        when(provider.getIfAvailable()).thenReturn(simulator);
        when(vehicles.findAllWithCodeForFleetSync()).thenReturn(List.of(known, newVehicleAtRia()));

        service.sync();

        verify(simulator).publish(published.capture());
        assertThat(published.getValue()).extracting(SimulatedVehicle::code).containsExactly("RT-MOL-01", "RT-MOL-6");
    }

    /** A simulator that restarts during a trip adds the vehicle on its route, so it rides on. */
    @Test
    void aVehicleOnATripIsGivenItsTripsStops() {
        known.setStatus(vehicleStatus(VehicleState.IN_USE));
        Trip running = trip(company(), ria, TripState.IN_PROGRESS, Instant.parse("2026-12-15T10:00:00Z"),
                Instant.parse("2026-12-15T11:00:00Z"));
        running.setRoute("""
                {"stops": [{"name": "Canal Central", "lat": 40.641100, "lon": -8.653600},
                            {"name": "Costa Nova", "lat": 40.612500, "lon": -8.749200}]}""");
        when(provider.getIfAvailable()).thenReturn(simulator);
        when(vehicles.findAllWithCodeForFleetSync()).thenReturn(List.of(known, newVehicleAtRia()));
        when(trips.findByVehicleIdAndStatusStatus(known.getId(), TripState.IN_PROGRESS)).thenReturn(List.of(running));

        service.sync();

        verify(simulator).publish(published.capture());
        assertThat(published.getValue()).extracting(SimulatedVehicle::route).containsExactly(
                List.of(new RoutePoint(new BigDecimal("40.641100"), new BigDecimal("-8.653600")),
                        new RoutePoint(new BigDecimal("40.612500"), new BigDecimal("-8.749200"))),
                List.of());
    }

    @Test
    void vehiclesWithNoPlaceACodeTheSimulatorCannotHaveOrRetiredAreLeftOut() {
        Vehicle nowhere = vehicle("RT-MOL-7", VehicleState.AVAILABLE);
        nowhere.setHub(hub(company(), "Hub without a position"));
        Vehicle badCode = vehicle("RT MOL 8", VehicleState.AVAILABLE);
        badCode.setHub(ria);
        Vehicle retired = vehicle("RT-MOL-9", VehicleState.RETIRED);
        retired.setHub(ria);
        when(provider.getIfAvailable()).thenReturn(simulator);
        when(vehicles.findAllWithCodeForFleetSync()).thenReturn(List.of(known, nowhere, badCode, retired));

        service.sync();

        verify(simulator).publish(published.capture());
        assertThat(published.getValue()).extracting(SimulatedVehicle::code).containsExactly("RT-MOL-01");
    }

    /** The same fleet is given at every run, sent or dropped, so a simulator that missed one gets the next. */
    @Test
    void theSameFleetIsGivenAgainAtEveryRun() {
        when(provider.getIfAvailable()).thenReturn(simulator);
        when(vehicles.findAllWithCodeForFleetSync()).thenReturn(List.of(known));
        when(simulator.publish(anyList())).thenReturn(true, true, false, true);

        for (int run = 0; run < 4; run++) {
            service.sync();
        }

        verify(simulator, times(4)).publish(published.capture());
        assertThat(published.getAllValues()).allSatisfy(fleet ->
                assertThat(fleet).extracting(SimulatedVehicle::code).containsExactly("RT-MOL-01"));
    }

    @Test
    void aFleetThatCannotBeSentIsSentAgainLater() {
        when(provider.getIfAvailable()).thenReturn(simulator);
        when(vehicles.findAllWithCodeForFleetSync()).thenReturn(List.of(known));
        doThrow(new IllegalStateException("broker down")).when(simulator).publish(anyList());

        assertThatCode(service::sync).doesNotThrowAnyException();
        assertThatCode(service::sync).doesNotThrowAnyException();

        verify(simulator, times(2)).publish(anyList());
    }

    private Vehicle newVehicleAtRia() {
        Vehicle added = vehicle("RT-MOL-6", VehicleState.AVAILABLE);
        added.setHub(ria);
        return added;
    }
}
