package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Duration;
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
 * BR11, AC4: tourists who book the last seat at the same time cannot all get it. The requests run in parallel and
 * their transactions really commit (no rollback, unlike BookingControllerIT), so the trip lock is what keeps the
 * seat count right. The data is deleted afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, BookingControllerIT.FixedClock.class, BookingFixtures.class})
class BookingConcurrencyIT {

    /** More tourists than two make a lost update (both see a free seat) far more likely without the lock. */
    private static final int TOURISTS = 6;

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
    void exactlyOneTouristGetsTheLastSeat() throws Exception {
        Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, BookingControllerIT.NOW.plus(Duration.ofHours(2)), 1);
        List<Jwt> tourists = new ArrayList<>();
        for (int i = 0; i < TOURISTS; i++) {
            Jwt token = fixtures.tourist();
            when(jwtDecoder.decode(token.getTokenValue())).thenReturn(token);
            tourists.add(token);
        }

        List<MockHttpServletResponse> responses = bookAtTheSameTime(tourists, trip);

        assertThat(responses).filteredOn(response -> response.getStatus() == 201).hasSize(1);
        assertThat(responses).filteredOn(response -> response.getStatus() != 201).hasSize(TOURISTS - 1)
                .allSatisfy(response -> {
                    assertThat(response.getStatus()).isEqualTo(422);
                    assertThat(response.getContentAsString()).contains("No seats left");
                });
        assertThat(bookings.seatsHeldOnTrip(trip.getId(), BookingControllerIT.NOW.minus(Duration.ofMinutes(15))))
                .isEqualTo(1);
    }

    /** Every tourist asks for one seat; a latch releases all the requests together. */
    private List<MockHttpServletResponse> bookAtTheSameTime(List<Jwt> tourists, Trip trip) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(tourists.size());
        try {
            List<Future<MockHttpServletResponse>> pending = new ArrayList<>();
            for (Jwt tourist : tourists) {
                pending.add(executor.submit((Callable<MockHttpServletResponse>) () -> {
                    start.await();
                    return mvc.perform(post(BookingControllerIT.BOOKINGS)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + tourist.getTokenValue())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"tripId\": \"" + trip.getId() + "\", \"seats\": 1}"))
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
