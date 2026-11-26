package ua.tqs.joyride.service.health;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

/**
 * The health of the platform (SCRUM-46). {@link #check()} asks every component at once ({@link ComponentProbe}),
 * times each answer and keeps the result in memory, so the admin still sees it while the database is down. Every
 * {@code joyride.health.check-interval} the {@link SystemHealthMonitor} checks again (AC4); {@link #current()} gives
 * the last result, or checks again when it is that old. The checks of the last {@code joyride.health.history-retention}
 * (7 days) are kept for the response times of the page ({@link #history(HistoryWindow)}), in memory too: they start
 * again when the backend restarts.
 * <p>
 * When a component goes down or comes back, {@link OutageHistory} records it and tells the admins (AC5). If that fails
 * (e.g. the database is the component that is down), the changes wait in memory and are recorded, in their order, at
 * the next check that can: nothing is lost while this backend runs.
 */
@Service
@EnableConfigurationProperties(HealthProperties.class)
public class SystemHealthService {

    private static final Logger LOG = LoggerFactory.getLogger(SystemHealthService.class);

    private final List<ComponentProbe> probes;
    private final OutageHistory outages;
    private final HealthProperties properties;
    private final Clock clock;
    private final Executor executor;
    private final LongSupplier nanoTime;

    /** The last check, or null before the first one. Guarded by {@code this}. */
    private SystemHealth last;
    /** The checks of the last {@code history-retention}, oldest first. Guarded by {@code this}. */
    private final Deque<SystemHealth> history = new ArrayDeque<>();
    /** Changes not recorded yet, oldest first. Guarded by {@code this}. */
    private final List<OutageEvent> unrecorded = new ArrayList<>();

    @Autowired
    public SystemHealthService(List<ComponentProbe> probes, OutageHistory history, HealthProperties properties,
            Clock clock) {
        this(probes, history, properties, clock, Executors.newVirtualThreadPerTaskExecutor(), System::nanoTime);
    }

    /** Where the checks run and how their time is measured, e.g. one after another with a fake time in tests. */
    public SystemHealthService(List<ComponentProbe> probes, OutageHistory history, HealthProperties properties, Clock clock,
            Executor executor, LongSupplier nanoTime) {
        this.probes = probes.stream().sorted(Comparator.comparing(ComponentProbe::component)).toList();
        this.outages = history;
        this.properties = properties;
        this.clock = clock;
        this.executor = executor;
        this.nanoTime = nanoTime;
    }

    /** The last check, or a new one when there is none yet or it is {@code check-interval} old or older. */
    public synchronized SystemHealth current() {
        if (last == null || !last.checkedAt().plus(properties.checkInterval()).isAfter(clock.instant())) {
            return check();
        }
        return last;
    }

    /** Checks every component now, all at once, and records who went down or came back. */
    public synchronized SystemHealth check() {
        Instant now = clock.instant();
        List<CompletableFuture<Answer>> running = probes.stream().map(this::start).toList();
        List<ComponentHealth> components = new ArrayList<>();
        for (int i = 0; i < probes.size(); i++) {
            components.add(healthOf(probes.get(i).component(), await(running.get(i)), now));
        }
        SystemHealth next = new SystemHealth(
                HealthRules.overall(components.stream().map(ComponentHealth::status).toList()), now, components);
        unrecorded.addAll(HealthRules.changes(last, next));
        last = next;
        remember(next);
        recordChanges();
        return next;
    }

    /**
     * The response times and statuses of this window, up to now, in {@link HealthRules#HISTORY_BUCKETS} equal
     * intervals (e.g. 30 seconds each for the last hour): what the System Health page draws.
     */
    public synchronized HealthHistory history(HistoryWindow window) {
        Instant to = clock.instant();
        Instant from = to.minus(window.duration());
        return new HealthHistory(window, from, to, HealthRules.buckets(history, from, to, HealthRules.HISTORY_BUCKETS));
    }

    private void remember(SystemHealth health) {
        history.addLast(health);
        Instant oldest = health.checkedAt().minus(properties.historyRetention());
        while (history.getFirst().checkedAt().isBefore(oldest)) {
            history.removeFirst();
        }
    }

    private CompletableFuture<Answer> start(ComponentProbe probe) {
        try {
            return CompletableFuture.supplyAsync(() -> ask(probe), executor)
                    .orTimeout(properties.checkTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            return CompletableFuture.completedFuture(Answer.notChecked("The check could not be started"));
        }
    }

    /** Runs on the executor: the probe and how long it took. */
    private Answer ask(ComponentProbe probe) {
        long start = nanoTime.getAsLong();
        try {
            probe.probe();
            return Answer.answered(elapsedSince(start));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Answer.notChecked("The check was interrupted");
        } catch (Exception e) {
            return Answer.failed(elapsedSince(start), HealthRules.reasonOf(e));
        }
    }

    private Answer await(CompletableFuture<Answer> answer) {
        try {
            return answer.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof TimeoutException) {
                return Answer.failed(properties.checkTimeout(), HealthRules.noAnswerReason(properties.checkTimeout()));
            }
            return Answer.notChecked("The check could not finish");
        }
    }

    private ComponentHealth healthOf(SystemComponent component, Answer answer, Instant now) {
        ComponentStatus status;
        String reason;
        if (answer.responseTime() == null) {
            status = ComponentStatus.UNKNOWN;
            reason = answer.reason();
        } else {
            status = HealthRules.statusOf(answer.reason() == null, answer.responseTime(), properties.degradedAfter());
            reason = status == ComponentStatus.DEGRADED
                    ? HealthRules.slowReason(answer.responseTime(), properties.degradedAfter())
                    : answer.reason();
        }
        Instant since = sinceOf(component, status, now);
        Long millis = answer.responseTime() == null ? null : answer.responseTime().toMillis();
        return new ComponentHealth(component, status, reason, since, now, millis);
    }

    /** When the component got this status: kept from the last check while it does not change. */
    private Instant sinceOf(SystemComponent component, ComponentStatus status, Instant now) {
        if (last == null) {
            return now;
        }
        return last.of(component)
                .filter(before -> before.status() == status)
                .map(ComponentHealth::since)
                .orElse(now);
    }

    private void recordChanges() {
        if (unrecorded.isEmpty()) {
            return;
        }
        try {
            outages.record(List.copyOf(unrecorded));
            unrecorded.clear();
        } catch (RuntimeException e) {
            // Only the class: the message of a database error may hold its URL
            LOG.warn("Could not record {} change(s) of the system health ({}); trying again at the next check",
                    unrecorded.size(), e.getClass().getSimpleName());
        }
    }

    private Duration elapsedSince(long startNanos) {
        return Duration.ofNanos(nanoTime.getAsLong() - startNanos);
    }

    /**
     * What a probe gave: how long it took (null when it could not be checked) and why it failed (null when it
     * answered).
     */
    private record Answer(Duration responseTime, String reason) {

        static Answer answered(Duration responseTime) {
            return new Answer(responseTime, null);
        }

        static Answer failed(Duration responseTime, String reason) {
            return new Answer(responseTime, reason);
        }

        static Answer notChecked(String reason) {
            return new Answer(null, reason);
        }
    }
}
