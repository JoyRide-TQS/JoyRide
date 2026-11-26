package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.exception.EmailDeliveryException;
import ua.tqs.joyride.identity.AccountDirectory;
import ua.tqs.joyride.identity.DirectoryAccount;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.payment.PaymentReceipt;
import ua.tqs.joyride.service.payment.PaymentService;
import ua.tqs.joyride.service.payment.ReceiptEmailPort;

/**
 * SCRUM-279, with the database and transactions that really commit: a confirmed payment's receipt is read from the
 * real entities and sent in the background, once, only after the commit; a failing email service leaves the payment
 * confirmed. Keycloak and the email service are mocked. The data is deleted afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, BookingControllerIT.FixedClock.class, BookingFixtures.class})
class PaymentReceiptEmailIT {

    private static final String EMAIL = "receipt-it@example.test";
    private static final int WAIT_MS = 5000;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private AccountDirectory accounts;

    @MockitoBean
    private ReceiptEmailPort email;

    @Autowired
    private PaymentService payments;

    @Autowired
    private BookingFixtures fixtures;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private JdbcTemplate jdbc;

    private Jwt me;
    private Trip trip;
    private String bookingId;
    private UUID paymentId;

    @BeforeEach
    void startAPayment() throws Exception {
        me = fixtures.tourist();
        when(jwtDecoder.decode(me.getTokenValue())).thenReturn(me);
        when(accounts.findAccount(me.getSubject())).thenReturn(Optional.of(new DirectoryAccount(me.getSubject(),
                EMAIL, "Test", "Tourist", null, true, Set.of(Role.TOURIST))));
        trip = fixtures.trip("Receipt Trip", VehicleCategory.MOLICEIRO,
                BookingControllerIT.NOW.plus(Duration.ofDays(3)), 10);
        bookingId = create("/api/v1/bookings", "{\"tripId\": \"" + trip.getId() + "\", \"seats\": 2}");
        paymentId = UUID.fromString(create("/api/v1/bookings/" + bookingId + "/payments", "{\"method\": \"CARD\"}"));
    }

    @AfterEach
    void deleteData() {
        jdbc.update("delete from payment_alloc");
        jdbc.update("delete from payment");
        fixtures.deleteCreated();
    }

    @Test
    void aConfirmedPaymentsReceiptIsEmailedOnce() {
        payments.paymentConfirmed(paymentId);
        payments.paymentConfirmed(paymentId);

        ArgumentCaptor<PaymentReceipt> receipt = ArgumentCaptor.forClass(PaymentReceipt.class);
        verify(email, after(1000).times(1)).send(eq(EMAIL), eq("Test Tourist"), receipt.capture());
        assertThat(receipt.getValue().paymentId()).isEqualTo(paymentId);
        assertThat(receipt.getValue().total()).isEqualByComparingTo("30.00");
        assertThat(receipt.getValue().reservations()).singleElement().satisfies(reservation -> {
            assertThat(reservation.code()).isEqualTo(jdbc.queryForObject("select code from booking where id = ?",
                    String.class, UUID.fromString(bookingId)));
            assertThat(reservation.tripTitle()).isEqualTo("Receipt Trip");
            assertThat(reservation.companyName()).isNotBlank();
            assertThat(reservation.scheduledStart()).isEqualTo(trip.getScheduledStart());
            assertThat(reservation.seats()).isEqualTo(2);
        });
    }

    @Test
    void aConfirmationThatIsRolledBackSendsNothing() {
        new TransactionTemplate(transactions).executeWithoutResult(transaction -> {
            payments.paymentConfirmed(paymentId);
            transaction.setRollbackOnly();
        });

        verify(email, after(1000).never()).send(any(), any(), any());
    }

    @Test
    void anEmailThatCannotBeSentLeavesThePaymentConfirmed() {
        doThrow(new EmailDeliveryException("EmailJS answered HTTP 500")).when(email).send(any(), any(), any());

        payments.paymentConfirmed(paymentId);

        verify(email, timeout(WAIT_MS)).send(any(), any(), any());
        assertThat(jdbc.queryForObject("select status from payment where id = ?", String.class, paymentId))
                .isEqualTo("SUCCEEDED");
    }

    private String create(String path, String json) throws Exception {
        String body = mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + me.getTokenValue())
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }
}
