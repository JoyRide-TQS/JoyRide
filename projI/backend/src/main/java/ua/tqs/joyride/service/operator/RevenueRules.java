package ua.tqs.joyride.service.operator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.operator.RevenueResponse.RevenueDay;
import ua.tqs.joyride.exception.BusinessRuleException;

/**
 * The pure rules of the revenue dashboard (SCRUM-72): the period (AC4), the day of a movement in Lisbon time (AC5,
 * BR32) and the totals of a list of movements by day (AC1, AC6), trip (AC2) and vehicle (AC3). Amounts keep two
 * decimals.
 */
public final class RevenueRules {

    /** Without a chosen period, the last 30 days, today included (AC4). */
    public static final int DEFAULT_DAYS = 30;

    private static final Comparator<Total> HIGHEST_FIRST = Comparator.comparing(Total::revenue).reversed()
            .thenComparing(Total::id, Comparator.nullsLast(Comparator.naturalOrder()));

    /** The revenue of a trip or vehicle (null id: the trips without a vehicle). */
    public record Total(UUID id, BigDecimal revenue) {
    }

    private RevenueRules() {
    }

    /**
     * The chosen days, the end being today (in Lisbon) and the start 30 days before the end when not chosen.
     *
     * @throws BusinessRuleException when the start is after the end
     */
    public static RevenuePeriod period(LocalDate from, LocalDate to, Instant now) {
        LocalDate end = to != null ? to : dayOf(now);
        LocalDate start = from != null ? from : end.minusDays(DEFAULT_DAYS - 1L);
        if (start.isAfter(end)) {
            throw new BusinessRuleException("The start date must not be after the end date.");
        }
        return new RevenuePeriod(start, end);
    }

    /** The calendar day of this instant in Lisbon (BR32). */
    public static LocalDate dayOf(Instant at) {
        return LocalDate.ofInstant(at, ClockConfig.PLATFORM_ZONE);
    }

    /** What was received, refunded and the difference on each day with movements, oldest first. */
    public static List<RevenueDay> byDay(List<MoneyMovement> movements) {
        Map<LocalDate, BigDecimal[]> days = new TreeMap<>();
        for (MoneyMovement movement : movements) {
            BigDecimal[] day = days.computeIfAbsent(dayOf(movement.at()),
                    key -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
            if (movement.amount().signum() >= 0) {
                day[0] = day[0].add(movement.amount());
            } else {
                day[1] = day[1].add(movement.amount().negate());
            }
        }
        return days.entrySet().stream()
                .map(day -> new RevenueDay(day.getKey(), money(day.getValue()[0]), money(day.getValue()[1]),
                        money(day.getValue()[0].subtract(day.getValue()[1]))))
                .toList();
    }

    /** Each trip's revenue, the highest first. */
    public static List<Total> byTrip(List<MoneyMovement> movements) {
        return totals(movements, MoneyMovement::tripId);
    }

    /** Each vehicle's revenue, the highest first; the trips without a vehicle together, with a null id. */
    public static List<Total> byVehicle(List<MoneyMovement> movements) {
        return totals(movements, MoneyMovement::vehicleId);
    }

    /** Everything received minus everything refunded. */
    public static BigDecimal total(List<MoneyMovement> movements) {
        return money(movements.stream().map(MoneyMovement::amount).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static List<Total> totals(List<MoneyMovement> movements, Function<MoneyMovement, UUID> key) {
        Map<UUID, BigDecimal> sums = new HashMap<>(); // allows the null key of the trips without a vehicle
        for (MoneyMovement movement : movements) {
            sums.merge(key.apply(movement), movement.amount(), BigDecimal::add);
        }
        return sums.entrySet().stream()
                .map(sum -> new Total(sum.getKey(), money(sum.getValue())))
                .sorted(HIGHEST_FIRST)
                .toList();
    }

    private static BigDecimal money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
