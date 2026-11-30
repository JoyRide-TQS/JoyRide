@SCRUM-51
Feature: Activate, deactivate and change a vehicle's state
    As an Operator,
    I want to change a vehicle's state to: inactive, available, reserved, in_use, maintenance or retired,
    So that the state in the app reflects the state of the vehicle at the moment.

    # AC1
    @BR5
    Scenario: Activate a vehicle
        Given I am logged in as an operator
        And my company has a vehicle in INACTIVE state
        When I activate the vehicle
        Then its state changes to AVAILABLE
        And the new state appears on my fleet dashboard

    # AC2
    @BR5
    Scenario: Deactivate a vehicle
        Given I am logged in as an operator
        And my company has a vehicle in AVAILABLE state
        When I deactivate the vehicle
        Then its state changes to INACTIVE
        And the new state appears on my fleet dashboard

    # AC3
    @BR5
    Scenario Outline: Cannot deactivate a vehicle that is not available
        Given I am logged in as an operator
        And my company has a vehicle in <state> state
        When I try to deactivate the vehicle
        Then the request is refused with a 422 and a clear message
        And the vehicle keeps its current state

        Examples:
            | state             |
            | RESERVED          |
            | IN_USE            |
            | UNDER_MAINTENANCE |

    # AC4, AC5 changed by SCRUM-66 (agreed with the PO): only opening a maintenance ticket puts a vehicle into
    # maintenance, so an operator can't set it by hand
    @BR5
    Scenario Outline: Cannot put a vehicle into maintenance by hand
        Given I am logged in as an operator
        And my company has a vehicle in <state> state
        When I try to change its state to UNDER_MAINTENANCE
        Then the request is refused with 422 and the message "Only opening a maintenance ticket puts a vehicle into maintenance."
        And the vehicle keeps its current state

        Examples:
            | state     |
            | AVAILABLE |
            | RESERVED  |
            | INACTIVE  |

    # AC6, AC7 and AC8, changed by SCRUM-67 (agreed with the PO): a vehicle leaves maintenance only when its maintenance
    # tickets are closed or cancelled, never by hand; it is retired by closing its ticket as not repairable
    @BR5
    Scenario Outline: A vehicle cannot leave maintenance by hand
        Given I am logged in as an operator
        And my company has a vehicle in UNDER_MAINTENANCE state <situation>
        When I try to change its state to <state>
        Then the request is refused with 422 and the message "A vehicle leaves maintenance only when its maintenance tickets are closed or cancelled."
        And the vehicle stays UNDER_MAINTENANCE

        Examples:
            | situation                       | state     |
            | with no open maintenance ticket | AVAILABLE |
            | and marked as not repairable    | RETIRED   |

    # AC8
    @BR5
    Scenario: Retire an inactive vehicle
        Given I am logged in as an operator
        And my company has a vehicle in INACTIVE state
        When I retire the vehicle
        Then its state changes to RETIRED
        And the new state appears on my fleet dashboard

    # AC9
    @BR5
    Scenario Outline: A retired vehicle cannot change state
        Given I am logged in as an operator
        And my company has a vehicle in RETIRED state
        When I try to change its state to <state>
        Then the request is refused with 422 and the message "A retired vehicle can't change state."
        And the vehicle stays RETIRED

        Examples:
            | state             |
            | INACTIVE          |
            | AVAILABLE         |
            | RESERVED          |
            | IN_USE            |
            | UNDER_MAINTENANCE |

    # AC10
    @BR5
    Scenario Outline: Cannot set RESERVED or IN_USE by hand
        Given I am logged in as an operator
        And my company has a vehicle in <current> state
        When I try to change its state to <state>
        Then the request is refused with 422 and the message "Only bookings, trips and rentals set the RESERVED and IN_USE states."
        And the vehicle keeps its current state

        Examples:
            | current           | state    |
            | INACTIVE          | RESERVED |
            | INACTIVE          | IN_USE   |
            | AVAILABLE         | RESERVED |
            | AVAILABLE         | IN_USE   |
            | RESERVED          | RESERVED |
            | RESERVED          | IN_USE   |
            | UNDER_MAINTENANCE | RESERVED |
            | UNDER_MAINTENANCE | IN_USE   |

    # AC11
    @BR5
    Scenario Outline: Cannot change the state of an in-use vehicle
        Given I am logged in as an operator
        And my company has a vehicle in IN_USE state
        When I try to change its state to <state>
        Then the request is refused with 422 and the message "The vehicle is in use, so its state can't be changed until the use ends."
        And the vehicle stays IN_USE

        Examples:
            | state             |
            | INACTIVE          |
            | AVAILABLE         |
            | RESERVED          |
            | UNDER_MAINTENANCE |
            | RETIRED           |

    # AC12
    @BR3 @BR5
    Scenario: Cannot change another company's vehicle
        Given I am logged in as an operator of "Company A"
        And "Company B" has a vehicle in AVAILABLE state
        When I try to change the state of "Company B"'s vehicle
        Then the request is refused with 403
        And the vehicle keeps its current state
