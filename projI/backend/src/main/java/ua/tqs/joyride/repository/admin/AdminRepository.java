package ua.tqs.joyride.repository.admin;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.admin.Admin;

@Repository
public interface AdminRepository extends JpaRepository<Admin, UUID> {
}
