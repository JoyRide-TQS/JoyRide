package ua.tqs.joyride.integration.persistence.tourist;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Role;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;

@DataJpaTest
@Import(TestcontainersConfiguration.class)
class BookingRepositoryIT {

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private BookingStatusRepository bookingStatuses;

    @Autowired
    private TouristRepository tourists;

    @Autowired
    private TestEntityManager em;

    @Test
    void touristSharesTheIdOfItsUser() {
        User user = em.persist(TestData.user(Role.TOURIST));
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        tourist.setBirthDate(LocalDate.of(2000, 1, 15));
        tourists.saveAndFlush(tourist);
        em.clear();

        Tourist loaded = tourists.findById(user.getId()).orElseThrow();

        assertThat(loaded.getUserId()).isEqualTo(user.getId());
        assertThat(loaded.getBirthDate()).isEqualTo(LocalDate.of(2000, 1, 15));
        assertThat(loaded.getUser().getRole()).isEqualTo(Role.TOURIST);
    }

    @Test
    void savesAndLoadsABooking() {
        Tourist tourist = new Tourist();
        tourist.setUser(em.persist(TestData.user(Role.TOURIST)));
        em.persist(tourist);
        Company company = em.persist(TestData.company());
        Trip trip = em.persist(TestData.trip(company, null, null));

        Booking booking = new Booking();
        booking.setSeats(2);
        booking.setPrice(new BigDecimal("30.00"));
        booking.setCode("BK-TEST-0001");
        booking.setStatus(bookingStatuses.findByStatus(BookingState.CONFIRMED).orElseThrow());
        booking.setTourist(tourist);
        booking.setTrip(trip);
        booking.setCheckedInAt(TestData.at(55));
        bookings.saveAndFlush(booking);
        em.clear();

        Booking loaded = bookings.findById(booking.getId()).orElseThrow();

        assertThat(loaded.getSeats()).isEqualTo(2);
        assertThat(loaded.getPrice()).isEqualByComparingTo("30.00");
        assertThat(loaded.getCode()).isEqualTo("BK-TEST-0001");
        assertThat(loaded.getStatus().getStatus()).isEqualTo(BookingState.CONFIRMED);
        assertThat(loaded.getTourist().getUserId()).isEqualTo(tourist.getUserId());
        assertThat(loaded.getTrip().getId()).isEqualTo(trip.getId());
        assertThat(loaded.getCheckedInAt()).isEqualTo(TestData.at(55));
        assertThat(loaded.getCreatedAt()).isNotNull();
    }
}
