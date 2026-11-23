package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.operator.DriverRequest;
import ua.tqs.joyride.dto.operator.DriverResponse;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.DuplicateResourceException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.operator.DriverService;

/**
 * Business rules of driver registration (SCRUM-53): BR3 (own company only) and BR34 (a licence number is registered
 * once per company, and an expired licence is refused). "Today" is 2026-11-22 in Lisbon.
 */
@ExtendWith(MockitoExtension.class)
class DriverServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 22);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-22T12:00:00Z"), ClockConfig.PLATFORM_ZONE);

    @Mock
    private DriverRepository drivers;

    @Mock
    private CompanyRepository companies;

    @Mock
    private CurrentUserProvider currentUser;

    private DriverService service;

    private Company myCompany;
    private Company otherCompany;

    @BeforeEach
    void setUp() {
        service = new DriverService(drivers, companies, currentUser, CLOCK);
        myCompany = company();
        otherCompany = company();
    }

    /** AC1: a driver is created and linked to the operator's company. */
    @Nested
    class RegisterADriver {

        @Test
        void createsTheDriverWithEveryField() {
            loggedInAsOperatorOf(myCompany);
            savesWhatItIsGiven();

            DriverResponse created = service.registerDriver(request("AV-123456", TODAY.plusYears(3)));

            assertThat(created.firstName()).isEqualTo("Ana");
            assertThat(created.lastName()).isEqualTo("Sample");
            assertThat(created.licenceNumber()).isEqualTo("AV-123456");
            assertThat(created.licenceCategories()).containsExactly(LicenceCategory.B, LicenceCategory.D);
            assertThat(created.licenceExpiry()).isEqualTo(TODAY.plusYears(3));
            assertThat(created.licenceExpired()).isFalse();
        }

        @Test
        void linksTheDriverToTheOperatorsCompany() {
            loggedInAsOperatorOf(myCompany);
            when(companies.getReferenceById(myCompany.getId())).thenReturn(myCompany);
            when(drivers.save(any(Driver.class))).thenAnswer(call -> {
                Driver saved = call.getArgument(0);
                assertThat(saved.getCompany()).isSameAs(myCompany);
                assertThat(saved.getLicenceCategories())
                        .containsExactlyInAnyOrder(LicenceCategory.B, LicenceCategory.D);
                return saved;
            });

            service.registerDriver(request("AV-123456", TODAY.plusYears(3)));

            verify(drivers).save(any(Driver.class));
        }

        @Test
        void trimsTheNamesAndStoresTheLicenceNumberTrimmedInUpperCase() {
            loggedInAsOperatorOf(myCompany);
            savesWhatItIsGiven();
            DriverRequest request = new DriverRequest("  Ana ", " Sample  ", "  av-123456 ",
                    EnumSet.of(LicenceCategory.D), TODAY.plusYears(3));

            DriverResponse created = service.registerDriver(request);

            assertThat(created.firstName()).isEqualTo("Ana");
            assertThat(created.lastName()).isEqualTo("Sample");
            assertThat(created.licenceNumber()).isEqualTo("AV-123456");
        }

        @Test
        void refusesAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.registerDriver(request("AV-123456", TODAY.plusYears(3))))
                    .isInstanceOf(ForbiddenException.class);
            verify(drivers, never()).save(any());
        }
    }

    /** BR34 (AC4, AC5): a licence number is registered only once in a company, but other companies may reuse it. */
    @Nested
    class LicenceNumberOncePerCompany {

        @Test
        void refusesALicenceNumberAlreadyRegisteredInTheCompany() {
            loggedInAsOperatorOf(myCompany);
            when(drivers.existsByCompanyIdAndLicenceNumber(myCompany.getId(), "AV-123456")).thenReturn(true);

            assertThatThrownBy(() -> service.registerDriver(request("AV-123456", TODAY.plusYears(3))))
                    .isInstanceOf(DuplicateResourceException.class)
                    .hasMessageContaining("AV-123456")
                    .hasMessageContaining("already registered");
            verify(drivers, never()).save(any());
        }

        @Test
        void comparesTheLicenceNumberIgnoringCaseAndSpaces() {
            loggedInAsOperatorOf(myCompany);
            when(drivers.existsByCompanyIdAndLicenceNumber(myCompany.getId(), "AV-123456")).thenReturn(true);

            assertThatThrownBy(() -> service.registerDriver(request(" av-123456  ", TODAY.plusYears(3))))
                    .isInstanceOf(DuplicateResourceException.class);
            verify(drivers, never()).save(any());
        }

        @Test
        void onlyLooksForTheLicenceNumberInTheOperatorsCompany() {
            loggedInAsOperatorOf(myCompany);
            savesWhatItIsGiven();

            DriverResponse created = service.registerDriver(request("AV-123456", TODAY.plusYears(3)));

            assertThat(created.licenceNumber()).isEqualTo("AV-123456");
            verify(drivers).existsByCompanyIdAndLicenceNumber(myCompany.getId(), "AV-123456");
            verify(drivers, never()).existsByCompanyIdAndLicenceNumber(eq(otherCompany.getId()), anyString());
        }
    }

    /** BR34 (AC6, AC7): the licence must still be valid today; one that expires today is still valid. */
    @Nested
    class LicenceExpiry {

        @Test
        void refusesALicenceThatExpiredYesterday() {
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.registerDriver(request("AV-123456", TODAY.minusDays(1))))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("expired");
            verify(drivers, never()).save(any());
        }

        @Test
        void acceptsALicenceThatExpiresToday() {
            loggedInAsOperatorOf(myCompany);
            savesWhatItIsGiven();

            DriverResponse created = service.registerDriver(request("AV-123456", TODAY));

            assertThat(created.licenceExpiry()).isEqualTo(TODAY);
            assertThat(created.licenceExpired()).isFalse();
        }

        @Test
        void listMarksTheLicencesThatHaveExpiredSinceRegistration() {
            loggedInAsOperatorOf(myCompany);
            Driver expired = driver(myCompany, "AV-000001", TODAY.minusDays(1));
            Driver expiresToday = driver(myCompany, "AV-000002", TODAY);
            when(drivers.findByCompanyIdOrderByLnameAscFnameAsc(myCompany.getId()))
                    .thenReturn(List.of(expired, expiresToday));

            List<DriverResponse> listed = service.listDrivers();

            assertThat(listed).extracting(DriverResponse::licenceExpired).containsExactly(true, false);
        }
    }

    /** BR3 (AC8, AC9): an operator only sees their own company's drivers. */
    @Nested
    class OwnCompanyOnly {

        @Test
        void listsOnlyTheDriversOfTheOperatorsCompany() {
            loggedInAsOperatorOf(myCompany);
            Driver mine = driver(myCompany, "AV-123456", TODAY.plusYears(3));
            when(drivers.findByCompanyIdOrderByLnameAscFnameAsc(myCompany.getId())).thenReturn(List.of(mine));

            List<DriverResponse> listed = service.listDrivers();

            assertThat(listed).extracting(DriverResponse::id).containsExactly(mine.getId());
        }

        @Test
        void showsADriverOfTheOperatorsCompany() {
            loggedInAsOperatorOf(myCompany);
            Driver mine = driver(myCompany, "AV-123456", TODAY.plusYears(3));
            when(drivers.findById(mine.getId())).thenReturn(Optional.of(mine));

            DriverResponse shown = service.getDriver(mine.getId());

            assertThat(shown.id()).isEqualTo(mine.getId());
            assertThat(shown.licenceNumber()).isEqualTo("AV-123456");
            assertThat(shown.licenceCategories()).containsExactly(LicenceCategory.D);
        }

        @Test
        void refusesToShowADriverOfAnotherCompany() {
            loggedInAsOperatorOf(myCompany);
            Driver theirs = driver(otherCompany, "PT-000001", TODAY.plusYears(3));
            when(drivers.findById(theirs.getId())).thenReturn(Optional.of(theirs));

            assertThatThrownBy(() -> service.getDriver(theirs.getId()))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void refusesADriverThatDoesNotExist() {
            loggedInAsOperatorOf(myCompany);
            UUID missing = UUID.randomUUID();
            when(drivers.findById(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getDriver(missing))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void refusesToListDriversForAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.listDrivers()).isInstanceOf(ForbiddenException.class);
        }
    }

    private void loggedInAsOperatorOf(Company company) {
        when(currentUser.currentUser())
                .thenReturn(new CurrentUser(USER_ID, company.getId(), Set.of(Role.OPERATOR)));
    }

    private void savesWhatItIsGiven() {
        when(companies.getReferenceById(myCompany.getId())).thenReturn(myCompany);
        when(drivers.save(any(Driver.class))).thenAnswer(call -> call.getArgument(0));
    }

    private static DriverRequest request(String licenceNumber, LocalDate expiry) {
        return new DriverRequest("Ana", "Sample", licenceNumber, EnumSet.of(LicenceCategory.B, LicenceCategory.D),
                expiry);
    }

    private static Company company() {
        Company company = new Company();
        ReflectionTestUtils.setField(company, "id", UUID.randomUUID());
        company.setName("Synthetic Company");
        return company;
    }

    private static Driver driver(Company company, String licenceNumber, LocalDate expiry) {
        Driver driver = new Driver();
        ReflectionTestUtils.setField(driver, "id", UUID.randomUUID());
        driver.setFname("Ana");
        driver.setLname("Sample");
        driver.setLicenceNumber(licenceNumber);
        driver.setLicenceCategories(EnumSet.of(LicenceCategory.D));
        driver.setLicenceExpiry(expiry);
        driver.setCompany(company);
        return driver;
    }
}
