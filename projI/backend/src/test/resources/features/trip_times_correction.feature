@SCRUM-57
Feature: Manually correct the start or end of a trip
    As an Operator,
    I want to manually adjust the start or end of a time of a trip,
    So that I can update it whenever the recorded times do not match reality

    Background:
        Given the companies "Company A" and "Company B" exist
        And "Company A" has a hub "Aveiro Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And "Company A" has a SCHEDULED trip "Ria at sunset" from the hub "Aveiro Hub", from "2026-12-02T16:00:00Z" to "2026-12-02T17:30:00Z", with 20 seats at 15.00 per seat
        And the trip "Ria at sunset" has the vehicle "BUS-01" and the driver "Ana Sample"
        And the vehicle of the trip "Ria at sunset" is RESERVED

    # AC1
    @BR5
    Scenario Outline: Start a trip manually
        Given I am logged in as an operator of "Company A"
        And it is "2026-12-02T16:10:00Z"
        When I start the trip "Ria at sunset" at "<start>"
        Then the trip "Ria at sunset" is in the state IN_PROGRESS
        And the actual start of the trip "Ria at sunset" is "<start>"
        And the vehicle of the trip "Ria at sunset" is now IN_USE

        Examples:
            | start                |
            | 2026-12-02T16:10:00Z |
            | 2026-12-02T16:05:00Z |

    # AC2
    @BR5
    Scenario Outline: End a trip manually
        Given I am logged in as an operator of "Company A"
        And the trip "Ria at sunset" started at "2026-12-02T16:05:00Z"
        And "Company A" has a SCHEDULED trip "Evening canal" from the hub "Aveiro Hub", from "2026-12-02T17:20:00Z" to "2026-12-02T18:30:00Z", with 20 seats at 15.00 per seat
        And it is "2026-12-02T17:10:00Z"
        When I end the trip "Ria at sunset" at "<end>"
        Then the trip "Ria at sunset" is in the state COMPLETED
        And the actual end of the trip "Ria at sunset" is "<end>"
        And the vehicle of the trip "Ria at sunset" is now AVAILABLE
        And the driver of the trip "Ria at sunset" can be assigned to the trip "Evening canal"

        Examples:
            | end                  |
            | 2026-12-02T17:10:00Z |
            | 2026-12-02T17:00:00Z |

    # AC3
    Scenario: Correct the start of a trip in progress
        Given I am logged in as an operator of "Company A"
        And the trip "Ria at sunset" started at "2026-12-02T16:05:00Z"
        And it is "2026-12-02T16:30:00Z"
        When I correct the actual start of the trip "Ria at sunset" to "2026-12-02T16:02:00Z"
        Then the actual start of the trip "Ria at sunset" is "2026-12-02T16:02:00Z"
        And the trip "Ria at sunset" stays in the state IN_PROGRESS

    # AC4
    Scenario Outline: Correct the start or end of a completed trip
        Given I am logged in as an operator of "Company A"
        And the trip "Ria at sunset" ran from "2026-12-02T16:05:00Z" to "2026-12-02T17:35:00Z"
        And it is "2026-12-03T09:00:00Z"
        When I correct the trip "Ria at sunset" to have run from "<new start>" to "<new end>"
        Then the actual start of the trip "Ria at sunset" is "<saved start>"
        And the actual end of the trip "Ria at sunset" is "<saved end>"
        And the trip "Ria at sunset" stays in the state COMPLETED

        Examples:
            | new start            | new end              | saved start          | saved end            |
            | 2026-12-02T16:10:00Z |                      | 2026-12-02T16:10:00Z | 2026-12-02T17:35:00Z |
            |                      | 2026-12-02T17:50:00Z | 2026-12-02T16:05:00Z | 2026-12-02T17:50:00Z |
            | 2026-12-02T16:10:00Z | 2026-12-02T17:50:00Z | 2026-12-02T16:10:00Z | 2026-12-02T17:50:00Z |

    # AC5
    Scenario Outline: Reject a time in the future
        Given I am logged in as an operator of "Company A"
        And the trip "Ria at sunset" <history>
        And it is "2026-12-02T18:00:00Z"
        When I correct the actual <time> of the trip "Ria at sunset" to "2026-12-02T18:01:00Z"
        Then the correction is rejected with a message saying "cannot be in the future"
        And the recorded times of the trip "Ria at sunset" stay unchanged

        Examples:
            | history                                                   | time  |
            | started at "2026-12-02T16:05:00Z"                         | start |
            | ran from "2026-12-02T16:05:00Z" to "2026-12-02T17:35:00Z" | start |
            | ran from "2026-12-02T16:05:00Z" to "2026-12-02T17:35:00Z" | end   |

    # AC6
    Scenario Outline: Reject a correction after the time limit
        Given I am logged in as an operator of "Company A"
        And the trip "Ria at sunset" ran from "2026-12-02T16:05:00Z" to "2026-12-02T17:35:00Z"
        And it is "2026-12-03T17:36:00Z"
        When I correct the actual <time> of the trip "Ria at sunset" to "<new time>"
        Then the correction is rejected with a message saying "correction period has ended"
        And the recorded times of the trip "Ria at sunset" stay unchanged

        Examples:
            | time  | new time             |
            | start | 2026-12-02T16:10:00Z |
            | end   | 2026-12-02T17:50:00Z |

    # AC7
    Scenario Outline: Times can't be corrected on a scheduled or cancelled trip
        Given I am logged in as an operator of "Company A"
        And the trip "Ria at sunset" has the state <state>
        And it is "2026-12-02T18:00:00Z"
        When I correct the actual <time> of the trip "Ria at sunset" to "2026-12-02T16:05:00Z"
        Then the request is refused with 422
        And the state and recorded times of the trip "Ria at sunset" stay unchanged

        Examples:
            | state     | time  |
            | SCHEDULED | start |
            | SCHEDULED | end   |
            | CANCELLED | start |
            | CANCELLED | end   |

    # AC8
    @BR3
    Scenario Outline: Trips of another company can't be changed
        Given the trip "Ria at sunset" <history>
        And I am logged in as an operator of "Company B"
        And it is "2026-12-02T16:30:00Z"
        When I <action>
        Then the request is refused with 403
        And the state and recorded times of the trip "Ria at sunset" stay unchanged

        Examples:
            | history                           | action                                                                         |
            | has the state SCHEDULED           | start the trip "Ria at sunset" at "2026-12-02T16:05:00Z"                       |
            | started at "2026-12-02T16:05:00Z" | end the trip "Ria at sunset" at "2026-12-02T16:25:00Z"                         |
            | started at "2026-12-02T16:05:00Z" | correct the actual start of the trip "Ria at sunset" to "2026-12-02T16:02:00Z" |
