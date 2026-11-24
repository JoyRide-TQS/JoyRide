package ua.tqs.joyride.service.tourist;

import java.time.Clock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.tourist.TouristDashboardResponse;
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.payment.RefundRepository;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * The logged-in tourist's dashboard (SCRUM-68): their paid bookings ({@link DashboardRules}) and their payments and
 * refunds ({@link ChargeHistory}).
 */
@Service
@Transactional(readOnly = true)
public class DashboardService {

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
        throw new UnsupportedOperationException("SCRUM-68: not implemented yet");
    }
}
