package ua.tqs.joyride.entity.operator;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import ua.tqs.joyride.entity.BaseEntity;

@Entity
@Table(name = "driver")
public class Driver extends BaseEntity {

    @Column(name = "licence_number")
    private String licenceNumber;

    /** The licence categories the driver holds; they drive only vehicles that require one of them (SCRUM-56). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "driver_licence_category", joinColumns = @JoinColumn(name = "driver_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "licence_category")
    private Set<LicenceCategory> licenceCategories = new HashSet<>();

    @Column(name = "licence_expiry")
    private LocalDate licenceExpiry;

    private String fname;

    private String lname;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id")
    private Company company;

    public String getLicenceNumber() {
        return licenceNumber;
    }

    public void setLicenceNumber(String licenceNumber) {
        this.licenceNumber = licenceNumber;
    }

    public Set<LicenceCategory> getLicenceCategories() {
        return licenceCategories;
    }

    /** Replaces the categories, keeping the collection Hibernate tracks. */
    public void setLicenceCategories(Set<LicenceCategory> licenceCategories) {
        this.licenceCategories.clear();
        this.licenceCategories.addAll(licenceCategories);
    }

    public boolean holdsLicence(LicenceCategory category) {
        return licenceCategories.contains(category);
    }

    public LocalDate getLicenceExpiry() {
        return licenceExpiry;
    }

    public void setLicenceExpiry(LocalDate licenceExpiry) {
        this.licenceExpiry = licenceExpiry;
    }

    public String getFname() {
        return fname;
    }

    public void setFname(String fname) {
        this.fname = fname;
    }

    public String getLname() {
        return lname;
    }

    public void setLname(String lname) {
        this.lname = lname;
    }

    public String fullName() {
        return fname + " " + lname;
    }

    public Company getCompany() {
        return company;
    }

    public void setCompany(Company company) {
        this.company = company;
    }
}
