@SCRUM-60
Feature: Build and book an itinerary with several trips, from one or several companies
    As a Tourist,
    I want to build and book an itinerary with multiple trips, across different companies,
    So that I go on trips that I can organize and manage my favorites experiences, all in one place.

    Background:
        Given it is "2026-12-01T09:00:00Z"
        And I am logged in as a tourist
        And these trips are scheduled:
            | title           | company       | vehicle type  | start                | end                  | price | seats left |
            | Morning canal   | Ria Tours     | MOLICEIRO     | 2026-12-02T09:00:00Z | 2026-12-02T10:00:00Z | 15.00 | 10         |
            | Late canal      | Ria Tours     | MOLICEIRO     | 2026-12-02T09:30:00Z | 2026-12-02T10:30:00Z | 15.00 | 10         |
            | Old town tuktuk | Tuk Aveiro    | TUKTUK        | 2026-12-02T11:00:00Z | 2026-12-02T12:00:00Z | 20.00 | 12         |
            | Beach train     | Costa Nova Go | TOURIST_TRAIN | 2026-12-02T14:00:00Z | 2026-12-02T15:30:00Z | 8.00  | 10         |
            | Small canal     | Ria Tours     | MOLICEIRO     | 2026-12-02T17:00:00Z | 2026-12-02T18:00:00Z | 12.00 | 3          |

    # AC1
    Scenario: Build an itinerary with trips from several companies
        Given I start an itinerary for 2 people
        When I add the trips "Beach train", "Morning canal" and "Old town tuktuk"
        Then my itinerary lists "Morning canal", "Old town tuktuk" and "Beach train" in this order
        And its total price is 86.00

    # AC2
    @BR13
    Scenario: Overlapping trips are refused
        Given my itinerary for 2 people has the trip "Morning canal"
        When I add a trip that starts 1 second before "Morning canal" ends
        Then the trip is refused with "overlaps"
        And my itinerary has 1 trip

    # AC3
    @BR13 @Boundary
    Scenario Outline: At least 15 minutes between two trips
        Given my itinerary for 2 people has the trip "Morning canal"
        When I add a trip that starts <gap> after "Morning canal" ends
        Then the trip is <result>

        Examples:
            | gap      | result  |
            | 00:14:59 | refused |
            | 00:15:00 | added   |

    # AC4
    @BR13 @Boundary
    Scenario Outline: At most 10 trips
        Given my itinerary for 1 person has <trips> trips, one after another
        When I add another trip
        Then the trip is <result>

        Examples:
            | trips | result  |
            | 9     | added   |
            | 10    | refused |

    # AC5
    @BR14
    Scenario: The itinerary is booked all or nothing
        Given my itinerary for 2 people has the trips "Morning canal", "Old town tuktuk" and "Beach train"
        And only 1 seat is left on "Beach train"
        When I book the itinerary
        Then the itinerary booking is refused
        And none of my itinerary's trips is booked
        And "Morning canal" has 10 seats left
        And "Old town tuktuk" has 12 seats left

    # AC6
    @BR14 @BR15
    Scenario: Book the itinerary
        Given my itinerary for 2 people has the trips "Morning canal", "Old town tuktuk" and "Beach train"
        When I book the itinerary
        Then my itinerary is BOOKED
        And each of its trips has one PENDING_PAYMENT booking of 2 seats, with 15 minutes to pay
        And "Morning canal" has 8 seats left
        And "Old town tuktuk" has 10 seats left
        And "Beach train" has 8 seats left

    # AC7
    @BR11 @BR33 @Boundary
    Scenario Outline: The group must fit each trip
        Given I start an itinerary for <group> people
        When I add the trip "<trip>"
        Then the trip is <result>

        Examples:
            | trip            | group | result  |
            | Small canal     | 3     | added   |
            | Small canal     | 4     | refused |
            | Old town tuktuk | 4     | added   |
            | Old town tuktuk | 5     | refused |

    # AC7
    @BR11 @BR33 @Boundary
    Scenario Outline: A new group size must fit every trip
        Given my itinerary for 2 people has the trips "Old town tuktuk" and "Small canal"
        When I change my itinerary to <group> people
        Then the new group size is <result>

        Examples:
            | group | result   |
            | 3     | accepted |
            | 4     | refused  |

    # AC8
    @BR13 @Boundary
    Scenario Outline: An itinerary spans at most 5 days
        Given my itinerary for 1 person has the trip "Morning canal"
        When I add a trip on day <day> of my itinerary, at <time>
        Then the trip is <result>

        Examples:
            | day | time  | result  |
            | 5   | 22:00 | added   |
            | 6   | 00:30 | refused |

    # AC9
    Scenario: Remove a trip
        Given my itinerary for 2 people has the trips "Morning canal" and "Old town tuktuk"
        When I remove "Morning canal"
        Then my itinerary lists "Old town tuktuk" in this order
        And its total price is 40.00

    # AC9
    Scenario: Change the number of seats
        Given my itinerary for 2 people has the trips "Morning canal" and "Old town tuktuk"
        When I change my itinerary to 3 people
        Then the new group size is accepted
        And its total price is 105.00

    # AC9
    Scenario: Discard the itinerary
        Given my itinerary for 2 people has the trips "Morning canal" and "Old town tuktuk"
        When I discard the itinerary
        Then I have no draft itinerary

    # AC10
    Scenario Outline: A trip that is no longer available
        Given my itinerary for 2 people has the trips "Morning canal" and "Old town tuktuk"
        And <change>
        When I open my itinerary
        Then "Morning canal" is shown as <state>
        And booking the itinerary is refused

        Examples:
            | change                                    | state     |
            | "Morning canal" is cancelled              | CANCELLED |
            | it is 29 minutes before "Morning canal"   | CLOSED    |
            | only 1 seat is left on "Morning canal"    | FULL      |

    # AC10
    Scenario Outline: Resolve a trip that is no longer available
        Given my itinerary for 2 people has the trips "Morning canal" and "Old town tuktuk"
        And "Morning canal" is cancelled
        When I <choice>
        Then <outcome>

        Examples:
            | choice                                     | outcome                   |
            | substitute "Morning canal" by "Late canal" | I can book the itinerary  |
            | remove "Morning canal"                     | I can book the itinerary  |
            | discard the itinerary                      | I have no draft itinerary |

    # AC11
    Scenario: Start a new itinerary while a booked one waits for payment
        Given I booked an itinerary for 2 people with the trip "Morning canal"
        When I start an itinerary for 3 people
        Then a draft itinerary for 3 people is created
        And my booked itinerary is still BOOKED

    # AC11
    Scenario: One draft at a time
        Given I start an itinerary for 2 people
        When I start an itinerary for 3 people
        Then the request is refused with a 422 and a clear message
        And my draft itinerary is for 2 people
