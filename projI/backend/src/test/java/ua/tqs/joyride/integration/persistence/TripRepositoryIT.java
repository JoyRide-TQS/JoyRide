package ua.tqs.joyride.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Itinerary;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.repository.ItineraryRepository;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;

@DataJpaTest
@Import(TestcontainersConfiguration.class)
class TripRepositoryIT {

    /** Written in PostgreSQL's canonical jsonb format, so it reads back unchanged. */
    private static final String ROUTE = "{\"stops\": [{\"lat\": 40.6406, \"lon\": -8.6538}, {\"lat\": 40.6443, \"lon\": -8.6455}]}";

    @Autowired
    private TripRepository trips;

    @Autowired
    private TripStatusRepository tripStatuses;

    @Autowired
    private ItineraryRepository itineraries;

    @Autowired
    private TestEntityManager em;

    @Test
    void savesAndLoadsATripWithAllItsLinks() {
        Company company = em.persist(TestData.company());
        Hub hub = em.persist(TestData.hub(company, em.persist(TestData.service(company))));
        Vehicle vehicle = em.persist(TestData.vehicle(company, hub));
        Driver driver = em.persist(TestData.driver(company));
        Itinerary itinerary = em.persist(TestData.itinerary(em.persist(TestData.user()), company));

        Trip trip = TestData.trip(company, hub, vehicle);
        trip.setRoute(ROUTE);
        trip.setDriver(driver);
        trip.setItinerary(itinerary);
        trip.setStatus(tripStatuses.findByStatus(TripState.IN_PROGRESS).orElseThrow());
        trip.setActualStart(TestData.at(61));
        trip.setActualEnd(TestData.at(125));
        trips.saveAndFlush(trip);
        em.clear();

        Trip loaded = trips.findById(trip.getId()).orElseThrow();

        assertThat(loaded.getTitle()).isEqualTo("Test Trip");
        assertThat(loaded.getRoute()).isEqualTo(ROUTE);
        assertThat(loaded.getScheduledStart()).isEqualTo(TestData.at(60));
        assertThat(loaded.getScheduledEnd()).isEqualTo(TestData.at(120));
        assertThat(loaded.getActualStart()).isEqualTo(TestData.at(61));
        assertThat(loaded.getActualEnd()).isEqualTo(TestData.at(125));
        assertThat(loaded.getCapacity()).isEqualTo(20);
        assertThat(loaded.getPrice()).isEqualByComparingTo(new BigDecimal("15.00"));
        assertThat(loaded.getStatus().getStatus()).isEqualTo(TripState.IN_PROGRESS);
        assertThat(loaded.getCompany().getId()).isEqualTo(company.getId());
        assertThat(loaded.getHub().getId()).isEqualTo(hub.getId());
        assertThat(loaded.getVehicle().getId()).isEqualTo(vehicle.getId());
        assertThat(loaded.getDriver().getId()).isEqualTo(driver.getId());
        assertThat(loaded.getItinerary().getId()).isEqualTo(itinerary.getId());
    }

    /** SCRUM-52 AC9 and AC13: the scheduled trips of a vehicle, with their capacity and driver. */
    @Test
    void findsTheTripsOfAVehicleInOneState() {
        Company company = em.persist(TestData.company());
        Hub hub = em.persist(TestData.hub(company, null));
        Vehicle vehicle = em.persist(TestData.vehicle(company, hub));
        Vehicle otherVehicle = em.persist(TestData.vehicle(company, hub));
        Driver driver = em.persist(TestData.driver(company));
        Trip scheduled = em.persist(tripIn(company, hub, vehicle, TripState.SCHEDULED));
        scheduled.setDriver(driver);
        em.persist(tripIn(company, hub, vehicle, TripState.COMPLETED));
        em.persist(tripIn(company, hub, vehicle, TripState.CANCELLED));
        em.persist(tripIn(company, hub, otherVehicle, TripState.SCHEDULED));
        em.flush();
        em.clear();

        List<Trip> found = trips.findByVehicleIdAndStatusStatus(vehicle.getId(), TripState.SCHEDULED);

        assertThat(found).extracting(Trip::getId).containsExactly(scheduled.getId());
        assertThat(found.get(0).getCapacity()).isEqualTo(20);
        assertThat(found.get(0).getDriver().getLicenceCategory()).isEqualTo("B");
    }

    @Test
    void savesAndLoadsAnItineraryCreatedByAUser() {
        Company company = em.persist(TestData.company());
        User creator = em.persist(TestData.user());
        Itinerary itinerary = itineraries.saveAndFlush(TestData.itinerary(creator, company));
        em.clear();

        Itinerary loaded = itineraries.findById(itinerary.getId()).orElseThrow();

        assertThat(loaded.getName()).isEqualTo("Test Itinerary");
        assertThat(loaded.getUser().getId()).isEqualTo(creator.getId());
        assertThat(loaded.getCompany().getId()).isEqualTo(company.getId());
    }

    /** SCRUM-54 AC1, BR3: an operator's list of trips holds only their company's trips, soonest first. */
    @Test
    void listsTheTripsOfOneCompanySoonestFirst() {
        Company company = em.persist(TestData.company());
        Company other = em.persist(TestData.company());
        Hub hub = em.persist(TestData.hub(company, null));
        Hub otherHub = em.persist(TestData.hub(other, null));
        Trip later = TestData.trip(company, hub, null);
        later.setScheduledStart(TestData.at(300));
        later.setScheduledEnd(TestData.at(360));
        em.persist(later);
        Trip sooner = em.persist(TestData.trip(company, hub, null));
        em.persist(TestData.trip(other, otherHub, null));
        em.flush();
        em.clear();

        assertThat(trips.findByCompanyIdOrderByScheduledStartAsc(company.getId()))
                .extracting(Trip::getId)
                .containsExactly(sooner.getId(), later.getId());
    }

    private Trip tripIn(Company company, Hub hub, Vehicle vehicle, TripState state) {
        Trip trip = TestData.trip(company, hub, vehicle);
        trip.setStatus(tripStatuses.findByStatus(state).orElseThrow());
        return trip;
    }
}
