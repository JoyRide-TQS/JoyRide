@SCRUM-70
Feature: Define rules of use: maximum durations, vehicles per hub, opening hours, prices
    As an Operator,
    I want to define rules of use for the services/trips: maximum duration, vehicles per hub, opening hours, prices,
    duration, …
    So that the tourists can book without any complications and concurrency.

    # Times are in Lisbon time (GMT in December). Kart rentals do not exist yet: the rules apply to trips.
    Background:
        Given it is "2026-12-01T09:00:00Z"

    # AC1
    Scenario: Default rules for a new company
        Given the company "Ria Nova" was just registered with its first operator
        And I am logged in as an operator of "Ria Nova"
        When I open the rules of use
        Then I see the rules of use:
            | minimum trip duration | 30 min |
            | maximum trip duration | 8 h    |
            | booking cutoff        | 30 min |
            | payment hold time     | 15 min |
            | minimum energy level  | 30%    |
            | turnaround gap        | 15 min |

    # AC2
    @BR31
    Scenario: Define a hub's opening hours
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Centro" with a maximum of 10 vehicles, open from "08:00" to "20:00"
        When I change the opening hours of the hub "Aveiro Centro" to "09:00" to "19:00"
        Then the hub "Aveiro Centro" is open from "09:00" to "19:00"

    # AC3 (agreed with the PO: only equal times are refused; a closing time earlier than the opening time is after
    # midnight, BR31)
    @BR31 @SCRUM-50
    Scenario: Refuse invalid opening hours
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Centro" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        When I change the opening hours of the hub "Aveiro Centro" to "10:00" to "10:00"
        Then the request is refused with 422 and the message "The opening time must be different from the closing time."
        And the hub "Aveiro Centro" is still open from "09:00" to "19:00"

    # AC3
    @BR31 @SCRUM-50
    Scenario: A closing time earlier than the opening time is after midnight
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Centro" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        When I change the opening hours of the hub "Aveiro Centro" to "18:00" to "02:00"
        Then the hub "Aveiro Centro" is open from "18:00" to "02:00"

    # AC4
    @BR4
    Scenario: Define the maximum number of vehicles per hub
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Centro" with a maximum of 8 vehicles, open from "09:00" to "19:00"
        And the hub "Aveiro Centro" stores 6 vehicles
        When I change the maximum number of vehicles of the hub "Aveiro Centro" to 10
        Then the hub "Aveiro Centro" shows 6/10 vehicles

    # AC5
    @BR4 @SCRUM-50
    Scenario Outline: Refuse a maximum below the vehicles already at the hub
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Centro" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And the hub "Aveiro Centro" stores <stored> vehicles
        When I change the maximum number of vehicles of the hub "Aveiro Centro" to <maximum>
        Then the request is refused with 422 and the message "The hub already stores <stored> vehicles, so its maximum cannot be lower than <stored>."
        And the hub "Aveiro Centro" still has a maximum of 10 vehicles

        Examples:
            | stored | maximum |
            | 6      | 5       |
            | 8      | 7       |

    # AC6 (the hub's maximum when registering a vehicle) is checked in vehicle_registration.feature, in a scenario
    # also tagged @SCRUM-70.

    # AC7
    Scenario: Define minimum and maximum trip duration
        Given I am logged in as an operator of "Company A"
        When I set the minimum trip duration to 45 min and the maximum to 6 h
        Then my company's rules have a minimum trip duration of 45 min and a maximum of 6 h

    # AC7
    @BR31
    Scenario Outline: Refuse invalid trip durations
        Given I am logged in as an operator of "Company A"
        When I set the minimum trip duration to <minimum> min and the maximum to 8 h
        Then the request is refused with a validation error
        And my company's rules have a minimum trip duration of 30 min and a maximum of 8 h

        Examples:
            | minimum |
            | 0       |
            | -5      |
            | 481     |

    # AC8
    Scenario Outline: Enforce trip duration when creating a trip
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Centro" with a maximum of 10 vehicles, open from "08:00" to "20:00"
        When I create a trip from the hub "Aveiro Centro" on "2026-12-02" from "<start>" to "<end>"
        Then the trip is <result>

        Examples:
            | start | end   | result                                           |
            | 10:00 | 10:29 | refused because its duration is outside the range |
            | 10:00 | 18:01 | refused because its duration is outside the range |
            | 10:00 | 10:30 | created                                          |
            | 10:00 | 18:00 | created                                          |

    # AC9
    @BR31
    Scenario Outline: Trips must fit within the departure hub's opening hours
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Centro" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        When I create a trip from the hub "Aveiro Centro" on "2026-12-02" from "<start>" to "<end>"
        Then the trip is <result>

        Examples:
            | start | end   | result                                          |
            | 17:00 | 19:00 | created                                         |
            | 17:00 | 19:01 | refused because it is outside the opening hours |
            | 08:59 | 10:00 | refused because it is outside the opening hours |

    # AC10
    Scenario: Define prices
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Centro" with a maximum of 10 vehicles, open from "08:00" to "20:00"
        And my company has the bookable trip "Salt pans" tomorrow at 10:00 from "Aveiro Centro" at 12.00 per seat
        When I set the price of the trip "Salt pans" to 15.00
        Then tourists see the trip "Salt pans" at 15.00 when they search and book

    # AC10
    @BR31
    Scenario: A negative price is refused
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Centro" with a maximum of 10 vehicles, open from "08:00" to "20:00"
        And my company has the bookable trip "Salt pans" tomorrow at 10:00 from "Aveiro Centro" at 12.00 per seat
        And I have set the price of the trip "Salt pans" to 15.00
        When I set the price of the trip "Salt pans" to -0.01
        Then the request is refused with 400
        And the trip "Salt pans" still costs 15.00

    # AC11
    @BR7 @BR8 @BR12 @BR15
    Scenario: Define booking cutoff, payment hold time, minimum energy level and turnaround gap
        Given I am logged in as an operator of "Company A"
        When I set the booking cutoff to 45 min, the payment hold time to 10 min, the minimum energy level to 40% and the turnaround gap to 20 min
        Then my company's rules have a booking cutoff of 45 min, a payment hold time of 10 min, a minimum energy level of 40% and a turnaround gap of 20 min

    # AC11
    @BR7 @BR8 @BR12 @BR15
    Scenario: The rules are used for new bookings and assignments
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Centro" with a maximum of 10 vehicles, open from "08:00" to "20:00"
        When I set the booking cutoff to 45 min, the payment hold time to 10 min, the minimum energy level to 40% and the turnaround gap to 20 min
        Then a tourist cannot book a trip of my company that leaves in 40 minutes
        And a tourist's new booking on a trip of my company has 10 minutes to pay
        And an electric vehicle with 35% energy cannot be assigned to a trip of my company
        And a vehicle cannot be assigned to a trip that starts 15 minutes after its previous trip ends

    # AC11
    @BR31
    Scenario Outline: Refuse invalid times and energy levels
        Given I am logged in as an operator of "Company A"
        When I set the <rule> to <value>
        Then the request is refused with a validation error

        Examples:
            | rule                 | value  |
            | booking cutoff       | -1     |
            | payment hold time    | -1     |
            | turnaround gap       | -1     |
            | minimum energy level | -1     |
            | minimum energy level | 101    |

    # AC12
    @BR31
    Scenario: Changes apply only to new bookings
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Centro" with a maximum of 10 vehicles, open from "08:00" to "20:00"
        And my company has the bookable trip "Salt pans" tomorrow at 10:00 from "Aveiro Centro" at 15.00 per seat
        And a tourist has a confirmed booking of 1 seat on the trip "Salt pans" at 15.00
        When I set the price of the trip "Salt pans" to 20.00
        Then the existing booking keeps its price of 15.00
        And a new booking of 1 seat on the trip "Salt pans" is charged 20.00

    # AC13
    @BR31
    Scenario: Warn about scheduled trips affected by new opening hours
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Centro" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And my company has the bookable trip "Sunset" tomorrow at 18:00 from "Aveiro Centro" at 15.00 per seat
        And a tourist has a confirmed booking of 1 seat on the trip "Sunset" at 15.00
        When I change the opening hours of the hub "Aveiro Centro" to "09:00" to "18:30"
        Then the hub "Aveiro Centro" is open from "09:00" to "18:30"
        And I am warned that the scheduled trip "Sunset" is outside the new hours
        And the trip "Sunset" stays SCHEDULED with its booking unchanged

    # AC14
    @BR3
    Scenario: Operators can only manage their own company's rules
        Given I am logged in as an operator of "Company A"
        And the rules of use of "Company B" have a booking cutoff of 60 min
        When I set the booking cutoff to 45 min, the payment hold time to 10 min, the minimum energy level to 40% and the turnaround gap to 20 min
        Then the rules of use of "Company B" still have a booking cutoff of 60 min

    # AC14 (viewing another company's hub is checked in hub_management.feature, in a scenario also tagged @SCRUM-70)
    @BR3
    Scenario: Operators cannot change the opening hours of another company's hub
        Given I am logged in as an operator of "Company A"
        And "Company B" has a hub "Hub B" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        When I change the opening hours of the hub "Hub B" to "10:00" to "18:00"
        Then the request is refused with 403
        And the hub "Hub B" is still open from "09:00" to "19:00"
