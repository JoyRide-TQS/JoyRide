package ua.tqs.joyride.unit.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentMethod;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.exception.EmailDeliveryException;
import ua.tqs.joyride.identity.AccountDirectory;
import ua.tqs.joyride.identity.DirectoryAccount;
import ua.tqs.joyride.service.payment.PaymentReceipt;
import ua.tqs.joyride.service.payment.PaymentReceiptSender;
import ua.tqs.joyride.service.payment.ReceiptEmailPort;
import ua.tqs.joyride.security.Role;

/** SCRUM-279: who gets a payment's receipt, what it holds and when it is sent; the background runs at once here. */
@ExtendWith(MockitoExtension.class)
class PaymentReceiptSenderTest {

    private static final String ACCOUNT_ID = "keycloak-id-test";
    private static final String EMAIL = "tourist@example.test";
    private static final Instant PAID_AT = Instant.parse("2026-12-01T09:00:00Z");

    @Mock
    private AccountDirectory accounts;

    @Mock
    private ReceiptEmailPort email;

    @AfterEach
    void endTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void emailsTheReceiptToTheAddressOfTheTouristsAccount() {
        account(EMAIL, "Test", "Tourist");
        Payment payment = payment();

        sender().sendAfterCommit(payment);

        ArgumentCaptor<PaymentReceipt> receipt = ArgumentCaptor.forClass(PaymentReceipt.class);
        verify(email).send(eq(EMAIL), eq("Test Tourist"), receipt.capture());
        assertThat(receipt.getValue().paymentId()).isEqualTo(payment.getId());
        assertThat(receipt.getValue().paidAt()).isEqualTo(PAID_AT);
        assertThat(receipt.getValue().method()).isEqualTo(PaymentMethodType.CARD);
        assertThat(receipt.getValue().total()).isEqualByComparingTo("45.00");
    }

    /** The reservations are listed by departure, whatever the order they were paid in. */
    @Test
    void listsEveryReservationByDeparture() {
        account(EMAIL, "Test", null);

        sender().sendAfterCommit(payment());

        ArgumentCaptor<PaymentReceipt> receipt = ArgumentCaptor.forClass(PaymentReceipt.class);
        verify(email).send(eq(EMAIL), eq("Test"), receipt.capture());
        assertThat(receipt.getValue().reservations()).containsExactly(
                new PaymentReceipt.Reservation("BK-EARLIER", "Morning tour", "Test Company",
                        PAID_AT.plusSeconds(3600), 2, new BigDecimal("30.00")),
                new PaymentReceipt.Reservation("BK-LATER", "Evening tour", "Test Company",
                        PAID_AT.plusSeconds(7200), 1, new BigDecimal("15.00")));
    }

    @Test
    void sendsNothingBeforeTheCommit() {
        TransactionSynchronizationManager.initSynchronization();

        sender().sendAfterCommit(payment());

        verifyNoInteractions(accounts, email);
        account(EMAIL, "Test", "Tourist");
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(email).send(eq(EMAIL), eq("Test Tourist"), any());
    }

    @Test
    void sendsNothingWhenTheAccountHasNoEmail() {
        account(null, "Test", "Tourist");

        sender().sendAfterCommit(payment());

        verifyNoInteractions(email);
    }

    @Test
    void sendsNothingWhenTheAccountIsGone() {
        when(accounts.findAccount(ACCOUNT_ID)).thenReturn(Optional.empty());

        sender().sendAfterCommit(payment());

        verifyNoInteractions(email);
    }

    @Test
    void anEmailThatCannotBeSentNeverFailsThePayment() {
        account(EMAIL, "Test", "Tourist");
        doThrow(new EmailDeliveryException("EmailJS answered HTTP 500")).when(email).send(any(), any(), any());

        assertThatCode(() -> sender().sendAfterCommit(payment())).doesNotThrowAnyException();
    }

    @Test
    void aFullQueueNeverFailsThePayment() {
        PaymentReceiptSender full = new PaymentReceiptSender(accounts, email, task -> {
            throw new RejectedExecutionException("full");
        });

        assertThatCode(() -> full.sendAfterCommit(payment())).doesNotThrowAnyException();
        verifyNoInteractions(accounts, email);
    }

    @Test
    void aReceiptThatCannotBePreparedNeverFailsThePayment() {
        Payment payment = payment();
        payment.setTourist(null);

        assertThatCode(() -> sender().sendAfterCommit(payment)).doesNotThrowAnyException();
        verifyNoInteractions(accounts, email);
    }

    // ----- Helpers -----

    private PaymentReceiptSender sender() {
        return new PaymentReceiptSender(accounts, email, Runnable::run);
    }

    private void account(String address, String firstName, String lastName) {
        when(accounts.findAccount(ACCOUNT_ID)).thenReturn(Optional.of(new DirectoryAccount(ACCOUNT_ID, address,
                firstName, lastName, null, true, Set.of(Role.TOURIST))));
    }

    private static Payment payment() {
        User user = new User();
        user.setExternalId(ACCOUNT_ID);
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        PaymentMethod method = new PaymentMethod();
        ReflectionTestUtils.setField(method, "method", PaymentMethodType.CARD);

        Payment payment = new Payment();
        ReflectionTestUtils.setField(payment, "id", UUID.randomUUID());
        payment.setTourist(tourist);
        payment.setMethod(method);
        payment.setAmount(new BigDecimal("45.00"));
        payment.setConfirmedAt(PAID_AT);
        payment.getBookings().addAll(new ArrayList<>(List.of(
                booking("BK-LATER", "Evening tour", PAID_AT.plusSeconds(7200), 1, "15.00"),
                booking("BK-EARLIER", "Morning tour", PAID_AT.plusSeconds(3600), 2, "30.00"))));
        return payment;
    }

    private static Booking booking(String code, String title, Instant start, int seats, String price) {
        Company company = new Company();
        company.setName("Test Company");
        Trip trip = new Trip();
        trip.setTitle(title);
        trip.setScheduledStart(start);
        trip.setCompany(company);
        Booking booking = new Booking();
        ReflectionTestUtils.setField(booking, "id", UUID.randomUUID());
        booking.setCode(code);
        booking.setTrip(trip);
        booking.setSeats(seats);
        booking.setPrice(new BigDecimal(price));
        return booking;
    }
}
