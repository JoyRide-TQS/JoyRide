package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static ua.tqs.joyride.unit.support.TestEntities.vehicle;
import static ua.tqs.joyride.unit.support.TestEntities.vehicleStatus;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import ua.tqs.joyride.entity.operator.FaultSeverity;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.service.telemetry.FaultChange;
import ua.tqs.joyride.service.telemetry.FleetSyncTrigger;
import ua.tqs.joyride.service.telemetry.TelemetryMessageCounters;
import ua.tqs.joyride.service.telemetry.TelemetryOutcome;
import ua.tqs.joyride.service.telemetry.TelemetryService;
import ua.tqs.joyride.service.telemetry.VehicleCommands;
import ua.tqs.joyride.service.telemetry.VehicleFaultEvent;
import ua.tqs.joyride.service.telemetry.VehicleReading;

/**
 * How a vehicle follows its telemetry (SCRUM-264): energy, lock state, position and fault; a fault is only recorded,
 * the vehicle keeps its state. Also the metrics of SLO2 (docs/OBSERVABILITY.md).
 */
@ExtendWith(MockitoExtension.class)
class TelemetryServiceTest {

    private static final Instant READ_AT = Instant.parse("2026-12-05T10:00:00Z");
    /** The platform's "now": 1.5 s after the reading. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-05T10:00:01.500Z"), ZoneOffset.UTC);

    @Mock
    private VehicleRepository vehicles;
    @Mock
    private VehicleCommands commands;
    @Mock
    private FleetSyncTrigger fleetSync;

    private SimpleMeterRegistry meters;
    private TelemetryService service;
    private Vehicle tukTuk;

    @BeforeEach
    void setUp() {
        meters = new SimpleMeterRegistry();
        service = new TelemetryService(vehicles, CLOCK, meters, new TelemetryMessageCounters(meters), commands,
                fleetSync);
        tukTuk = vehicle("RT-TUK-01", VehicleState.AVAILABLE);
    }

    /** SCRUM-432: a simulator that starts knows no vehicle, so it is given the fleet at once. */
    @Test
    void aSimulatorThatStartsIsGivenTheFleet() {
        service.syncFleet();

        verify(fleetSync).syncSoon();
    }

    @Test
    void aNewerReadingUpdatesTheVehiclesEnergyLockPositionAndTime() {
        when(vehicles.findAllByCodeForUpdate("rt-tuk-01")).thenReturn(List.of(tukTuk));

        TelemetryOutcome outcome = service.record(reading("rt-tuk-01", READ_AT, "78.5", "40.6405", "-8.6538", null));

        assertThat(outcome).isEqualTo(TelemetryOutcome.APPLIED);
        assertThat(tukTuk.getEnergyLevel()).isEqualByComparingTo("78.5");
        assertThat(tukTuk.getLocked()).isTrue();
        assertThat(tukTuk.getLatitude()).isEqualByComparingTo("40.6405");
        assertThat(tukTuk.getLongitude()).isEqualByComparingTo("-8.6538");
        assertThat(tukTuk.getLastTelemetryAt()).isEqualTo(READ_AT);
        assertThat(tukTuk.getFaultCode()).isNull();
    }

    /** SCRUM-429 AC6: its trip ended, but the lock was refused while it rode; now it waits unlocked at a hub. */
    @Test
    void aVehicleWithNoTripInProgressThatReportsItselfUnlockedAtAHubIsLocked() {
        when(vehicles.findAllByCodeForUpdate("RT-TUK-01")).thenReturn(List.of(tukTuk));

        service.record(atHub("RT-TUK-01", READ_AT, false));

        assertThat(tukTuk.getLocked()).isFalse();
        verify(commands).lockAfterCommit(tukTuk);
    }

    @Test
    void aVehicleOnATripInProgressIsNotLockedAtAHub() {
        tukTuk.setStatus(vehicleStatus(VehicleState.IN_USE));
        when(vehicles.findAllByCodeForUpdate("RT-TUK-01")).thenReturn(List.of(tukTuk));

        service.record(atHub("RT-TUK-01", READ_AT, false));

        verifyNoInteractions(commands);
    }

    @Test
    void anOldReadingNeverLocksTheVehicle() {
        tukTuk.setLastTelemetryAt(READ_AT);
        when(vehicles.findAllByCodeForUpdate("RT-TUK-01")).thenReturn(List.of(tukTuk));

        service.record(atHub("RT-TUK-01", READ_AT.minusSeconds(10), false));

        verifyNoInteractions(commands);
    }

    @Test
    void aReadingWithoutPositionKeepsTheLastKnownOne() {
        tukTuk.setLatitude(new BigDecimal("40.641100"));
        tukTuk.setLongitude(new BigDecimal("-8.653600"));
        when(vehicles.findAllByCodeForUpdate("RT-TUK-01")).thenReturn(List.of(tukTuk));

        service.record(reading("RT-TUK-01", READ_AT, "50", null, null, null));

        assertThat(tukTuk.getLatitude()).isEqualByComparingTo("40.6411");
        assertThat(tukTuk.getLongitude()).isEqualByComparingTo("-8.6536");
        assertThat(tukTuk.getEnergyLevel()).isEqualByComparingTo("50");
    }

    @Test
    void aReadingNotNewerThanTheLastOneChangesNothing() {
        tukTuk.setLastTelemetryAt(READ_AT);
        tukTuk.setEnergyLevel(new BigDecimal("90"));
        when(vehicles.findAllByCodeForUpdate("RT-TUK-01")).thenReturn(List.of(tukTuk));

        TelemetryOutcome outcome = service.record(reading("RT-TUK-01", READ_AT, "10", null, null, null));

        assertThat(outcome).isEqualTo(TelemetryOutcome.STALE);
        assertThat(tukTuk.getEnergyLevel()).isEqualByComparingTo("90");
        assertThat(tukTuk.getLocked()).isNull();
    }

    @Test
    void aReadingOfAnUnknownVehicleChangesNothing() {
        when(vehicles.findAllByCodeForUpdate("XX-000")).thenReturn(List.of());

        assertThat(service.record(reading("XX-000", READ_AT, "10", null, null, null)))
                .isEqualTo(TelemetryOutcome.UNKNOWN_VEHICLE);
    }

    @Test
    void aReadingOfACodeTwoVehiclesHaveChangesNeither() {
        Vehicle other = vehicle("rt-tuk-01", VehicleState.AVAILABLE);
        when(vehicles.findAllByCodeForUpdate("RT-TUK-01")).thenReturn(List.of(tukTuk, other));

        TelemetryOutcome outcome = service.record(reading("RT-TUK-01", READ_AT, "10", null, null, null));

        assertThat(outcome).isEqualTo(TelemetryOutcome.UNKNOWN_VEHICLE);
        assertThat(tukTuk.getEnergyLevel()).isNull();
        assertThat(other.getEnergyLevel()).isNull();
    }

    @Test
    void aFaultInAReadingIsRecordedAndTheVehicleKeepsItsState() {
        when(vehicles.findAllByCodeForUpdate("RT-TUK-01")).thenReturn(List.of(tukTuk));

        service.record(reading("RT-TUK-01", READ_AT, "60", null, null, "FLAT_TIRE"));

        assertThat(tukTuk.getFaultCode()).isEqualTo("FLAT_TIRE");
        assertThat(tukTuk.getFaultSeverity()).isNull();
        assertThat(tukTuk.getFaultSince()).isEqualTo(READ_AT);
        assertThat(tukTuk.getStatus().getStatus()).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void aReadingWithoutFaultClearsTheRecordedOne() {
        tukTuk.setFault("FLAT_TIRE", FaultSeverity.WARNING, READ_AT.minusSeconds(60));
        when(vehicles.findAllByCodeForUpdate("RT-TUK-01")).thenReturn(List.of(tukTuk));

        service.record(reading("RT-TUK-01", READ_AT, "60", null, null, null));

        assertThat(tukTuk.getFaultCode()).isNull();
        assertThat(tukTuk.getFaultSeverity()).isNull();
        assertThat(tukTuk.getFaultSince()).isNull();
    }

    @Test
    void aRaisedFaultIsRecordedWithItsSeverityAndTheVehicleKeepsItsState() {
        tukTuk.setStatus(vehicleStatus(VehicleState.RESERVED));
        when(vehicles.findAllByCodeForUpdate("RT-TUK-01")).thenReturn(List.of(tukTuk));

        TelemetryOutcome outcome = service.record(event("RT-TUK-01", "BATTERY_OVERHEAT", FaultSeverity.CRITICAL,
                FaultChange.RAISED));

        assertThat(outcome).isEqualTo(TelemetryOutcome.APPLIED);
        assertThat(tukTuk.getFaultCode()).isEqualTo("BATTERY_OVERHEAT");
        assertThat(tukTuk.getFaultSeverity()).isEqualTo(FaultSeverity.CRITICAL);
        assertThat(tukTuk.getFaultSince()).isEqualTo(READ_AT);
        assertThat(tukTuk.getStatus().getStatus()).as("a fault never changes the vehicle's state")
                .isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void aClearedFaultIsRemoved() {
        tukTuk.setFault("BRAKE_WEAR", FaultSeverity.WARNING, READ_AT.minusSeconds(60));
        when(vehicles.findAllByCodeForUpdate("RT-TUK-01")).thenReturn(List.of(tukTuk));

        TelemetryOutcome outcome = service.record(event("RT-TUK-01", "BRAKE_WEAR", FaultSeverity.WARNING,
                FaultChange.CLEARED));

        assertThat(outcome).isEqualTo(TelemetryOutcome.APPLIED);
        assertThat(tukTuk.getFaultCode()).isNull();
    }

    @Test
    void aFaultEventThatChangesNothingIsStale() {
        when(vehicles.findAllByCodeForUpdate("RT-TUK-01")).thenReturn(List.of(tukTuk));

        TelemetryOutcome outcome = service.record(event("RT-TUK-01", "BRAKE_WEAR", FaultSeverity.WARNING,
                FaultChange.CLEARED));

        assertThat(outcome).isEqualTo(TelemetryOutcome.STALE);
        assertThat(tukTuk.getFaultCode()).isNull();
    }

    @Test
    void aFaultEventOfAnUnknownVehicleChangesNothing() {
        when(vehicles.findAllByCodeForUpdate("XX-000")).thenReturn(List.of());

        assertThat(service.record(event("XX-000", "BRAKE_WEAR", FaultSeverity.WARNING, FaultChange.RAISED)))
                .isEqualTo(TelemetryOutcome.UNKNOWN_VEHICLE);
    }

    /** SLO2: the time from the reading to the vehicle's state, and every message counted by kind and outcome. */
    @Test
    void appliedReadingsRecordTheirDelayAndEveryMessageIsCounted() {
        when(vehicles.findAllByCodeForUpdate("RT-TUK-01")).thenReturn(List.of(tukTuk));
        when(vehicles.findAllByCodeForUpdate("XX-000")).thenReturn(List.of());

        service.record(reading("RT-TUK-01", READ_AT, "60", null, null, null));
        service.record(reading("RT-TUK-01", READ_AT, "60", null, null, null));
        service.record(reading("XX-000", READ_AT, "60", null, null, null));
        service.record(event("RT-TUK-01", "FLAT_TIRE", FaultSeverity.WARNING, FaultChange.RAISED));

        assertThat(meters.get("joyride.telemetry.delay").timer().count()).isEqualTo(1);
        assertThat(meters.get("joyride.telemetry.delay").timer().totalTime(TimeUnit.MILLISECONDS)).isEqualTo(1500.0);
        assertThat(count("reading", "applied")).isEqualTo(1.0);
        assertThat(count("reading", "stale")).isEqualTo(1.0);
        assertThat(count("reading", "unknown_vehicle")).isEqualTo(1.0);
        assertThat(count("fault_event", "applied")).isEqualTo(1.0);
    }

    @Test
    void aReadingStampedAfterNowRecordsNoDelay() {
        when(vehicles.findAllByCodeForUpdate("RT-TUK-01")).thenReturn(List.of(tukTuk));

        TelemetryOutcome outcome = service.record(
                reading("RT-TUK-01", Instant.parse("2026-12-05T10:00:02Z"), "60", null, null, null));

        assertThat(outcome).isEqualTo(TelemetryOutcome.APPLIED);
        assertThat(meters.get("joyride.telemetry.delay").timer().count()).as("a clock ahead is not a delay")
                .isZero();
    }

    private double count(String kind, String outcome) {
        return meters.get("joyride.telemetry.messages").tag("kind", kind).tag("outcome", outcome).counter().count();
    }

    private static VehicleReading reading(String code, Instant at, String energy, String lat, String lon,
            String fault) {
        return new VehicleReading(code, at, new BigDecimal(energy), true, lat == null ? null : new BigDecimal(lat),
                lon == null ? null : new BigDecimal(lon), fault, false);
    }

    /** A reading of a vehicle at a hub (parked, or waiting there), locked or not. */
    private static VehicleReading atHub(String code, Instant at, boolean locked) {
        return new VehicleReading(code, at, new BigDecimal("60"), locked, new BigDecimal("40.6411"),
                new BigDecimal("-8.6536"), null, true);
    }

    private static VehicleFaultEvent event(String code, String fault, FaultSeverity severity, FaultChange change) {
        return new VehicleFaultEvent(code, READ_AT, fault, severity, change);
    }
}
