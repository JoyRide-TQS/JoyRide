package ua.tqs.joyride.repository.tripsearch;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.repository.tourist.BookingRepository;

/**
 * The trip search query. Only the filters that are given become conditions: PostgreSQL cannot type a null parameter
 * in {@code :x is null or ...}, so optional filters are left out of the query instead. Every value is still bound as
 * a parameter, never concatenated.
 */
class TripSearchQueriesImpl implements TripSearchQueries {

    /**
     * Trips that can still be booked (BR12: scheduled and not started) and are offered to tourists (SCRUM-54 AC9: with
     * a vehicle, joined below, and a driver), with their company, hub and vehicle type, and
     * the seats their bookings hold (the same rule as for booking, {@link BookingRepository#HOLDS_SEATS}).
     */
    private static final String AVAILABLE_TRIPS = """
            select t,
                (select coalesce(sum(b.seats), 0) from Booking b
                    where b.trip = t and """ + BookingRepository.HOLDS_SEATS + """
                )
            from Trip t
            join fetch t.company c
            join fetch t.hub h
            join fetch t.vehicle v
            join fetch v.type vt
            where t.status.status = ua.tqs.joyride.entity.TripState.SCHEDULED
                and t.driver is not null
                and t.actualStart is null
                and t.scheduledStart >= :notBefore
            """;

    private final EntityManager em;

    TripSearchQueriesImpl(EntityManager em) {
        this.em = em;
    }

    @Override
    public List<TripSearchRow> searchAvailable(Instant notBefore, Instant before, UUID companyId,
            VehicleCategory vehicleType, String departurePoint, Instant unpaidSince) {
        StringBuilder jpql = new StringBuilder(AVAILABLE_TRIPS);
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("notBefore", notBefore);
        parameters.put("unpaidSince", unpaidSince);

        if (before != null) {
            jpql.append(" and t.scheduledStart < :before");
            parameters.put("before", before);
        }
        if (companyId != null) {
            jpql.append(" and c.id = :companyId");
            parameters.put("companyId", companyId);
        }
        if (vehicleType != null) {
            jpql.append(" and vt.type = :vehicleType");
            parameters.put("vehicleType", vehicleType);
        }
        if (departurePoint != null) {
            jpql.append(" and lower(h.name) = lower(:departurePoint)");
            parameters.put("departurePoint", departurePoint);
        }
        jpql.append(" order by t.scheduledStart, t.id");

        TypedQuery<Object[]> query = em.createQuery(jpql.toString(), Object[].class);
        parameters.forEach(query::setParameter);
        return query.getResultList().stream()
                .map(row -> new TripSearchRow((Trip) row[0], ((Number) row[1]).longValue()))
                .toList();
    }
}
