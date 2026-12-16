package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static ua.tqs.joyride.unit.support.TestEntities.company;
import static ua.tqs.joyride.unit.support.TestEntities.hub;
import static ua.tqs.joyride.unit.support.TestEntities.vehicle;
import static ua.tqs.joyride.unit.support.TestEntities.vehicleStatus;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.service.telemetry.FleetScenarioPort;
import ua.tqs.joyride.service.telemetry.FleetScenarioService;
import ua.tqs.joyride.service.telemetry.ScenarioVehicle;
import ua.tqs.joyride.service.telemetry.ScenarioVehicle.ScenarioHub;

/** SCRUM-429: a vehicle added on the platform is given to the fleet simulator, from every vehicle's last state. */
@ExtendWith(MockitoExtension.class)
class FleetScenarioServiceTest {

    @Mock
    private VehicleRepository vehicles;
    @Mock
    private ObjectProvider<FleetScenarioPort> provider;
    @Mock
    private FleetScenarioPort scenario;
    @Captor
    private ArgumentCaptor<List<ScenarioVehicle>> published;

    private FleetScenarioService service;
    private Hub ria;
    private Vehicle known;

    @BeforeEach
    void setUp() {
        service = new FleetScenarioService(vehicles, provider);
        ria = hub(company(), "Hub Ria");
        ria.setLatitude(new BigDecimal("40.641100"));
        ria.setLongitude(new BigDecimal("-8.653600"));
        known = vehicle("RT-MOL-01", VehicleState.AVAILABLE);
        known.setHub(ria);
        known.setLocked(true);
        known.setEnergyLevel(new BigDecimal("84.50"));
        known.setLatitude(new BigDecimal("40.614300"));
        known.setLongitude(new BigDecimal("-8.751400"));
        known.setFault("FLAT_TIRE", null, Instant.parse("2026-12-15T10:00:00Z"));
    }

    @Test
    void withNoScenarioPortNothingIsRead() {
        when(provider.getIfAvailable()).thenReturn(null);

        service.sync();

        verifyNoInteractions(vehicles);
    }

    @Test
    void aScenarioWithEveryVehicleIsLeftAlone() {
        when(provider.getIfAvailable()).thenReturn(scenario);
        when(vehicles.findAllWithCodeForScenario()).thenReturn(List.of(known));
        when(scenario.vehicleCodes()).thenReturn(Set.of("RT-MOL-01"));

        service.sync();

        verify(scenario, never()).publish(anyList());
    }

    /** MQTT topics are case-sensitive: the new scenario gives the simulator JoyRide's code as it is. */
    @Test
    void aVehicleTheScenarioHasInAnotherCaseIsGivenAgain() {
        when(provider.getIfAvailable()).thenReturn(scenario);
        when(vehicles.findAllWithCodeForScenario()).thenReturn(List.of(known));
        when(scenario.vehicleCodes()).thenReturn(Set.of("rt-mol-01"));

        service.sync();

        verify(scenario).publish(anyList());
    }

    @Test
    void aNewVehicleIsGivenWithEveryVehicleAtItsLastState() {
        Vehicle added = newVehicleAtRia();
        when(provider.getIfAvailable()).thenReturn(scenario);
        when(vehicles.findAllWithCodeForScenario()).thenReturn(List.of(known, added));
        when(scenario.vehicleCodes()).thenReturn(Set.of("RT-MOL-01"));

        service.sync();

        verify(scenario).publish(published.capture());
        ScenarioHub hubRia = new ScenarioHub(ria.getId().toString(), "Hub Ria", new BigDecimal("40.641100"),
                new BigDecimal("-8.653600"));
        assertThat(published.getValue()).containsExactly(
                new ScenarioVehicle("RT-MOL-01", new BigDecimal("84.50"), new BigDecimal("40.614300"),
                        new BigDecimal("-8.751400"), hubRia, "FLAT_TIRE", Instant.parse("2026-12-15T10:00:00Z")),
                new ScenarioVehicle("RT-MOL-6", null, null, null, hubRia, null, null));
    }

    @Test
    void aNewVehicleWaitsWhileAnotherIsOnATrip() {
        known.setStatus(vehicleStatus(VehicleState.IN_USE));
        when(provider.getIfAvailable()).thenReturn(scenario);
        when(vehicles.findAllWithCodeForScenario()).thenReturn(List.of(known, newVehicleAtRia()));
        when(scenario.vehicleCodes()).thenReturn(Set.of("RT-MOL-01"));

        service.sync();

        verify(scenario, never()).publish(anyList());
    }

    @Test
    void aNewVehicleWaitsWhileAnotherIsUnlocked() {
        known.setLocked(false);
        when(provider.getIfAvailable()).thenReturn(scenario);
        when(vehicles.findAllWithCodeForScenario()).thenReturn(List.of(known, newVehicleAtRia()));
        when(scenario.vehicleCodes()).thenReturn(Set.of("RT-MOL-01"));

        service.sync();

        verify(scenario, never()).publish(anyList());
    }

    /** Neither can be in the scenario, so neither is missing from it: no restart for them. */
    @Test
    void vehiclesWithNoPlaceOrACodeTheSimulatorCannotHaveAreNotMissing() {
        Vehicle nowhere = vehicle("RT-MOL-7", VehicleState.AVAILABLE);
        nowhere.setHub(hub(company(), "Hub without a position"));
        Vehicle badCode = vehicle("RT MOL 8", VehicleState.AVAILABLE);
        badCode.setHub(ria);
        when(provider.getIfAvailable()).thenReturn(scenario);
        when(vehicles.findAllWithCodeForScenario()).thenReturn(List.of(known, nowhere, badCode));
        when(scenario.vehicleCodes()).thenReturn(Set.of("RT-MOL-01"));

        service.sync();

        verify(scenario, never()).publish(anyList());
    }

    @Test
    void aScenarioThatCannotBeWrittenIsTriedAgainLater() {
        when(provider.getIfAvailable()).thenReturn(scenario);
        when(vehicles.findAllWithCodeForScenario()).thenReturn(List.of(known, newVehicleAtRia()));
        when(scenario.vehicleCodes()).thenReturn(Set.of("RT-MOL-01"));
        doThrow(new UncheckedIOException(new IOException("read-only volume"))).when(scenario).publish(anyList());

        assertThatCode(service::sync).doesNotThrowAnyException();
        assertThatCode(service::sync).doesNotThrowAnyException();

        verify(scenario, times(2)).publish(anyList());
    }

    private Vehicle newVehicleAtRia() {
        Vehicle added = vehicle("RT-MOL-6", VehicleState.AVAILABLE);
        added.setHub(ria);
        return added;
    }
}
