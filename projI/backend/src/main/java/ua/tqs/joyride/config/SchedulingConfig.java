package ua.tqs.joyride.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Runs the scheduled jobs, e.g. the expiry of unpaid bookings (BR15). */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
