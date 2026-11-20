package ua.tqs.joyride.integration.persistence.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Role;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentAlloc;
import ua.tqs.joyride.entity.payment.PaymentChannel;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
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

    @Test
    void savesAPaymentAndItsAllocationToACompany() {
        Tourist tourist = new Tourist();
        tourist.setUser(em.persist(TestData.user(Role.TOURIST)));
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
}
