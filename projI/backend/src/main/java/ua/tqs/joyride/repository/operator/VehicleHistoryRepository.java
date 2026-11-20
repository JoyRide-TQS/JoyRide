package ua.tqs.joyride.repository.operator;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.operator.VehicleHistory;

@Repository
public interface VehicleHistoryRepository extends JpaRepository<VehicleHistory, UUID> {
}
