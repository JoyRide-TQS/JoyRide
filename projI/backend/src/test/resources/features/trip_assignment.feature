@SCRUM-56
Feature: Assign a vehicle and a driver to a trip
    As an Operator,
    I want to assign a vehicle and a driver to a trip,
    So that the trip is ready to operate.

    Background:
        Given the companies "Company A" and "Company B" exist
        And "Company A" has a hub "Aveiro Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And "Company A" has a hub "Ilhavo Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And "Company B" has a hub "Porto Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And it is "2026-12-01T09:00:00Z"
        And "Company A" has a SCHEDULED trip "Ria at sunset" from the hub "Aveiro Hub", from "2026-12-02T16:00:00Z" to "2026-12-02T17:30:00Z", with 20 seats at 15.00 per seat
        And "Company A" has the vehicle "BUS-01" at "Aveiro Hub": AVAILABLE, 80% energy, 20 seats, licence D
        And "Company A" has the driver "Ana Sample" with the licences "B, D", valid until "2030-12-31"

    # AC1
    Scenario: Assign a vehicle and a driver to a trip
        Given I am logged in as an operator of "Company A"
        When I assign the vehicle "BUS-01" and the driver "Ana Sample" to the trip "Ria at sunset"
        Then the trip "Ria at sunset" is linked to the vehicle "BUS-01" and the driver "Ana Sample"
        And the vehicle "BUS-01" is now RESERVED
        And my company's list of trips shows "Ria at sunset" with the vehicle "BUS-01" and the driver "Ana Sample"
        And tourists can find the trip "Ria at sunset"

    # Agreed with the PO: the vehicle and the driver can be assigned one at a time; tourists only see the trip once
    # it has both (SCRUM-54 AC9).
    Scenario Outline: Assign only a vehicle or only a driver
        Given I am logged in as an operator of "Company A"
        When I assign only the <resource> "<name>" to the trip "Ria at sunset"
        Then the trip "Ria at sunset" is linked to the <resource> "<name>"
        And tourists cannot find the trip "Ria at sunset"

        Examples:
            | resource | name       |
            | vehicle  | BUS-01     |
            | driver   | Ana Sample |

    # AC2
    Scenario Outline: Vehicle that is not available
        Given I am logged in as an operator of "Company A"
        And "Company A" has the vehicle "BUS-02" at "Aveiro Hub": <state>, 80% energy, 20 seats, licence D
        When I assign the vehicle "BUS-02" and the driver "Ana Sample" to the trip "Ria at sunset"
        Then the assignment is rejected with a message saying "the vehicle is not available"
        And the trip "Ria at sunset" is still without a vehicle and a driver
        And the vehicle "BUS-02" stays <state>

        Examples:
            | state       |
            | IN_USE      |
            | MAINTENANCE |
            | INACTIVE    |
            | RETIRED     |

    # AC2, agreed with the PO: a RESERVED vehicle can take another trip, unless the two trips overlap.
    Scenario: Reserved vehicle on a trip that does not overlap
        Given I am logged in as an operator of "Company A"
        And "Company A" has a SCHEDULED trip "Evening canal" from the hub "Aveiro Hub", from "2026-12-02T18:00:00Z" to "2026-12-02T19:00:00Z", with 20 seats at 15.00 per seat
        And I have assigned the vehicle "BUS-01" and the driver "Ana Sample" to the trip "Evening canal"
        And "Company A" has the driver "Rui Sample" with the licences "D", valid until "2030-12-31"
        When I assign the vehicle "BUS-01" and the driver "Rui Sample" to the trip "Ria at sunset"
        Then the trip "Ria at sunset" is linked to the vehicle "BUS-01" and the driver "Rui Sample"
        And the vehicle "BUS-01" is now RESERVED

    Scenario: Reserved vehicle on a trip that overlaps
        Given I am logged in as an operator of "Company A"
        And "Company A" has a SCHEDULED trip "Evening canal" from the hub "Aveiro Hub", from "2026-12-02T17:00:00Z" to "2026-12-02T18:00:00Z", with 20 seats at 15.00 per seat
        And I have assigned the vehicle "BUS-01" and the driver "Ana Sample" to the trip "Evening canal"
        And "Company A" has the driver "Rui Sample" with the licences "D", valid until "2030-12-31"
        When I assign the vehicle "BUS-01" and the driver "Rui Sample" to the trip "Ria at sunset"
        Then the assignment is rejected with a message saying "the vehicle is already assigned to an overlapping trip"
        And the trip "Ria at sunset" is still without a vehicle and a driver

    # AC3
    Scenario: Energy level too low
        Given I am logged in as an operator of "Company A"
        And "Company A" has the vehicle "BUS-02" at "Aveiro Hub": AVAILABLE, 15% energy, 20 seats, licence D
        When I assign the vehicle "BUS-02" and the driver "Ana Sample" to the trip "Ria at sunset"
        Then the assignment is rejected with a message saying "the vehicle's energy level is too low"
        And the vehicle "BUS-02" stays AVAILABLE

    # AC4
    Scenario: Not enough seats
        Given I am logged in as an operator of "Company A"
        And "Company A" has the vehicle "TUK-01" at "Aveiro Hub": AVAILABLE, 80% energy, 6 seats, licence B
        When I assign the vehicle "TUK-01" and the driver "Ana Sample" to the trip "Ria at sunset"
        Then the assignment is rejected with a message saying "the vehicle does not have enough seats"
        And the vehicle "TUK-01" stays AVAILABLE

    # AC5
    Scenario: Vehicle at a different hub
        Given I am logged in as an operator of "Company A"
        And "Company A" has the vehicle "BUS-02" at "Ilhavo Hub": AVAILABLE, 80% energy, 20 seats, licence D
        When I assign the vehicle "BUS-02" and the driver "Ana Sample" to the trip "Ria at sunset"
        Then the assignment is rejected with a message saying "the vehicle is not at the trip's departure hub"
        And the vehicle "BUS-02" stays AVAILABLE

    # AC6: a driver has one or more licence categories, and drives only vehicles that require one of them.
    Scenario Outline: Driver's licence categories and the vehicle's
        Given I am logged in as an operator of "Company A"
        And "Company A" has the vehicle "<vehicle>" at "Aveiro Hub": AVAILABLE, 80% energy, 20 seats, licence <required>
        And "Company A" has the driver "Rui Sample" with the licences "A, B, D", valid until "2030-12-31"
        When I assign the vehicle "<vehicle>" and the driver "Rui Sample" to the trip "Ria at sunset"
        Then the assignment is <result>

        Examples:
            | vehicle | required | result                                                                                    |
            | VAN-01  | B        | accepted                                                                                  |
            | BUS-02  | D        | accepted                                                                                  |
            | TRK-01  | C        | rejected with a message saying "the driver's licence does not allow driving this vehicle" |

    # AC6, when the vehicle comes later: the driver already on the trip must be able to drive it.
    Scenario: Vehicle assigned after a driver who cannot drive it
        Given I am logged in as an operator of "Company A"
        And "Company A" has the driver "Rui Sample" with the licences "B", valid until "2030-12-31"
        And I have assigned only the driver "Rui Sample" to the trip "Ria at sunset"
        When I assign only the vehicle "BUS-01" to the trip "Ria at sunset"
        Then the assignment is rejected with a message saying "the driver's licence does not allow driving this vehicle"
        And the vehicle "BUS-01" stays AVAILABLE

    # AC7
    Scenario Outline: Licence valid on the trip date
        Given I am logged in as an operator of "Company A"
        And "Company A" has the driver "Rui Sample" with the licences "D", valid until "<expiry>"
        When I assign the vehicle "BUS-01" and the driver "Rui Sample" to the trip "Ria at sunset"
        Then the assignment is <result>

        Examples:
            | expiry     | result                                                                               |
            | 2026-12-01 | rejected with a message saying "the driver's licence is not valid for the trip date" |
            | 2026-12-02 | accepted                                                                             |

    # AC8
    Scenario Outline: Driver already on an overlapping trip
        Given I am logged in as an operator of "Company A"
        And "Company A" has a SCHEDULED trip "Evening canal" from the hub "Aveiro Hub", from "2026-12-02T17:00:00Z" to "2026-12-02T18:00:00Z", with 20 seats at 15.00 per seat
        And "Company A" has the vehicle "BUS-02" at "Aveiro Hub": AVAILABLE, 80% energy, 20 seats, licence D
        And I have assigned the vehicle "BUS-02" and the driver "Ana Sample" to the trip "Evening canal"
        And the trip "Evening canal" has the state <state>
        When I assign the vehicle "BUS-01" and the driver "Ana Sample" to the trip "Ria at sunset"
        Then the assignment is rejected with a message saying "the driver is already assigned to an overlapping trip"
        And the trip "Ria at sunset" is still without a vehicle and a driver
        And the vehicle "BUS-01" stays AVAILABLE

        Examples:
            | state       |
            | SCHEDULED   |
            | IN_PROGRESS |

    # SCRUM-70: "right before" leaves the turnaround gap, 15 minutes by default (BR8)
    @BR8
    Scenario: Driver on a trip right before
        Given I am logged in as an operator of "Company A"
        And "Company A" has a SCHEDULED trip "Morning canal" from the hub "Aveiro Hub", from "2026-12-02T14:45:00Z" to "2026-12-02T15:45:00Z", with 20 seats at 15.00 per seat
        And "Company A" has the vehicle "BUS-02" at "Aveiro Hub": AVAILABLE, 80% energy, 20 seats, licence D
        And I have assigned the vehicle "BUS-02" and the driver "Ana Sample" to the trip "Morning canal"
        When I assign the vehicle "BUS-01" and the driver "Ana Sample" to the trip "Ria at sunset"
        Then the assignment is accepted

    # AC9
    Scenario Outline: Change the assignment while the trip is SCHEDULED
        Given I am logged in as an operator of "Company A"
        And "Company A" has the vehicle "BUS-02" at "Aveiro Hub": AVAILABLE, 80% energy, 20 seats, licence D
        And "Company A" has the driver "Rui Sample" with the licences "D", valid until "2030-12-31"
        And I have assigned the vehicle "BUS-01" and the driver "Ana Sample" to the trip "Ria at sunset"
        When I assign the vehicle "<vehicle>" and the driver "<driver>" to the trip "Ria at sunset"
        Then the trip "Ria at sunset" is linked to the vehicle "<vehicle>" and the driver "<driver>"
        And the vehicle "BUS-01" is now <previous vehicle>
        And the vehicle "<vehicle>" is now RESERVED

        Examples:
            | vehicle | driver     | previous vehicle |
            | BUS-02  | Ana Sample | AVAILABLE        |
            | BUS-01  | Rui Sample | RESERVED         |
            | BUS-02  | Rui Sample | AVAILABLE        |

    # AC9: a replaced vehicle that still has another scheduled trip stays RESERVED.
    Scenario: Replaced vehicle that has another trip
        Given I am logged in as an operator of "Company A"
        And "Company A" has a SCHEDULED trip "Evening canal" from the hub "Aveiro Hub", from "2026-12-02T18:00:00Z" to "2026-12-02T19:00:00Z", with 20 seats at 15.00 per seat
        And "Company A" has the vehicle "BUS-02" at "Aveiro Hub": AVAILABLE, 80% energy, 20 seats, licence D
        And I have assigned the vehicle "BUS-01" and the driver "Ana Sample" to the trip "Ria at sunset"
        And I have assigned the vehicle "BUS-01" and the driver "Ana Sample" to the trip "Evening canal"
        When I assign only the vehicle "BUS-02" to the trip "Ria at sunset"
        Then the trip "Ria at sunset" is linked to the vehicle "BUS-02" and the driver "Ana Sample"
        And the vehicle "BUS-01" is now RESERVED

    # Agreed with the PO: cancelling a trip frees its vehicle (SCRUM-55 AC6).
    Scenario: Cancelling the trip frees the vehicle
        Given I am logged in as an operator of "Company A"
        And I have assigned the vehicle "BUS-01" and the driver "Ana Sample" to the trip "Ria at sunset"
        When I cancel the trip "Ria at sunset"
        Then the vehicle "BUS-01" is now AVAILABLE

    # Agreed with the PO: a vehicle taken out of service (deactivated, sent to maintenance or retired) leaves its
    # scheduled trips, which keep their driver; it is RESERVED only while it has trips.
    Scenario: Vehicle sent to maintenance leaves its trips
        Given I am logged in as an operator of "Company A"
        And I have assigned the vehicle "BUS-01" and the driver "Ana Sample" to the trip "Ria at sunset"
        When I send the vehicle "BUS-01" to maintenance
        Then the vehicle "BUS-01" is now MAINTENANCE
        And the trip "Ria at sunset" is linked to the driver "Ana Sample" only
        And tourists cannot find the trip "Ria at sunset"

    # AC10
    Scenario Outline: Trip that is no longer SCHEDULED
        Given I am logged in as an operator of "Company A"
        And the trip "Ria at sunset" has the state <state>
        When I assign the vehicle "BUS-01" and the driver "Ana Sample" to the trip "Ria at sunset"
        Then the assignment is rejected with a message saying "only scheduled trips can be assigned"
        And the trip "Ria at sunset" is still without a vehicle and a driver
        And the vehicle "BUS-01" stays AVAILABLE

        Examples:
            | state       |
            | IN_PROGRESS |
            | COMPLETED   |
            | CANCELLED   |

    # AC11
    @BR3
    Scenario Outline: Resources from another company
        Given "Company B" has the vehicle "PRT-01" at "Porto Hub": AVAILABLE, 80% energy, 20 seats, licence D
        And "Company B" has the driver "Rui Other" with the licences "D", valid until "2030-12-31"
        And "Company B" has a SCHEDULED trip "Douro at noon" from the hub "Porto Hub", from "2026-12-02T12:00:00Z" to "2026-12-02T13:00:00Z", with 20 seats at 15.00 per seat
        And I am logged in as an operator of "Company A"
        When I assign the vehicle "<vehicle>" and the driver "<driver>" to the trip "<trip>"
        Then the assignment is denied
        And the trip "<trip>" is still without a vehicle and a driver

        Examples:
            | vehicle | driver     | trip          |
            | PRT-01  | Ana Sample | Ria at sunset |
            | BUS-01  | Rui Other  | Ria at sunset |
            | PRT-01  | Rui Other  | Douro at noon |

    # AC11, and agreed with the PO: the options list only what fits the trip.
    @BR3
    Scenario: Only my company's vehicles and drivers that fit the trip are offered
        Given "Company A" has the vehicle "LOW-01" at "Aveiro Hub": AVAILABLE, 15% energy, 20 seats, licence D
        And "Company A" has the vehicle "TUK-01" at "Aveiro Hub": AVAILABLE, 80% energy, 6 seats, licence B
        And "Company A" has the vehicle "ILH-01" at "Ilhavo Hub": AVAILABLE, 80% energy, 20 seats, licence D
        And "Company A" has the vehicle "MNT-01" at "Aveiro Hub": MAINTENANCE, 80% energy, 20 seats, licence D
        And "Company A" has the driver "Old Licence" with the licences "D", valid until "2026-12-01"
        And "Company B" has the vehicle "PRT-01" at "Porto Hub": AVAILABLE, 80% energy, 20 seats, licence D
        And "Company B" has the driver "Rui Other" with the licences "D", valid until "2030-12-31"
        And I am logged in as an operator of "Company A"
        When I open the options to assign to the trip "Ria at sunset"
        Then the vehicles offered are "BUS-01"
        And the drivers offered are "Ana Sample"
