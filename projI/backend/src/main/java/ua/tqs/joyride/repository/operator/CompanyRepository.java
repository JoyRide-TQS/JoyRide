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

    /** Every company, by name (SCRUM-48, admin). */
    List<Company> findAllByOrderByNameAscIdAsc();

    /** SCRUM-48: company names are unique ignoring case. */
    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);

    /** SCRUM-48: NIFs are unique. */
    boolean existsByNif(String nif);

    boolean existsByNifAndIdNot(String nif, UUID id);
}
