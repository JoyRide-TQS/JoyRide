package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import ua.tqs.joyride.dto.operator.RevenueResponse.RevenueDay;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.service.operator.MoneyMovement;
import ua.tqs.joyride.service.operator.RevenuePeriod;
import ua.tqs.joyride.service.operator.RevenueRules;
import ua.tqs.joyride.service.operator.RevenueRules.Total;

/**
 * The pure rules of the revenue dashboard (SCRUM-72): the period (AC4), the day of a payment or refund in Lisbon time
 * (AC5, BR32) and the totals by day (AC1, AC6), trip (AC2) and vehicle (AC3). A movement is money a company received
 * (positive: its part of a confirmed payment) or gave back (negative: a refund).
 */
class RevenueRulesTest {

    /** 2026-12-01 10:00 in Lisbon (GMT in winter). */
    private static final Instant WINTER_NOW = Instant.parse("2026-12-01T10:00:00Z");

    private static final UUID TRIP_A = UUID.fromString("00000000-0000-4000-8000-00000000000a");
    private static final UUID TRIP_B = UUID.fromString("00000000-0000-4000-8000-00000000000b");
    private static final UUID TRIP_C = UUID.fromString("00000000-0000-4000-8000-00000000000c");
    private static final UUID BOAT = UUID.fromString("00000000-0000-4000-8000-0000000000b1");
    private static final UUID TUKTUK = UUID.fromString("00000000-0000-4000-8000-0000000000b2");

    @Nested
    class Period {

        @Test
        void isTheLast30DaysUpToTodayWhenNoneIsChosen() { // AC4
            RevenuePeriod period = RevenueRules.period(null, null, WINTER_NOW);

            assertThat(period.from()).isEqualTo(LocalDate.of(2026, 11, 2));
            assertThat(period.to()).isEqualTo(LocalDate.of(2026, 12, 1));
        }

        @Test
        void todayIsTheDayInLisbon() { // BR32: 23:30Z in summer is already the next day in Lisbon
            RevenuePeriod period = RevenueRules.period(null, null, Instant.parse("2026-07-14T23:30:00Z"));

            assertThat(period.to()).isEqualTo(LocalDate.of(2026, 7, 15));
            assertThat(period.from()).isEqualTo(LocalDate.of(2026, 6, 16));
        }

        @Test
        void keepsTheChosenDates() { // AC4
            RevenuePeriod period = RevenueRules.period(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 12),
                    WINTER_NOW);

            assertThat(period.from()).isEqualTo(LocalDate.of(2026, 11, 10));
            assertThat(period.to()).isEqualTo(LocalDate.of(2026, 11, 12));
        }

        @Test
        void acceptsASingleDay() { // AC4: both days included
            RevenuePeriod period = RevenueRules.period(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 10),
                    WINTER_NOW);

            assertThat(period.from()).isEqualTo(period.to());
        }

        @Test
        void refusesAStartAfterTheEnd() { // AC4
            LocalDate from = LocalDate.of(2026, 11, 13);
            LocalDate to = LocalDate.of(2026, 11, 12);

            assertThatThrownBy(() -> RevenueRules.period(from, to, WINTER_NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("start date");
        }

        @Test
        void withOnlyAStartRunsUntilToday() {
            RevenuePeriod period = RevenueRules.period(LocalDate.of(2026, 10, 1), null, WINTER_NOW);

            assertThat(period.from()).isEqualTo(LocalDate.of(2026, 10, 1));
            assertThat(period.to()).isEqualTo(LocalDate.of(2026, 12, 1));
        }

        @Test
        void withOnlyAnEndCoversThe30DaysBeforeIt() {
            RevenuePeriod period = RevenueRules.period(null, LocalDate.of(2026, 11, 30), WINTER_NOW);

            assertThat(period.from()).isEqualTo(LocalDate.of(2026, 11, 1));
            assertThat(period.to()).isEqualTo(LocalDate.of(2026, 11, 30));
        }

        @Test
        void withOnlyAStartAfterTodayIsRefused() {
            LocalDate tomorrow = LocalDate.of(2026, 12, 2);

            assertThatThrownBy(() -> RevenueRules.period(tomorrow, null, WINTER_NOW))
                    .isInstanceOf(BusinessRuleException.class);
        }

        @Test
        void runsFromMidnightOfTheFirstDayToMidnightAfterTheLastInLisbon() { // AC4, BR32
            RevenuePeriod winter = new RevenuePeriod(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 12));
            RevenuePeriod summer = new RevenuePeriod(LocalDate.of(2026, 7, 10), LocalDate.of(2026, 7, 12));

            assertThat(winter.start()).isEqualTo(Instant.parse("2026-11-10T00:00:00Z"));
            assertThat(winter.end()).isEqualTo(Instant.parse("2026-11-13T00:00:00Z"));
            assertThat(summer.start()).isEqualTo(Instant.parse("2026-07-09T23:00:00Z"));
            assertThat(summer.end()).isEqualTo(Instant.parse("2026-07-12T23:00:00Z"));
        }
    }

    @Nested
    class DayOfAMovement {

        @Test
        void oneMinuteBeforeAndAfterMidnightInLisbonAreDifferentDays() { // AC5, BR32 (summer: WEST, UTC+1)
            assertThat(RevenueRules.dayOf(Instant.parse("2026-07-14T22:59:00Z"))).isEqualTo(LocalDate.of(2026, 7, 14));
            assertThat(RevenueRules.dayOf(Instant.parse("2026-07-14T23:01:00Z"))).isEqualTo(LocalDate.of(2026, 7, 15));
        }

        @Test
        void inWinterLisbonIsOnUtc() { // AC5, BR32 (winter: GMT)
            assertThat(RevenueRules.dayOf(Instant.parse("2026-11-10T23:59:00Z"))).isEqualTo(LocalDate.of(2026, 11, 10));
            assertThat(RevenueRules.dayOf(Instant.parse("2026-11-11T00:01:00Z"))).isEqualTo(LocalDate.of(2026, 11, 11));
        }
    }

    @Nested
    class ByDay {

        @Test
        void addsUpEachDaysPaymentsAndRefundsByDay() { // AC1
            List<RevenueDay> days = RevenueRules.byDay(List.of(
                    paid("2026-11-11T09:00:00Z", "15.00", TRIP_B, BOAT),
                    paid("2026-11-10T09:00:00Z", "20.00", TRIP_A, BOAT),
                    paid("2026-11-10T18:00:00Z", "5.50", TRIP_B, TUKTUK),
                    refunded("2026-11-11T12:00:00Z", "4.00", TRIP_A, BOAT)));

            assertThat(days).extracting(RevenueDay::day)
                    .containsExactly(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 11));
            assertThat(days.get(0).received()).isEqualByComparingTo("25.50");
            assertThat(days.get(0).refunded()).isEqualByComparingTo("0");
            assertThat(days.get(0).revenue()).isEqualByComparingTo("25.50");
            assertThat(days.get(1).received()).isEqualByComparingTo("15.00");
            assertThat(days.get(1).refunded()).isEqualByComparingTo("4.00");
            assertThat(days.get(1).revenue()).isEqualByComparingTo("11.00");
        }

        @Test
        void subtractsARefundOnTheDayItWasMade() { // AC6
            List<RevenueDay> days = RevenueRules.byDay(List.of(
                    paid("2026-11-10T10:00:00Z", "20.00", TRIP_A, BOAT),
                    refunded("2026-11-12T10:00:00Z", "10.00", TRIP_A, BOAT)));

            assertThat(days).extracting(RevenueDay::day)
                    .containsExactly(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 12));
            assertThat(days.get(0).revenue()).isEqualByComparingTo("20.00");
            assertThat(days.get(1).revenue()).isEqualByComparingTo("-10.00");
            assertThat(days.get(1).refunded()).isEqualByComparingTo("10.00");
        }

        @Test
        void putsMovementsOnTheirDayInLisbon() { // AC5
            List<RevenueDay> days = RevenueRules.byDay(List.of(
                    paid("2026-07-14T22:59:00Z", "10.00", TRIP_A, BOAT),
                    paid("2026-07-14T23:01:00Z", "12.00", TRIP_A, BOAT)));

            assertThat(days).extracting(RevenueDay::day)
                    .containsExactly(LocalDate.of(2026, 7, 14), LocalDate.of(2026, 7, 15));
        }

        @Test
        void hasNoDaysWithoutMovements() { // AC11
            assertThat(RevenueRules.byDay(List.of())).isEmpty();
        }
    }

    @Nested
    class ByTripAndVehicle {

        @Test
        void sortsTripsFromTheHighestRevenueToTheLowest() { // AC2
            List<Total> trips = RevenueRules.byTrip(List.of(
                    paid("2026-11-10T10:00:00Z", "10.00", TRIP_A, BOAT),
                    paid("2026-11-10T11:00:00Z", "30.00", TRIP_B, BOAT),
                    paid("2026-11-11T10:00:00Z", "15.00", TRIP_A, BOAT),
                    paid("2026-11-11T11:00:00Z", "5.00", TRIP_C, TUKTUK)));

            assertThat(trips).extracting(Total::id).containsExactly(TRIP_B, TRIP_A, TRIP_C);
            assertThat(trips.get(1).revenue()).isEqualByComparingTo("25.00");
        }

        @Test
        void aTripsRefundsComeOffItsRevenue() { // AC6: €20 paid, €10 refunded, the trip made €10
            List<Total> trips = RevenueRules.byTrip(List.of(
                    paid("2026-11-10T10:00:00Z", "20.00", TRIP_A, BOAT),
                    refunded("2026-11-12T10:00:00Z", "10.00", TRIP_A, BOAT)));

            assertThat(trips).singleElement().satisfies(trip -> {
                assertThat(trip.id()).isEqualTo(TRIP_A);
                assertThat(trip.revenue()).isEqualByComparingTo("10.00");
            });
        }

        @Test
        void tripsWithTheSameRevenueKeepAFixedOrder() {
            List<Total> once = RevenueRules.byTrip(List.of(
                    paid("2026-11-10T10:00:00Z", "10.00", TRIP_B, BOAT),
                    paid("2026-11-10T11:00:00Z", "10.00", TRIP_A, BOAT)));
            List<Total> again = RevenueRules.byTrip(List.of(
                    paid("2026-11-10T11:00:00Z", "10.00", TRIP_A, BOAT),
                    paid("2026-11-10T10:00:00Z", "10.00", TRIP_B, BOAT)));

            assertThat(once).extracting(Total::id).containsExactlyElementsOf(again.stream().map(Total::id).toList());
        }

        @Test
        void sortsVehiclesFromTheHighestRevenueToTheLowest() { // AC3
            List<Total> vehicles = RevenueRules.byVehicle(List.of(
                    paid("2026-11-10T10:00:00Z", "10.00", TRIP_A, BOAT),
                    paid("2026-11-10T11:00:00Z", "12.00", TRIP_C, TUKTUK),
                    paid("2026-11-11T10:00:00Z", "8.00", TRIP_B, BOAT)));

            assertThat(vehicles).extracting(Total::id).containsExactly(BOAT, TUKTUK);
            assertThat(vehicles.get(0).revenue()).isEqualByComparingTo("18.00");
        }

        @Test
        void tripsWithoutAVehicleAreAddedUpTogether() { // a vehicle taken out of service leaves its trips (SCRUM-56)
            List<Total> vehicles = RevenueRules.byVehicle(List.of(
                    paid("2026-11-10T10:00:00Z", "10.00", TRIP_A, null),
                    paid("2026-11-10T11:00:00Z", "4.00", TRIP_B, null),
                    paid("2026-11-11T10:00:00Z", "30.00", TRIP_C, BOAT)));

            assertThat(vehicles).extracting(Total::id).containsExactly(BOAT, null);
            assertThat(vehicles.get(1).revenue()).isEqualByComparingTo("14.00");
        }
    }

    @Nested
    class TotalOfThePeriod {

        @Test
        void isWhatWasReceivedMinusWhatWasRefunded() { // AC1, AC6
            BigDecimal total = RevenueRules.total(List.of(
                    paid("2026-11-10T10:00:00Z", "20.00", TRIP_A, BOAT),
                    paid("2026-11-11T10:00:00Z", "7.35", TRIP_B, TUKTUK),
                    refunded("2026-11-12T10:00:00Z", "10.00", TRIP_A, BOAT)));

            assertThat(total).isEqualByComparingTo("17.35");
        }

        @Test
        void isZeroWithTwoDecimalsWhenThereIsNothing() { // AC11: €0.00
            BigDecimal total = RevenueRules.total(List.of());

            assertThat(total).isEqualByComparingTo("0").hasScaleOf(2);
        }
    }

    private static MoneyMovement paid(String at, String amount, UUID tripId, UUID vehicleId) {
        return new MoneyMovement(Instant.parse(at), new BigDecimal(amount), tripId, vehicleId);
    }

    private static MoneyMovement refunded(String at, String amount, UUID tripId, UUID vehicleId) {
        return new MoneyMovement(Instant.parse(at), new BigDecimal(amount).negate(), tripId, vehicleId);
    }
}
