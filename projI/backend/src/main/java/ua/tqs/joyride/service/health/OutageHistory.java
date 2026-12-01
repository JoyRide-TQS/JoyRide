package ua.tqs.joyride.service.health;

import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.health.ComponentOutage;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.repository.health.ComponentOutageRepository;
import ua.tqs.joyride.service.NotificationService;

/**
 * The times components were down (SCRUM-46 AC5). A component that goes down gets an open outage and every admin an
 * in-app notification; when it comes back, its outage gets the time it ended. Recording the same change twice has no
 * effect, so {@link SystemHealthService} can send a component's state again after a restart.
 */
@Service
@Transactional
public class OutageHistory {

    private static final DateTimeFormatter WHEN = DateTimeFormatter
            .ofPattern("d MMM yyyy 'at' HH:mm", Locale.ENGLISH)
            .withZone(ClockConfig.PLATFORM_ZONE);

    private final ComponentOutageRepository outages;
    private final NotificationService notifications;
    private final Clock clock;

    public OutageHistory(ComponentOutageRepository outages, NotificationService notifications, Clock clock) {
        this.outages = outages;
        this.notifications = notifications;
        this.clock = clock;
    }

    /** Records these changes, in their order. */
    public void record(List<OutageEvent> events) {
        for (OutageEvent event : events) {
            if (event.down()) {
                wentDown(event);
            } else {
                cameBack(event.component(), event.at());
            }
        }
    }

    /** The outages of this window, up to now: those still going on or that ended in it, newest first. */
    @Transactional(readOnly = true)
    public List<ComponentOutage> of(HistoryWindow window) {
        return outages.findTop200ByEndedAtIsNullOrEndedAtGreaterThanEqualOrderByStartedAtDesc(
                clock.instant().minus(window.duration()));
    }

    private void wentDown(OutageEvent event) {
        if (outages.findByComponentAndEndedAtIsNull(event.component()).isPresent()) {
            return;
        }
        ComponentOutage outage = new ComponentOutage();
        outage.setComponent(event.component());
        outage.setReason(event.reason());
        outage.setStartedAt(event.at());
        outages.save(outage);
        notifications.notifyAdmins(NotificationType.SYSTEM_COMPONENT_DOWN, messageOf(event));
    }

    private void cameBack(SystemComponent component, Instant at) {
        outages.findByComponentAndEndedAtIsNull(component).ifPresent(outage -> outage.setEndedAt(at));
    }

    /** E.g. "Database is down since 1 Dec 2026 at 09:00 (Lisbon time): Connection refused." */
    static String messageOf(OutageEvent event) {
        return event.component().displayName() + " is down since " + WHEN.format(event.at()) + " (Lisbon time): "
                + event.reason() + ".";
    }
}
