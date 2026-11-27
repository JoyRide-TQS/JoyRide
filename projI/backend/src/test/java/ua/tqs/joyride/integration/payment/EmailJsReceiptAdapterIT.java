package ua.tqs.joyride.integration.payment;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import ua.tqs.joyride.adapter.email.EmailJsReceiptAdapter;
import ua.tqs.joyride.config.EmailJsProperties;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.exception.EmailDeliveryException;
import ua.tqs.joyride.service.payment.PaymentReceipt;

/** SCRUM-279: what the EmailJS adapter sends, against an imitation of EmailJS (WireMock); nothing leaves. */
class EmailJsReceiptAdapterIT {

    private static final String SEND = "/api/v1.0/email/send";
    private static final String EMAIL = "tourist@example.test";
    private static final UUID PAYMENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000279");

    @RegisterExtension
    static final WireMockExtension EMAILJS = WireMockExtension.newInstance().build();

    @Test
    void sendsTheTemplateItsVariablesWithTheKeys() {
        EMAILJS.stubFor(post(urlEqualTo(SEND)).willReturn(aResponse().withStatus(200).withBody("OK")));

        adapter(Duration.ofSeconds(5)).send(EMAIL, "Test Tourist", receipt());

        EMAILJS.verify(postRequestedFor(urlEqualTo(SEND))
                .withHeader("Content-Type", equalTo("application/json"))
                .withRequestBody(matchingJsonPath("$.service_id", equalTo("service_test")))
                .withRequestBody(matchingJsonPath("$.template_id", equalTo("template_test")))
                .withRequestBody(matchingJsonPath("$.user_id", equalTo("public_test_only")))
                .withRequestBody(matchingJsonPath("$.accessToken", equalTo("private_test_only")))
                // 12:00 UTC in July is 13:00 in Lisbon
                .withRequestBody(matchingJsonPath("$.template_params", equalToJson("""
                        {"to_email": "tourist@example.test", "to_name": "Test Tourist",
                        "payment_id": "00000000-0000-0000-0000-000000000279",
                        "payment_date": "1 Jul 2026, 13:00", "payment_method": "MB WAY",
                        "total_paid": "30.50 EUR",
                        "reservations": "Booking BK-TEST: Ria tour\\nCompany: Test Company\\nDeparture: 2 Jul 2026, 10:30 (Lisbon time)\\nSeats: 2\\nPrice: 30.50 EUR"}
                        """))));
    }

    @Test
    void anAnswerThatIsNotSuccessIsAFailureWithoutPersonalData() {
        EMAILJS.stubFor(post(urlEqualTo(SEND))
                .willReturn(aResponse().withStatus(422).withBody("The recipients address is corrupted: " + EMAIL)));

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(5)).send(EMAIL, "Test Tourist", receipt()))
                .isInstanceOf(EmailDeliveryException.class)
                .hasMessage("EmailJS answered HTTP 422")
                .hasNoCause();
    }

    @Test
    void noAnswerInTimeIsAFailure() {
        EMAILJS.stubFor(post(urlEqualTo(SEND)).willReturn(aResponse().withStatus(200).withFixedDelay(2000)));

        assertThatThrownBy(() -> adapter(Duration.ofMillis(200)).send(EMAIL, "Test Tourist", receipt()))
                .isInstanceOf(EmailDeliveryException.class)
                .hasMessage("EmailJS did not answer");
    }

    private static EmailJsReceiptAdapter adapter(Duration readTimeout) {
        return new EmailJsReceiptAdapter(new EmailJsProperties("service_test", "template_test", "public_test_only",
                "private_test_only", EMAILJS.baseUrl(), null, readTimeout, Duration.ZERO));
    }

    private static PaymentReceipt receipt() {
        return new PaymentReceipt(PAYMENT_ID, Instant.parse("2026-07-01T12:00:00Z"), PaymentMethodType.MB_WAY,
                new BigDecimal("30.5"), List.of(new PaymentReceipt.Reservation("BK-TEST", "Ria tour", "Test Company",
                        Instant.parse("2026-07-02T09:30:00Z"), 2, new BigDecimal("30.50"))));
    }
}
