package ua.tqs.joyride.entity.admin;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import ua.tqs.joyride.entity.UserProfile;

@Entity
@Table(name = "admin")
public class Admin extends UserProfile {
}
