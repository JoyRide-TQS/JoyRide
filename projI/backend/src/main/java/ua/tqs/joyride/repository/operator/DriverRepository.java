package ua.tqs.joyride.repository.operator;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.operator.Driver;

@Repository
public interface DriverRepository extends JpaRepository<Driver, UUID> {

    /** The drivers of a company (BR3), sorted by last name, then first name. */
    List<Driver> findByCompanyIdOrderByLnameAscFnameAsc(UUID companyId);

    /** Whether the company already registered this licence number (BR34); numbers are stored in upper case. */
    boolean existsByCompanyIdAndLicenceNumber(UUID companyId, String licenceNumber);

    /**
     * The driver, locked until the end of the transaction ({@code SELECT ... FOR UPDATE}): two assignments of the same
     * driver then check their other trips one after the other, so they never end up on two overlapping trips (AC8).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Driver d where d.id = :id")
    Optional<Driver> findByIdForUpdate(@Param("id") UUID id);
}
