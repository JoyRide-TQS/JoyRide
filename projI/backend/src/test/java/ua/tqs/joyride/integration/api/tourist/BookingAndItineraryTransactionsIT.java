package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.ApiTestConfiguration;

/**
 * Concurrency and transaction atomicity tests for tourist bookings and itineraries (BR11, BR14). Not
 * {@code @Transactional}: each request commits or rolls back its own transaction on PostgreSQL, verifying trip
 * locking (including deadlock-free ordering) and all-or-nothing itinerary booking.
 */
@ApiIntegrationTest
class BookingAndItineraryTransactionsIT {

    private static final int TOURISTS = 6;
    private static final Instant NOW = ApiTestConfiguration.NOW;
    private static final Instant TOMORROW_NINE = NOW.plus(Duration.ofDays(1));

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void deleteData() {
        fixtures.deleteCreated();
    }

    /** BR11: concurrent tourists booking the last seat never oversell the trip. */
    @Test
    void exactlyOneTouristGetsTheLastSeat() throws Exception {
        Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(2)), 1);
        List<Jwt> tourists = new ArrayList<>();
        for (int i = 0; i < TOURISTS; i++) {
            tourists.add(fixtures.tourist());
        }

        List<MockHttpServletResponse> responses = runAtTheSameTime(tourists.stream()
            .map(t -> (Callable<MockHttpServletResponse>) () -> mvc.perform(
                fixtures.as(t, post(BookingControllerIT.BOOKINGS).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"tripId\": \"" + trip.getId() + "\", \"seats\": 1}")))
                .andReturn().getResponse())
            .toList());

        assertThat(responses).filteredOn(r -> r.getStatus() == 201).hasSize(1);
        assertThat(responses).filteredOn(r -> r.getStatus() != 201).hasSize(TOURISTS - 1)
            .allSatisfy(r -> {
                assertThat(r.getStatus()).isEqualTo(422);
                assertThat(r.getContentAsString()).contains("No seats left");
            });
        assertThat(bookings.seatsHeldOnTrip(trip.getId(), NOW)).isEqualTo(1);
    }

    /** BR11, BR14: concurrent itinerary bookings in opposite trip orders never deadlock or oversell. */
    @Test
    void exactlyOneItineraryGetsTheLastSeats() throws Exception {
        Trip canal = fixtures.trip("Morning canal", VehicleCategory.MOLICEIRO, TOMORROW_NINE, 1);
        Trip tuktuk = fixtures.trip("Old town tuktuk", VehicleCategory.TUKTUK, TOMORROW_NINE.plus(Duration.ofHours(2)),
            1);
        List<Jwt> tourists = new ArrayList<>();
        for (int i = 0; i < TOURISTS; i++) {
            Jwt tourist = fixtures.tourist();
            boolean canalFirst = i % 2 == 0;
            draft(tourist, 1, canalFirst ? canal : tuktuk, canalFirst ? tuktuk : canal);
            tourists.add(tourist);
        }

        List<MockHttpServletResponse> responses = runAtTheSameTime(tourists.stream()
            .map(t -> (Callable<MockHttpServletResponse>) () -> mvc.perform(
                fixtures.as(t, post(ItineraryControllerIT.DRAFT + "/bookings"))).andReturn().getResponse())
            .toList());

        assertThat(responses).filteredOn(r -> r.getStatus() == 201).hasSize(1);
        assertThat(responses).filteredOn(r -> r.getStatus() != 201).hasSize(TOURISTS - 1)
            .allSatisfy(r -> assertThat(r.getStatus()).isEqualTo(422));
        assertThat(bookings.seatsHeldOnTrip(canal.getId(), NOW)).isEqualTo(1);
        assertThat(bookings.seatsHeldOnTrip(tuktuk.getId(), NOW)).isEqualTo(1);
    }

    /** BR14: booking an itinerary rolls back completely when the last trip runs out of seats. */
    @Test
    void booksNothingWhenTheLastTripNoLongerHasSeats() throws Exception {
        Trip canal = fixtures.trip("Morning canal", VehicleCategory.MOLICEIRO, TOMORROW_NINE, 10);
        Trip tuktuk = fixtures.trip("Old town tuktuk", VehicleCategory.TUKTUK, TOMORROW_NINE.plus(Duration.ofHours(2)),
            10);
        Trip train = fixtures.trip("Beach train", VehicleCategory.TOURIST_TRAIN,
            TOMORROW_NINE.plus(Duration.ofHours(5)), 3);
        Jwt me = fixtures.tourist();
        draft(me, 2, canal, tuktuk, train);
        perform(fixtures.tourist(), post(BookingControllerIT.BOOKINGS),
            "{\"tripId\": \"" + train.getId() + "\", \"seats\": 2}", 201);

        mvc.perform(fixtures.as(me, post(ItineraryControllerIT.DRAFT + "/bookings")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("Beach train")));

        assertThat(bookings.seatsHeldOnTrip(canal.getId(), NOW)).isZero();
        assertThat(bookings.seatsHeldOnTrip(tuktuk.getId(), NOW)).isZero();
        assertThat(bookings.seatsHeldOnTrip(train.getId(), NOW)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from booking where itinerary_id is not null", Integer.class))
            .isZero();
        mvc.perform(fixtures.as(me, get(ItineraryControllerIT.DRAFT)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DRAFT"))
            .andExpect(jsonPath("$.trips[2].availability").value("FULL"));
    }

    private void draft(Jwt tourist, int seats, Trip... trips) throws Exception {
        perform(tourist, post(ItineraryControllerIT.ITINERARIES), "{\"seats\": " + seats + "}", 201);
        for (Trip trip : trips) {
            perform(tourist, post(ItineraryControllerIT.DRAFT + "/trips"),
                "{\"tripId\": \"" + trip.getId() + "\"}", 200);
        }
    }

    private void perform(Jwt user, MockHttpServletRequestBuilder request, String body, int expectedStatus)
            throws Exception {
        mvc.perform(fixtures.as(user, request.contentType(MediaType.APPLICATION_JSON).content(body)))
            .andExpect(status().is(expectedStatus));
    }

    private static List<MockHttpServletResponse> runAtTheSameTime(List<Callable<MockHttpServletResponse>> tasks)
            throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(tasks.size());
        try {
            List<Future<MockHttpServletResponse>> pending = new ArrayList<>();
            for (Callable<MockHttpServletResponse> task : tasks) {
                pending.add(executor.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<MockHttpServletResponse> responses = new ArrayList<>();
            for (Future<MockHttpServletResponse> response : pending) {
                responses.add(response.get(30, TimeUnit.SECONDS));
            }
            return responses;
        } finally {
            executor.shutdownNow();
        }
    }
}
