package ua.tqs.joyride.integration.persistence.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentAlloc;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;
import ua.tqs.joyride.repository.payment.PaymentMethodRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;

/**
 * The allocations the tourist dashboard lists (SCRUM-68): those of the tourist's paid bookings they will take
 * (CONFIRMED) or took (COMPLETED), of a payment that went through, with what the dashboard shows of them already
 * loaded (so listing them asks no more queries).
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class PaymentAllocRepositoryIT {

    @Autowired
    private PaymentAllocRepository allocations;

    @Autowired
    private PaymentMethodRepository paymentMethods;

    @Autowired
    private BookingStatusRepository bookingStatuses;

    @Autowired
    private TestEntityManager em;

    private Tourist me;
    private Company company;

    @BeforeEach
    void setUp() {
        me = tourist();
        company = em.persist(TestData.company());
    }

    @Test
    void findsMyPaidBookingsToTakeAndTaken() {
        Booking confirmed = booking(me, BookingState.CONFIRMED);
        Booking completed = booking(me, BookingState.COMPLETED);
        paid(me, PaymentStatus.SUCCEEDED, confirmed, completed);
        em.flush();
        em.clear();

        assertThat(allocations.findShownOfTourist(me.getUserId()))
                .extracting(allocation -> allocation.getBooking().getId())
                .containsExactlyInAnyOrder(confirmed.getId(), completed.getId());
    }

    /** Unpaid ones stay in the cart; the others will not be taken. */
    @ParameterizedTest
    @EnumSource(value = BookingState.class, names = {"PENDING_PAYMENT", "EXPIRED", "CANCELLED"})
    void leavesOutBookingsTheTouristWillNotTake(BookingState state) {
        paid(me, PaymentStatus.SUCCEEDED, booking(me, state));
        em.flush();
        em.clear();

        assertThat(allocations.findShownOfTourist(me.getUserId())).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = {"PENDING", "FAILED"})
    void leavesOutPaymentsThatDidNotGoThrough(PaymentStatus status) {
        paid(me, status, booking(me, BookingState.CONFIRMED));
        em.flush();
        em.clear();

        assertThat(allocations.findShownOfTourist(me.getUserId())).isEmpty();
    }

    @Test
    void leavesOutAnotherTouristsBookings() {
        Tourist someoneElse = tourist();
        paid(someoneElse, PaymentStatus.SUCCEEDED, booking(someoneElse, BookingState.CONFIRMED));
        Booking mine = booking(me, BookingState.CONFIRMED);
        paid(me, PaymentStatus.SUCCEEDED, mine);
        em.flush();
        em.clear();

        assertThat(allocations.findShownOfTourist(me.getUserId()))
                .extracting(allocation -> allocation.getBooking().getId())
                .containsExactly(mine.getId());
        assertThat(allocations.findShownOfTourist(someoneElse.getUserId()))
                .extracting(allocation -> allocation.getBooking().getId())
                .doesNotContain(mine.getId());
    }

    /** The booking, its trip and company, its itinerary and the payment's method come with the allocation. */
    @Test
    void loadsWhatTheDashboardShows() {
        Itinerary itinerary = em.persist(TestData.itinerary(me.getUser(), company));
        Booking booking = booking(me, BookingState.CONFIRMED);
        booking.setItinerary(itinerary);
        paid(me, PaymentStatus.SUCCEEDED, booking);
        em.flush();
        em.clear();

        PaymentAlloc found = allocations.findShownOfTourist(me.getUserId()).getFirst();

        assertThat(Hibernate.isInitialized(found.getPayment())).as("payment").isTrue();
        assertThat(Hibernate.isInitialized(found.getPayment().getMethod())).as("method").isTrue();
        assertThat(Hibernate.isInitialized(found.getBooking())).as("booking").isTrue();
        assertThat(Hibernate.isInitialized(found.getBooking().getStatus())).as("status").isTrue();
        assertThat(Hibernate.isInitialized(found.getBooking().getItinerary())).as("itinerary").isTrue();
        assertThat(Hibernate.isInitialized(found.getBooking().getTrip())).as("trip").isTrue();
        assertThat(Hibernate.isInitialized(found.getBooking().getTrip().getCompany())).as("company").isTrue();
        assertThat(found.getPayment().getMethod().getMethod()).isEqualTo(PaymentMethodType.CARD);
        assertThat(found.getAmount()).isEqualByComparingTo("15.00");
    }

    // ----- Helpers -----

    private Tourist tourist() {
        Tourist tourist = new Tourist();
        tourist.setUser(em.persist(TestData.user()));
        return em.persist(tourist);
    }

    /** One seat on a trip of the company. */
    private Booking booking(Tourist tourist, BookingState state) {
        Trip trip = em.persist(TestData.trip(company, null, null));
        Booking booking = new Booking();
        booking.setTrip(trip);
        booking.setTourist(tourist);
        booking.setSeats(1);
        booking.setPrice(trip.getPrice());
        booking.setStatus(bookingStatuses.findByStatus(state).orElseThrow());
        return em.persist(booking);
    }

    /** One card payment of these bookings in this state, allocated to each (PaymentSplit: its price). */
    private void paid(Tourist tourist, PaymentStatus status, Booking... bookings) {
        Payment payment = new Payment();
        payment.setMethod(paymentMethods.findByMethod(PaymentMethodType.CARD).orElseThrow());
        payment.setTourist(tourist);
        payment.setStatus(status);
        payment.getBookings().addAll(List.of(bookings));
        payment.setAmount(List.of(bookings).stream().map(Booking::getPrice).reduce(BigDecimal.ZERO, BigDecimal::add));
        em.persist(payment);
        for (Booking booking : bookings) {
            PaymentAlloc allocation = new PaymentAlloc();
            allocation.setPayment(payment);
            allocation.setBooking(booking);
            allocation.setCompany(company);
            allocation.setAmount(booking.getPrice());
            em.persist(allocation);
        }
    }
}
