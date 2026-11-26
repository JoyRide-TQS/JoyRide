package ua.tqs.joyride.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.Notification;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    /** A user's notifications, newest first (SCRUM-55). */
    List<Notification> findByUserIdOrderByCreatedAtDesc(UUID userId);

    /** This notification, if it is the user's. */
    Optional<Notification> findByIdAndUserId(UUID id, UUID userId);
}
