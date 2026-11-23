package ua.tqs.joyride.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Replaces the application's payment gateway with {@link RecordingPaymentGateway} in tests (SCRUM-55). */
@TestConfiguration(proxyBeanMethods = false)
public class RecordingPaymentGatewayConfiguration {

    @Bean
    @Primary
    RecordingPaymentGateway recordingPaymentGateway() {
        return new RecordingPaymentGateway();
    }
}
