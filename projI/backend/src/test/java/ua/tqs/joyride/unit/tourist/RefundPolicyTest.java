package ua.tqs.joyride.unit.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.service.tourist.RefundPolicy;

/**
 * What a cancelled booking gives back (SCRUM-61): BR16 (100% from 24h before the trip, 50% from 2h, nothing after;
 * no cancelling once the trip started), rounded down to the cent, and BR27 (never more than was paid).
 */
class RefundPolicyTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");

    @Nested
    class Percentage {

        /** AC1's examples, and the second on each side of the limits. */
        @ParameterizedTest(name = "{0} before the trip: {1}%")
        @CsvSource({
            "P3D,        100",
            "PT24H,      100",
            "PT23H59M59S, 50",
            "PT23H59M,    50",
            "PT2H,        50",
            "PT1H59M59S,   0",
            "PT1H59M,      0",
            "PT1S,         0"
        })
        void dependsOnTheTimeBeforeDeparture(Duration beforeTheTrip, int percent) {
            assertThat(RefundPolicy.percentFor(NOW.plus(beforeTheTrip), NOW)).isEqualTo(percent);
        }

        /** AC6: the trip started (its start time reached) or is over. */
        @ParameterizedTest(name = "{0} after the start")
        @CsvSource({"PT0S", "PT1S", "PT2H"})
        void aTripThatAlreadyStartedCannotBeCancelled(Duration afterTheStart) {
            Instant departure = NOW.minus(afterTheStart);

            assertThatThrownBy(() -> RefundPolicy.percentFor(departure, NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("started");
        }
    }

    /** SCRUM-55 AC4: the operator rescheduled the trip, so everything goes back, whatever the time left. */
    @Nested
    class RescheduledTrip {

        @ParameterizedTest(name = "{0} before the trip: 100%")
        @CsvSource({"PT23H59M", "PT2H", "PT1H59M", "PT1S"})
        void isRefundedInFullWhateverTheTimeLeft(Duration beforeTheTrip) {
            assertThat(RefundPolicy.percentFor(NOW.plus(beforeTheTrip), NOW, true)).isEqualTo(100);
        }

        @Test
        void thatAlreadyStartedStillCannotBeCancelled() {
            Instant departure = NOW;

            assertThatThrownBy(() -> RefundPolicy.percentFor(departure, NOW, true))
                    .isInstanceOf(BusinessRuleException.class);
        }

        /** Not rescheduled: the usual BR16 rule. */
        @Test
        void notRescheduledFollowsTheUsualRule() {
            assertThat(RefundPolicy.percentFor(NOW.plus(Duration.ofHours(1)), NOW, false)).isZero();
        }
    }

    @Nested
    class Amount {

        @ParameterizedTest(name = "{1}% of {0}: {2}")
        @CsvSource({
            "20.00, 100, 20.00",
            "20.00,  50, 10.00",
            "20.00,   0,  0.00",
            "3.33,   50,  1.66",
            "0.01,   50,  0.00",
            "0.03,   50,  0.01",
            "1234.57, 50, 617.28"
        })
        void isAPercentageOfWhatWasPaidRoundedDownToTheCent(String paid, int percent, String refund) {
            BigDecimal amount = RefundPolicy.amount(new BigDecimal(paid), percent);

            assertThat(amount).isEqualByComparingTo(refund);
            assertThat(amount.scale()).as("in cents").isEqualTo(2);
        }

        /** The tourist never gets more than they paid, nor half a cent more than half. */
        @ParameterizedTest(name = "50% of {0}")
        @CsvSource({"0.01", "0.99", "3.33", "10.05", "999.99"})
        void halfIsNeverMoreThanHalf(String paid) {
            BigDecimal amount = RefundPolicy.amount(new BigDecimal(paid), 50);

            assertThat(amount.multiply(BigDecimal.TWO)).isLessThanOrEqualTo(new BigDecimal(paid));
        }
    }

    @Nested
    class NeverMoreThanWasPaid {

        private final BigDecimal paid = new BigDecimal("20.00");

        /** AC2. */
        @Test
        void allThatWasPaidIsAccepted() {
            BigDecimal refund = new BigDecimal("20.00");

            assertThatCode(() -> RefundPolicy.ensureWithinPaid(paid, BigDecimal.ZERO, refund))
                    .doesNotThrowAnyException();
        }

        /** AC2. */
        @Test
        void oneCentMoreIsRefused() {
            BigDecimal refund = new BigDecimal("20.01");

            assertThatThrownBy(() -> RefundPolicy.ensureWithinPaid(paid, BigDecimal.ZERO, refund))
                    .isInstanceOf(BusinessRuleException.class);
        }

        /** A payment of several bookings (the cart, an itinerary) is given back booking by booking. */
        @Test
        void whatIsLeftOfAPaymentAlreadyPartlyRefundedIsAccepted() {
            BigDecimal refunded = new BigDecimal("10.00");
            BigDecimal refund = new BigDecimal("10.00");

            assertThatCode(() -> RefundPolicy.ensureWithinPaid(paid, refunded, refund)).doesNotThrowAnyException();
        }

        @Test
        void moreThanIsLeftOfAPaymentAlreadyPartlyRefundedIsRefused() {
            BigDecimal refunded = new BigDecimal("10.00");
            BigDecimal refund = new BigDecimal("10.01");

            assertThatThrownBy(() -> RefundPolicy.ensureWithinPaid(paid, refunded, refund))
                    .isInstanceOf(BusinessRuleException.class);
        }

        @Test
        void nothingMoreOnceAllWasRefunded() {
            BigDecimal oneCent = new BigDecimal("0.01");

            assertThatThrownBy(() -> RefundPolicy.ensureWithinPaid(paid, paid, oneCent))
                    .isInstanceOf(BusinessRuleException.class);
        }
    }
}
