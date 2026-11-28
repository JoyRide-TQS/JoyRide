package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static ua.tqs.joyride.unit.support.TestEntities.vehicleStatus;
import static ua.tqs.joyride.unit.support.TestEntities.withId;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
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
            lenient().when(statuses.findByStatus(state)).thenReturn(Optional.of(vehicleStatus(state)));
        }
    }

    @ParameterizedTest
    @EnumSource(value = VehicleState.class, names = {"AVAILABLE", "RESERVED"})
    void reservingAnAvailableOrReservedVehicleLeavesItReserved(VehicleState state) {
        Vehicle vehicle = vehicle(state);

        reservations.reserve(vehicle);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.RESERVED);
    }

    @ParameterizedTest(name = "another scheduled trip {0}: {1}")
    @CsvSource({"false, AVAILABLE", "true, RESERVED"})
    void releasingKeepsTheVehicleReservedOnlyForAnotherScheduledTrip(boolean hasAnotherTrip, VehicleState expected) {
        Vehicle vehicle = vehicle(VehicleState.RESERVED);
        when(trips.existsByVehicleIdAndStatusStatusAndIdNot(vehicle.getId(), TripState.SCHEDULED, tripId))
                .thenReturn(hasAnotherTrip);

        reservations.release(vehicle, tripId);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(expected);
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

    /** Agreed with the PO, as in SCRUM-56: the vehicle stays RESERVED for its other scheduled trips. */
    @ParameterizedTest(name = "another scheduled trip {0}: {1}")
    @CsvSource({"false, AVAILABLE", "true, RESERVED"})
    void endingATripKeepsTheVehicleReservedOnlyForAnotherScheduledTrip(boolean hasAnotherTrip, VehicleState expected) {
        Vehicle vehicle = vehicle(VehicleState.IN_USE);
        when(trips.existsByVehicleIdAndStatusStatusAndIdNot(vehicle.getId(), TripState.SCHEDULED, tripId))
                .thenReturn(hasAnotherTrip);

        reservations.finishUsing(vehicle, tripId);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(expected);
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
        Vehicle vehicle = withId(new Vehicle());
        vehicle.setStatus(vehicleStatus(state));
        return vehicle;
    }
}
