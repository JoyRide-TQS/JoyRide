package ua.tqs.joyride.bdd.tourist;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;

/** The clean-up shared by the cancellation (SCRUM-61) and tourist dashboard (SCRUM-68) scenarios. */
public class PaymentCleanupHooks {

    private final JdbcTemplate jdbc;

    public PaymentCleanupHooks(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Refunds and payments point to bookings, and bookings to itineraries: before CommonSteps' clean-up. */
    @After(value = "@SCRUM-61 or @SCRUM-68", order = 20000)
    public void deletePaymentsAndBookings() {
        jdbc.update("delete from refund");
        jdbc.update("delete from payment_alloc");
        jdbc.update("delete from payment");
        jdbc.update("delete from booking");
        jdbc.update("delete from itinerary_trip");
        jdbc.update("delete from itinerary");
    }
}
