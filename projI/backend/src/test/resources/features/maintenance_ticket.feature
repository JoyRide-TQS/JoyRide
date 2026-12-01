@SCRUM-66
Feature: Open a maintenance ticket with an SLA deadline
    As an Operator,
    I want to open a maintenance ticket with a deadline for a damaged vehicle,
    So that its status changes to UNDER_MAINTENANCE, making it unavailable for trips until the ticket is resolved

    # AC1
    @BR5 @BR29
    Scenario: Open a maintenance ticket for an available vehicle
        Given I am logged in as an operator
        And my company has a vehicle in the state AVAILABLE
        When I open a maintenance ticket for that vehicle with title, description and priority
        Then the ticket is created in the state OPEN, linked to the vehicle and to my company
        And its SLA deadline is set from the opening time and the priority
        And the vehicle's state changes to UNDER_MAINTENANCE
        And the ticket appears in my company's list of open tickets

    # AC2
    @BR29
    Scenario Outline: SLA deadline depends on priority
        Given I am logged in as an operator
        And my company has a vehicle in the state AVAILABLE
        When I open a maintenance ticket for that vehicle with priority <priority> at 10:00
        Then the ticket's SLA deadline is <deadline>

        Examples:
            | priority | deadline                |
            | HIGH     | 14:00 the same day      |
            | MEDIUM   | 10:00 the next day      |
            | LOW      | 10:00 three days later  |

    # AC3
    @BR5
    Scenario: Open a ticket for a reserved vehicle
        Given I am logged in as an operator
        And my company has a vehicle in the state RESERVED
        When I open a maintenance ticket for that vehicle with title, description and priority
        Then the ticket is created in the state OPEN
        And the vehicle's state changes to UNDER_MAINTENANCE

    # AC4 (the search for available karts is left out, agreed with the PO: there is no vehicle search yet)
    @BR7
    Scenario: A vehicle under maintenance can't be used
        Given I am logged in as an operator
        And my company has a vehicle in the state UNDER_MAINTENANCE
        When I try to assign it to a trip
        Then the vehicle can't be assigned to the trip

    # AC5
    @BR5
    Scenario: Open another ticket for a vehicle already under maintenance
        Given I am logged in as an operator
        And my company has a vehicle in the state UNDER_MAINTENANCE with an open ticket
        When I open another maintenance ticket for that vehicle
        Then the new ticket is created in the state OPEN
        And the vehicle stays UNDER_MAINTENANCE

    # AC6
    @BR5
    Scenario Outline: Vehicle in a state that doesn't allow a ticket
        Given I am logged in as an operator
        And my company has a vehicle in the state <state>
        When I try to open a maintenance ticket for that vehicle
        Then the request is refused with a 422 and a clear message
        And no ticket is created
        And the vehicle stays <state>

        Examples:
            | state    |
            | IN_USE   |
            | INACTIVE |
            | RETIRED  |

    # AC7
    @BR3
    Scenario: Vehicle from another company
        Given I am logged in as an operator
        And a vehicle belongs to a different company
        When I try to open a maintenance ticket for that vehicle
        Then the request is refused with 403
        And no ticket is created
        And the vehicle's state is unchanged

    # AC8
    Scenario Outline: Missing required fields
        Given I am logged in as an operator
        And my company has a vehicle in the state AVAILABLE
        When I try to open a maintenance ticket without <field>
        Then the request is refused with a validation error
        And no ticket is created
        And the vehicle stays AVAILABLE

        Examples:
            | field      |
            | a title    |
            | a priority |
