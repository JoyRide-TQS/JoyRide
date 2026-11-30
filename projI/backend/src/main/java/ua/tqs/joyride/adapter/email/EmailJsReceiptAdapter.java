package ua.tqs.joyride.adapter.email;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.http.HttpClient;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.config.EmailJsProperties;
import ua.tqs.joyride.exception.EmailDeliveryException;
import ua.tqs.joyride.service.payment.PaymentReceipt;
import ua.tqs.joyride.service.payment.ReceiptEmailPort;

/**
 * Emails receipts through EmailJS's REST API ({@code joyride.email.gateway=emailjs}, SCRUM-279). The sender address,
 * subject and layout are set in EmailJS (its connected email service and template); the backend only sends the
 * template's variables. Requests are spaced by EmailJS's limit of one per second. Created by {@code EmailConfig}.
 */
public class EmailJsReceiptAdapter implements ReceiptEmailPort {

    private static final String SEND = "/api/v1.0/email/send";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.UK)
            .withZone(ClockConfig.PLATFORM_ZONE);

    private final EmailJsProperties properties;
    private final RestClient http;
    private long lastRequest;
    private boolean requested;

    public EmailJsReceiptAdapter(EmailJsProperties properties) {
        if (Stream.of(properties.serviceId(), properties.templateId(), properties.publicKey(), properties.privateKey(),
                properties.apiBase()).anyMatch(value -> value == null || value.isBlank())) {
            throw new IllegalStateException("joyride.email.gateway=emailjs needs EMAILJS_SERVICE_ID, "
                    + "EMAILJS_TEMPLATE_ID, EMAILJS_PUBLIC_KEY and EMAILJS_PRIVATE_KEY.");
        }
        this.properties = properties;
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                // HTTP/1.1: no upgrade to HTTP/2, which a plain-text server may not handle
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(properties.connectTimeout()).build());
        requests.setReadTimeout(properties.readTimeout());
        this.http = RestClient.builder().baseUrl(properties.apiBase()).requestFactory(requests).build();
    }

    @Override
    public void send(String email, String name, PaymentReceipt receipt) {
        Map<String, Object> body = Map.of(
                "service_id", properties.serviceId(),
                "template_id", properties.templateId(),
                "user_id", properties.publicKey(),
                "accessToken", properties.privateKey(),
                "template_params", Map.of(
                        "to_email", email,
                        "to_name", name,
                        "payment_id", receipt.paymentId().toString(),
                        "payment_date", DATE.format(receipt.paidAt()),
                        "payment_method", receipt.method().name().replace('_', ' '),
                        "total_paid", euros(receipt.total()),
                        "reservations", describe(receipt)));
        waitForRateLimit();
        try {
            http.post().uri(SEND).contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw new EmailDeliveryException("EmailJS answered HTTP " + e.getStatusCode().value());
        } catch (RestClientException e) {
            throw new EmailDeliveryException("EmailJS did not answer");
        }
    }

    /** One block of lines per reservation, as plain text: the template keeps the line breaks. */
    private static String describe(PaymentReceipt receipt) {
        return receipt.reservations().stream()
                .map(reservation -> String.join("\n",
                        "Booking " + reservation.code() + ": " + reservation.tripTitle(),
                        "Company: " + reservation.companyName(),
                        "Departure: " + DATE.format(reservation.scheduledStart()) + " (Lisbon time)",
                        "Seats: " + reservation.seats(),
                        "Price: " + euros(reservation.price())))
                .collect(Collectors.joining("\n\n"));
    }

    private static String euros(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString() + " EUR";
    }

    private void waitForRateLimit() {
        long wait = reserveRequestSlot();
        if (wait > 0) {
            try {
                Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new EmailDeliveryException("Interrupted before sending");
            }
        }
    }

    /** Books the next free request time and returns the nanoseconds until it; the lock is not held while waiting. */
    private synchronized long reserveRequestSlot() {
        long now = System.nanoTime();
        long wait = requested ? Math.max(0, properties.minInterval().toNanos() - (now - lastRequest)) : 0;
        lastRequest = now + wait;
        requested = true;
        return wait;
    }
}
