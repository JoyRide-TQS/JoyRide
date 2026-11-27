@SCRUM-61
Feature: Cancel a booking of a trip, an itinerary or one trip of an itinerary
    As a Tourist,
    I want to cancel a single booking, an entire itinerary, or an individual trip within an itinerary,
    So that I can cancel my plans if something unexpected happens and receive a refund (according to the rules).

    Background:
        Given it is "2026-12-01T09:00:00Z"
        And I am logged in as a tourist

    # AC1
    @BR16
    Scenario Outline: Refund depends on time before departure
        Given a paid booking
        When I cancel <time> before the trip
        Then I am refunded <refund>

        Examples:
            | time      | refund |
            | 24h       | 100%   |
            | 23h 59min | 50%    |
            | 2h        | 50%    |
            | 1h 59min  | 0%     |

    # AC2
    @BR27
    Scenario: Refund never exceeds what was paid
        Given I paid 20€
        When I cancel the booking inside the time limit
        Then I am refunded the whole 20€
        And 20.01€ is refused

    # AC3: the itinerary is booked and paid, so its trips are CONFIRMED
    @BR16
    Scenario: Cancel one trip of a booked itinerary
        Given I have a booked itinerary with several trips
        When I cancel one trip
        Then only that trip is cancelled and refunded
        And the other trips stay CONFIRMED

    # AC3, before paying: a trip of an itinerary can be removed from the cart; the others are still paid in one step
    @BR14
    Scenario: Cancel one trip of an itinerary still in the cart
        Given I have an itinerary with several trips in my cart
        When I cancel one trip
        Then only that trip is cancelled, with no refund
        And I can still pay the other trips in one step

    # AC4: its trips leave 1h30, 23h and 31h after the cancellation, so 0%, 50% and 100% are refunded
    @BR16
    Scenario: Cancel the whole booked itinerary
        Given I have an itinerary with several trips
        When I cancel the itinerary
        Then every booking in it is cancelled and each is refunded by its own time rule

    # AC5
    Scenario: Cancel an unpaid booking trip
        Given a PENDING_PAYMENT booking
        When I cancel it
        Then it becomes CANCELLED with no refund and the seats are released

    # AC6
    Scenario Outline: Cancellation not allowed
        Given I have a booking <situation>
        When I try to cancel it
        Then it is refused

        Examples:
            | situation                      |
            | already cancelled              |
            | already completed              |
            | whose trip has already started |
