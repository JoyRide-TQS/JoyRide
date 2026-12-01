package ua.tqs.joyride.unit.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.health.ComponentOutage;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.repository.health.ComponentOutageRepository;
import ua.tqs.joyride.service.NotificationService;
import ua.tqs.joyride.service.health.HistoryWindow;
import ua.tqs.joyride.service.health.OutageEvent;
import ua.tqs.joyride.service.health.OutageHistory;
import ua.tqs.joyride.service.health.SystemComponent;

/**
 * The history of outages (SCRUM-46 AC5): a component that goes down gets an open outage and the admins are told; when
 * it comes back, the outage ends. Recording a change twice has no effect.
 */
@ExtendWith(MockitoExtension.class)
class OutageHistoryTest {

    private static final Instant DOWN_AT = Instant.parse("2026-12-01T09:00:00Z");
    private static final Instant BACK_AT = Instant.parse("2026-12-01T09:30:00Z");

    @Mock
    private ComponentOutageRepository outages;

    @Mock
    private NotificationService notifications;

    private OutageHistory history;

    @BeforeEach
    void setUp() {
        history = new OutageHistory(outages, notifications, Clock.fixed(BACK_AT, ClockConfig.PLATFORM_ZONE));
    }

    @Test
    void aComponentThatGoesDownGetsAnOutageAndTheAdminsAreTold() {
        when(outages.findByComponentAndEndedAtIsNull(SystemComponent.DATABASE)).thenReturn(Optional.empty());

        history.record(List.of(new OutageEvent(SystemComponent.DATABASE, true, DOWN_AT, "Connection refused")));

        verify(outages).save(argThat(outage -> outage.getComponent() == SystemComponent.DATABASE
                && "Connection refused".equals(outage.getReason()) && DOWN_AT.equals(outage.getStartedAt())
                && outage.getEndedAt() == null));
        // 9:00 UTC is 9:00 in Lisbon in December
        verify(notifications).notifyAdmins(NotificationType.SYSTEM_COMPONENT_DOWN,
                "Database is down since 1 Dec 2026 at 09:00 (Lisbon time): Connection refused.");
    }

    /** E.g. after a restart, the component is still down: it already has its outage and the admins were told. */
    @Test
    void aComponentAlreadyDownIsNotRecordedNorToldAgain() {
        when(outages.findByComponentAndEndedAtIsNull(SystemComponent.KEYCLOAK))
                .thenReturn(Optional.of(outage(SystemComponent.KEYCLOAK)));

        history.record(List.of(new OutageEvent(SystemComponent.KEYCLOAK, true, DOWN_AT, "Host not found")));

        verify(outages, never()).save(any());
        verify(notifications, never()).notifyAdmins(any(), any());
    }

    @Test
    void aComponentThatComesBackEndsItsOutage() {
        ComponentOutage open = outage(SystemComponent.DATABASE);
        when(outages.findByComponentAndEndedAtIsNull(SystemComponent.DATABASE)).thenReturn(Optional.of(open));

        history.record(List.of(new OutageEvent(SystemComponent.DATABASE, false, BACK_AT, null)));

        assertThat(open.getEndedAt()).isEqualTo(BACK_AT);
        verify(notifications, never()).notifyAdmins(any(), any());
    }

    @Test
    void aComponentThatWasNotDownHasNoOutageToEnd() {
        when(outages.findByComponentAndEndedAtIsNull(SystemComponent.BACKEND)).thenReturn(Optional.empty());

        history.record(List.of(new OutageEvent(SystemComponent.BACKEND, false, BACK_AT, null)));

        verify(outages, never()).save(any());
    }

    /** The window is counted back from now: those still going on or that ended in it. */
    @Test
    void theOutagesOfAWindowAreThoseThatEndedInItOrStillGoOn() {
        List<ComponentOutage> ofTheDay = List.of(outage(SystemComponent.DATABASE));
        when(outages.findTop200ByEndedAtIsNullOrEndedAtGreaterThanEqualOrderByStartedAtDesc(
                BACK_AT.minus(Duration.ofDays(1)))).thenReturn(ofTheDay);

        assertThat(history.of(HistoryWindow.DAY)).isSameAs(ofTheDay);
    }

    private static ComponentOutage outage(SystemComponent component) {
        ComponentOutage outage = new ComponentOutage();
        outage.setComponent(component);
        outage.setReason("Connection refused");
        outage.setStartedAt(DOWN_AT);
        return outage;
    }
}
