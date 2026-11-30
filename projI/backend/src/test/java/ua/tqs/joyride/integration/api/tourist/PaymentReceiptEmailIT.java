package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.exception.EmailDeliveryException;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.payment.PaymentService;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.ApiTestConfiguration;
import ua.tqs.joyride.support.InMemoryAccountDirectory;
import ua.tqs.joyride.support.KeycloakTokens;
import ua.tqs.joyride.support.RecordingReceiptEmail;

/**
 * SCRUM-279, with the database and transactions that really commit: a confirmed payment's receipt is read from the
 * real entities and sent in the background, once, only after the commit; a failing email service leaves the payment
 * confirmed. Shares the {@link ApiIntegrationTest} context via {@link InMemoryAccountDirectory} and
 * {@link RecordingReceiptEmail}. The data is deleted afterwards.
 */
@ApiIntegrationTest
class PaymentReceiptEmailIT {

    private static final String EMAIL = "receipt-it@example.test";
    private static final Duration WAIT = Duration.ofSeconds(5);
    private static final Duration QUIET = Duration.ofMillis(300);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private InMemoryAccountDirectory accounts;

    @Autowired
    private RecordingReceiptEmail email;

    @Autowired
    private PaymentService payments;

    @Autowired
    private ApiFixtures fixtures;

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
        accounts.addAccount(me.getSubject(), EMAIL, Set.of(Role.TOURIST), KeycloakTokens.ADULT_BIRTH_DATE);
        accounts.updateProfile(me.getSubject(), EMAIL, "Test", "Tourist");
        trip = fixtures.trip("Receipt Trip", VehicleCategory.MOLICEIRO,
                ApiTestConfiguration.NOW.plus(Duration.ofDays(3)), 10);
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
    void aConfirmedPaymentsReceiptIsEmailedOnce() throws InterruptedException {
        payments.paymentConfirmed(paymentId);
        payments.paymentConfirmed(paymentId);

        RecordingReceiptEmail.Attempt sent = email.awaitAttempt(WAIT);
        assertThat(sent).isNotNull();
        assertThat(sent.delivered()).isTrue();
        assertThat(sent.email()).isEqualTo(EMAIL);
        assertThat(sent.name()).isEqualTo("Test Tourist");
        assertThat(sent.receipt().paymentId()).isEqualTo(paymentId);
        assertThat(sent.receipt().total()).isEqualByComparingTo("30.00");
        assertThat(sent.receipt().reservations()).singleElement().satisfies(reservation -> {
            assertThat(reservation.code()).isEqualTo(jdbc.queryForObject("select code from booking where id = ?",
                    String.class, UUID.fromString(bookingId)));
            assertThat(reservation.tripTitle()).isEqualTo("Receipt Trip");
            assertThat(reservation.companyName()).isNotBlank();
            assertThat(reservation.scheduledStart()).isEqualTo(trip.getScheduledStart());
            assertThat(reservation.seats()).isEqualTo(2);
        });
        assertThat(email.awaitAttempt(QUIET)).isNull();
    }

    @Test
    void aConfirmationThatIsRolledBackSendsNothing() throws InterruptedException {
        new TransactionTemplate(transactions).executeWithoutResult(transaction -> {
            payments.paymentConfirmed(paymentId);
            transaction.setRollbackOnly();
        });

        assertThat(email.awaitAttempt(QUIET)).isNull();
    }

    @Test
    void anEmailThatCannotBeSentLeavesThePaymentConfirmed() throws InterruptedException {
        email.failNext(new EmailDeliveryException("EmailJS answered HTTP 500"));

        payments.paymentConfirmed(paymentId);

        RecordingReceiptEmail.Attempt failed = email.awaitAttempt(WAIT);
        assertThat(failed).isNotNull();
        assertThat(failed.delivered()).isFalse();
        assertThat(jdbc.queryForObject("select status from payment where id = ?", String.class, paymentId))
                .isEqualTo("SUCCEEDED");
    }

    private String create(String path, String json) throws Exception {
        String body = mvc.perform(fixtures.as(me, post(path)
                        .contentType(MediaType.APPLICATION_JSON).content(json)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }
}
