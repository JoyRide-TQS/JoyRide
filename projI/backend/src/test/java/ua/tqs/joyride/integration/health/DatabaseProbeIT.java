package ua.tqs.joyride.integration.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.adapter.health.DatabaseProbe;
import ua.tqs.joyride.adapter.health.PaymentGatewayProbe;
import ua.tqs.joyride.service.health.HealthProperties;
import ua.tqs.joyride.service.health.HealthRules;

/**
 * The database probe of the system health (SCRUM-46) against PostgreSQL (Testcontainers), and the fake payment
 * gateway's, which is always up. A probe returns when its component answers and throws when it does not, and the
 * reason the admin sees holds no URL or secret.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class DatabaseProbeIT {

    private static final HealthProperties PROPERTIES =
            new HealthProperties(Duration.ofSeconds(30), Duration.ofSeconds(2), Duration.ofSeconds(2), null);

    /** Nothing listens on port 1 */
    private static final String NOBODY = "localhost:1";

    @Autowired
    private DatabaseProbe probe;

    @Autowired
    private PaymentGatewayProbe gateway;

    @Test
    void postgresqlAnswers() {
        assertThatCode(probe::probe).doesNotThrowAnyException();
    }

    @Test
    void theFakePaymentGatewayIsAlwaysUp() {
        assertThatCode(gateway::probe).doesNotThrowAnyException();
    }

    @Test
    void aDatabaseThatDoesNotAnswerIsDownWithoutItsUrl() {
        DriverManagerDataSource unreachable = new DriverManagerDataSource(
                "jdbc:postgresql://" + NOBODY + "/joyride", "joyride", "not-a-real-password");

        Throwable failure = catchThrowable(new DatabaseProbe(unreachable, PROPERTIES)::probe);

        assertThat(failure).isNotNull();
        assertThat(HealthRules.reasonOf(failure))
                .isEqualTo("Connection refused")
                .doesNotContain("jdbc", "password", "localhost");
    }
}
