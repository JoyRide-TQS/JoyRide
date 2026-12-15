package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static ua.tqs.joyride.unit.support.TestEntities.vehicle;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.service.telemetry.RoutePoint;
import ua.tqs.joyride.service.telemetry.VehicleCommand;
import ua.tqs.joyride.service.telemetry.VehicleCommandPort;
import ua.tqs.joyride.service.telemetry.VehicleCommands;

/**
 * SCRUM-429: a vehicle's lock and unlock go out only once the change that needs them is committed (AC3), never make it
 * fail (AC8), and only for vehicles with a code (AC9).
 */
@ExtendWith(MockitoExtension.class)
class VehicleCommandsTest {

    /** SCRUM-432: the stops of the trip, which the vehicle rides when it is unlocked. */
    private static final List<RoutePoint> ROUTE = List.of(
            new RoutePoint(new BigDecimal("40.641100"), new BigDecimal("-8.653600")),
            new RoutePoint(new BigDecimal("40.612500"), new BigDecimal("-8.749200")));

    @Mock
    private ObjectProvider<VehicleCommandPort> provider;
    @Mock
    private VehicleCommandPort port;

    private VehicleCommands commands;
    private Vehicle tukTuk;

    @BeforeEach
    void setUp() {
        commands = new VehicleCommands(provider);
        tukTuk = vehicle("RT-TUK-01", VehicleState.IN_USE);
    }

    /** Within a transaction, as a trip starts or ends. */
    @Nested
    class InATransaction {

        @BeforeEach
        void begin() {
            TransactionSynchronizationManager.initSynchronization();
        }

        @AfterEach
        void end() {
            TransactionSynchronizationManager.clearSynchronization();
        }

        @Test
        void theUnlockIsSentOnlyOnceTheTransactionCommits() {
            when(provider.getIfAvailable()).thenReturn(port);

            commands.unlockAfterCommit(tukTuk, ROUTE);
            verifyNoInteractions(port);
            complete(true);

            verify(port).send("RT-TUK-01", VehicleCommand.UNLOCK, ROUTE);
        }

        @Test
        void nothingIsSentWhenTheTransactionRollsBack() {
            commands.lockAfterCommit(tukTuk);

            complete(false);

            verifyNoInteractions(provider, port);
        }

        /** As the transaction manager does: afterCommit only when it committed, then afterCompletion. */
        private void complete(boolean committed) {
            for (TransactionSynchronization synchronization : TransactionSynchronizationManager
                    .getSynchronizations()) {
                if (committed) {
                    synchronization.afterCommit();
                }
                synchronization.afterCompletion(committed ? TransactionSynchronization.STATUS_COMMITTED
                        : TransactionSynchronization.STATUS_ROLLED_BACK);
            }
        }
    }

    @Test
    void outsideATransactionTheLockIsSentAtOnce() {
        when(provider.getIfAvailable()).thenReturn(port);

        commands.lockAfterCommit(tukTuk);

        verify(port).send("RT-TUK-01", VehicleCommand.LOCK, List.of());
    }

    /** AC8: JOYRIDE_TELEMETRY_ENABLED=false, so there is no port; the trip goes on. */
    @Test
    void withTheTelemetryOffTheCommandIsOnlyLogged() {
        when(provider.getIfAvailable()).thenReturn(null);

        assertThatCode(() -> commands.unlockAfterCommit(tukTuk, ROUTE)).doesNotThrowAnyException();
    }

    /** AC8: the broker is down. */
    @Test
    void aCommandThatCannotBeSentIsOnlyLogged() {
        when(provider.getIfAvailable()).thenReturn(port);
        doThrow(new IllegalStateException("broker down")).when(port).send("RT-TUK-01", VehicleCommand.LOCK, List.of());

        assertThatCode(() -> commands.lockAfterCommit(tukTuk)).doesNotThrowAnyException();
    }

    /** AC9: the simulator only knows vehicles by their code. */
    @ParameterizedTest(name = "code \"{0}\"")
    @NullSource
    @ValueSource(strings = {" "})
    void aVehicleWithoutACodeGetsNoCommand(String code) {
        tukTuk.setCode(code);

        commands.unlockAfterCommit(tukTuk, ROUTE);

        verifyNoInteractions(provider, port);
    }
}
