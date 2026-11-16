package ua.tqs.joyride.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.Operator;

@Repository
public interface OperatorRepository extends JpaRepository<Operator, UUID> {
}
