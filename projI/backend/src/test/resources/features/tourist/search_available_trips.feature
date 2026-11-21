@SCRUM-58
Feature: Search available trips
    As a tourist,
    I want to search available trips by date, company, vehicle type, and departure point,
    So that I can view and book the services I want.

    Background:
        Given it is "2026-12-01T09:00:00Z"
        And I am logged in as a tourist
        And there are scheduled trips:
            | title           | company   | vehicle type  | departure point | start                | end                  | price | capacity | seats booked |
            | Ria by boat     | Company A | MOLICEIRO     | Hub Ria         | 2026-12-01T10:00:00Z | 2026-12-01T11:00:00Z | 15.00 | 20       | 5            |
            | Old town ride   | Company A | TUKTUK        | Hub Centro      | 2026-12-02T14:00:00Z | 2026-12-02T15:30:00Z | 25.00 | 4        | 0            |
            | City train tour | Company B | TOURIST_TRAIN | Hub Centro      | 2026-12-02T10:00:00Z | 2026-12-02T10:45:00Z | 8.50  | 30       | 10           |
            | Beach tuk-tuk   | Company B | TUKTUK        | Hub Praia       | 2026-12-03T16:00:00Z | 2026-12-03T17:00:00Z | 20.00 | 4        | 1            |

    # AC1
    Scenario Outline: Search trips with one filter
        When I search trips by <filter> "<value>"
        Then only these trips are listed: <trips>

        Examples:
            | filter          | value      | trips                          |
            | date            | 2026-12-02 | Old town ride, City train tour |
            | company         | Company B  | City train tour, Beach tuk-tuk |
            | vehicle type    | TUKTUK     | Old town ride, Beach tuk-tuk   |
            | departure point | Hub Centro | Old town ride, City train tour |

    # AC1
    Scenario: Search trips with several filters
        When I search trips with:
            | date         | 2026-12-02 |
            | company      | Company A  |
            | vehicle type | TUKTUK     |
        Then only these trips are listed: Old town ride

    # AC1
    Scenario: Each result shows the trip details
        When I search trips by date "2026-12-01"
        Then the trip "Ria by boat" is listed with:
            | company         | Company A            |
            | vehicle type    | MOLICEIRO            |
            | departure point | Hub Ria              |
            | start time      | 2026-12-01T10:00:00Z |
            | duration        | 60 minutes           |
            | price           | 15.00                |
            | seats left      | 15                   |

    # AC1
    Scenario: Without filters, all upcoming trips are listed
        When I search trips without filters
        Then only these trips are listed: Ria by boat, Old town ride, City train tour, Beach tuk-tuk

    # AC2
    Scenario: No results
        When no trip matches my filters
        Then I get an empty list with a "no trips found" message, not an error

    # AC3
    @BR12
    Scenario Outline: A cancelled or started trip isn't listed
        Given a trip is <state>
        When I search trips without filters
        Then this trip is not listed

        Examples:
            | state       |
            | CANCELLED   |
            | IN_PROGRESS |
            | COMPLETED   |

    # AC3
    @BR12 @Boundary
    Scenario Outline: Trips less than 30min from departure aren't listed
        Given a trip departs in <time>
        When I search trips without filters
        Then this trip is <result>

        Examples:
            | time     | result     |
            | 00:29:59 | not listed |
            | 00:30:00 | listed     |
            | 00:30:01 | listed     |

    # AC3
    Scenario: Trips with 0 seats left are shown as full and cannot be selected
        Given a trip has 0 seats left
        When I search trips without filters
        Then this trip is listed as full
        And it cannot be selected

    # AC4
    Scenario Outline: Invalid filters
        When I search trips by <filter> "<value>"
        Then the request is refused with a 400 and a clear message

        Examples:
            | filter          | value        |
            | date            | 2026-13-45   |
            | date            | tomorrow     |
            | vehicle type    | SPACESHIP    |
            | company         | not-an-id    |
            | departure point | not-an-id    |
