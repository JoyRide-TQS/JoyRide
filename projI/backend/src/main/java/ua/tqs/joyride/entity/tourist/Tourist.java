package ua.tqs.joyride.entity.tourist;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import ua.tqs.joyride.entity.UserProfile;

@Entity
@Table(name = "tourist")
public class Tourist extends UserProfile {

    @Column(name = "birth_date")
    private LocalDate birthDate;

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public void setBirthDate(LocalDate birthDate) {
        this.birthDate = birthDate;
    }
}
