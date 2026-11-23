@SCRUM-54
Feature: Create a pre-planned trip to show to the tourists
    As an Operator,
    I want to create a trip, the trip includes: route, schedule, duration, capacity and price per seat,
    So that tourists can view all the details of a specific tour, such as a moliceiro or tuk-tuk trip

    Background:
        Given the companies "Company A" and "Company B" exist
        And "Company A" has a hub "Aveiro Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And "Company B" has a hub "Porto Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And it is "2026-12-01T09:00:00Z"

    # AC1
    Scenario: Create a trip
        Given I am logged in as an operator of "Company A"
        When I create a trip "Ria at sunset" from the hub "Aveiro Hub" along "Canal Central" to "Costa Nova", from "2026-12-02T16:00:00Z" to "2026-12-02T17:30:00Z", with 20 seats at 15.00 per seat
        Then the trip is created and linked to "Company A"
        And "Ria at sunset" appears in my company's list of trips with the state SCHEDULED

    # AC2
    Scenario: Duration is calculated from the schedule
        Given I am logged in as an operator of "Company A"
        When I create a trip from "2026-12-02T16:00:00Z" to "2026-12-02T17:30:00Z"
        Then the trip's duration is 90 minutes
        And the trip details show a duration of 90 minutes

    # AC4
    @BR3
    Scenario: Only my company's hubs are available
        Given I am logged in as an operator of "Company A"
        When I create a trip from the hub "Porto Hub"
        Then the trip is not created
        And the request is refused with 403

    # AC5
    Scenario Outline: Reject an invalid schedule
        Given I am logged in as an operator of "Company A"
        When I create a trip from "<start>" to "<end>"
        Then the trip is not created
        And I see an error message explaining the schedule is invalid

        Examples:
            | start                | end                  |
            | 2026-12-02T16:00:00Z | 2026-12-02T15:00:00Z |
            | 2026-12-02T16:00:00Z | 2026-12-02T16:00:00Z |
            | 2026-12-01T08:00:00Z | 2026-12-01T10:00:00Z |

    # AC6
    Scenario Outline: Reject invalid capacity or price
        Given I am logged in as an operator of "Company A"
        When I create a trip with <field> <value>
        Then the trip is not created
        And I see an error message indicating the field "<field>" is invalid

        Examples:
            | field        | value |
            | capacity     | 0     |
            | capacity     | -1    |
            | pricePerSeat | 0     |
            | pricePerSeat | -5.00 |

    # AC7
    Scenario Outline: Reject an incomplete route
        Given I am logged in as an operator of "Company A"
        When I create a trip whose route has <stops> stops
        Then the trip is not created
        And I see an error message indicating the route is incomplete

        Examples:
            | stops |
            | 0     |
            | 1     |

    # AC8
    Scenario Outline: Reject missing required fields
        Given I am logged in as an operator of "Company A"
        When I create a trip without the <field>
        Then the trip is not created
        And I see that the field "<field>" is missing

        Examples:
            | field          |
            | title          |
            | hubId          |
            | route          |
            | scheduledStart |
            | scheduledEnd   |
            | capacity       |
            | pricePerSeat   |

    # AC9
    Scenario Outline: Trip is not visible to tourists until a vehicle and driver are assigned
        Given I am logged in as an operator of "Company A"
        And I created the trip "Ria at sunset" in the state SCHEDULED
        And the trip "Ria at sunset" has <assigned>
        When a tourist searches for available trips
        Then the trip "Ria at sunset" is <shown> in the results

        Examples:
            | assigned                 | shown     |
            | no vehicle and no driver | not shown |
            | a vehicle but no driver  | not shown |
            | a driver but no vehicle  | not shown |
            | a vehicle and a driver   | shown     |
