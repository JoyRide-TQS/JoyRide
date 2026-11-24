package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleStatus;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.service.operator.VehicleReservations;

/**
 * A vehicle is RESERVED while it has at least one scheduled trip (SCRUM-56 AC1, AC9): assigning it to a trip reserves
 * an AVAILABLE vehicle, and taking it off a trip (replaced, or the trip cancelled) makes it AVAILABLE again once no
 * other scheduled trip has it. Other states (in use, maintenance) are left alone: their own stories own them.
 */
@ExtendWith(MockitoExtension.class)
class VehicleReservationsTest {

    @Mock
    private TripRepository trips;

    @Mock
    private VehicleStatusRepository statuses;

    private VehicleReservations reservations;

    private final UUID tripId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        reservations = new VehicleReservations(trips, statuses);
        for (VehicleState state : VehicleState.values()) {
            lenient().when(statuses.findByStatus(state)).thenReturn(Optional.of(status(state)));
        }
    }

    @Test
    void reservesAnAvailableVehicle() {
        Vehicle vehicle = vehicle(VehicleState.AVAILABLE);

        reservations.reserve(vehicle);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void aReservedVehicleStaysReserved() {
        Vehicle vehicle = vehicle(VehicleState.RESERVED);

        reservations.reserve(vehicle);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void releasesAVehicleWithoutAnotherScheduledTrip() {
        Vehicle vehicle = vehicle(VehicleState.RESERVED);
        when(trips.existsByVehicleIdAndStatusStatusAndIdNot(vehicle.getId(), TripState.SCHEDULED, tripId))
                .thenReturn(false);

        reservations.release(vehicle, tripId);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void aVehicleWithAnotherScheduledTripStaysReserved() {
        Vehicle vehicle = vehicle(VehicleState.RESERVED);
        when(trips.existsByVehicleIdAndStatusStatusAndIdNot(vehicle.getId(), TripState.SCHEDULED, tripId))
                .thenReturn(true);

        reservations.release(vehicle, tripId);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.RESERVED);
    }

    @ParameterizedTest
    @EnumSource(value = VehicleState.class, names = {"AVAILABLE", "IN_USE", "UNDER_MAINTENANCE", "INACTIVE",
        "RETIRED"})
    void releasingLeavesAnyOtherStateAlone(VehicleState state) {
        Vehicle vehicle = vehicle(state);

        reservations.release(vehicle, tripId);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(state);
        verify(trips, never()).existsByVehicleIdAndStatusStatusAndIdNot(any(), any(), any());
    }

    @ParameterizedTest
    @EnumSource(value = VehicleState.class, names = {"IN_USE", "UNDER_MAINTENANCE", "INACTIVE", "RETIRED"})
    void reservingLeavesAnyOtherStateAlone(VehicleState state) {
        Vehicle vehicle = vehicle(state);

        reservations.reserve(vehicle);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(state);
    }

    // ----- SCRUM-57: a trip starts and ends (BR5: RESERVED -> IN_USE -> AVAILABLE) -----

    @ParameterizedTest
    @EnumSource(value = VehicleState.class, names = {"AVAILABLE", "RESERVED"})
    void startingATripPutsTheVehicleInUse(VehicleState state) {
        Vehicle vehicle = vehicle(state);

        reservations.startUsing(vehicle);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.IN_USE);
    }

    @Test
    void endingATripMakesTheVehicleAvailableWithoutAnotherScheduledTrip() {
        Vehicle vehicle = vehicle(VehicleState.IN_USE);
        when(trips.existsByVehicleIdAndStatusStatusAndIdNot(vehicle.getId(), TripState.SCHEDULED, tripId))
                .thenReturn(false);

        reservations.finishUsing(vehicle, tripId);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void endingATripKeepsTheVehicleReservedForItsOtherScheduledTrips() { // agreed with the PO, as in SCRUM-56
        Vehicle vehicle = vehicle(VehicleState.IN_USE);
        when(trips.existsByVehicleIdAndStatusStatusAndIdNot(vehicle.getId(), TripState.SCHEDULED, tripId))
                .thenReturn(true);

        reservations.finishUsing(vehicle, tripId);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.RESERVED);
    }

    @ParameterizedTest
    @EnumSource(value = VehicleState.class, names = {"AVAILABLE", "RESERVED", "UNDER_MAINTENANCE", "INACTIVE",
        "RETIRED"})
    void endingATripLeavesAVehicleThatIsNotInUseAlone(VehicleState state) {
        Vehicle vehicle = vehicle(state);

        reservations.finishUsing(vehicle, tripId);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(state);
    }

    @Test
    void aVehicleWithoutAStateIsLeftAlone() { // vehicles stored before SCRUM-51 may have none
        Vehicle vehicle = new Vehicle();

        reservations.reserve(vehicle);
        reservations.release(vehicle, tripId);
        reservations.finishUsing(vehicle, tripId);

        assertThat(vehicle.getStatus()).isNull();
    }

    private static Vehicle vehicle(VehicleState state) {
        Vehicle vehicle = new Vehicle();
        ReflectionTestUtils.setField(vehicle, "id", UUID.randomUUID());
        vehicle.setStatus(status(state));
        return vehicle;
    }

    private static VehicleStatus status(VehicleState state) {
        VehicleStatus status = new VehicleStatus();
        status.setStatus(state);
        return status;
    }
}
