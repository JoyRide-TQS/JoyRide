package ua.tqs.joyride.integration.persistence.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import jakarta.persistence.PersistenceException;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.FaultSeverity;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.service.telemetry.FaultChange;
import ua.tqs.joyride.service.telemetry.TelemetryOutcome;
import ua.tqs.joyride.service.telemetry.TelemetryService;
import ua.tqs.joyride.service.telemetry.VehicleFaultEvent;
import ua.tqs.joyride.service.telemetry.VehicleReading;

/** A vehicle's telemetry on PostgreSQL (SCRUM-264): the lookup by code, what is stored, and its constraints. */
@DataJpaTest
@Import({TestcontainersConfiguration.class, TelemetryTestConfiguration.class})
class VehicleTelemetryIT {

    private static final Instant READ_AT = TelemetryTestConfiguration.READ_AT;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private TelemetryService telemetry;

    @Autowired
    private TestEntityManager em;

    @Test
    void findsTheVehicleByCodeIgnoringCaseAndNothingElse() {
        Company company = em.persist(TestData.company());
        Vehicle tukTuk = em.persist(vehicleWithCode(company, "RT-TUK-01"));
        em.persist(vehicleWithCode(company, "RT-TUK-011"));
        em.flush();

        assertThat(vehicles.findAllByCodeForUpdate("rt-tuk-01")).containsExactly(tukTuk);
    }

    @Test
    void aReadingAndAFaultAreStored() {
        Company company = em.persist(TestData.company());
        Vehicle tukTuk = em.persistAndFlush(vehicleWithCode(company, "RT-TUK-01"));

        TelemetryOutcome reading = telemetry.record(new VehicleReading("RT-TUK-01", READ_AT, new BigDecimal("78.456"),
                false, new BigDecimal("40.6405123"), new BigDecimal("-8.6538"), null, false));
        TelemetryOutcome fault = telemetry.record(new VehicleFaultEvent("RT-TUK-01", READ_AT, "FLAT_TIRE",
                FaultSeverity.WARNING, FaultChange.RAISED));
        em.flush();
        em.clear();

        Vehicle stored = em.find(Vehicle.class, tukTuk.getId());
        assertThat(reading).isEqualTo(TelemetryOutcome.APPLIED);
        assertThat(fault).isEqualTo(TelemetryOutcome.APPLIED);
        assertThat(stored.getEnergyLevel()).as("NUMERIC(5, 2)").isEqualByComparingTo("78.46");
        assertThat(stored.getLatitude()).as("NUMERIC(9, 6)").isEqualByComparingTo("40.640512");
        assertThat(stored.getLongitude()).isEqualByComparingTo("-8.6538");
        assertThat(stored.getLocked()).isFalse();
        assertThat(stored.getLastTelemetryAt()).isEqualTo(READ_AT);
        assertThat(stored.getFaultCode()).isEqualTo("FLAT_TIRE");
        assertThat(stored.getFaultSeverity()).isEqualTo(FaultSeverity.WARNING);
        assertThat(stored.getFaultSince()).isEqualTo(READ_AT);
    }

    @Test
    void aFaultNeedsTheTimeItStarted() {
        Company company = em.persist(TestData.company());
        Vehicle tukTuk = em.persistAndFlush(vehicleWithCode(company, "RT-TUK-01"));

        assertThatThrownBy(() -> em.getEntityManager()
                .createNativeQuery("UPDATE vehicle SET fault_code = 'FLAT_TIRE' WHERE id = :id")
                .setParameter("id", tukTuk.getId()).executeUpdate())
                .isInstanceOf(PersistenceException.class)
                .hasStackTraceContaining("ck_vehicle_fault_complete");
    }

    @Test
    void aFaultSeverityIsOneOfTheKnownOnes() {
        Company company = em.persist(TestData.company());
        Vehicle tukTuk = em.persistAndFlush(vehicleWithCode(company, "RT-TUK-01"));

        assertThatThrownBy(() -> em.getEntityManager()
                .createNativeQuery("UPDATE vehicle SET fault_code = 'FLAT_TIRE', fault_since = now(), "
                        + "fault_severity = 'SEVERE' WHERE id = :id")
                .setParameter("id", tukTuk.getId()).executeUpdate())
                .isInstanceOf(PersistenceException.class)
                .hasStackTraceContaining("ck_vehicle_fault_severity");
    }

    private static Vehicle vehicleWithCode(Company company, String code) {
        Vehicle vehicle = TestData.vehicle(company, null);
        vehicle.setCode(code);
        vehicle.setLastTelemetryAt(null);
        return vehicle;
    }
}
