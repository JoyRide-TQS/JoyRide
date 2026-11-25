package ua.tqs.joyride.repository.tourist;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.tourist.ProblemReport;

@Repository
public interface ProblemReportRepository extends JpaRepository<ProblemReport, UUID> {

    /**
     * The reports about a company's vehicles, newest first (SCRUM-65, BR3), with their vehicle, booking and trip loaded
     * in the same query.
     */
    @Query("""
            select r from ProblemReport r
            join fetch r.vehicle v join fetch r.booking b join fetch b.trip
            where v.company.id = :companyId
            order by r.createdAt desc
            """)
    List<ProblemReport> findAllOfCompany(@Param("companyId") UUID companyId);

    /** The ids of the reports this operator has read. */
    @Query(nativeQuery = true, value = "select report_id from problem_report_read where operator_id = :operatorId")
    Set<UUID> findIdsReadBy(@Param("operatorId") UUID operatorId);

    /** Records that the operator read the report; reading it again (or twice at once) changes nothing. */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            insert into problem_report_read (report_id, operator_id) values (:reportId, :operatorId)
            on conflict do nothing
            """)
    void markRead(@Param("reportId") UUID reportId, @Param("operatorId") UUID operatorId);
}
