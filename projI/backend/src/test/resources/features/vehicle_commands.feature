@SCRUM-429
Feature: Vehicle telemetry follows its trip
    As an operator,
    I want each vehicle's telemetry to follow the trip it is on (energy, GPS location and lock state),
    So that I can follow my fleet in real time

    Background:
        Given the companies "Company A" and "Company B" exist
        And "Company A" has a hub "Aveiro Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And "Company A" has a SCHEDULED trip "Ria at sunset" from the hub "Aveiro Hub", from "2026-12-02T16:00:00Z" to "2026-12-02T17:30:00Z", with 20 seats at 15.00 per seat
        And the trip "Ria at sunset" has the vehicle "BUS-01" and the driver "Ana Sample"
        And the vehicle of the trip "Ria at sunset" is RESERVED
        And I am logged in as an operator of "Company A"

    # AC3
    Scenario: Starting a trip unlocks its vehicle
        Given it is "2026-12-02T16:10:00Z"
        When I start the trip "Ria at sunset" at "2026-12-02T16:05:00Z"
        Then the trip "Ria at sunset" is in the state IN_PROGRESS
        And the vehicle of the trip "Ria at sunset" is sent the command UNLOCK

    # AC3: the transaction rolls back
    Scenario: A trip that cannot start sends no command
        Given it is "2026-12-02T16:10:00Z"
        When I start the trip "Ria at sunset" at "2026-12-02T16:30:00Z"
        Then the request is refused with 422
        And the trip "Ria at sunset" stays in the state SCHEDULED
        And no command is sent to the vehicle of the trip "Ria at sunset"

    # AC5
    Scenario: Ending a trip locks its vehicle
        Given the trip "Ria at sunset" started at "2026-12-02T16:05:00Z"
        And it is "2026-12-02T17:10:00Z"
        When I end the trip "Ria at sunset" at "2026-12-02T17:10:00Z"
        Then the trip "Ria at sunset" is in the state COMPLETED
        And the vehicle of the trip "Ria at sunset" is sent the command LOCK

    # AC6: a lock refused with NOT_AT_HUB is sent again once the vehicle is at a hub
    Scenario: A vehicle whose trip ended is locked once it waits unlocked at a hub
        Given the trip "Ria at sunset" ran from "2026-12-02T16:05:00Z" to "2026-12-02T17:35:00Z"
        And it is "2026-12-02T17:40:00Z"
        When the vehicle of the trip "Ria at sunset" reports that it is unlocked at a hub
        Then the vehicle of the trip "Ria at sunset" is sent the command LOCK

    # AC6: riding, a lock would be refused again
    Scenario: A vehicle whose trip ended is not locked while it rides between hubs
        Given the trip "Ria at sunset" ran from "2026-12-02T16:05:00Z" to "2026-12-02T17:35:00Z"
        And it is "2026-12-02T17:40:00Z"
        When the vehicle of the trip "Ria at sunset" reports that it is unlocked between hubs
        Then no command is sent to the vehicle of the trip "Ria at sunset"

    # AC4: the trip goes on while the vehicle rides
    Scenario: A vehicle on a trip in progress is not locked
        Given the trip "Ria at sunset" started at "2026-12-02T16:05:00Z"
        And it is "2026-12-02T17:00:00Z"
        When the vehicle of the trip "Ria at sunset" reports that it is unlocked at a hub
        Then no command is sent to the vehicle of the trip "Ria at sunset"
