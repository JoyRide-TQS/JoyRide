package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalTime;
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

import ua.tqs.joyride.dto.operator.HubRequest;
import ua.tqs.joyride.dto.operator.HubResponse;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.DuplicateResourceException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.operator.HubService;
import ua.tqs.joyride.repository.TripRepository;

/**
 * Business rules of hub management (SCRUM-50): BR3 (own company only), BR4 (vehicle limit) and
 * BR31 (valid opening hours).
 */
@ExtendWith(MockitoExtension.class)
class HubServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final LocalTime NINE = LocalTime.of(9, 0);
    private static final LocalTime SEVEN_PM = LocalTime.of(19, 0);

    @Mock
    private HubRepository hubs;

    @Mock
    private VehicleRepository vehicles;

    @Mock
    private CompanyRepository companies;

    @Mock
    private TripRepository trips;

    @Mock
    private CurrentUserProvider currentUser;

    private HubService service;

    private Company myCompany;
    private Company otherCompany;

    @BeforeEach
    void setUp() {
        service = new HubService(hubs, vehicles, companies, trips, currentUser);
        myCompany = company();
        otherCompany = company();
    }

    @Nested
    class RegisterAHub {

        @Test
        void createsTheHubInTheOperatorsCompany() {
            loggedInAsOperatorOf(myCompany);
            when(companies.getReferenceById(myCompany.getId())).thenReturn(myCompany);
            when(hubs.save(any(Hub.class))).thenAnswer(call -> call.getArgument(0));

            HubResponse created = service.createHub(request("Aveiro Hub", 10, NINE, SEVEN_PM));

            assertThat(created.name()).isEqualTo("Aveiro Hub");
            assertThat(created.address()).isEqualTo("1 Synthetic Street");
            assertThat(created.latitude()).isEqualByComparingTo("40.640600");
            assertThat(created.longitude()).isEqualByComparingTo("-8.653800");
            assertThat(created.maxVehicles()).isEqualTo(10);
            assertThat(created.openingHours()).isEqualTo(NINE);
            assertThat(created.closingHours()).isEqualTo(SEVEN_PM);
            verify(hubs).save(any(Hub.class));
        }

        @Test
        void linksTheHubToTheOperatorsCompany() {
            loggedInAsOperatorOf(myCompany);
            when(companies.getReferenceById(myCompany.getId())).thenReturn(myCompany);
            when(hubs.save(any(Hub.class))).thenAnswer(call -> {
                Hub saved = call.getArgument(0);
                assertThat(saved.getCompany()).isSameAs(myCompany);
                return saved;
            });

            service.createHub(request("Aveiro Hub", 10, NINE, SEVEN_PM));

            verify(hubs).save(any(Hub.class));
        }

        @Test
        void trimsTheNameAndAddress() {
            loggedInAsOperatorOf(myCompany);
            when(companies.getReferenceById(myCompany.getId())).thenReturn(myCompany);
            when(hubs.save(any(Hub.class))).thenAnswer(call -> call.getArgument(0));
            HubRequest request = new HubRequest("  Aveiro Hub  ", "  1 Synthetic Street ",
                    new BigDecimal("40.640600"), new BigDecimal("-8.653800"), 10, NINE, SEVEN_PM);

            HubResponse created = service.createHub(request);

            assertThat(created.name()).isEqualTo("Aveiro Hub");
            assertThat(created.address()).isEqualTo("1 Synthetic Street");
        }

        @Test
        void refusesANameAlreadyUsedInTheCompanyIgnoringCase() {
            loggedInAsOperatorOf(myCompany);
            when(hubs.existsByCompanyIdAndNameIgnoreCase(myCompany.getId(), "aveiro hub")).thenReturn(true);

            assertThatThrownBy(() -> service.createHub(request("aveiro hub", 10, NINE, SEVEN_PM)))
                    .isInstanceOf(DuplicateResourceException.class)
                    .hasMessageContaining("aveiro hub");
            verify(hubs, never()).save(any());
        }

        @Test
        void refusesAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.createHub(request("Aveiro Hub", 10, NINE, SEVEN_PM)))
                    .isInstanceOf(ForbiddenException.class);
            verify(hubs, never()).save(any());
        }
    }

    /** BR31: opening hours must be valid. */
    @Nested
    class OpeningHours {

        @Test
        void refusesOpeningTimeEqualToClosingTime() {
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.createHub(request("Aveiro Hub", 10, NINE, NINE)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The opening time must be different from the closing time.");
            verify(hubs, never()).save(any());
        }

        @Test
        void acceptsHoursThatCrossMidnight() {
            loggedInAsOperatorOf(myCompany);
            when(companies.getReferenceById(myCompany.getId())).thenReturn(myCompany);
            when(hubs.save(any(Hub.class))).thenAnswer(call -> call.getArgument(0));

            HubResponse created = service.createHub(request("Night Hub", 10, SEVEN_PM, LocalTime.of(2, 0)));

            assertThat(created.openingHours()).isEqualTo(SEVEN_PM);
            assertThat(created.closingHours()).isEqualTo(LocalTime.of(2, 0));
        }

        @Test
        void keepsThePreviousHoursWhenTheNewOnesAreRefused() {
            loggedInAsOperatorOf(myCompany);
            Hub hub = hub(myCompany, "Aveiro Hub", 10);
            when(hubs.findById(hub.getId())).thenReturn(Optional.of(hub));

            assertThatThrownBy(() -> service.updateHub(hub.getId(), request("Aveiro Hub", 10, NINE, NINE)))
                    .isInstanceOf(BusinessRuleException.class);

            assertThat(hub.getOpeningHours()).isEqualTo(NINE);
            assertThat(hub.getClosingHours()).isEqualTo(SEVEN_PM);
        }
    }

    @Nested
    class EditAHub {

        @Test
        void updatesEveryField() {
            loggedInAsOperatorOf(myCompany);
            Hub hub = hub(myCompany, "Aveiro Hub", 10);
            when(hubs.findById(hub.getId())).thenReturn(Optional.of(hub));
            HubRequest changes = new HubRequest("Ilhavo Hub", "2 Synthetic Avenue",
                    new BigDecimal("40.600000"), new BigDecimal("-8.660000"), 12, LocalTime.of(8, 30),
                    LocalTime.of(20, 0));

            HubResponse updated = service.updateHub(hub.getId(), changes);

            assertThat(updated.id()).isEqualTo(hub.getId());
            assertThat(updated.name()).isEqualTo("Ilhavo Hub");
            assertThat(updated.address()).isEqualTo("2 Synthetic Avenue");
            assertThat(updated.latitude()).isEqualByComparingTo("40.600000");
            assertThat(updated.longitude()).isEqualByComparingTo("-8.660000");
            assertThat(updated.maxVehicles()).isEqualTo(12);
            assertThat(updated.openingHours()).isEqualTo(LocalTime.of(8, 30));
            assertThat(updated.closingHours()).isEqualTo(LocalTime.of(20, 0));
            assertThat(hub.getName()).isEqualTo("Ilhavo Hub");
            assertThat(hub.getCompany()).isSameAs(myCompany);
        }

        @Test
        void refusesAHubThatDoesNotExist() {
            loggedInAsOperatorOf(myCompany);
            UUID missing = UUID.randomUUID();
            when(hubs.findById(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.updateHub(missing, request("Aveiro Hub", 10, NINE, SEVEN_PM)))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void refusesANameUsedByAnotherHubOfTheCompany() {
            loggedInAsOperatorOf(myCompany);
            Hub hub = hub(myCompany, "Aveiro Hub", 10);
            when(hubs.findById(hub.getId())).thenReturn(Optional.of(hub));
            when(hubs.existsByCompanyIdAndNameIgnoreCaseAndIdNot(myCompany.getId(), "Ilhavo Hub", hub.getId()))
                    .thenReturn(true);

            assertThatThrownBy(() -> service.updateHub(hub.getId(), request("Ilhavo Hub", 10, NINE, SEVEN_PM)))
                    .isInstanceOf(DuplicateResourceException.class);
            assertThat(hub.getName()).isEqualTo("Aveiro Hub");
        }

        @Test
        void keepingTheSameNameIsAllowed() {
            loggedInAsOperatorOf(myCompany);
            Hub hub = hub(myCompany, "Aveiro Hub", 10);
            when(hubs.findById(hub.getId())).thenReturn(Optional.of(hub));

            HubResponse updated = service.updateHub(hub.getId(), request("Aveiro Hub", 11, NINE, SEVEN_PM));

            assertThat(updated.maxVehicles()).isEqualTo(11);
        }
    }

    /** BR3: an operator can only access data from their own company. */
    @Nested
    class OwnCompanyOnly {

        @Test
        void listsOnlyTheHubsOfTheOperatorsCompany() {
            loggedInAsOperatorOf(myCompany);
            Hub mine = hub(myCompany, "Aveiro Hub", 10);
            when(hubs.findByCompanyIdOrderByNameAsc(myCompany.getId())).thenReturn(List.of(mine));

            List<HubResponse> listed = service.listHubs();

            assertThat(listed).extracting(HubResponse::id).containsExactly(mine.getId());
        }

        @Test
        void showsAHubOfTheOperatorsCompany() {
            loggedInAsOperatorOf(myCompany);
            Hub mine = hub(myCompany, "Aveiro Hub", 10);
            when(hubs.findById(mine.getId())).thenReturn(Optional.of(mine));

            assertThat(service.getHub(mine.getId()).name()).isEqualTo("Aveiro Hub");
        }

        @Test
        void refusesToShowAHubOfAnotherCompany() {
            loggedInAsOperatorOf(myCompany);
            Hub theirs = hub(otherCompany, "Porto Hub", 10);
            when(hubs.findById(theirs.getId())).thenReturn(Optional.of(theirs));

            assertThatThrownBy(() -> service.getHub(theirs.getId()))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void refusesToEditAHubOfAnotherCompanyAndLeavesItUnchanged() {
            loggedInAsOperatorOf(myCompany);
            Hub theirs = hub(otherCompany, "Porto Hub", 10);
            when(hubs.findById(theirs.getId())).thenReturn(Optional.of(theirs));

            assertThatThrownBy(() -> service.updateHub(theirs.getId(), request("Mine Now", 5, NINE, SEVEN_PM)))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(theirs.getName()).isEqualTo("Porto Hub");
            assertThat(theirs.getMaxVehicles()).isEqualTo(10);
        }

        @Test
        void refusesToListHubsForAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.listHubs()).isInstanceOf(ForbiddenException.class);
        }
    }

    /** BR4: a hub cannot store more vehicles than its maximum (max_vehicles = 10). */
    @Nested
    class VehicleLimit {

        @Test
        void acceptsThe10thVehicle() {
            Hub hub = hub(myCompany, "Aveiro Hub", 10);
            when(vehicles.countByHubId(hub.getId())).thenReturn(9L);

            service.ensureRoomForAnotherVehicle(hub);

            verify(vehicles).countByHubId(hub.getId());
        }

        @Test
        void refusesThe11thVehicle() {
            Hub hub = hub(myCompany, "Aveiro Hub", 10);
            when(vehicles.countByHubId(hub.getId())).thenReturn(10L);

            assertThatThrownBy(() -> service.ensureRoomForAnotherVehicle(hub))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The hub Aveiro Hub is full: it already stores its maximum of 10 vehicles.");
        }

        @Test
        void refusesLoweringTheMaximumBelowTheVehiclesInTheHub() {
            loggedInAsOperatorOf(myCompany);
            Hub hub = hub(myCompany, "Aveiro Hub", 10);
            when(hubs.findById(hub.getId())).thenReturn(Optional.of(hub));
            when(vehicles.countByHubId(hub.getId())).thenReturn(8L);

            assertThatThrownBy(() -> service.updateHub(hub.getId(), request("Aveiro Hub", 7, NINE, SEVEN_PM)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The hub already stores 8 vehicles, so its maximum cannot be lower than 8.");
            assertThat(hub.getMaxVehicles()).isEqualTo(10);
        }

        @Test
        void acceptsLoweringTheMaximumToTheVehiclesInTheHub() {
            loggedInAsOperatorOf(myCompany);
            Hub hub = hub(myCompany, "Aveiro Hub", 10);
            when(hubs.findById(hub.getId())).thenReturn(Optional.of(hub));
            when(vehicles.countByHubId(hub.getId())).thenReturn(8L);

            HubResponse updated = service.updateHub(hub.getId(), request("Aveiro Hub", 8, NINE, SEVEN_PM));

            assertThat(updated.maxVehicles()).isEqualTo(8);
        }
    }

    private void loggedInAsOperatorOf(Company company) {
        when(currentUser.currentUser())
                .thenReturn(new CurrentUser(USER_ID, company.getId(), Set.of(Role.OPERATOR)));
    }

    private static HubRequest request(String name, int maxVehicles, LocalTime opening, LocalTime closing) {
        return new HubRequest(name, "1 Synthetic Street", new BigDecimal("40.640600"),
                new BigDecimal("-8.653800"), maxVehicles, opening, closing);
    }

    private static Company company() {
        Company company = new Company();
        ReflectionTestUtils.setField(company, "id", UUID.randomUUID());
        company.setName("Synthetic Company");
        return company;
    }

    private static Hub hub(Company company, String name, int maxVehicles) {
        Hub hub = new Hub();
        ReflectionTestUtils.setField(hub, "id", UUID.randomUUID());
        hub.setName(name);
        hub.setAddress("1 Synthetic Street");
        hub.setLatitude(new BigDecimal("40.640600"));
        hub.setLongitude(new BigDecimal("-8.653800"));
        hub.setMaxVehicles(maxVehicles);
        hub.setOpeningHours(NINE);
        hub.setClosingHours(SEVEN_PM);
        hub.setCompany(company);
        return hub;
    }
}
