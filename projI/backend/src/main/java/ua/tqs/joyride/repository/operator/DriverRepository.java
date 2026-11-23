package ua.tqs.joyride.repository.operator;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.operator.Driver;

@Repository
public interface DriverRepository extends JpaRepository<Driver, UUID> {

    /** The drivers of a company (BR3), sorted by last name, then first name. */
    List<Driver> findByCompanyIdOrderByLnameAscFnameAsc(UUID companyId);

    /** Whether the company already registered this licence number (BR34); numbers are stored in upper case. */
    boolean existsByCompanyIdAndLicenceNumber(UUID companyId, String licenceNumber);
}
