package ua.tqs.joyride.repository.tourist;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;

@Repository
public interface BookingStatusRepository extends JpaRepository<BookingStatus, UUID> {

    Optional<BookingStatus> findByStatus(BookingState status);
}
