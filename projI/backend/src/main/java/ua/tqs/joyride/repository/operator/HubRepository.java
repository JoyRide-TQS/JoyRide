package ua.tqs.joyride.repository.operator;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.repository.DeparturePointRow;

@Repository
public interface HubRepository extends JpaRepository<Hub, UUID> {

    List<Hub> findByCompanyIdOrderByNameAsc(UUID companyId);

    boolean existsByCompanyIdAndNameIgnoreCase(UUID companyId, String name);

    boolean existsByCompanyIdAndNameIgnoreCaseAndIdNot(UUID companyId, String name, UUID id);

    /**
     * Name and address of every hub of an active company, without repetitions, by name: the choices of the trip
     * search's departure point filter (SCRUM-58), with or without trips at the moment.
     */
    @Query("""
            select distinct new ua.tqs.joyride.repository.DeparturePointRow(h.name, h.address)
            from Hub h
            where h.company.active = true
            order by h.name, h.address
            """)
    List<DeparturePointRow> findDeparturePointsOfActiveCompanies();
}
