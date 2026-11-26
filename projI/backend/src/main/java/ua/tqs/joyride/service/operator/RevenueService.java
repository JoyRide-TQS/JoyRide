package ua.tqs.joyride.service.operator;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.RevenueResponse;
import ua.tqs.joyride.dto.operator.RevenueResponse.RevenueTrip;
import ua.tqs.joyride.dto.operator.RevenueResponse.RevenueVehicle;
import ua.tqs.joyride.dto.operator.RouteStopDto;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;
import ua.tqs.joyride.repository.payment.RefundRepository;
import ua.tqs.joyride.repository.payment.RevenueRow;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.operator.RevenueRules.Total;

/**
 * The revenue dashboard (SCRUM-72): a company's part of the payments confirmed in a period (BR25: only its own trips'
 * share of an itinerary) minus the refunds made in it, in total, by day, by trip and by vehicle. Only the company's own
 * operators see it (BR3). It only reads, with one query for the money received and one for the refunds.
 */
@Service
public class RevenueService {

    private final PaymentAllocRepository allocations;
    private final RefundRepository refunds;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    public RevenueService(PaymentAllocRepository allocations, RefundRepository refunds,
            CurrentUserProvider currentUser, Clock clock) {
        this.allocations = allocations;
        this.refunds = refunds;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * The company's revenue from {@code from} to {@code to}, both included (the last 30 days when not chosen, AC4).
     *
     * @throws ForbiddenException when the user is not an operator of this company (AC10)
     */
    @Transactional(readOnly = true)
    public RevenueResponse revenue(UUID companyId, LocalDate from, LocalDate to) {
        ensureOwnCompany(companyId);
        RevenuePeriod period = RevenueRules.period(from, to, clock.instant());
        List<RevenueRow> received = allocations.findReceivedByCompanyBetween(companyId, period.start(), period.end());
        List<RevenueRow> refunded = refunds.findRefundedByCompanyBetween(companyId, period.start(), period.end());

        List<MoneyMovement> movements = Stream.concat(
                received.stream().map(row -> movement(row, false)),
                refunded.stream().map(row -> movement(row, true))).toList();
        Map<UUID, RevenueRow> tripRows = new HashMap<>();
        Map<UUID, RevenueRow> vehicleRows = new HashMap<>();
        Stream.concat(received.stream(), refunded.stream()).forEach(row -> {
            tripRows.putIfAbsent(row.tripId(), row);
            vehicleRows.putIfAbsent(row.vehicleId(), row);
        });

        return new RevenueResponse(period.from(), period.to(), RevenueRules.total(movements),
                RevenueRules.byDay(movements),
                RevenueRules.byTrip(movements).stream().map(total -> toTrip(tripRows.get(total.id()), total))
                        .toList(),
                RevenueRules.byVehicle(movements).stream()
                        .map(total -> toVehicle(vehicleRows.get(total.id()), total)).toList());
    }

    private void ensureOwnCompany(UUID companyId) {
        UUID ownCompany = currentUser.currentUser().companyId();
        if (ownCompany == null) {
            throw new ForbiddenException("Only operators can see a company's revenue.");
        }
        if (!ownCompany.equals(companyId)) {
            throw new ForbiddenException("You can only see the revenue of your own company.");
        }
    }

    private static MoneyMovement movement(RevenueRow row, boolean refund) {
        return new MoneyMovement(row.at(), refund ? row.amount().negate() : row.amount(), row.tripId(),
                row.vehicleId());
    }

    private static RevenueTrip toTrip(RevenueRow row, Total total) {
        List<RouteStopDto> stops = TripRoute.fromJson(row.route());
        String departure = stops.isEmpty() ? null : stops.get(0).name();
        String arrival = stops.isEmpty() ? null : stops.get(stops.size() - 1).name();
        return new RevenueTrip(row.tripId(), row.tripTitle(), departure, arrival, row.scheduledStart(),
                row.vehicleCode(), total.revenue());
    }

    private static RevenueVehicle toVehicle(RevenueRow row, Total total) {
        return new RevenueVehicle(row.vehicleId(), row.vehicleCode(), row.vehicleType(), total.revenue());
    }
}
