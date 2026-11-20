package ua.tqs.joyride.repository.tourist;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.tourist.Booking;

@Repository
public interface BookingRepository extends JpaRepository<Booking, UUID> {
}
