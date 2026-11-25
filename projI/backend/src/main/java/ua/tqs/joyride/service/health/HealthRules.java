package ua.tqs.joyride.service.health;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeoutException;

/**
 * The rules of the system health (SCRUM-46), without I/O: the status of a component from its check, the overall
 * status, the reason shown to the admin, and when a component went down or came back.
 */
public final class HealthRules {

    /** How far down the causes of a failure the reason is looked for, in case they loop. */
    private static final int MAX_CAUSES = 20;

    private HealthRules() {
    }

    /**
     * AC2, AC3: DOWN when it did not answer as expected; DEGRADED when it answered, but in more than
     * {@code degradedAfter} (exactly {@code degradedAfter} is still UP); UP otherwise.
     */
    public static ComponentStatus statusOf(boolean answered, Duration responseTime, Duration degradedAfter) {
        if (!answered) {
            return ComponentStatus.DOWN;
        }
        return responseTime.compareTo(degradedAfter) > 0 ? ComponentStatus.DEGRADED : ComponentStatus.UP;
    }

    /** The overall status: the worst of the components' (AC2), UNKNOWN when there are none. */
    public static ComponentStatus overall(Collection<ComponentStatus> statuses) {
        return statuses.stream().max(Comparator.naturalOrder()).orElse(ComponentStatus.UNKNOWN);
    }

    /** Why a component is DEGRADED, e.g. "Answered in 2.3 s, slower than 2 s". */
    public static String slowReason(Duration responseTime, Duration degradedAfter) {
        return "Answered in " + seconds(responseTime) + ", slower than " + seconds(degradedAfter);
    }

    /** Why a component is DOWN when its check did not finish in time, e.g. "No answer within 5 s". */
    public static String noAnswerReason(Duration checkTimeout) {
        return "No answer within " + seconds(checkTimeout);
    }

    /**
     * Why a check failed, as the admin sees it (AC2). Only fixed texts, the HTTP status, the SQL state or the name of
     * the exception's class: never its message, which may hold a URL or a connection string (AC7). The network cause
     * (refused, unknown host, timeout) wins over the exceptions that wrap it.
     */
    public static String reasonOf(Throwable failure) {
        List<Throwable> causes = causesOf(failure);
        for (Throwable cause : causes) {
            if (cause instanceof ComponentDownException) {
                return cause.getMessage();
            }
        }
        for (Throwable cause : causes) {
            Optional<String> network = networkReason(cause);
            if (network.isPresent()) {
                return network.get();
            }
        }
        for (Throwable cause : causes) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                return "Database error (SQL state " + sql.getSQLState() + ")";
            }
        }
        return "The check failed (" + causes.getLast().getClass().getSimpleName() + ")";
    }

    /**
     * AC5: the components that went down or came back between two checks. On the first check, and after a component
     * could not be checked, its state is sent as it is, so the history matches it (e.g. an outage left open when the
     * backend stopped is closed once the component answers). UNKNOWN changes nothing.
     */
    public static List<OutageEvent> changes(SystemHealth previous, SystemHealth next) {
        List<OutageEvent> events = new ArrayList<>();
        for (ComponentHealth now : next.components()) {
            if (now.status() == ComponentStatus.UNKNOWN) {
                continue;
            }
            boolean down = now.status() == ComponentStatus.DOWN;
            Optional<ComponentStatus> before = Optional.ofNullable(previous)
                    .flatMap(health -> health.of(now.component()))
                    .map(ComponentHealth::status)
                    .filter(status -> status != ComponentStatus.UNKNOWN);
            if (before.isEmpty() || (before.get() == ComponentStatus.DOWN) != down) {
                events.add(new OutageEvent(now.component(), down, now.since(), down ? now.reason() : null));
            }
        }
        return events;
    }

    private static Optional<String> networkReason(Throwable cause) {
        if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException
                || cause instanceof TimeoutException || cause instanceof SQLTimeoutException) {
            return Optional.of("No answer in time");
        }
        if (cause instanceof ConnectException) {
            return Optional.of("Connection refused");
        }
        if (cause instanceof UnknownHostException) {
            return Optional.of("Host not found");
        }
        return Optional.empty();
    }

    private static List<Throwable> causesOf(Throwable failure) {
        List<Throwable> causes = new ArrayList<>();
        for (Throwable cause = failure; cause != null && causes.size() < MAX_CAUSES && !causes.contains(cause);
                cause = cause.getCause()) {
            causes.add(cause);
        }
        return causes;
    }

    /** "2 s", or "2.3 s" when it is not a whole number of seconds. */
    private static String seconds(Duration duration) {
        long millis = duration.toMillis();
        if (millis % 1000 == 0) {
            return (millis / 1000) + " s";
        }
        return String.format(Locale.ROOT, "%.1f s", millis / 1000.0);
    }
}
