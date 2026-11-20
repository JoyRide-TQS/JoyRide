package ua.tqs.joyride.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.User;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {

    /** Finds the user behind an access token, by its {@code sub} claim. */
    Optional<User> findByExternalId(String externalId);
}
