package ua.tqs.joyride.service.tourist;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.tourist.BookingDetailsResponse;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.BookingPayment;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.Bookings;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.DashboardBooking;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.DashboardItinerary;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.TripProgress;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.VehiclePosition;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentAlloc;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.payment.RefundRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.tourist.DashboardRules.Section;

/**
 * The logged-in tourist's dashboard (SCRUM-68): their paid bookings ({@link DashboardRules}) and their payments and
 * refunds ({@link ChargeHistory}). Read with three queries, whatever the number of bookings.
 */
@Service
@Transactional(readOnly = true)
public class DashboardService {

    private static final Comparator<PaymentAlloc> BY_TRIP_START =
            Comparator.comparing(allocation -> allocation.getBooking().getTrip().getScheduledStart());

    private final PaymentAllocRepository allocations;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    public DashboardService(PaymentAllocRepository allocations, PaymentRepository payments, RefundRepository refunds,
            CurrentUserProvider currentUser, Clock clock) {
        this.allocations = allocations;
        this.payments = payments;
        this.refunds = refunds;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    public TouristDashboardResponse dashboard() {
        UUID touristId = currentUser.currentUser().userId();
        Instant now = clock.instant();

        List<PaymentAlloc> shown = allocations.findShownOfTourist(touristId);
        List<PaymentAlloc> active = in(shown, Section.ACTIVE).sorted(BY_TRIP_START).toList();
        List<PaymentAlloc> past = in(shown, Section.PAST).sorted(BY_TRIP_START.reversed()).toList();

        Bookings bookings = new Bookings(toBookings(active, now), toBookings(past, now),
                itineraries(active, past, now));
        return new TouristDashboardResponse(bookings,
                ChargeHistory.of(payments.findChargedOfTourist(touristId), refunds.findAllOfTourist(touristId)));
    }

    private static Stream<PaymentAlloc> in(List<PaymentAlloc> shown, Section section) {
        return shown.stream()
                .filter(allocation -> DashboardRules.section(allocation.getBooking().getStatus().getStatus())
                        .equals(Optional.of(section)));
    }

    private static List<DashboardBooking> toBookings(List<PaymentAlloc> listed, Instant now) {
        return listed.stream().map(allocation -> toBooking(allocation, now)).toList();
    }

    private static DashboardBooking toBooking(PaymentAlloc allocation, Instant now) {
        Booking booking = allocation.getBooking();
        Payment payment = allocation.getPayment();
        BookingPayment paidWith = new BookingPayment(payment.getId(), allocation.getAmount(),
                ChargeHistory.methodOf(payment), payment.getStatus());
        return new DashboardBooking(booking.getId(), booking.getSeats(), booking.getPrice(),
                booking.getStatus().getStatus(), booking.getCode(),
                ChargeHistory.itineraryIdOf(booking),
                BookingDetailsResponse.Trip.from(booking.getTrip()), paidWith,
                DashboardRules.isCancellable(booking, now), DashboardRules.refundPercentNow(booking, now),
                progressOf(booking));
    }

    private static TripProgress progressOf(Booking booking) {
        Trip trip = booking.getTrip();
        VehiclePosition vehicle = null;
        if (DashboardRules.showsVehicle(booking)) {
            Vehicle shown = trip.getVehicle();
            vehicle = new VehiclePosition(shown.getLatitude(), shown.getLongitude(), shown.getLastTelemetryAt());
        }
        return new TripProgress(trip.getStatus() == null ? null : trip.getStatus().getStatus(), trip.getActualStart(),
                trip.getActualEnd(), vehicle);
    }

    /** The itineraries of the listed bookings, in the order of their first listed trip. */
    private static List<DashboardItinerary> itineraries(List<PaymentAlloc> active, List<PaymentAlloc> past,
            Instant now) {
        Map<UUID, List<Booking>> byItinerary = new LinkedHashMap<>();
        for (List<PaymentAlloc> listed : List.of(active, past)) {
            for (PaymentAlloc allocation : listed) {
                Booking booking = allocation.getBooking();
                if (booking.getItinerary() != null) {
                    byItinerary.computeIfAbsent(booking.getItinerary().getId(), id -> new ArrayList<>()).add(booking);
                }
            }
        }
        return byItinerary.values().stream()
                .map(itsBookings -> {
                    Itinerary itinerary = itsBookings.getFirst().getItinerary();
                    return new DashboardItinerary(itinerary.getId(), itinerary.getStatus(),
                            DashboardRules.isItineraryCancellable(itinerary, itsBookings, now));
                })
                .toList();
    }
}
