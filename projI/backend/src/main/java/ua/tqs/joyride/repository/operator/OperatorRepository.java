package ua.tqs.joyride.repository.operator;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.operator.Operator;

@Repository
public interface OperatorRepository extends JpaRepository<Operator, UUID> {

    /** The operators of a company, with their user (SCRUM-48: their accounts follow the company's status). */
    @Query("select o from Operator o join fetch o.user where o.company.id = :companyId")
    List<Operator> findByCompanyId(@Param("companyId") UUID companyId);

    /** The operator profiles of these Keycloak accounts (by {@code users.external_id}), with user and company. */
    @Query("select o from Operator o join fetch o.user u left join fetch o.company where u.externalId in :externalIds")
    List<Operator> findByExternalIds(@Param("externalIds") Collection<String> externalIds);
}
