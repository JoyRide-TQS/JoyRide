@SCRUM-55
Feature: Change or cancel a trip
    As an Operator,
    I want to reschedule or cancel a trip,
    So that I can handle unexpected events and issue refunds to tourists when necessary.

    Background:
        Given the companies "Company A" and "Company B" exist
        # Open until 22:00, so the new schedules below fit its opening hours (SCRUM-70 AC9)
        And "Company A" has a hub "Aveiro Hub" with a maximum of 10 vehicles, open from "09:00" to "22:00"
        And "Company B" has a hub "Porto Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And it is "2026-12-01T09:00:00Z"
        And "Company A" has a SCHEDULED trip "Ria at sunset" from the hub "Aveiro Hub", from "2026-12-02T16:00:00Z" to "2026-12-02T17:30:00Z", with 20 seats at 15.00 per seat

    # AC1
    Scenario: Change a trip's details
        Given I am logged in as an operator of "Company A"
        When I change the trip "Ria at sunset" to run from "2026-12-02T18:00:00Z" to "2026-12-02T20:30:00Z" with 25 seats at 18.50 per seat
        Then the trip "Ria at sunset" runs from "2026-12-02T18:00:00Z" to "2026-12-02T20:30:00Z" with 25 seats at 18.50 per seat
        And the trip "Ria at sunset" stays in the state SCHEDULED

    # AC2
    @BR10
    Scenario: Capacity cannot drop below seats booked
        Given I am logged in as an operator of "Company A"
        And a tourist has a CONFIRMED booking of 6 seats on the trip "Ria at sunset", paid online
        And a tourist has a CONFIRMED booking of 4 seats on the trip "Ria at sunset", paid online
        When I change the trip "Ria at sunset" to run from "2026-12-02T16:00:00Z" to "2026-12-02T17:30:00Z" with 8 seats at 15.00 per seat
        Then the change is rejected
        And I am told the capacity cannot be lower than the 10 seats already booked

    # AC3
    Scenario: A price change does not affect existing bookings
        Given I am logged in as an operator of "Company A"
        And the trip "Ria at sunset" has the vehicle "BUS-01" and the driver "Ana Sample"
        And a tourist has a CONFIRMED booking of 2 seats on the trip "Ria at sunset", paid online
        When I change the trip "Ria at sunset" to run from "2026-12-02T16:00:00Z" to "2026-12-02T17:30:00Z" with 20 seats at 25.00 per seat
        Then the existing booking keeps the price of 30.00 it was made at
        And a new booking of 2 seats on the trip "Ria at sunset" costs 50.00

    # AC4
    Scenario: Reschedule a trip that has bookings
        Given I am logged in as an operator of "Company A"
        And a tourist has a CONFIRMED booking of 2 seats on the trip "Ria at sunset", paid online
        When I change the trip "Ria at sunset" to run from "2026-12-02T18:00:00Z" to "2026-12-02T19:30:00Z" with 20 seats at 15.00 per seat
        Then the booking remains CONFIRMED
        And the tourist is notified of the new schedule
        And the tourist can cancel that booking with a full refund, whatever the usual cancellation rules

    # AC5
    @BR8
    Scenario Outline: Reschedule clashes with the assigned vehicle or driver
        Given I am logged in as an operator of "Company A"
        And the trip "Ria at sunset" has the vehicle "BUS-01" and the driver "Ana Sample"
        And the <resource> "<name>" also has the trip "Evening canal" from "2026-12-02T18:00:00Z" to "2026-12-02T19:00:00Z"
        When I change the trip "Ria at sunset" to run from "2026-12-02T17:30:00Z" to "2026-12-02T18:30:00Z" with 20 seats at 15.00 per seat
        Then the change is rejected
        And I am told that "<name>" is not available at that time

        Examples:
            | resource | name       |
            | vehicle  | BUS-01     |
            | driver   | Ana Sample |

    # AC6
    Scenario: Cancel a trip
        Given I am logged in as an operator of "Company A"
        And the trip "Ria at sunset" has the vehicle "BUS-01" and the driver "Ana Sample"
        When I cancel the trip "Ria at sunset"
        Then the trip "Ria at sunset" is in the state CANCELLED
        And the trip "Ria at sunset" no longer appears in tourists' trip search
        And the vehicle and driver of the trip "Ria at sunset" are no longer assigned for that time slot

    # AC7
    @BR17
    Scenario: Bookings paid online are refunded automatically
        Given a tourist has a CONFIRMED booking of 3 seats on the trip "Ria at sunset", paid online
        When the operator of "Company A" cancels the trip "Ria at sunset"
        Then the booking changes to the state CANCELLED
        And the tourist gets a full refund of 45.00 through Stripe
        And the tourist is notified of the cancellation and the refund

    # AC8
    @BR17
    Scenario Outline: Unpaid and pay-in-person bookings are cancelled without a refund
        Given a tourist has a <state> booking of 2 seats on the trip "Ria at sunset", <payment>
        When the operator of "Company A" cancels the trip "Ria at sunset"
        Then the booking changes to the state CANCELLED
        And no refund is issued
        And the tourist is notified of the cancellation

        Examples:
            | state           | payment        |
            | PENDING_PAYMENT | unpaid         |
            | CONFIRMED       | paid in person |

    # AC9
    @BR17
    Scenario: Cancelling a trip that belongs to an itinerary
        Given "Company B" has a SCHEDULED trip "Costa Nova by tuk-tuk" from the hub "Porto Hub", from "2026-12-02T19:00:00Z" to "2026-12-02T20:00:00Z", with 6 seats at 20.00 per seat
        And a tourist has an itinerary with CONFIRMED bookings, paid online, on the trips "Ria at sunset" and "Costa Nova by tuk-tuk"
        When the operator of "Company A" cancels the trip "Ria at sunset"
        Then only the tourist's booking for the trip "Ria at sunset" is cancelled and refunded
        And the tourist's booking for the trip "Costa Nova by tuk-tuk" stays CONFIRMED

    # AC10
    Scenario Outline: Only scheduled trips can be changed or cancelled
        Given I am logged in as an operator of "Company A"
        And the trip "Ria at sunset" has the state <state>
        When I try to <action> the trip "Ria at sunset"
        Then the request is refused with 422
        And the trip "Ria at sunset" stays as it was

        Examples:
            | state       | action |
            | IN_PROGRESS | change |
            | COMPLETED   | change |
            | CANCELLED   | change |
            | IN_PROGRESS | cancel |
            | COMPLETED   | cancel |
            | CANCELLED   | cancel |

    # AC11
    @BR3
    Scenario Outline: Trips of other companies are not accessible
        Given I am logged in as an operator of "Company B"
        When I try to <action> the trip "Ria at sunset"
        Then the request is refused with 403
        And the trip "Ria at sunset" stays as it was

        Examples:
            | action |
            | change |
            | cancel |
