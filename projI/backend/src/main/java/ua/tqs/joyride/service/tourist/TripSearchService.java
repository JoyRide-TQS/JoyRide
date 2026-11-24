package ua.tqs.joyride.service.tourist;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.tourist.TripDetailsResponse;
import ua.tqs.joyride.dto.tourist.TripFilterOptionsResponse;
import ua.tqs.joyride.dto.tourist.TripFilterOptionsResponse.CompanyOption;
import ua.tqs.joyride.dto.tourist.TripFilterOptionsResponse.DeparturePointOption;
import ua.tqs.joyride.dto.tourist.TripSearchFilters;
import ua.tqs.joyride.dto.tourist.TripSearchResponse;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.DeparturePointRow;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tripsearch.TripSearchRow;

/**
 * Search of available trips for tourists (SCRUM-58). Only trips that can still be booked are offered: scheduled,
 * not started and at least {@link #BOOKING_CUTOFF} from departure (BR12). Full trips are listed, marked as full.
 */
@Service
public class TripSearchService {

    /** BR12: trips less than 30 minutes from departure are not offered. */
    public static final Duration BOOKING_CUTOFF = Duration.ofMinutes(30);

    private final TripRepository trips;
    private final HubRepository hubs;
    private final CompanyRepository companies;
    private final BookingRepository bookings;
    private final Clock clock;

    public TripSearchService(TripRepository trips, HubRepository hubs, CompanyRepository companies,
            BookingRepository bookings, Clock clock) {
        this.trips = trips;
        this.hubs = hubs;
        this.companies = companies;
        this.bookings = bookings;
        this.clock = clock;
    }

    /**
     * One trip, for its booking page (SCRUM-59), whatever its state: the page says when it can no longer be booked
     * ({@code bookable}, BR12). Seats left are counted like for booking (BR11, BR15); the limit per person is BR33.
     */
    @Transactional(readOnly = true)
    public TripDetailsResponse getTrip(UUID id) {
        Trip trip = trips.findById(id)
                .filter(TripSearchService::isOfferedToTourists)
                .orElseThrow(() -> new ResourceNotFoundException("Trip " + id + " not found."));
        Instant now = clock.instant();
        long seatsHeld = bookings.seatsHeldOnTrip(trip.getId(), now.minus(BookingService.TIME_TO_PAY));
        int seatsLeft = seatsLeft(trip, seatsHeld);
        VehicleCategory vehicleType = trip.getVehicle().getType().getType();
        return new TripDetailsResponse(
                trip.getId(),
                trip.getTitle(),
                trip.getCompany().getName(),
                vehicleType,
                trip.getHub().getName(),
                trip.getHub().getAddress(),
                trip.getScheduledStart(),
                trip.getScheduledEnd(),
                Duration.between(trip.getScheduledStart(), trip.getScheduledEnd()).toMinutes(),
                trip.getPrice(),
                seatsLeft,
                seatsLeft == 0,
                vehicleType.maxSeatsPerPerson(),
                BookingService.isBookable(trip, now));
    }

    /**
     * The choices of the filters: every departure point, company and vehicle type on the platform, with or without
     * trips at the moment (choosing one without trips finds none, AC2); deactivated companies and their hubs are left
     * out. Hubs with the same name (ignoring case) are one departure point, because the search matches them by name.
     */
    @Transactional(readOnly = true)
    public TripFilterOptionsResponse filterOptions() {
        List<DeparturePointOption> departurePoints = departurePoints(hubs.findDeparturePointsOfActiveCompanies());
        List<CompanyOption> companyOptions = companies.findActiveCompanies().stream()
                .map(company -> new CompanyOption(company.id(), company.name()))
                .toList();
        return new TripFilterOptionsResponse(departurePoints, companyOptions, List.of(VehicleCategory.values()));
    }

    /** One departure point per name (the first spelling found), with its addresses, without blanks or repetitions. */
    private static List<DeparturePointOption> departurePoints(List<DeparturePointRow> hubs) {
        Map<String, String> nameByKey = new LinkedHashMap<>();
        Map<String, Set<String>> addressesByKey = new LinkedHashMap<>();
        for (DeparturePointRow hub : hubs) {
            String key = hub.name().toLowerCase(Locale.ROOT);
            nameByKey.putIfAbsent(key, hub.name());
            Set<String> addresses = addressesByKey.computeIfAbsent(key, ignored -> new LinkedHashSet<>());
            if (hub.address() != null && !hub.address().isBlank()) {
                addresses.add(hub.address());
            }
        }
        return nameByKey.entrySet().stream()
                .map(entry -> new DeparturePointOption(entry.getValue(), List.copyOf(addressesByKey.get(entry.getKey()))))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TripSearchResponse> search(TripSearchFilters filters) {
        Instant cutoff = clock.instant().plus(BOOKING_CUTOFF);
        Instant notBefore = cutoff;
        Instant before = null;

        LocalDate date = filters.date();
        if (date != null) {
            Instant startOfDay = date.atStartOfDay(ClockConfig.PLATFORM_ZONE).toInstant();
            before = date.plusDays(1).atStartOfDay(ClockConfig.PLATFORM_ZONE).toInstant();
            if (!before.isAfter(cutoff)) {
                return List.of();
            }
            notBefore = startOfDay.isAfter(cutoff) ? startOfDay : cutoff;
        }

        return trips.searchAvailable(notBefore, before, filters.companyId(), filters.vehicleType(),
                        departurePoint(filters.departurePoint()), clock.instant().minus(BookingService.TIME_TO_PAY))
                .stream()
                .map(TripSearchService::toResponse)
                .toList();
    }

    /**
     * SCRUM-54 AC9: tourists only find, open, book or add to an itinerary a trip that has a vehicle and a driver; until
     * then the trip is hidden from them (not found).
     */
    public static boolean isOfferedToTourists(Trip trip) {
        return trip.getVehicle() != null && trip.getDriver() != null;
    }

    /** Seats not held by bookings; never negative. */
    public static int seatsLeft(Trip trip, long seatsHeld) {
        return (int) Math.max(0, trip.getCapacity() - seatsHeld);
    }

    private static String departurePoint(String name) {
        return name == null || name.isBlank() ? null : name.strip();
    }

    private static TripSearchResponse toResponse(TripSearchRow row) {
        Trip trip = row.trip();
        int seatsLeft = seatsLeft(trip, row.bookedSeats());
        return new TripSearchResponse(
                trip.getId(),
                trip.getTitle(),
                trip.getCompany().getName(),
                trip.getVehicle().getType().getType(),
                trip.getHub().getName(),
                trip.getScheduledStart(),
                Duration.between(trip.getScheduledStart(), trip.getScheduledEnd()).toMinutes(),
                trip.getPrice(),
                seatsLeft,
                seatsLeft == 0);
    }
}
