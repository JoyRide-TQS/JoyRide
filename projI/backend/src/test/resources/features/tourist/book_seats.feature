@SCRUM-59
Feature: Book seats on a trip
    As a tourist,
    I want to book seats on a trip,
    So that my spot is reserved on the day of the tour.

    Background:
        Given it is "2026-12-01T09:00:00Z"
        And I am logged in as a tourist

    # AC1
    Scenario Outline: Successful booking
        Given a trip with <x> seats left at <price> per seat
        When I book <seats> seats
        Then a booking is created as PENDING_PAYMENT with a price of <total>
        And the trip shows <left> seats left

        Examples:
            | x  | price | seats | total | left |
            | 10 | 15.00 | 2     | 30.00 | 8    |
            | 2  | 8.50  | 2     | 17.00 | 0    |

    # AC2
    @BR11 @Boundary
    Scenario Outline: Seat limits
        Given a trip with <x> seats left
        When I book <seats> seats
        Then the booking is <result>

        Examples:
            | x | seats | result  |
            | 4 | 0     | refused |
            | 4 | 4     | created |
            | 4 | 5     | refused |

    # AC3
    @BR12 @Boundary
    Scenario Outline: Booking cutoff
        Given a trip with 4 seats left that departs in <time>
        When I book 2 seats
        Then the booking is <result>

        Examples:
            | time     | result  |
            | 00:29:59 | refused |
            | 00:30:00 | created |

    # AC4
    @BR11
    Scenario: Last seat, two tourists at the same time
        Given a trip with 1 seat left
        When two tourists book the last seat at the same time
        Then exactly one booking succeeds and the other is refused with "no seats left"

    # AC5
    @BR15 @Boundary
    Scenario: Unpaid booking expires
        Given a trip with 6 seats left
        And I booked 2 seats on this trip
        Then I have 15 minutes to pay the booking
        And at 15:00 the seats are still held
        And at 15:01 the booking is EXPIRED and the seats are released

    # AC6
    @BR33 @Boundary
    Scenario Outline: Each vehicle type has a limit of seats per person
        Given a <vehicle type> trip with 12 seats left
        When I book <seats> seats
        Then the booking is <result>

        Examples:
            | vehicle type  | seats | result  |
            | TUKTUK        | 4     | created |
            | TUKTUK        | 5     | refused |
            | MOLICEIRO     | 10    | created |
            | MOLICEIRO     | 11    | refused |
            | TOURIST_TRAIN | 10    | created |
            | TOURIST_TRAIN | 11    | refused |
            | KART          | 8     | created |
            | KART          | 9     | refused |

    # AC7
    Scenario: One tourist has at most one PENDING_PAYMENT booking per trip
        Given a trip with 6 seats left
        And I booked 2 seats on this trip
        When I book 1 seat
        Then the booking is refused
        And I have exactly one PENDING_PAYMENT booking for this trip

    # AC7
    @BR15
    Scenario: Add seats to my unpaid booking instead
        Given a trip with 6 seats left at 15.00 per seat
        And I booked 2 seats on this trip
        And 5 minutes have passed
        When I add 1 seat to my booking
        Then my booking has 3 seats, is PENDING_PAYMENT and costs 45.00
        And the time to pay it has not changed
        And the trip shows 3 seats left

    # AC7
    @BR11 @BR33 @Boundary
    Scenario Outline: Added seats stay within the limits
        Given a <vehicle type> trip with <x> seats left
        And I booked 2 seats on this trip
        When I add <added> seats to my booking
        Then the change is <result>

        Examples:
            | vehicle type | x  | added | result   |
            | TUKTUK       | 12 | 2     | accepted |
            | TUKTUK       | 12 | 3     | refused  |
            | MOLICEIRO    | 3  | 1     | accepted |
            | MOLICEIRO    | 3  | 2     | refused  |

    # AC7
    Scenario: A paid booking cannot get more seats
        Given a trip with 6 seats left
        And I booked 2 seats on this trip
        And I paid it
        When I add 1 seat to my booking
        Then the change is refused
        And my booking still has 2 seats
