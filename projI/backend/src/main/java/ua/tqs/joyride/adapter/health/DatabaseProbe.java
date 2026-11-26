package ua.tqs.joyride.adapter.health;

import javax.sql.DataSource;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import ua.tqs.joyride.service.health.ComponentDownException;
import ua.tqs.joyride.service.health.ComponentProbe;
import ua.tqs.joyride.service.health.HealthProperties;
import ua.tqs.joyride.service.health.SystemComponent;

/**
 * Whether PostgreSQL answers a query (SCRUM-46). A query that takes longer than {@code joyride.health.check-timeout}
 * is cancelled.
 */
@Component
public class DatabaseProbe implements ComponentProbe {

    private final JdbcTemplate jdbc;

    public DatabaseProbe(DataSource dataSource, HealthProperties properties) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.jdbc.setQueryTimeout(Math.toIntExact(Math.max(1, properties.checkTimeout().toSeconds())));
    }

    @Override
    public SystemComponent component() {
        return SystemComponent.DATABASE;
    }

    @Override
    public void probe() {
        Integer one = jdbc.queryForObject("SELECT 1", Integer.class);
        if (one == null || one != 1) {
            throw new ComponentDownException("Unexpected answer");
        }
    }
}
