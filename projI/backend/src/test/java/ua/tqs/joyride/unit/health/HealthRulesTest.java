package ua.tqs.joyride.unit.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import ua.tqs.joyride.service.health.ComponentDownException;
import ua.tqs.joyride.service.health.ComponentHealth;
import ua.tqs.joyride.service.health.ComponentStatus;
import ua.tqs.joyride.service.health.HealthHistory;
import ua.tqs.joyride.service.health.HealthRules;
import ua.tqs.joyride.service.health.OutageEvent;
import ua.tqs.joyride.service.health.SystemComponent;
import ua.tqs.joyride.service.health.SystemHealth;

/** The rules of the system health (SCRUM-46), without I/O. */
class HealthRulesTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final Instant EARLIER = NOW.minusSeconds(30);
    private static final Duration TWO_SECONDS = Duration.ofSeconds(2);

    /** AC2, AC3: DOWN, DEGRADED or UP. */
    @Nested
    class StatusOfAComponent {

        @Test
        void aComponentThatDidNotAnswerIsDown() {
            assertThat(HealthRules.statusOf(false, Duration.ofMillis(10), TWO_SECONDS))
                    .isEqualTo(ComponentStatus.DOWN);
        }

        @Test
        void aComponentThatAnsweredInTimeIsUp() {
            assertThat(HealthRules.statusOf(true, Duration.ofMillis(120), TWO_SECONDS)).isEqualTo(ComponentStatus.UP);
        }

        /** "More than 2 seconds": exactly 2 seconds is still UP. */
        @Test
        void exactlyTheLimitIsStillUp() {
            assertThat(HealthRules.statusOf(true, TWO_SECONDS, TWO_SECONDS)).isEqualTo(ComponentStatus.UP);
        }

        @Test
        void justOverTheLimitIsDegraded() {
            assertThat(HealthRules.statusOf(true, Duration.ofMillis(2001), TWO_SECONDS))
                    .isEqualTo(ComponentStatus.DEGRADED);
        }
    }

    /** AC2: the overall status is the worst of the components'. */
    @Nested
    class OverallStatus {

        @Test
        void everyComponentUpIsUp() {
            assertThat(HealthRules.overall(List.of(ComponentStatus.UP, ComponentStatus.UP)))
                    .isEqualTo(ComponentStatus.UP);
        }

        @Test
        void oneDegradedComponentMakesItDegraded() {
            assertThat(HealthRules.overall(List.of(ComponentStatus.UP, ComponentStatus.DEGRADED)))
                    .isEqualTo(ComponentStatus.DEGRADED);
        }

        @Test
        void unknownIsWorseThanDegraded() {
            assertThat(HealthRules.overall(List.of(ComponentStatus.DEGRADED, ComponentStatus.UNKNOWN)))
                    .isEqualTo(ComponentStatus.UNKNOWN);
        }

        @Test
        void oneComponentDownMakesItDown() {
            assertThat(HealthRules.overall(
                    List.of(ComponentStatus.UP, ComponentStatus.DOWN, ComponentStatus.UNKNOWN)))
                    .isEqualTo(ComponentStatus.DOWN);
        }

        @Test
        void noComponentsIsUnknown() {
            assertThat(HealthRules.overall(List.of())).isEqualTo(ComponentStatus.UNKNOWN);
        }
    }

    /** AC2, AC7: why a component is not UP, without secrets. */
    @Nested
    class Reasons {

        static List<Arguments> failures() {
            return List.of(
                    Arguments.of(new ConnectException("Connection refused: db:5432"), "Connection refused"),
                    Arguments.of(new UnknownHostException("keycloak"), "Host not found"),
                    Arguments.of(new SocketTimeoutException("Read timed out"), "No answer in time"),
                    Arguments.of(new HttpTimeoutException("request timed out"), "No answer in time"),
                    Arguments.of(new TimeoutException(), "No answer in time"),
                    Arguments.of(new SQLTimeoutException("canceling statement"), "No answer in time"),
                    Arguments.of(new SQLException("FATAL: password authentication failed", "28P01"),
                            "Database error (SQL state 28P01)"),
                    Arguments.of(new SQLException("no state"), "The check failed (SQLException)"),
                    Arguments.of(new IllegalStateException("token=abc"), "The check failed (IllegalStateException)"));
        }

        @ParameterizedTest
        @MethodSource("failures")
        void eachFailureHasAFixedReason(Exception failure, String reason) {
            assertThat(HealthRules.reasonOf(failure)).isEqualTo(reason);
        }

        @Test
        void theReasonGivenByTheProbeWins() {
            Exception down = new ComponentDownException("Answered with HTTP 503");
            down.initCause(new ConnectException());
            Exception failure = new RuntimeException("wrapped", down);

            assertThat(HealthRules.reasonOf(failure)).isEqualTo("Answered with HTTP 503");
        }

        /** The network cause, deep in the chain, wins over the database error that wraps it. */
        @Test
        void theNetworkCauseWinsOverTheExceptionsThatWrapIt() {
            SQLException failure = new SQLException("jdbc:postgresql://db:5432/joyride?password=secret", "08001",
                    new ConnectException("Connection refused"));

            assertThat(HealthRules.reasonOf(new RuntimeException("Could not get a connection", failure)))
                    .isEqualTo("Connection refused");
        }

        /** AC7: the message of the exception, which may hold a URL or a secret, is never shown. */
        @Test
        void theMessageOfTheExceptionIsNeverShown() {
            Exception failure = new RuntimeException("jdbc:postgresql://db:5432/joyride?password=secret",
                    new IllegalArgumentException("Bearer eyJhbGci"));

            assertThat(HealthRules.reasonOf(failure))
                    .isEqualTo("The check failed (IllegalArgumentException)")
                    .doesNotContain("secret", "jdbc", "Bearer");
        }

        @Test
        void aSlowComponentSaysHowLongItTook() {
            assertThat(HealthRules.slowReason(Duration.ofMillis(2300), TWO_SECONDS))
                    .isEqualTo("Answered in 2.3 s, slower than 2 s");
        }

        @Test
        void aComponentThatDidNotAnswerInTimeSaysTheLimit() {
            assertThat(HealthRules.noAnswerReason(Duration.ofSeconds(5))).isEqualTo("No answer within 5 s");
        }
    }

    /** AC5: when a component went down or came back. */
    @Nested
    class Changes {

        @Test
        void theFirstCheckSendsTheStateOfEveryCheckedComponent() {
            SystemHealth first = health(NOW,
                    component(SystemComponent.BACKEND, ComponentStatus.UP, null, NOW),
                    component(SystemComponent.DATABASE, ComponentStatus.DOWN, "Connection refused", NOW),
                    component(SystemComponent.KEYCLOAK, ComponentStatus.DEGRADED, "Slow", NOW),
                    component(SystemComponent.PAYMENT_GATEWAY, ComponentStatus.UNKNOWN, "Not checked", NOW));

            assertThat(HealthRules.changes(null, first)).containsExactly(
                    new OutageEvent(SystemComponent.BACKEND, false, NOW, null),
                    new OutageEvent(SystemComponent.DATABASE, true, NOW, "Connection refused"),
                    new OutageEvent(SystemComponent.KEYCLOAK, false, NOW, null));
        }

        @Test
        void aComponentThatGoesDownIsSent() {
            assertThat(HealthRules.changes(
                    database(ComponentStatus.UP, EARLIER), database(ComponentStatus.DOWN, NOW)))
                    .containsExactly(new OutageEvent(SystemComponent.DATABASE, true, NOW, "reason"));
        }

        @Test
        void aComponentThatAnswersAgainIsSentEvenIfItIsSlow() {
            assertThat(HealthRules.changes(
                    database(ComponentStatus.DOWN, EARLIER), database(ComponentStatus.DEGRADED, NOW)))
                    .containsExactly(new OutageEvent(SystemComponent.DATABASE, false, NOW, null));
        }

        @Test
        void aComponentThatStaysDownIsNotSentAgain() {
            assertThat(HealthRules.changes(
                    database(ComponentStatus.DOWN, EARLIER), database(ComponentStatus.DOWN, EARLIER))).isEmpty();
        }

        @Test
        void goingFromUpToDegradedIsNoOutage() {
            assertThat(HealthRules.changes(
                    database(ComponentStatus.UP, EARLIER), database(ComponentStatus.DEGRADED, NOW))).isEmpty();
        }

        @Test
        void aComponentThatCouldNotBeCheckedChangesNothing() {
            assertThat(HealthRules.changes(
                    database(ComponentStatus.DOWN, EARLIER), database(ComponentStatus.UNKNOWN, NOW))).isEmpty();
        }

        /** After it could not be checked, its state is sent as it is, whatever it was before. */
        @Test
        void aComponentCheckedAgainAfterBeingUnknownIsSent() {
            assertThat(HealthRules.changes(
                    database(ComponentStatus.UNKNOWN, EARLIER), database(ComponentStatus.UP, NOW)))
                    .containsExactly(new OutageEvent(SystemComponent.DATABASE, false, NOW, null));
        }
    }

    /** The history of the page: the checks of a window in equal intervals. */
    @Nested
    class Buckets {

        private static final Instant FROM = NOW;
        private static final Instant TO = NOW.plusSeconds(120);

        @Test
        void theWindowIsSplitIntoEqualIntervalsEndingNow() {
            List<HealthHistory.Bucket> buckets = HealthRules.buckets(List.of(), FROM, TO, 4);

            assertThat(buckets).extracting(HealthHistory.Bucket::start)
                    .containsExactly(FROM, FROM.plusSeconds(30), FROM.plusSeconds(60), FROM.plusSeconds(90));
            assertThat(buckets.getLast().end()).isEqualTo(TO);
            assertThat(buckets).allSatisfy(bucket -> assertThat(bucket.components()).isEmpty());
        }

        @Test
        void eachIntervalSummarisesItsChecksPerComponent() {
            List<SystemHealth> checks = List.of(
                    check(FROM.plusSeconds(5), ComponentStatus.UP, 10L),
                    check(FROM.plusSeconds(20), ComponentStatus.DEGRADED, 2_500L),
                    check(FROM.plusSeconds(25), ComponentStatus.DOWN, 5_000L));

            HealthHistory.ComponentSummary database = HealthRules.buckets(checks, FROM, TO, 4).getFirst()
                    .components().getFirst();

            // The average and the slowest only over the checks it answered: the DOWN one is left out
            assertThat(database).isEqualTo(new HealthHistory.ComponentSummary(
                    SystemComponent.DATABASE, 1_255L, 2_500L, ComponentStatus.DOWN, 3));
        }

        @Test
        void anIntervalWhereTheComponentNeverAnsweredHasNoTimes() {
            List<SystemHealth> checks = List.of(check(FROM.plusSeconds(40), ComponentStatus.DOWN, 5_000L));

            HealthHistory.ComponentSummary database = HealthRules.buckets(checks, FROM, TO, 4).get(1)
                    .components().getFirst();

            assertThat(database.averageMs()).isNull();
            assertThat(database.maxMs()).isNull();
            assertThat(database.worst()).isEqualTo(ComponentStatus.DOWN);
        }

        /** Both ends belong to the window; a check at its very end goes in the last interval. */
        @Test
        void checksAtTheEndsAreInsideAndOthersAreLeftOut() {
            List<SystemHealth> checks = List.of(
                    check(FROM.minusSeconds(1), ComponentStatus.UP, 1L),
                    check(FROM, ComponentStatus.UP, 2L),
                    check(TO, ComponentStatus.UP, 3L),
                    check(TO.plusSeconds(1), ComponentStatus.UP, 4L));

            List<HealthHistory.Bucket> buckets = HealthRules.buckets(checks, FROM, TO, 4);

            assertThat(buckets.getFirst().components()).extracting(HealthHistory.ComponentSummary::averageMs)
                    .containsExactly(2L);
            assertThat(buckets.getLast().components()).extracting(HealthHistory.ComponentSummary::averageMs)
                    .containsExactly(3L);
            assertThat(buckets.get(1).components()).isEmpty();
        }

        @Test
        void aWindowTooShortForItsIntervalsIsRefused() {
            List<SystemHealth> none = List.of();

            assertThatThrownBy(() -> HealthRules.buckets(none, FROM, FROM, 4))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        private static SystemHealth check(Instant at, ComponentStatus status, Long ms) {
            String reason = status == ComponentStatus.UP ? null : "reason";
            return new SystemHealth(status, at,
                    List.of(new ComponentHealth(SystemComponent.DATABASE, status, reason, at, at, ms)));
        }
    }

    private static SystemHealth database(ComponentStatus status, Instant since) {
        String reason = status == ComponentStatus.UP ? null : "reason";
        return health(NOW, component(SystemComponent.DATABASE, status, reason, since));
    }

    private static SystemHealth health(Instant checkedAt, ComponentHealth... components) {
        List<ComponentHealth> all = new ArrayList<>(List.of(components));
        return new SystemHealth(HealthRules.overall(all.stream().map(ComponentHealth::status).toList()), checkedAt,
                all);
    }

    private static ComponentHealth component(SystemComponent component, ComponentStatus status, String reason,
            Instant since) {
        return new ComponentHealth(component, status, reason, since, NOW, 10L);
    }
}
