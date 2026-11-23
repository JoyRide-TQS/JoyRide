package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.repository.tourist.BookingRepository;

/**
 * BR11, BR14: tourists book, at the same time, itineraries with the same two trips, each with one seat left, added in
 * opposite orders. Exactly one itinerary is booked and nothing is oversold; the others are refused, never left half
 * booked nor stuck in a deadlock (the trips are locked in id order). The requests really commit (no rollback, unlike
 * ItineraryControllerIT); the data is deleted afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, BookingControllerIT.FixedClock.class, BookingFixtures.class})
class ItineraryConcurrencyIT {

    private static final int TOURISTS = 6;
    private static final Instant TOMORROW_NINE = BookingControllerIT.NOW.plus(Duration.ofDays(1));
    private static final Instant UNPAID_SINCE = BookingControllerIT.NOW.minus(Duration.ofMinutes(15));

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private BookingFixtures fixtures;

    @Autowired
    private BookingRepository bookings;

    @AfterEach
    void deleteData() {
        fixtures.deleteCreated();
    }

    @Test
    void exactlyOneItineraryGetsTheLastSeats() throws Exception {
        Trip canal = fixtures.trip("Morning canal", VehicleCategory.MOLICEIRO, TOMORROW_NINE, 1);
        Trip tuktuk = fixtures.trip("Old town tuktuk", VehicleCategory.TUKTUK, TOMORROW_NINE.plus(Duration.ofHours(2)),
                1);
        List<Jwt> tourists = new ArrayList<>();
        for (int i = 0; i < TOURISTS; i++) {
            Jwt tourist = fixtures.tourist();
            when(jwtDecoder.decode(tourist.getTokenValue())).thenReturn(tourist);
            boolean canalFirst = i % 2 == 0;
            draft(tourist, canalFirst ? canal : tuktuk, canalFirst ? tuktuk : canal);
            tourists.add(tourist);
        }

        List<MockHttpServletResponse> responses = bookAtTheSameTime(tourists);

        assertThat(responses).filteredOn(response -> response.getStatus() == 201).hasSize(1);
        assertThat(responses).filteredOn(response -> response.getStatus() != 201).hasSize(TOURISTS - 1)
                .allSatisfy(response -> assertThat(response.getStatus()).isEqualTo(422));
        assertThat(bookings.seatsHeldOnTrip(canal.getId(), UNPAID_SINCE)).isEqualTo(1);
        assertThat(bookings.seatsHeldOnTrip(tuktuk.getId(), UNPAID_SINCE)).isEqualTo(1);
    }

    /** A draft for one person with these trips, added in this order. */
    private void draft(Jwt tourist, Trip first, Trip second) throws Exception {
        send(tourist, ItineraryControllerIT.ITINERARIES, "{\"seats\": 1}", 201);
        send(tourist, ItineraryControllerIT.DRAFT + "/trips", "{\"tripId\": \"" + first.getId() + "\"}", 200);
        send(tourist, ItineraryControllerIT.DRAFT + "/trips", "{\"tripId\": \"" + second.getId() + "\"}", 200);
    }

    private void send(Jwt tourist, String path, String body, int expectedStatus) throws Exception {
        MockHttpServletResponse response = mvc.perform(post(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tourist.getTokenValue())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andReturn().getResponse();
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(expectedStatus);
    }

    /** Every tourist books their itinerary; a latch releases all the requests together. */
    private List<MockHttpServletResponse> bookAtTheSameTime(List<Jwt> tourists) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(tourists.size());
        try {
            List<Future<MockHttpServletResponse>> pending = new ArrayList<>();
            for (Jwt tourist : tourists) {
                pending.add(executor.submit((Callable<MockHttpServletResponse>) () -> {
                    start.await();
                    return mvc.perform(post(ItineraryControllerIT.DRAFT + "/bookings")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + tourist.getTokenValue()))
                        .andReturn().getResponse();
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
