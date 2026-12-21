package ua.tqs.joyride.integration.persistence.operator;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.LockModeType;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.service.telemetry.TelemetryOutcome;
import ua.tqs.joyride.service.telemetry.TelemetryService;
import ua.tqs.joyride.service.telemetry.VehicleReading;

/**
 * The telemetry and the operator change the same vehicle at the same time (SCRUM-264): each writes only its own
 * columns, so the operator's edit does not put back the energy level it loaded before the reading; and two messages of
 * the same vehicle are applied one after the other. Real commits, so the data is removed after each test.
 */
@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({TestcontainersConfiguration.class, TelemetryTestConfiguration.class})
class VehicleTelemetryTransactionsIT {

    private static final Instant READ_AT = TelemetryTestConfiguration.READ_AT;

    @Autowired
    private TelemetryService telemetry;

    @Autowired
    private EntityManagerFactory factory;

    @Autowired
    private EntityManager sharedEm;

    @Autowired
    private PlatformTransactionManager transactions;

    private UUID companyId;
    private UUID vehicleId;

    @AfterEach
    void removeData() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            if (vehicleId != null) {
                sharedEm.remove(sharedEm.find(Vehicle.class, vehicleId));
            }
            if (companyId != null) {
                sharedEm.remove(sharedEm.find(Company.class, companyId));
            }
        });
    }

    @Test
    void anOperatorEditDoesNotUndoAReadingThatCameMeanwhile() {
        TransactionTemplate inTransaction = new TransactionTemplate(transactions);
        storeVehicle(inTransaction);

        EntityManager operator = factory.createEntityManager();
        try {
            operator.getTransaction().begin();
            Vehicle loadedByTheOperator = operator.find(Vehicle.class, vehicleId);

            inTransaction.executeWithoutResult(status -> telemetry.record(new VehicleReading("RT-TUK-01", READ_AT,
                    new BigDecimal("42"), true, null, null, null, true)));

            loadedByTheOperator.setDescription("Edited by the operator");
            operator.getTransaction().commit();
        } finally {
            operator.close();
        }

        Vehicle stored = inTransaction.execute(status -> sharedEm.find(Vehicle.class, vehicleId));
        assertThat(stored.getDescription()).isEqualTo("Edited by the operator");
        assertThat(stored.getEnergyLevel()).as("the reading's level").isEqualByComparingTo("42");
    }

    /**
     * Another transaction holds the vehicle (here, as a message being applied would): the reading waits for it, then
     * sees what it committed. Without the lock, an older message could overwrite a newer one.
     */
    @Test
    void aReadingWaitsForAnotherTransactionOfTheSameVehicle() throws Exception {
        TransactionTemplate inTransaction = new TransactionTemplate(transactions);
        storeVehicle(inTransaction);

        EntityManager other = factory.createEntityManager();
        CompletableFuture<TelemetryOutcome> olderReading;
        try {
            other.getTransaction().begin();
            Vehicle held = other.find(Vehicle.class, vehicleId, LockModeType.PESSIMISTIC_WRITE);

            olderReading = CompletableFuture.supplyAsync(() -> inTransaction.execute(status -> telemetry.record(
                    new VehicleReading("RT-TUK-01", READ_AT, new BigDecimal("42"), true, null, null, null, true))));
            assertThat(olderReading).as("the vehicle is locked").failsWithin(500, TimeUnit.MILLISECONDS);

            held.setLastTelemetryAt(READ_AT.plusSeconds(10));
            held.setEnergyLevel(new BigDecimal("40.00"));
            other.getTransaction().commit();
        } finally {
            other.close();
        }

        assertThat(olderReading.get(10, TimeUnit.SECONDS)).as("it is older than the one committed meanwhile")
                .isEqualTo(TelemetryOutcome.STALE);
        Vehicle stored = inTransaction.execute(status -> sharedEm.find(Vehicle.class, vehicleId));
        assertThat(stored.getEnergyLevel()).isEqualByComparingTo("40");
    }

    private void storeVehicle(TransactionTemplate inTransaction) {
        inTransaction.executeWithoutResult(status -> {
            Company company = TestData.company();
            sharedEm.persist(company);
            Vehicle vehicle = TestData.vehicle(company, null);
            vehicle.setCode("RT-TUK-01");
            vehicle.setLastTelemetryAt(null);
            vehicle.setEnergyLevel(new BigDecimal("90.00"));
            sharedEm.persist(vehicle);
            companyId = company.getId();
            vehicleId = vehicle.getId();
        });
    }
}
