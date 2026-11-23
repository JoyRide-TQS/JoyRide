package ua.tqs.joyride.integration.persistence.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentAlloc;
import ua.tqs.joyride.entity.payment.PaymentChannel;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;
import ua.tqs.joyride.repository.payment.PaymentMethodRepository;
import ua.tqs.joyride.repository.payment.PaymentRepository;

@DataJpaTest
@Import(TestcontainersConfiguration.class)
class PaymentRepositoryIT {

    @Autowired
    private PaymentRepository payments;

    @Autowired
    private PaymentAllocRepository allocations;

    @Autowired
    private PaymentMethodRepository paymentMethods;

    @Autowired
    private TestEntityManager em;

    /** SCRUM-55 AC7, AC8: a cancelled trip refunds only the bookings paid online. */
    @Test
    void tellsWhetherABookingWasPaidWithSomeMethods() {
        Set<PaymentMethodType> online = Set.of(PaymentMethodType.CARD, PaymentMethodType.MB_WAY);
        Booking byCard = paidBooking(PaymentMethodType.CARD);
        Booking inCash = paidBooking(PaymentMethodType.CASH);
        Booking unpaid = paidBooking(null);
        em.flush();
        em.clear();

        assertThat(allocations.isPaidWith(byCard.getId(), online)).isTrue();
        assertThat(allocations.isPaidWith(inCash.getId(), online)).isFalse();
        assertThat(allocations.isPaidWith(unpaid.getId(), online)).isFalse();
        assertThat(allocations.isPaidWith(inCash.getId(), Set.of(PaymentMethodType.CASH))).isTrue();
    }

    @Test
    void savesAPaymentAndItsAllocationToACompany() {
        Tourist tourist = new Tourist();
        tourist.setUser(em.persist(TestData.user()));
        em.persist(tourist);
        Company company = em.persist(TestData.company());
        Booking booking = new Booking();
        booking.setTourist(tourist);
        em.persist(booking);

        Payment payment = new Payment();
        payment.setMethod(paymentMethods.findByMethod(PaymentMethodType.MB_WAY).orElseThrow());
        payment.setAmount(new BigDecimal("10.00"));
        payment.setTourist(tourist);
        payments.save(payment);

        PaymentAlloc allocation = new PaymentAlloc();
        allocation.setPurpose("Trip booking");
        allocation.setAmount(new BigDecimal("10.00"));
        allocation.setPayment(payment);
        allocation.setBooking(booking);
        allocation.setCompany(company);
        allocations.saveAndFlush(allocation);
        em.clear();

        PaymentAlloc loaded = allocations.findById(allocation.getId()).orElseThrow();

        assertThat(loaded.getPurpose()).isEqualTo("Trip booking");
        assertThat(loaded.getAmount()).isEqualByComparingTo("10.00");
        assertThat(loaded.getBooking().getId()).isEqualTo(booking.getId());
        assertThat(loaded.getCompany().getId()).isEqualTo(company.getId());

        Payment loadedPayment = loaded.getPayment();
        assertThat(loadedPayment.getId()).isEqualTo(payment.getId());
        assertThat(loadedPayment.getAmount()).isEqualByComparingTo("10.00");
        assertThat(loadedPayment.getTourist().getUserId()).isEqualTo(tourist.getUserId());
        assertThat(loadedPayment.getMethod().getMethod()).isEqualTo(PaymentMethodType.MB_WAY);
        assertThat(loadedPayment.getMethod().getMethod().getChannel()).isEqualTo(PaymentChannel.ONLINE);
    }

    /** SCRUM-62: an online payment keeps its state, Stripe's id, its creation time and the bookings it pays. */
    @Test
    void savesAnOnlinePaymentWithItsBookings() {
        Tourist tourist = tourist();
        Booking first = booking(tourist);
        Booking second = booking(tourist);
        Payment payment = onlinePayment(tourist, "pi_test_saved", first, second);
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payments.saveAndFlush(payment);
        em.clear();

        Payment loaded = payments.findById(payment.getId()).orElseThrow();

        assertThat(loaded.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(loaded.getExternalId()).isEqualTo("pi_test_saved");
        assertThat(loaded.getCreatedAt()).isEqualTo(TestData.NOW);
        assertThat(loaded.getBookings()).extracting(Booking::getId)
                .containsExactlyInAnyOrder(first.getId(), second.getId());
    }

    @Test
    void aNewPaymentIsPendingAndGetsACreationTime() {
        Payment payment = new Payment();
        payment.setAmount(new BigDecimal("1.00"));
        payments.saveAndFlush(payment);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getCreatedAt()).isNotNull();
    }

    /** Stripe's id is unique: the same PaymentIntent can never be recorded as two payments. */
    @Test
    void stripesIdIsUnique() {
        Tourist tourist = tourist();
        payments.saveAndFlush(onlinePayment(tourist, "pi_test_twice", booking(tourist)));
        Payment again = onlinePayment(tourist, "pi_test_twice", booking(tourist));

        assertThatThrownBy(() -> payments.saveAndFlush(again)).isInstanceOf(DataIntegrityViolationException.class);
    }

    /** A payment of the booking waiting for Stripe is found, to be reused instead of charging again. */
    @Test
    void findsAPaymentOfTheBookingByState() {
        Tourist tourist = tourist();
        Booking booking = booking(tourist);
        Payment failed = onlinePayment(tourist, "pi_test_failed", booking);
        failed.setStatus(PaymentStatus.FAILED);
        payments.save(failed);
        Payment pending = payments.save(onlinePayment(tourist, "pi_test_pending", booking));
        payments.save(onlinePayment(tourist, "pi_test_other", booking(tourist)));
        em.flush();
        em.clear();

        assertThat(payments.findFirstByBookingsIdAndStatus(booking.getId(), PaymentStatus.PENDING))
                .map(Payment::getId).hasValue(pending.getId());
        assertThat(payments.findFirstByBookingsIdAndStatus(booking.getId(), PaymentStatus.SUCCEEDED)).isEmpty();
    }

    @Test
    void findsAPaymentToLockByItsId() {
        Tourist tourist = tourist();
        Payment payment = payments.saveAndFlush(onlinePayment(tourist, "pi_test_lock", booking(tourist)));
        em.clear();

        assertThat(payments.findByIdForUpdate(payment.getId())).map(Payment::getExternalId)
                .hasValue("pi_test_lock");
        assertThat(payments.findByIdForUpdate(UUID.randomUUID())).isEmpty();
    }

    /**
     * SCRUM-61: the payment allocated to the booking, with one of these methods, to refund it (locked while its
     * refunds are added up); none when the booking was paid otherwise or not at all.
     */
    @Test
    void findsThePaymentOfABookingToLockByItsMethod() {
        Set<PaymentMethodType> online = Set.of(PaymentMethodType.CARD, PaymentMethodType.MB_WAY);
        Booking byCard = paidBooking(PaymentMethodType.CARD);
        Booking inCash = paidBooking(PaymentMethodType.CASH);
        Booking unpaid = paidBooking(null);
        em.flush();
        em.clear();

        assertThat(payments.lockPaymentOfBooking(byCard.getId(), online))
                .map(payment -> payment.getMethod().getMethod()).hasValue(PaymentMethodType.CARD);
        assertThat(payments.lockPaymentOfBooking(inCash.getId(), online)).isEmpty();
        assertThat(payments.lockPaymentOfBooking(unpaid.getId(), online)).isEmpty();
    }

    // ----- Helpers -----

    private Tourist tourist() {
        Tourist tourist = new Tourist();
        tourist.setUser(em.persist(TestData.user()));
        return em.persist(tourist);
    }

    private Booking booking(Tourist tourist) {
        Booking booking = new Booking();
        booking.setTourist(tourist);
        booking.setPrice(new BigDecimal("10.00"));
        return em.persist(booking);
    }

    private Payment onlinePayment(Tourist tourist, String externalId, Booking... paid) {
        Payment payment = new Payment();
        payment.setMethod(paymentMethods.findByMethod(PaymentMethodType.CARD).orElseThrow());
        payment.setAmount(new BigDecimal("10.00").multiply(BigDecimal.valueOf(paid.length)));
        payment.setTourist(tourist);
        payment.setExternalId(externalId);
        payment.setCreatedAt(TestData.NOW);
        payment.getBookings().addAll(List.of(paid));
        return payment;
    }

    /** A booking, paid with this method; not paid at all without one. */
    private Booking paidBooking(PaymentMethodType method) {
        Tourist tourist = new Tourist();
        tourist.setUser(em.persist(TestData.user()));
        em.persist(tourist);
        Company company = em.persist(TestData.company());
        Booking booking = new Booking();
        booking.setTourist(tourist);
        booking.setPrice(new BigDecimal("30.00"));
        em.persist(booking);
        if (method != null) {
            Payment payment = new Payment();
            payment.setMethod(paymentMethods.findByMethod(method).orElseThrow());
            payment.setAmount(new BigDecimal("30.00"));
            payment.setTourist(tourist);
            em.persist(payment);
            PaymentAlloc allocation = new PaymentAlloc();
            allocation.setAmount(new BigDecimal("30.00"));
            allocation.setPayment(payment);
            allocation.setBooking(booking);
            allocation.setCompany(company);
            em.persist(allocation);
        }
        return booking;
    }
}
