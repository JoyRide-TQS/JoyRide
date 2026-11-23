@SCRUM-51 @BR5
Feature: Activate, deactivate and change a vehicle's state
    As an Operator,
    I want to change a vehicle's state to: inactive, available, reserved, in_use, maintenance or retired,
    So that the state in the app reflects the state of the vehicle at the moment.

    # AC1
    Scenario: Activate a vehicle
        Given I am logged in as an operator
        And my company has a vehicle in INACTIVE state
        When I activate the vehicle
        Then its state changes to AVAILABLE
        And the new state appears on my fleet dashboard

    # AC2
    Scenario: Deactivate a vehicle
        Given I am logged in as an operator
        And my company has a vehicle in AVAILABLE state
        When I deactivate the vehicle
        Then its state changes to INACTIVE
        And the new state appears on my fleet dashboard

    # AC3
    Scenario Outline: Cannot deactivate a vehicle that is not available
        Given I am logged in as an operator
        And my company has a vehicle in <state> state
        When I try to deactivate the vehicle
        Then the change is refused with a message explaining why
        And the vehicle keeps its current state

        Examples:
            | state       |
            | RESERVED    |
            | IN_USE      |
            | MAINTENANCE |

    # AC4, AC5 changed by SCRUM-66 (agreed with the PO): only opening a maintenance ticket puts a vehicle into
    # maintenance, so an operator can't set it by hand
    Scenario Outline: Cannot put a vehicle into maintenance by hand
        Given I am logged in as an operator
        And my company has a vehicle in <state> state
        When I try to change its state to MAINTENANCE
        Then the change is refused with a message saying "Only opening a maintenance ticket puts a vehicle into maintenance."
        And the vehicle keeps its current state

        Examples:
            | state     |
            | AVAILABLE |
            | RESERVED  |
            | INACTIVE  |

    # AC6, AC7 changed by SCRUM-67 (agreed with the PO): a vehicle leaves maintenance only when its maintenance
    # tickets are closed or cancelled, never by hand
    Scenario: Cannot return a vehicle from maintenance by hand
        Given I am logged in as an operator
        And my company has a vehicle in MAINTENANCE state with no open maintenance ticket
        When I try to change its state to AVAILABLE
        Then the change is refused with a message saying "A vehicle leaves maintenance only when its maintenance tickets are closed or cancelled."
        And the vehicle stays MAINTENANCE

    # AC8
    Scenario: Retire an inactive vehicle
        Given I am logged in as an operator
        And my company has a vehicle in INACTIVE state
        When I retire the vehicle
        Then its state changes to RETIRED
        And the new state appears on my fleet dashboard

    # AC8 changed by SCRUM-67: a vehicle in maintenance is retired by closing its ticket as not repairable
    Scenario: Cannot retire a vehicle in maintenance by hand
        Given I am logged in as an operator
        And my company has a vehicle in MAINTENANCE state and marked as not repairable
        When I try to change its state to RETIRED
        Then the change is refused with a message saying "A vehicle leaves maintenance only when its maintenance tickets are closed or cancelled."
        And the vehicle stays MAINTENANCE

    # AC9
    Scenario Outline: A retired vehicle cannot change state
        Given I am logged in as an operator
        And my company has a vehicle in RETIRED state
        When I try to change its state to <state>
        Then the change is refused with a message saying "A retired vehicle can't change state."
        And the vehicle stays RETIRED

        Examples:
            | state       |
            | INACTIVE    |
            | AVAILABLE   |
            | RESERVED    |
            | IN_USE      |
            | MAINTENANCE |

    # AC10
    Scenario Outline: Cannot set RESERVED or IN_USE by hand
        Given I am logged in as an operator
        And my company has a vehicle in <current> state
        When I try to change its state to <state>
        Then the change is refused with a message saying "Only bookings, trips and rentals set the RESERVED and IN_USE states."
        And the vehicle keeps its current state

        Examples:
            | current     | state    |
            | INACTIVE    | RESERVED |
            | INACTIVE    | IN_USE   |
            | AVAILABLE   | RESERVED |
            | AVAILABLE   | IN_USE   |
            | RESERVED    | RESERVED |
            | RESERVED    | IN_USE   |
            | MAINTENANCE | RESERVED |
            | MAINTENANCE | IN_USE   |

    # AC11
    Scenario Outline: Cannot change the state of an in-use vehicle
        Given I am logged in as an operator
        And my company has a vehicle in IN_USE state
        When I try to change its state to <state>
        Then the change is refused with a message saying "The vehicle is in use, so its state can't be changed until the use ends."
        And the vehicle stays IN_USE

        Examples:
            | state       |
            | INACTIVE    |
            | AVAILABLE   |
            | RESERVED    |
            | MAINTENANCE |
            | RETIRED     |

    # AC12
    @BR3
    Scenario: Cannot change another company's vehicle
        Given I am logged in as an operator of "Company A"
        And "Company B" has a vehicle in AVAILABLE state
        When I try to change the state of "Company B"'s vehicle
        Then the request is refused with 403
        And the vehicle keeps its current state
