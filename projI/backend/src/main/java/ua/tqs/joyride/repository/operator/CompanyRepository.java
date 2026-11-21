package ua.tqs.joyride.repository.operator;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.repository.CompanyRow;

@Repository
public interface CompanyRepository extends JpaRepository<Company, UUID> {

    /** Id and name of every active company, by name: the choices of the trip search's company filter (SCRUM-58). */
    @Query("""
            select new ua.tqs.joyride.repository.CompanyRow(c.id, c.name)
            from Company c
            where c.active = true
            order by c.name, c.id
            """)
    List<CompanyRow> findActiveCompanies();
}
