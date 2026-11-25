package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.dto.operator.RouteStopDto;
import ua.tqs.joyride.dto.operator.TripRequest;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.operator.CompanyTripService;
import ua.tqs.joyride.service.operator.RulesOfUse;

/**
 * Business rules of creating a pre-planned trip (SCRUM-54): the trip belongs to the operator's company and leaves from
 * one of its hubs (AC4, BR3), its duration comes from its schedule (AC2), the schedule is valid (AC5) and a new trip
 * is SCHEDULED, without vehicle or driver, so tourists don't see it yet (AC1, AC9). "Now" is 2026-12-01 09:00 UTC.
 */
@ExtendWith(MockitoExtension.class)
class CompanyTripServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final Instant START = Instant.parse("2026-12-02T16:00:00Z");
    private static final Instant END = Instant.parse("2026-12-02T17:30:00Z");
    private static final RouteStopDto CANAL = new RouteStopDto("Canal Central", new BigDecimal("40.641100"),
            new BigDecimal("-8.653600"));
    private static final RouteStopDto COSTA_NOVA = new RouteStopDto("Costa Nova", new BigDecimal("40.611900"),
            new BigDecimal("-8.751700"));

    /** The same stop: same name and coordinates, whatever their scale (40.6411 is 40.641100). */
    private static final Comparator<RouteStopDto> SAME_STOP = Comparator.comparing(RouteStopDto::name)
            .thenComparing(RouteStopDto::latitude, BigDecimal::compareTo)
            .thenComparing(RouteStopDto::longitude, BigDecimal::compareTo);

    @Mock
    private TripRepository trips;

    @Mock
    private TripStatusRepository statuses;

    @Mock
    private HubRepository hubs;

    @Mock
    private CompanyRepository companies;

    @Mock
    private CurrentUserProvider currentUser;

    private CompanyTripService service;

    private Company myCompany;
    private Company otherCompany;
    private Hub myHub;
    private TripStatus scheduled;

    @BeforeEach
    void setUp() {
        service = new CompanyTripService(trips, statuses, hubs, companies, currentUser,
                companyId -> RulesOfUse.defaults(), Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE));
        myCompany = company();
        otherCompany = company();
        myHub = hub(myCompany, "Aveiro Hub");
        scheduled = new TripStatus();
        scheduled.setStatus(TripState.SCHEDULED);
    }

    /** AC1: the trip is created in the operator's company, SCHEDULED, without a vehicle or a driver yet. */
    /** SCRUM-70: a new trip meets the company's rules of use (AC8, AC9). */
    @Nested
    class RulesOfUseOfTheCompany {

        @ParameterizedTest(name = "{0} long: refused {1}")
        @CsvSource({"PT29M, true", "PT30M, false", "PT8H, false", "PT8H1M, true"})
        void aNewTripLastsWithinTheCompanysRange(Duration length, boolean refused) { // AC8
            loggedInAsOperatorOf(myCompany);
            hubExists();
            Instant start = Instant.parse("2026-12-02T09:00:00Z");
            if (!refused) {
                savesWhatItIsGiven();
            }

            if (refused) {
                assertThatThrownBy(() -> service.createTrip(request(start, start.plus(length))))
                        .isInstanceOf(BusinessRuleException.class)
                        .hasMessageContaining("duration");
                verify(trips, never()).save(any());
            } else {
                assertThat(service.createTrip(request(start, start.plus(length))).state())
                        .isEqualTo(TripState.SCHEDULED);
            }
        }

        @Test
        void aNewTripFitsItsHubsOpeningHours() { // AC9: the hub opens at 08:00
            loggedInAsOperatorOf(myCompany);
            hubExists();

            assertThatThrownBy(() -> service.createTrip(request(Instant.parse("2026-12-02T07:30:00Z"),
                    Instant.parse("2026-12-02T09:00:00Z"))))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("opening hours");
            verify(trips, never()).save(any());
        }
    }

    @Nested
    class CreateATrip {

        @Test
        void createsAScheduledTripWithEveryField() {
            loggedInAsOperatorOf(myCompany);
            savesWhatItIsGiven();

            CompanyTripResponse created = service.createTrip(request(START, END));

            assertThat(created.title()).isEqualTo("Ria at sunset");
            assertThat(created.hubId()).isEqualTo(myHub.getId());
            assertThat(created.hubName()).isEqualTo("Aveiro Hub");
            assertThat(created.route()).usingElementComparator(SAME_STOP).containsExactly(CANAL, COSTA_NOVA);
            assertThat(created.scheduledStart()).isEqualTo(START);
            assertThat(created.scheduledEnd()).isEqualTo(END);
            assertThat(created.capacity()).isEqualTo(20);
            assertThat(created.pricePerSeat()).isEqualByComparingTo("15.00");
            assertThat(created.state()).isEqualTo(TripState.SCHEDULED);
            assertThat(created.vehicleId()).isNull();
            assertThat(created.driverId()).isNull();
            assertThat(created.visibleToTourists()).isFalse();
        }

        @Test
        void linksTheTripToTheOperatorsCompanyAndHub() {
            loggedInAsOperatorOf(myCompany);
            savesWhatItIsGiven();

            service.createTrip(request(START, END));

            verify(trips).save(argThat(saved ->
                    saved.getCompany() == myCompany && saved.getHub() == myHub && saved.getStatus() == scheduled
                            && saved.getVehicle() == null && saved.getDriver() == null
                            && saved.getActualStart() == null && saved.getItinerary() == null));
        }

        @Test
        void trimsTheTitleAndTheStopNames() {
            loggedInAsOperatorOf(myCompany);
            savesWhatItIsGiven();
            TripRequest request = new TripRequest("  Ria at sunset ", myHub.getId(),
                    List.of(new RouteStopDto(" Canal Central  ", CANAL.latitude(), CANAL.longitude()),
                            new RouteStopDto("Costa Nova ", COSTA_NOVA.latitude(), COSTA_NOVA.longitude())),
                    START, END, 20, new BigDecimal("15.00"));

            CompanyTripResponse created = service.createTrip(request);

            assertThat(created.title()).isEqualTo("Ria at sunset");
            assertThat(created.route()).extracting(RouteStopDto::name).containsExactly("Canal Central", "Costa Nova");
        }

        @Test
        void keepsTheStopsOfTheRouteInOrder() {
            loggedInAsOperatorOf(myCompany);
            savesWhatItIsGiven();
            RouteStopDto lighthouse = new RouteStopDto("Barra lighthouse", new BigDecimal("40.642900"),
                    new BigDecimal("-8.747700"));
            TripRequest request = new TripRequest("Ria at sunset", myHub.getId(),
                    List.of(CANAL, lighthouse, COSTA_NOVA), START, END, 20, new BigDecimal("15.00"));

            CompanyTripResponse created = service.createTrip(request);

            assertThat(created.route()).usingElementComparator(SAME_STOP)
                    .containsExactly(CANAL, lighthouse, COSTA_NOVA);
        }

        @Test
        void refusesAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.createTrip(request(START, END)))
                    .isInstanceOf(ForbiddenException.class);
            verify(trips, never()).save(any());
        }
    }

    /** AC2: the duration is the time between the scheduled start and end. */
    @Nested
    class DurationFromTheSchedule {

        @ParameterizedTest
        @CsvSource({"PT90M, 90", "PT45M, 45", "PT3H, 180", "PT30M, 30"}) // 30 min: the shortest allowed (SCRUM-70)
        void isTheTimeBetweenStartAndEnd(Duration length, long minutes) {
            loggedInAsOperatorOf(myCompany);
            savesWhatItIsGiven();

            CompanyTripResponse created = service.createTrip(request(START, START.plus(length)));

            assertThat(created.durationMinutes()).isEqualTo(minutes);
        }

        @Test
        void isShownWithTheTripDetails() {
            loggedInAsOperatorOf(myCompany);
            Trip trip = trip(myCompany, START, END);
            when(trips.findById(trip.getId())).thenReturn(Optional.of(trip));

            assertThat(service.getTrip(trip.getId()).durationMinutes()).isEqualTo(90);
        }
    }

    /** AC5: the end must be after the start, and the start must not be in the past. */
    @Nested
    class Schedule {

        @Test
        void refusesAnEndBeforeTheStart() {
            loggedInAsOperatorOf(myCompany);
            hubExists();

            assertThatThrownBy(() -> service.createTrip(request(START, START.minus(Duration.ofMinutes(30)))))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("scheduled end");
            verify(trips, never()).save(any());
        }

        @Test
        void refusesAnEndEqualToTheStart() {
            loggedInAsOperatorOf(myCompany);
            hubExists();

            assertThatThrownBy(() -> service.createTrip(request(START, START)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("scheduled end");
            verify(trips, never()).save(any());
        }

        @Test
        void refusesAStartInThePast() {
            loggedInAsOperatorOf(myCompany);
            hubExists();
            Instant aMinuteAgo = NOW.minus(Duration.ofMinutes(1));

            assertThatThrownBy(() -> service.createTrip(request(aMinuteAgo, aMinuteAgo.plus(Duration.ofHours(1)))))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("scheduled start");
            verify(trips, never()).save(any());
        }

        @Test
        void acceptsAStartThatIsNotInThePast() {
            loggedInAsOperatorOf(myCompany);
            savesWhatItIsGiven();

            CompanyTripResponse created = service.createTrip(request(NOW, NOW.plus(Duration.ofHours(1))));

            assertThat(created.scheduledStart()).isEqualTo(NOW);
        }
    }

    /** AC4, BR3: only the operator's own hubs can be chosen. */
    @Nested
    class OwnHubsOnly {

        @Test
        void refusesAHubOfAnotherCompany() {
            loggedInAsOperatorOf(myCompany);
            Hub theirs = hub(otherCompany, "Porto Hub");
            when(hubs.findById(theirs.getId())).thenReturn(Optional.of(theirs));
            TripRequest request = new TripRequest("Ria at sunset", theirs.getId(), List.of(CANAL, COSTA_NOVA), START,
                    END, 20, new BigDecimal("15.00"));

            assertThatThrownBy(() -> service.createTrip(request)).isInstanceOf(ForbiddenException.class);
            verify(trips, never()).save(any());
        }

        @Test
        void refusesAHubThatDoesNotExist() {
            loggedInAsOperatorOf(myCompany);
            UUID missing = UUID.randomUUID();
            when(hubs.findById(missing)).thenReturn(Optional.empty());
            TripRequest request = new TripRequest("Ria at sunset", missing, List.of(CANAL, COSTA_NOVA), START, END, 20,
                    new BigDecimal("15.00"));

            assertThatThrownBy(() -> service.createTrip(request)).isInstanceOf(ResourceNotFoundException.class);
            verify(trips, never()).save(any());
        }
    }

    /** AC1, BR3: the operator lists and opens only their own company's trips. */
    @Nested
    class OwnCompanyOnly {

        @Test
        void listsTheTripsOfTheOperatorsCompany() {
            loggedInAsOperatorOf(myCompany);
            Trip mine = trip(myCompany, START, END);
            when(trips.findByCompanyIdOrderByScheduledStartAsc(myCompany.getId())).thenReturn(List.of(mine));

            List<CompanyTripResponse> listed = service.listTrips();

            assertThat(listed).extracting(CompanyTripResponse::id).containsExactly(mine.getId());
            assertThat(listed).extracting(CompanyTripResponse::state).containsExactly(TripState.SCHEDULED);
        }

        @Test
        void saysWhetherTouristsSeeTheTrip() {
            loggedInAsOperatorOf(myCompany);
            Trip bare = trip(myCompany, START, END);
            Trip noDriver = trip(myCompany, START, END);
            noDriver.setVehicle(entityWithId(new Vehicle()));
            Trip ready = trip(myCompany, START, END);
            ready.setVehicle(entityWithId(new Vehicle()));
            ready.setDriver(entityWithId(new Driver()));
            when(trips.findByCompanyIdOrderByScheduledStartAsc(myCompany.getId()))
                    .thenReturn(List.of(bare, noDriver, ready));

            List<CompanyTripResponse> listed = service.listTrips();

            assertThat(listed).extracting(CompanyTripResponse::visibleToTourists).containsExactly(false, false, true);
            assertThat(listed.get(2).vehicleId()).isEqualTo(ready.getVehicle().getId());
            assertThat(listed.get(2).driverId()).isEqualTo(ready.getDriver().getId());
        }

        @Test
        void refusesToShowATripOfAnotherCompany() {
            loggedInAsOperatorOf(myCompany);
            Trip theirs = trip(otherCompany, START, END);
            when(trips.findById(theirs.getId())).thenReturn(Optional.of(theirs));

            assertThatThrownBy(() -> service.getTrip(theirs.getId())).isInstanceOf(ForbiddenException.class);
        }

        @Test
        void refusesATripThatDoesNotExist() {
            loggedInAsOperatorOf(myCompany);
            UUID missing = UUID.randomUUID();
            when(trips.findById(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getTrip(missing)).isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void refusesToListTripsForAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.listTrips()).isInstanceOf(ForbiddenException.class);
        }
    }

    private void loggedInAsOperatorOf(Company company) {
        when(currentUser.currentUser())
                .thenReturn(new CurrentUser(USER_ID, company.getId(), Set.of(Role.OPERATOR)));
    }

    /** The hub of the request exists; lenient, as a refused schedule may be checked before the hub. */
    private void hubExists() {
        lenient().when(hubs.findById(myHub.getId())).thenReturn(Optional.of(myHub));
    }

    private void savesWhatItIsGiven() {
        hubExists();
        lenient().when(companies.getReferenceById(myCompany.getId())).thenReturn(myCompany);
        when(statuses.findByStatus(TripState.SCHEDULED)).thenReturn(Optional.of(scheduled));
        when(trips.save(any(Trip.class))).thenAnswer(call -> entityWithId(call.<Trip>getArgument(0)));
    }

    private TripRequest request(Instant start, Instant end) {
        return new TripRequest("Ria at sunset", myHub.getId(), List.of(CANAL, COSTA_NOVA), start, end, 20,
                new BigDecimal("15.00"));
    }

    /** A saved trip, as the repository would return it; the route uses the column's JSON format. */
    private Trip trip(Company company, Instant start, Instant end) {
        Trip trip = entityWithId(new Trip());
        trip.setTitle("Ria at sunset");
        trip.setCompany(company);
        trip.setHub(company == myCompany ? myHub : hub(company, "Porto Hub"));
        trip.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
                + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        trip.setScheduledStart(start);
        trip.setScheduledEnd(end);
        trip.setCapacity(20);
        trip.setPrice(new BigDecimal("15.00"));
        trip.setStatus(scheduled);
        return trip;
    }

    private static Company company() {
        Company company = entityWithId(new Company());
        company.setName("Synthetic Company");
        return company;
    }

    private static Hub hub(Company company, String name) {
        Hub hub = entityWithId(new Hub());
        hub.setName(name);
        hub.setCompany(company);
        // Open from 08:00 to 22:00: every trip of these tests fits (SCRUM-70 AC9)
        hub.setOpeningHours(LocalTime.of(8, 0));
        hub.setClosingHours(LocalTime.of(22, 0));
        return hub;
    }

    private static <T> T entityWithId(T entity) {
        if (ReflectionTestUtils.getField(entity, "id") == null) {
            ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        }
        return entity;
    }
}
