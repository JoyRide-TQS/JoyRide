package ua.tqs.joyride.unit.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.net.ConnectException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.service.health.ComponentHealth;
import ua.tqs.joyride.service.health.ComponentProbe;
import ua.tqs.joyride.service.health.ComponentStatus;
import ua.tqs.joyride.service.health.HealthHistory;
import ua.tqs.joyride.service.health.HealthProperties;
import ua.tqs.joyride.service.health.HistoryWindow;
import ua.tqs.joyride.service.health.OutageEvent;
import ua.tqs.joyride.service.health.OutageHistory;
import ua.tqs.joyride.service.health.SystemComponent;
import ua.tqs.joyride.service.health.SystemHealth;
import ua.tqs.joyride.service.health.SystemHealthService;
import ua.tqs.joyride.support.MutableClock;

/**
 * The system health (SCRUM-46): every component checked and timed, the result kept between checks, and the outages
 * recorded even when recording fails at first. The checks run one after another, on the test's thread, and take the
 * time each fake probe says (no waiting), except in the test of a probe that never answers.
 */
@ExtendWith(MockitoExtension.class)
class SystemHealthServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final HealthProperties PROPERTIES =
            new HealthProperties(Duration.ofSeconds(30), Duration.ofSeconds(2), Duration.ofSeconds(5), Duration.ofMinutes(1));
    private static final Executor ON_THIS_THREAD = Runnable::run;

    @Mock
    private OutageHistory history;

    @Captor
    private ArgumentCaptor<List<OutageEvent>> recorded;

    private final MutableClock clock = new MutableClock(NOW, ClockConfig.PLATFORM_ZONE);
    /** The time the checks measure, moved by the fake probes. */
    private final AtomicLong nanoTime = new AtomicLong();

    private FakeProbe backend;
    private FakeProbe database;
    private FakeProbe keycloak;
    private FakeProbe gateway;
    private SystemHealthService service;

    @BeforeEach
    void setUp() {
        backend = new FakeProbe(SystemComponent.BACKEND);
        database = new FakeProbe(SystemComponent.DATABASE);
        keycloak = new FakeProbe(SystemComponent.KEYCLOAK);
        gateway = new FakeProbe(SystemComponent.PAYMENT_GATEWAY);
        // Not in the order of the components: the service sorts them
        service = service(List.of(gateway, database, backend, keycloak), ON_THIS_THREAD, PROPERTIES);
    }

    /** AC1: every component, with its status, when it was checked and how long it took. */
    @Test
    void everyComponentIsCheckedAndTimedInTheOrderOfTheComponents() {
        database.takes(Duration.ofMillis(40));

        SystemHealth health = service.check();

        assertThat(health.status()).isEqualTo(ComponentStatus.UP);
        assertThat(health.checkedAt()).isEqualTo(NOW);
        assertThat(health.components()).extracting(ComponentHealth::component)
                .containsExactly(SystemComponent.BACKEND, SystemComponent.DATABASE, SystemComponent.KEYCLOAK,
                        SystemComponent.PAYMENT_GATEWAY);
        assertThat(health.components()).allSatisfy(component -> {
            assertThat(component.status()).isEqualTo(ComponentStatus.UP);
            assertThat(component.reason()).isNull();
            assertThat(component.checkedAt()).isEqualTo(NOW);
            assertThat(component.since()).isEqualTo(NOW);
        });
        assertThat(health.of(SystemComponent.DATABASE).orElseThrow().responseTimeMs()).isEqualTo(40L);
    }

    /** AC2: a component that is down, with the reason, and the overall status. */
    @Test
    void aComponentThatFailsIsDownWithItsReason() {
        database.fails(new ConnectException("Connection refused: db:5432"));

        SystemHealth health = service.check();

        ComponentHealth db = health.of(SystemComponent.DATABASE).orElseThrow();
        assertThat(db.status()).isEqualTo(ComponentStatus.DOWN);
        assertThat(db.reason()).isEqualTo("Connection refused");
        assertThat(db.since()).isEqualTo(NOW);
        assertThat(health.status()).isEqualTo(ComponentStatus.DOWN);
    }

    /** AC3: slower than 2 seconds. */
    @Test
    void aComponentThatAnswersSlowlyIsDegraded() {
        keycloak.takes(Duration.ofSeconds(3));

        SystemHealth health = service.check();

        ComponentHealth kc = health.of(SystemComponent.KEYCLOAK).orElseThrow();
        assertThat(kc.status()).isEqualTo(ComponentStatus.DEGRADED);
        assertThat(kc.reason()).isEqualTo("Answered in 3 s, slower than 2 s");
        assertThat(kc.responseTimeMs()).isEqualTo(3000L);
        assertThat(health.status()).isEqualTo(ComponentStatus.DEGRADED);
    }

    /** AC2: "since when" stays while the status does not change, and moves when it does. */
    @Test
    void sinceIsKeptWhileTheStatusStaysTheSame() {
        database.fails(new ConnectException());
        service.check();
        clock.setInstant(NOW.plusSeconds(30));

        ComponentHealth stillDown = service.check().of(SystemComponent.DATABASE).orElseThrow();

        assertThat(stillDown.since()).isEqualTo(NOW);
        assertThat(stillDown.checkedAt()).isEqualTo(NOW.plusSeconds(30));

        database.answers();
        clock.setInstant(NOW.plusSeconds(60));
        assertThat(service.check().of(SystemComponent.DATABASE).orElseThrow().since())
                .isEqualTo(NOW.plusSeconds(60));
    }

    /** AC4: the last check is reused until it is check-interval old. */
    @Nested
    class Current {

        @Test
        void theFirstTimeItChecks() {
            assertThat(service.current().checkedAt()).isEqualTo(NOW);
            assertThat(database.calls()).isEqualTo(1);
        }

        @Test
        void aRecentCheckIsReused() {
            service.check();
            clock.setInstant(NOW.plusSeconds(29));

            assertThat(service.current().checkedAt()).isEqualTo(NOW);
            assertThat(database.calls()).isEqualTo(1);
        }

        @Test
        void aCheckThirtySecondsOldIsDoneAgain() {
            service.check();
            clock.setInstant(NOW.plusSeconds(30));

            assertThat(service.current().checkedAt()).isEqualTo(NOW.plusSeconds(30));
            assertThat(database.calls()).isEqualTo(2);
        }
    }

    /**
     * The history of the page: the checks of the last history-retention (a minute here), in 120 intervals of the
     * window (30 seconds each for an hour).
     */
    @Nested
    class History {

        @Test
        void noCheckYetIsAWindowOfEmptyIntervals() {
            HealthHistory history = service.history(HistoryWindow.HOUR);

            assertThat(history.window()).isEqualTo(HistoryWindow.HOUR);
            assertThat(history.from()).isEqualTo(NOW.minus(Duration.ofHours(1)));
            assertThat(history.to()).isEqualTo(NOW);
            assertThat(history.buckets()).hasSize(120).allSatisfy(bucket -> assertThat(bucket.components()).isEmpty());
        }

        @Test
        void onlyTheChecksOfTheRetentionAreKept() {
            for (int i = 0; i < 4; i++) {
                clock.setInstant(NOW.plusSeconds(30L * i));
                service.check();
            }

            // Window from NOW+90-1h: the check at NOW was dropped, NOW+30 is in interval 118, NOW+60 and NOW+90 in 119
            List<HealthHistory.Bucket> buckets = service.history(HistoryWindow.HOUR).buckets();
            assertThat(checksIn(buckets.get(117))).isZero();
            assertThat(checksIn(buckets.get(118))).isEqualTo(1);
            assertThat(checksIn(buckets.get(119))).isEqualTo(2);
            assertThat(buckets.stream().mapToInt(SystemHealthServiceTest::checksIn).sum()).isEqualTo(3);
        }

        @Test
        void aReusedCheckIsNotAddedAgain() {
            service.check();
            clock.setInstant(NOW.plusSeconds(10));
            service.current();

            assertThat(service.history(HistoryWindow.HOUR).buckets().stream()
                    .mapToInt(SystemHealthServiceTest::checksIn).sum()).isEqualTo(1);
        }

        @Test
        void withoutSettingsTheDefaultsApply() {
            HealthProperties defaults = new HealthProperties(null, null, null, null);

            assertThat(defaults.historyRetention()).isEqualTo(Duration.ofDays(7));
            assertThat(defaults.checkInterval()).isEqualTo(Duration.ofSeconds(30));
            assertThat(defaults.degradedAfter()).isEqualTo(Duration.ofSeconds(2));
            assertThat(defaults.checkTimeout()).isEqualTo(Duration.ofSeconds(5));
        }
    }

    /** AC5: who went down or came back is recorded, once. */
    @Nested
    class Recording {

        @Test
        void theFirstCheckRecordsTheStateOfEveryComponent() {
            database.fails(new ConnectException());

            service.check();

            verify(history).record(recorded.capture());
            assertThat(recorded.getValue()).containsExactly(
                    new OutageEvent(SystemComponent.BACKEND, false, NOW, null),
                    new OutageEvent(SystemComponent.DATABASE, true, NOW, "Connection refused"),
                    new OutageEvent(SystemComponent.KEYCLOAK, false, NOW, null),
                    new OutageEvent(SystemComponent.PAYMENT_GATEWAY, false, NOW, null));
        }

        @Test
        void nothingIsRecordedWhenNothingChanged() {
            service.check();
            clock.setInstant(NOW.plusSeconds(30));

            service.check();

            verify(history, times(1)).record(anyList());
        }

        @Test
        void aComponentThatGoesDownAndComesBackIsRecordedEachTime() {
            service.check();
            database.fails(new ConnectException());
            clock.setInstant(NOW.plusSeconds(30));
            service.check();
            database.answers();
            clock.setInstant(NOW.plusSeconds(60));
            service.check();

            verify(history, times(3)).record(recorded.capture());
            assertThat(recorded.getAllValues().get(1))
                    .containsExactly(new OutageEvent(SystemComponent.DATABASE, true, NOW.plusSeconds(30),
                            "Connection refused"));
            assertThat(recorded.getAllValues().get(2))
                    .containsExactly(new OutageEvent(SystemComponent.DATABASE, false, NOW.plusSeconds(60), null));
        }

        /** E.g. the database is the component that is down: the changes wait for the next check that can. */
        @Test
        void changesThatCouldNotBeRecordedAreRecordedLaterInTheirOrder() {
            service.check();
            database.fails(new ConnectException());
            clock.setInstant(NOW.plusSeconds(30));
            doThrow(new DataAccessResourceFailureException("jdbc:postgresql://db")).when(history).record(anyList());
            SystemHealth whileDown = service.check();
            assertThat(whileDown.of(SystemComponent.DATABASE).orElseThrow().status())
                    .isEqualTo(ComponentStatus.DOWN);

            database.answers();
            clock.setInstant(NOW.plusSeconds(60));
            doNothing().when(history).record(anyList());
            service.check();

            verify(history, times(3)).record(recorded.capture());
            assertThat(recorded.getAllValues().get(2)).containsExactly(
                    new OutageEvent(SystemComponent.DATABASE, true, NOW.plusSeconds(30), "Connection refused"),
                    new OutageEvent(SystemComponent.DATABASE, false, NOW.plusSeconds(60), null));

            clock.setInstant(NOW.plusSeconds(90));
            service.check();
            verify(history, times(3)).record(anyList());
        }
    }

    /** The check of a component that cannot be checked as usual. */
    @Nested
    class ChecksThatDoNotFinish {

        @Test
        void aComponentThatDoesNotAnswerInTimeIsDown() throws InterruptedException {
            CountDownLatch never = new CountDownLatch(1);
            FakeProbe hanging = new FakeProbe(SystemComponent.DATABASE) {
                @Override
                public void probe() throws Exception {
                    never.await();
                }
            };
            HealthProperties shortTimeout =
                    new HealthProperties(Duration.ofSeconds(30), Duration.ofSeconds(2), Duration.ofMillis(100), Duration.ofMinutes(1));
            // On threads of their own, so the check can give up waiting for it
            SystemHealthService withThreads = new SystemHealthService(List.of(backend, hanging), history,
                    shortTimeout, clock, command -> Thread.ofVirtual().start(command), System::nanoTime);

            ComponentHealth db = withThreads.check().of(SystemComponent.DATABASE).orElseThrow();
            never.countDown();

            assertThat(db.status()).isEqualTo(ComponentStatus.DOWN);
            assertThat(db.reason()).isEqualTo("No answer within 0.1 s");
            assertThat(db.responseTimeMs()).isEqualTo(100L);
        }

        @Test
        void aCheckThatCannotStartIsUnknownAndChangesNothing() {
            Executor refusing = command -> {
                throw new RejectedExecutionException("shut down");
            };
            SystemHealthService refused = service(List.of(database), refusing, PROPERTIES);

            SystemHealth health = refused.check();

            ComponentHealth db = health.of(SystemComponent.DATABASE).orElseThrow();
            assertThat(db.status()).isEqualTo(ComponentStatus.UNKNOWN);
            assertThat(db.reason()).isEqualTo("The check could not be started");
            assertThat(db.responseTimeMs()).isNull();
            assertThat(health.status()).isEqualTo(ComponentStatus.UNKNOWN);
            verify(history, never()).record(anyList());
        }

        @Test
        void anInterruptedCheckIsUnknown() {
            database.fails(new InterruptedException());

            ComponentHealth db = service.check().of(SystemComponent.DATABASE).orElseThrow();

            assertThat(Thread.interrupted()).isTrue();
            assertThat(db.status()).isEqualTo(ComponentStatus.UNKNOWN);
            assertThat(db.reason()).isEqualTo("The check was interrupted");
        }

        @Test
        void aCheckThatBreaksIsUnknown() {
            FakeProbe broken = new FakeProbe(SystemComponent.DATABASE) {
                @Override
                public void probe() {
                    throw new AssertionError("broken probe");
                }
            };

            ComponentHealth db = service(List.of(broken), ON_THIS_THREAD, PROPERTIES).check()
                    .of(SystemComponent.DATABASE).orElseThrow();

            assertThat(db.status()).isEqualTo(ComponentStatus.UNKNOWN);
            assertThat(db.reason()).isEqualTo("The check could not finish");
        }
    }

    /** How many checks an interval has: every component is in every check. */
    private static int checksIn(HealthHistory.Bucket bucket) {
        return bucket.components().stream().mapToInt(HealthHistory.ComponentSummary::checks).max().orElse(0);
    }

    private SystemHealthService service(List<ComponentProbe> probes, Executor executor, HealthProperties properties) {
        return new SystemHealthService(probes, history, properties, clock, executor, nanoTime::get);
    }

    /** A component that answers at once, unless told to take some time or to fail. */
    private class FakeProbe implements ComponentProbe {

        private final SystemComponent component;
        private final AtomicInteger calls = new AtomicInteger();
        private Duration takes = Duration.ofMillis(5);
        private Exception failure;

        FakeProbe(SystemComponent component) {
            this.component = component;
        }

        void takes(Duration duration) {
            this.takes = duration;
        }

        void fails(Exception failure) {
            this.failure = failure;
        }

        void answers() {
            this.failure = null;
        }

        int calls() {
            return calls.get();
        }

        @Override
        public SystemComponent component() {
            return component;
        }

        @Override
        public void probe() throws Exception {
            calls.incrementAndGet();
            nanoTime.addAndGet(takes.toNanos());
            if (failure != null) {
                throw failure;
            }
        }
    }
}
