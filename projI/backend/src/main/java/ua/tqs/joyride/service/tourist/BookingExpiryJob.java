package ua.tqs.joyride.service.tourist;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * BR15: regularly marks EXPIRED the unpaid bookings whose 15 minutes to pay are over. Their seats are already free
 * before it runs (the seat counts check the time), so the interval only affects how soon the status is stored.
 */
@Component
public class BookingExpiryJob {

    private static final Logger LOG = LoggerFactory.getLogger(BookingExpiryJob.class);

    private final BookingService bookingService;

    public BookingExpiryJob(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @Scheduled(fixedDelayString = "${joyride.bookings.expiry-interval}")
    public void expireUnpaidBookings() {
        int expired = bookingService.expireUnpaidBookings();
        if (expired > 0) {
            LOG.info("Expired {} unpaid bookings", expired);
        }
    }
}
