package ua.tqs.joyride.service.tourist;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

import org.springframework.stereotype.Service;

import ua.tqs.joyride.dto.tourist.TripSearchFilters;
import ua.tqs.joyride.dto.tourist.TripSearchResponse;
import ua.tqs.joyride.repository.TripRepository;

/**
 * Search of available trips for tourists (SCRUM-58). Only trips that can still be booked are offered: scheduled,
 * not started and at least {@link #BOOKING_CUTOFF} from departure (BR12). Full trips are listed, marked as full.
 */
@Service
public class TripSearchService {

    /** BR12: trips less than 30 minutes from departure are not offered. */
    public static final Duration BOOKING_CUTOFF = Duration.ofMinutes(30);

    private final TripRepository trips;
    private final Clock clock;

    public TripSearchService(TripRepository trips, Clock clock) {
        this.trips = trips;
        this.clock = clock;
    }

    // TODO SCRUM-58: implement (TDD skeleton; TripSearchServiceTest defines the behaviour)
    public List<TripSearchResponse> search(TripSearchFilters filters) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
