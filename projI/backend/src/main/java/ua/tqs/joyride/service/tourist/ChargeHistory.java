package ua.tqs.joyride.service.tourist;

import java.util.Collection;

import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.Charges;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.Refund;

/**
 * The payments and charges part of the tourist dashboard (SCRUM-68), with no state: the payments that went through
 * and every recorded refund, newest first, and the total spent (paid minus refunded).
 */
public final class ChargeHistory {

    private ChargeHistory() {
    }

    /**
     * The history of these payments and refunds. A payment counts once, whatever number of bookings it paid; a
     * payment that did not go through (PENDING, FAILED) is not a charge; a payment given back whole when it arrived
     * too late (REFUNDED, with no recorded refund) bought nothing and is left out.
     */
    public static Charges of(Collection<Payment> payments, Collection<Refund> refunds) {
        throw new UnsupportedOperationException("SCRUM-68: not implemented yet");
    }
}
