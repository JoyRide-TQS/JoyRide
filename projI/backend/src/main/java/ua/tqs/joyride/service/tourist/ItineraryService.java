package ua.tqs.joyride.service.tourist;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.tourist.ItineraryResponse;
import ua.tqs.joyride.dto.tourist.ItineraryTripResponse;
import ua.tqs.joyride.dto.tourist.TripAvailability;
import ua.tqs.joyride.entity.Itinerary;
import ua.tqs.joyride.entity.ItineraryState;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.ItineraryRepository;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * Building and booking an itinerary (SCRUM-60). A tourist builds one draft at a time, for a group of seats booked on
 * every trip. A trip joins the draft only if it can be booked (BR12), fits the group (BR11, BR33) and fits the other
 * trips (BR13, {@link ItineraryRules}). A trip that changes afterwards is shown with its {@link TripAvailability},
 * and blocks the booking until the tourist substitutes it, removes it or discards the draft. Booking is all or
 * nothing (BR14): one unpaid booking per trip (the rules of {@link BookingService}), or none.
 */
@Service
@Transactional
public class ItineraryService {

    private final ItineraryRepository itineraries;
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final UserRepository users;
    private final BookingService bookingService;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    @SuppressWarnings("java:S107") // the repositories, the booking rules, the caller and the clock
    public ItineraryService(ItineraryRepository itineraries, TripRepository trips, BookingRepository bookings,
            UserRepository users, BookingService bookingService, CurrentUserProvider currentUser, Clock clock) {
        this.itineraries = itineraries;
        this.trips = trips;
        this.bookings = bookings;
        this.users = users;
        this.bookingService = bookingService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** Starts the tourist's draft; refused while they already have one (AC11). */
    public ItineraryResponse start(int seats) {
        UUID touristId = touristId();
        if (itineraries.existsByUserIdAndStatus(touristId, ItineraryState.DRAFT)) {
            throw new BusinessRuleException(
                    "You are already building an itinerary: book it or discard it before starting a new one.");
        }
        Itinerary itinerary = new Itinerary();
        itinerary.setUser(users.getReferenceById(touristId));
        itinerary.setStatus(ItineraryState.DRAFT);
        itinerary.setSeats(seats);
        itinerary.setCreatedAt(clock.instant());
        return toResponse(itineraries.save(itinerary));
    }

    @Transactional(readOnly = true)
    public ItineraryResponse getDraft() {
        return toResponse(draft());
    }

    /** One of the tourist's itineraries; another tourist's is not found, so its existence is not revealed. */
    @Transactional(readOnly = true)
    public ItineraryResponse getItinerary(UUID id) {
        return toResponse(itineraries.findByIdAndUserId(id, touristId())
                .orElseThrow(() -> new ResourceNotFoundException("Itinerary " + id + " not found.")));
    }

    /** AC7, AC9: the new group must fit every trip that can still be booked. */
    public ItineraryResponse changeSeats(int seats) {
        Itinerary draft = draft();
        UUID touristId = touristId();
        Instant now = clock.instant();
        for (Trip trip : draft.getTrips()) {
            if (bookingService.isBookable(trip, now)) {
                try {
                    bookingService.ensureSeatsAvailable(trip, touristId, seats, now);
                } catch (BusinessRuleException e) {
                    throw new BusinessRuleException(named(trip, e.getMessage()));
                }
            }
        }
        draft.setSeats(seats);
        return toResponse(draft);
    }

    public ItineraryResponse addTrip(UUID tripId) {
        Itinerary draft = draft();
        Trip trip = findTrip(tripId);
        ensureCanJoin(draft, draft.getTrips(), trip);
        draft.getTrips().add(trip);
        return toResponse(draft);
    }

    /** AC10: puts {@code substituteId} in place of {@code tripId} in one step; a refused substitute changes nothing. */
    public ItineraryResponse substituteTrip(UUID tripId, UUID substituteId) {
        Itinerary draft = draft();
        Trip replaced = tripOf(draft, tripId);
        Trip substitute = findTrip(substituteId);
        List<Trip> others = draft.getTrips().stream().filter(trip -> !trip.equals(replaced)).toList();
        ensureCanJoin(draft, others, substitute);
        draft.getTrips().remove(replaced);
        draft.getTrips().add(substitute);
        return toResponse(draft);
    }

    public ItineraryResponse removeTrip(UUID tripId) {
        Itinerary draft = draft();
        draft.getTrips().remove(tripOf(draft, tripId));
        return toResponse(draft);
    }

    public void discard() {
        itineraries.delete(draft());
    }

    /**
     * BR14: books every trip for the group, or none. The trips are locked in id order, so two itineraries sharing
     * trips cannot deadlock, and all are checked before any booking is made; the first refusal names its trip.
     */
    public ItineraryResponse book() {
        Itinerary draft = draft();
        if (draft.getTrips().isEmpty()) {
            throw new BusinessRuleException("Add at least one trip to your itinerary before booking it.");
        }
        UUID touristId = touristId();
        Instant now = clock.instant();
        List<Trip> locked = draft.getTrips().stream()
                .map(Trip::getId)
                .sorted()
                .map(bookingService::lockTrip)
                .sorted(Comparator.comparing(Trip::getScheduledStart))
                .toList();

        for (Trip trip : locked) {
            if (!TripSearchService.isOfferedToTourists(trip)) {
                throw new BusinessRuleException(named(trip, TripAvailability.NOT_OFFERED.reason()));
            }
            try {
                bookingService.ensureCanBook(trip, touristId, draft.getSeats(), now);
            } catch (BusinessRuleException e) {
                throw new BusinessRuleException(named(trip, e.getMessage()));
            }
        }
        for (Trip trip : locked) {
            Booking booking = bookingService.newBooking(trip, touristId, draft.getSeats(), now);
            booking.setItinerary(draft);
            bookings.save(booking);
        }
        draft.setStatus(ItineraryState.BOOKED);
        return toResponse(draft);
    }

    // ----- Rules -----

    /** BR12, BR33, BR11 for the group, then BR13 against the {@code others} trips of the itinerary. */
    private void ensureCanJoin(Itinerary draft, List<Trip> others, Trip trip) {
        Instant now = clock.instant();
        bookingService.ensureBookable(trip, now);
        try {
            bookingService.ensureSeatsAvailable(trip, touristId(), draft.getSeats(), now);
        } catch (BusinessRuleException e) {
            throw new BusinessRuleException(
                    e.getMessage() + " Change the number of seats of your itinerary to add this trip.");
        }
        ItineraryRules.ensureFits(others, trip);
    }

    private TripAvailability availability(Trip trip, Itinerary itinerary, int seatsLeft, Instant now) {
        if (trip.getStatus().getStatus() == TripState.CANCELLED) {
            return TripAvailability.CANCELLED;
        }
        if (!TripSearchService.isOfferedToTourists(trip)) {
            return TripAvailability.NOT_OFFERED;
        }
        if (!bookingService.isBookable(trip, now)) {
            return TripAvailability.CLOSED;
        }
        if (itinerary.getStatus() == ItineraryState.DRAFT && seatsLeft < itinerary.getSeats()) {
            return TripAvailability.FULL;
        }
        return TripAvailability.AVAILABLE;
    }

    // ----- Helpers -----

    private UUID touristId() {
        return currentUser.currentUser().userId();
    }

    private Itinerary draft() {
        return itineraries.findByUserIdAndStatus(touristId(), ItineraryState.DRAFT)
                .orElseThrow(() -> new ResourceNotFoundException("You are not building an itinerary."));
    }

    /** A trip to add to the draft: only one offered to tourists (SCRUM-54 AC9), as for booking it alone. */
    private Trip findTrip(UUID tripId) {
        return trips.findById(tripId)
                .filter(TripSearchService::isOfferedToTourists)
                .orElseThrow(() -> new ResourceNotFoundException("Trip " + tripId + " not found."));
    }

    private static Trip tripOf(Itinerary itinerary, UUID tripId) {
        return itinerary.getTrips().stream()
                .filter(trip -> trip.getId().equals(tripId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Trip " + tripId + " is not in your itinerary."));
    }

    private static String named(Trip trip, String reason) {
        return "\"%s\": %s".formatted(trip.getTitle(), reason);
    }

    private ItineraryResponse toResponse(Itinerary itinerary) {
        Instant now = clock.instant();
        List<ItineraryTripResponse> tripResponses = itinerary.getTrips().stream()
                .sorted(Comparator.comparing(Trip::getScheduledStart))
                .map(trip -> toResponse(trip, itinerary, now))
                .toList();
        BigDecimal pricePerPerson = itinerary.getTrips().stream()
                .map(Trip::getPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean bookable = itinerary.getStatus() == ItineraryState.DRAFT && !tripResponses.isEmpty()
                && tripResponses.stream().allMatch(trip -> trip.availability() == TripAvailability.AVAILABLE);
        return new ItineraryResponse(itinerary.getId(), itinerary.getStatus(), itinerary.getSeats(),
                pricePerPerson.multiply(BigDecimal.valueOf(itinerary.getSeats())), bookable, tripResponses);
    }

    /** The vehicle type is null once the trip has lost its vehicle (shown as {@link TripAvailability#NOT_OFFERED}). */
    private ItineraryTripResponse toResponse(Trip trip, Itinerary itinerary, Instant now) {
        int seatsLeft = bookingService.seatsLeft(trip, now);
        TripAvailability availability = availability(trip, itinerary, seatsLeft, now);
        VehicleCategory vehicleType = trip.getVehicle() == null ? null : trip.getVehicle().getType().getType();
        return new ItineraryTripResponse(trip.getId(), trip.getTitle(), trip.getCompany().getName(), vehicleType,
                trip.getHub().getName(), trip.getScheduledStart(), trip.getScheduledEnd(), trip.getPrice(), seatsLeft, availability, availability.reason());
    }
}
