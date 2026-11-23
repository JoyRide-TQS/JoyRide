package ua.tqs.joyride.service.operator;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.DriverRequest;
import ua.tqs.joyride.dto.operator.DriverResponse;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.DuplicateResourceException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * Drivers of the operator's company (SCRUM-53). Rules: BR3 (an operator only accesses their own company's drivers)
 * and BR34 (a company registers a licence number only once, and never an expired licence). "Today" is the date in
 * Lisbon, from the platform clock. Drivers get no account and no credentials (AC10).
 */
@Service
@Transactional
public class DriverService {

    private final DriverRepository drivers;
    private final CompanyRepository companies;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    public DriverService(DriverRepository drivers, CompanyRepository companies, CurrentUserProvider currentUser,
            Clock clock) {
        this.drivers = drivers;
        this.companies = companies;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<DriverResponse> listDrivers() {
        UUID companyId = operatorCompanyId();
        LocalDate today = today();
        return drivers.findByCompanyIdOrderByLnameAscFnameAsc(companyId).stream()
                .map(driver -> DriverResponse.from(driver, today))
                .toList();
    }

    @Transactional(readOnly = true)
    public DriverResponse getDriver(UUID id) {
        return DriverResponse.from(findOwnDriver(id, operatorCompanyId()), today());
    }

    public DriverResponse registerDriver(DriverRequest request) {
        UUID companyId = operatorCompanyId();
        LocalDate today = today();
        ensureLicenceNotExpired(request.licenceExpiry(), today);
        String licenceNumber = normalisedLicenceNumber(request.licenceNumber());
        if (drivers.existsByCompanyIdAndLicenceNumber(companyId, licenceNumber)) {
            throw new DuplicateResourceException(
                    "The licence number " + licenceNumber + " is already registered in your company.");
        }
        Driver driver = new Driver();
        driver.setCompany(companies.getReferenceById(companyId));
        driver.setFname(request.firstName().strip());
        driver.setLname(request.lastName().strip());
        driver.setLicenceNumber(licenceNumber);
        driver.setLicenceCategory(request.licenceCategory().name());
        driver.setLicenceExpiry(request.licenceExpiry());
        return DriverResponse.from(drivers.save(driver), today);
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private UUID operatorCompanyId() {
        CurrentUser user = currentUser.currentUser();
        if (user.companyId() == null) {
            throw new ForbiddenException("Only operators can manage drivers.");
        }
        return user.companyId();
    }

    /** BR3: the driver must exist and belong to the operator's company. */
    private Driver findOwnDriver(UUID id, UUID companyId) {
        Driver driver = drivers.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Driver " + id + " not found."));
        if (!driver.getCompany().getId().equals(companyId)) {
            throw new ForbiddenException("The driver belongs to another company.");
        }
        return driver;
    }

    /** BR34: a licence that expires today is still valid; one that expired before is refused. */
    private static void ensureLicenceNotExpired(LocalDate expiry, LocalDate today) {
        if (expiry.isBefore(today)) {
            throw new BusinessRuleException("The driving licence expired on " + expiry + ".");
        }
    }

    /** BR34: "av-123456" and " AV-123456 " are the same licence number. */
    private static String normalisedLicenceNumber(String licenceNumber) {
        return licenceNumber.strip().toUpperCase(Locale.ROOT);
    }
}
