package ua.tqs.joyride.repository.operator;

import java.util.UUID;

/** The vehicle and company a maintenance ticket belongs to; neither ever changes (SCRUM-67). */
public record MaintenanceTicketOwner(UUID vehicleId, UUID companyId) {
}
