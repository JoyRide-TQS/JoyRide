package ua.tqs.joyride.entity.operator;

/** How a maintenance ticket was closed (SCRUM-67): the vehicle was repaired, or it can't be and is retired. */
public enum MaintenanceOutcome {
    REPAIRED,
    NOT_REPAIRABLE
}
