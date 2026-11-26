package ua.tqs.joyride.integration.persistence.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.payment.Refund;
import ua.tqs.joyride.entity.payment.RefundStatus;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.payment.PaymentMethodRepository;
import ua.tqs.joyride.repository.payment.RefundRepository;

/**
 * Refunds of cancelled bookings (SCRUM-61, migration booking_cancellation): what is given back of a payment, added up
 * (BR27), and what the table itself refuses: a second refund of the same booking, and a refund of nothing (or a
 * percentage outside 1-100).
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class RefundRepositoryIT {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");

    @Autowired
    private RefundRepository refunds;

    @Autowired
    private PaymentMethodRepository paymentMethods;

    @Autowired
    private TestEntityManager em;

    private Tourist tourist;

    @BeforeEach
    void setUp() {
        tourist = new Tourist();
        tourist.setUser(em.persist(TestData.user()));
        em.persist(tourist);
    }

    @Test
    void savesARefundOfABookingAndItsPayment() {
        Booking booking = booking();
        Payment payment = payment("30.00", booking);

        Refund saved = refunds.saveAndFlush(refund(payment, booking, "15.00", 50));
        em.clear();

        Refund loaded = refunds.findById(saved.getId()).orElseThrow();
        assertThat(loaded.getPayment().getId()).isEqualTo(payment.getId());
        assertThat(loaded.getBooking().getId()).isEqualTo(booking.getId());
        assertThat(loaded.getAmount()).isEqualByComparingTo("15.00");
        assertThat(loaded.getPercent()).isEqualTo(50);
        assertThat(loaded.getCreatedAt()).isEqualTo(NOW);
    }

    /** Recorded with the cancellation, a refund waits to be sent to the payment provider. */
    @Test
    void aNewRefundIsPending() {
        Booking booking = booking();

        Refund saved = refunds.saveAndFlush(refund(payment("30.00", booking), booking, "30.00", 100));

        assertThat(saved.getStatus()).isEqualTo(RefundStatus.PENDING);
    }

    /** The job sends again the refunds still PENDING recorded before an instant, oldest first; never SUCCEEDED ones. */
    @Test
    void findsThePendingRefundsRecordedBeforeAnInstant() {
        Booking older = booking();
        Booking newer = booking();
        Booking taken = booking();
        Booking justNow = booking();
        Payment payment = payment("40.00", older, newer, taken, justNow);
        Refund olderRefund = refund(payment, older, "10.00", 100);
        olderRefund.setCreatedAt(NOW.minusSeconds(300));
        Refund newerRefund = refunds.save(refund(payment, newer, "10.00", 100));
        Refund takenRefund = refund(payment, taken, "10.00", 100);
        takenRefund.setStatus(RefundStatus.SUCCEEDED);
        refunds.save(olderRefund);
        refunds.save(takenRefund);
        Refund justNowRefund = refund(payment, justNow, "10.00", 100);
        justNowRefund.setCreatedAt(NOW.plusSeconds(60));
        refunds.saveAndFlush(justNowRefund);

        assertThat(refunds.findPendingRecordedBefore(NOW.plusSeconds(1)))
                .containsExactly(olderRefund.getId(), newerRefund.getId());
    }

    @Test
    void findsARefundToLockByItsId() {
        Booking booking = booking();
        Refund saved = refunds.saveAndFlush(refund(payment("30.00", booking), booking, "15.00", 50));
        em.clear();

        assertThat(refunds.findByIdForUpdate(saved.getId())).map(Refund::getAmount).get()
                .satisfies(amount -> assertThat(amount).isEqualByComparingTo("15.00"));
        assertThat(refunds.findByIdForUpdate(UUID.randomUUID())).isEmpty();
    }

    @Test
    void nothingRefundedOfAPaymentIsZero() {
        Payment payment = payment("30.00", booking());

        assertThat(refunds.refundedOfPayment(payment.getId())).isEqualByComparingTo("0");
    }

    /** A payment of several bookings (the cart, an itinerary) is refunded booking by booking. */
    @Test
    void addsUpTheRefundsOfThePaymentOnly() {
        Booking first = booking();
        Booking second = booking();
        Booking other = booking();
        Payment payment = payment("30.00", first, second);
        Payment otherPayment = payment("50.00", other);
        refunds.save(refund(payment, first, "10.00", 100));
        refunds.save(refund(payment, second, "7.50", 50));
        refunds.saveAndFlush(refund(otherPayment, other, "50.00", 100));

        assertThat(refunds.refundedOfPayment(payment.getId())).isEqualByComparingTo("17.50");
        assertThat(refunds.refundedOfPayment(otherPayment.getId())).isEqualByComparingTo("50.00");
    }

    /** A booking is refunded at most once, even if two cancellations get past the service. */
    @Test
    void aBookingIsRefundedOnlyOnce() {
        Booking booking = booking();
        Payment payment = payment("30.00", booking);
        refunds.saveAndFlush(refund(payment, booking, "15.00", 50));
        Refund again = refund(payment, booking, "15.00", 50);

        assertThatThrownBy(() -> refunds.saveAndFlush(again)).isInstanceOf(DataIntegrityViolationException.class);
    }

    /** A cancellation that gives nothing back has no refund. */
    @ParameterizedTest
    @ValueSource(strings = {"0.00", "-1.00"})
    void aRefundOfNothingIsRefused(String amount) {
        Booking booking = booking();
        Refund nothing = refund(payment("30.00", booking), booking, amount, 50);

        assertThatThrownBy(() -> refunds.saveAndFlush(nothing)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 101})
    void aPercentageOutsideOneToAHundredIsRefused(int percent) {
        Booking booking = booking();
        Refund wrong = refund(payment("30.00", booking), booking, "1.00", percent);

        assertThatThrownBy(() -> refunds.saveAndFlush(wrong)).isInstanceOf(DataIntegrityViolationException.class);
    }

    // ----- The tourist dashboard's history (SCRUM-68) -----

    /** Every refund of my bookings, the ones the payment provider has not taken yet too; never another tourist's. */
    @Test
    void findsTheRefundsOfMyBookingsPendingOrTaken() {
        Booking first = bookingOnATrip(tourist);
        Booking second = bookingOnATrip(tourist);
        Payment payment = payment("30.00", first, second);
        Refund pending = refunds.save(refund(payment, first, "15.00", 100));
        Refund taken = refund(payment, second, "7.50", 50);
        taken.setStatus(RefundStatus.SUCCEEDED);
        refunds.save(taken);

        Tourist someoneElse = new Tourist();
        someoneElse.setUser(em.persist(TestData.user()));
        em.persist(someoneElse);
        Booking theirs = bookingOnATrip(someoneElse);
        Payment theirPayment = payment("20.00", theirs);
        theirPayment.setTourist(someoneElse);
        refunds.saveAndFlush(refund(theirPayment, theirs, "20.00", 100));
        em.clear();

        assertThat(refunds.findAllOfTourist(tourist.getUserId())).extracting(Refund::getId)
                .containsExactlyInAnyOrder(pending.getId(), taken.getId());
    }

    @Test
    void findsNoRefundsOfATouristWithNone() {
        assertThat(refunds.findAllOfTourist(tourist.getUserId())).isEmpty();
    }

    /** The refunded booking's trip and itinerary and the payment's method come with the refund. */
    @Test
    void loadsWhatTheHistoryShows() {
        Booking booking = bookingOnATrip(tourist);
        booking.setItinerary(em.persist(TestData.itinerary(tourist.getUser(), booking.getTrip().getCompany())));
        refunds.saveAndFlush(refund(payment("30.00", booking), booking, "15.00", 50));
        em.clear();

        Refund found = refunds.findAllOfTourist(tourist.getUserId()).getFirst();

        assertThat(Hibernate.isInitialized(found.getBooking())).as("booking").isTrue();
        assertThat(Hibernate.isInitialized(found.getBooking().getTrip())).as("trip").isTrue();
        assertThat(Hibernate.isInitialized(found.getBooking().getItinerary())).as("itinerary").isTrue();
        assertThat(Hibernate.isInitialized(found.getPayment())).as("payment").isTrue();
        assertThat(Hibernate.isInitialized(found.getPayment().getMethod())).as("method").isTrue();
        assertThat(found.getBooking().getTrip().getTitle()).isEqualTo("Test Trip");
    }

    // ----- Helpers -----

    /** A booking of the tourist on a new trip (the dashboard's history names it). */
    private Booking bookingOnATrip(Tourist owner) {
        Booking booking = new Booking();
        booking.setTourist(owner);
        booking.setTrip(em.persist(TestData.trip(em.persist(TestData.company()), null, null)));
        return em.persist(booking);
    }

    private Booking booking() {
        Booking booking = new Booking();
        booking.setTourist(tourist);
        return em.persist(booking);
    }

    private Payment payment(String amount, Booking... paid) {
        Payment payment = new Payment();
        payment.setMethod(paymentMethods.findByMethod(PaymentMethodType.CARD).orElseThrow());
        payment.setAmount(new BigDecimal(amount));
        payment.setTourist(tourist);
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.getBookings().addAll(List.of(paid));
        return em.persist(payment);
    }

    private static Refund refund(Payment payment, Booking booking, String amount, int percent) {
        Refund refund = new Refund();
        refund.setPayment(payment);
        refund.setBooking(booking);
        refund.setAmount(new BigDecimal(amount));
        refund.setPercent(percent);
        refund.setCreatedAt(NOW);
        return refund;
    }
}
