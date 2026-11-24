package ua.tqs.joyride.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleStatus;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.repository.payment.PaymentMethodRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;

/**
 * The Flyway migration seeds every lookup table with exactly the values of its Java enum.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class LookupRepositoriesIT {

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

    @Autowired
    private VehicleTypeRepository vehicleTypes;

    @Autowired
    private MaintenanceTicketStatusRepository ticketStatuses;

    @Autowired
    private TripStatusRepository tripStatuses;

    @Autowired
    private BookingStatusRepository bookingStatuses;

    @Autowired
    private PaymentMethodRepository paymentMethods;

    @ParameterizedTest
    @EnumSource(VehicleState.class)
    void vehicleStatusIsSeeded(VehicleState state) {
        assertThat(vehicleStatuses.findByStatus(state)).get().extracting(VehicleStatus::getStatus).isEqualTo(state);
    }

    @ParameterizedTest
    @EnumSource(VehicleCategory.class)
    void vehicleTypeIsSeeded(VehicleCategory category) {
        assertThat(vehicleTypes.findByType(category)).get().satisfies(t -> assertThat(t.getType()).isEqualTo(category));
    }

    @ParameterizedTest
    @EnumSource(MaintenanceTicketState.class)
    void maintenanceTicketStatusIsSeeded(MaintenanceTicketState state) {
        assertThat(ticketStatuses.findByStatus(state)).get().satisfies(s -> assertThat(s.getStatus()).isEqualTo(state));
    }

    @ParameterizedTest
    @EnumSource(TripState.class)
    void tripStatusIsSeeded(TripState state) {
        assertThat(tripStatuses.findByStatus(state)).get().satisfies(s -> assertThat(s.getStatus()).isEqualTo(state));
    }

    @ParameterizedTest
    @EnumSource(BookingState.class)
    void bookingStatusIsSeeded(BookingState state) {
        assertThat(bookingStatuses.findByStatus(state)).get().satisfies(s -> assertThat(s.getStatus()).isEqualTo(state));
    }

    @ParameterizedTest
    @EnumSource(PaymentMethodType.class)
    void paymentMethodIsSeeded(PaymentMethodType method) {
        assertThat(paymentMethods.findByMethod(method)).get().satisfies(m -> assertThat(m.getMethod()).isEqualTo(method));
    }

    @Test
    void lookupTablesHoldNoExtraValues() {
        assertThat(vehicleStatuses.count()).isEqualTo(VehicleState.values().length);
        assertThat(vehicleTypes.count()).isEqualTo(VehicleCategory.values().length);
        assertThat(ticketStatuses.count()).isEqualTo(MaintenanceTicketState.values().length);
        assertThat(tripStatuses.count()).isEqualTo(TripState.values().length);
        assertThat(bookingStatuses.count()).isEqualTo(BookingState.values().length);
        assertThat(paymentMethods.count()).isEqualTo(PaymentMethodType.values().length);
    }

    @Test
    void lookupValueCannotBeDuplicated() {
        VehicleStatus duplicate = new VehicleStatus();
        duplicate.setStatus(VehicleState.AVAILABLE);

        assertThatThrownBy(() -> vehicleStatuses.saveAndFlush(duplicate))
            .isInstanceOf(DataIntegrityViolationException.class);
    }
}
