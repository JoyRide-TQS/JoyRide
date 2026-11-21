package ua.tqs.joyride.repository.operator;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.operator.Hub;

@Repository
public interface HubRepository extends JpaRepository<Hub, UUID> {

    List<Hub> findByCompanyIdOrderByNameAsc(UUID companyId);

    boolean existsByCompanyIdAndNameIgnoreCase(UUID companyId, String name);

    boolean existsByCompanyIdAndNameIgnoreCaseAndIdNot(UUID companyId, String name, UUID id);
}
