@SCRUM-72
Feature: Dashboard to see revenue by trip, vehicle and day
    As an Operator,
    I want to view revenue broken down by trip, vehicle, and day,
    So that I can analyze performance and identify which trips, vehicles, and days generate the most revenue.

    # Revenue is the company's part of the payments confirmed online minus the refunds made, each counted on its own
    # day in Lisbon time. Kart rentals, deposits, overtime charges and recording cash payments do not exist yet: the
    # parts of AC3 and AC7 about them, and AC8, get their scenarios with those stories.
    # Today is 1 December 2026 (Lisbon is on GMT in winter); the last 30 days run from 2 November.
    Background:
        Given it is "2026-12-01T10:00:00Z"
        And I am logged in as an operator
        And my company runs these trips:
            | trip             | from          | to          | start                | vehicle | type      |
            | Canal tour       | Canal Central | Costa Nova  | 2026-11-25T10:00:00Z | BOAT-01 | MOLICEIRO |
            | Lagoon at sunset | Canal Central | São Jacinto | 2026-11-26T17:30:00Z | BOAT-02 | MOLICEIRO |
            | Old town         | Rossio        | Sé          | 2026-11-27T14:00:00Z | TUK-01  | TUKTUK    |

    # AC1
    @BR32
    Scenario: View revenue by day
        Given a booking of 20.00€ for "Canal tour" was paid on "2026-11-20"
        And a booking of 15.00€ for "Old town" was paid on "2026-11-20"
        And a booking of 30.00€ for "Lagoon at sunset" was paid on "2026-11-21"
        And a booking of 12.00€ for "Canal tour" was paid on "2026-11-21"
        And it was refunded 12.00€ on "2026-11-21"
        When I open the revenue dashboard
        Then the revenue by day is:
            | day        | received | refunded | revenue |
            | 2026-11-20 | 35.00    | 0.00     | 35.00   |
            | 2026-11-21 | 42.00    | 12.00    | 30.00   |
        And the total revenue is 65.00€

    # AC2
    Scenario: View revenue by trip
        Given a booking of 15.00€ for "Canal tour" was paid on "2026-11-20"
        And a booking of 15.00€ for "Canal tour" was paid on "2026-11-21"
        And a booking of 45.00€ for "Lagoon at sunset" was paid on "2026-11-21"
        And a booking of 9.00€ for "Old town" was paid on "2026-11-22"
        When I open the revenue dashboard
        Then the revenue by trip is:
            | trip             | from          | to          | date       | departure | revenue |
            | Lagoon at sunset | Canal Central | São Jacinto | 2026-11-26 | 17:30     | 45.00   |
            | Canal tour       | Canal Central | Costa Nova  | 2026-11-25 | 10:00     | 30.00   |
            | Old town         | Rossio        | Sé          | 2026-11-27 | 14:00     | 9.00    |

    # AC3 (trip bookings; kart rentals, overtime charges and deposits do not exist yet)
    Scenario: View revenue by vehicle
        Given a booking of 15.00€ for "Canal tour" was paid on "2026-11-20"
        And a booking of 10.00€ for "Lagoon at sunset" was paid on "2026-11-20"
        And a booking of 40.00€ for "Old town" was paid on "2026-11-21"
        And a booking of 15.00€ for "Canal tour" was paid on "2026-11-22"
        When I open the revenue dashboard
        Then the revenue by vehicle is:
            | vehicle | type      | revenue |
            | TUK-01  | TUKTUK    | 40.00   |
            | BOAT-01 | MOLICEIRO | 30.00   |
            | BOAT-02 | MOLICEIRO | 10.00   |

    # AC4
    Scenario: Without a period, the last 30 days are shown
        Given a booking of 11.00€ for "Canal tour" was paid on "2026-11-01"
        And a booking of 13.00€ for "Canal tour" was paid on "2026-11-02"
        And a booking of 17.00€ for "Old town" was paid on "2026-12-01"
        When I open the revenue dashboard
        Then the period shown is from "2026-11-02" to "2026-12-01"
        And the total revenue is 30.00€

    # AC4
    Scenario: Filter by date range, both days included
        Given a booking of 1.00€ for "Canal tour" was paid on "2026-11-09"
        And a booking of 2.00€ for "Canal tour" was paid on "2026-11-10"
        And a booking of 4.00€ for "Old town" was paid on "2026-11-12"
        And a booking of 8.00€ for "Old town" was paid on "2026-11-13"
        When I open the revenue dashboard from "2026-11-10" to "2026-11-12"
        Then the period shown is from "2026-11-10" to "2026-11-12"
        And the revenue by day is:
            | day        | revenue |
            | 2026-11-10 | 2.00    |
            | 2026-11-12 | 4.00    |
        And the total revenue is 6.00€

    # AC4
    Scenario: A start date after the end date is refused
        When I open the revenue dashboard from "2026-11-13" to "2026-11-12"
        Then the request is refused with 422 and the message "The start date must not be after the end date."

    # AC5
    @BR32
    Scenario: Days follow Lisbon time
        Given a booking of 10.00€ for "Canal tour" was paid on "2026-07-14" at "23:59" Lisbon time
        And a booking of 12.00€ for "Canal tour" was paid on "2026-07-15" at "00:01" Lisbon time
        When I open the revenue dashboard from "2026-07-01" to "2026-07-31"
        Then the revenue by day is:
            | day        | revenue |
            | 2026-07-14 | 10.00   |
            | 2026-07-15 | 12.00   |

    # AC6
    @BR32
    Scenario: Refunds are subtracted on the day they are made
        Given a booking of 20.00€ for "Canal tour" was paid on "2026-11-10"
        And it was refunded 10.00€ on "2026-11-12"
        When I open the revenue dashboard
        Then the revenue by day is:
            | day        | received | refunded | revenue |
            | 2026-11-10 | 20.00    | 0.00     | 20.00   |
            | 2026-11-12 | 0.00     | 10.00    | -10.00  |
        And the revenue by trip is:
            | trip       | revenue |
            | Canal tour | 10.00   |

    # AC7 (paying in person and recording cash do not exist yet)
    @BR32
    Scenario Outline: Only confirmed money counts
        Given a booking of 20.00€ for "Canal tour" was paid on "2026-11-20"
        And an unpaid booking of 30.00€ for "Canal tour" is <state>
        When I open the revenue dashboard
        Then the total revenue is 20.00€

        Examples:
            | state           |
            | PENDING_PAYMENT |
            | EXPIRED         |

    # AC9
    @BR25
    Scenario: Itinerary payments show only my company's share
        Given the company "Other Company" runs the trip "Their lagoon tour" with the vehicle "THEIRS-01"
        And a tourist paid on "2026-11-20" one itinerary of:
            | trip              | price |
            | Canal tour        | 12.00 |
            | Their lagoon tour | 30.00 |
            | Old town          | 8.00  |
        When I open the revenue dashboard
        Then the total revenue is 20.00€
        And the revenue by trip is:
            | trip       | revenue |
            | Canal tour | 12.00   |
            | Old town   | 8.00    |
        And the revenue by vehicle is:
            | vehicle | revenue |
            | BOAT-01 | 12.00   |
            | TUK-01  | 8.00    |

    # AC10
    @BR3
    Scenario: Operators see only their own company's revenue
        Given the company "Other Company" runs the trip "Their lagoon tour" with the vehicle "THEIRS-01"
        And a booking of 25.00€ for "Canal tour" was paid on "2026-11-20"
        And a booking of 40.00€ for "Their lagoon tour" was paid on "2026-11-20"
        When I open the revenue dashboard
        Then the revenue by trip is:
            | trip       | revenue |
            | Canal tour | 25.00   |
        And the total revenue is 25.00€

    # AC10
    @BR3
    Scenario: Another company's revenue is refused through the API
        Given the company "Other Company" runs the trip "Their lagoon tour" with the vehicle "THEIRS-01"
        And a booking of 40.00€ for "Their lagoon tour" was paid on "2026-11-20"
        When I request the revenue of "Other Company" through the API
        Then the request is refused with 403
        And no revenue is shown

    # AC11
    Scenario: No revenue in the period
        Given a booking of 20.00€ for "Canal tour" was paid on "2026-10-01"
        When I open the revenue dashboard
        Then the total revenue is 0.00€
        And there is no revenue for that period
