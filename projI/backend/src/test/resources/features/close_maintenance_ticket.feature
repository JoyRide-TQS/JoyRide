@SCRUM-67
Feature: Close a maintenance ticket
    As an Operator,
    I want to be able to close a maintenance ticket,
    So that when a vehicle is repaired, it becomes available.

    # AC1
    @BR30 @BR5
    Scenario: Close a repaired ticket
        Given I am logged in as an operator
        And my company has a maintenance ticket in state IN_PROGRESS for a vehicle in state UNDER_MAINTENANCE
        And the vehicle has no other open ticket
        When I close the ticket as repaired
        Then the ticket changes to CLOSED and its closing time is recorded
        And the vehicle changes to AVAILABLE

    # AC2 and AC3
    @BR30
    Scenario Outline: SLA result depends on the closing time
        Given I am logged in as an operator
        And my company has a ticket in state IN_PROGRESS with an SLA deadline of 14:00
        When I close the ticket at <closed at>
        Then the ticket changes to CLOSED
        And it is marked as SLA <result>

        Examples:
            | closed at | result   |
            | 14:00:00  | met      |
            | 14:00:01  | breached |

    # AC4
    @BR30
    Scenario: Vehicle with another open ticket stays under maintenance
        Given I am logged in as an operator
        And a vehicle of my company in state UNDER_MAINTENANCE has two open tickets
        When I close one of the tickets as repaired
        Then that ticket changes to CLOSED
        And the vehicle stays UNDER_MAINTENANCE

    # AC4
    @BR30 @BR5
    Scenario: Closing the last open ticket makes the vehicle available
        Given I am logged in as an operator
        And a vehicle of my company in state UNDER_MAINTENANCE has two open tickets
        And I closed one of the tickets as repaired
        When I close the last open ticket
        Then the ticket changes to CLOSED
        And the vehicle changes to AVAILABLE

    # AC5 (the vehicle's other open tickets are closed too, agreed with the PO)
    @BR5
    Scenario: Close a ticket as not repairable
        Given I am logged in as an operator
        And my company has a ticket in state IN_PROGRESS for a vehicle in state UNDER_MAINTENANCE
        When I close the ticket as not repairable
        Then the ticket changes to CLOSED and its closing time is recorded
        And the vehicle changes to RETIRED
        And it can no longer be booked, rented or activated

    # AC6
    Scenario Outline: Refuse to close a ticket that is not in progress
        Given I am logged in as an operator
        And my company has a ticket in state <state>
        When I try to close the ticket
        Then the request is refused with a 422 and a clear message
        And the ticket and the vehicle stay in their current states

        Examples:
            | state    |
            | OPEN     |
            | ASSIGNED |

    # AC7
    Scenario Outline: Refuse to close a ticket that is already closed or cancelled
        Given I am logged in as an operator
        And my company has a ticket in state <state>
        When I try to close the ticket
        Then the request is refused with a 422 and a clear message
        And the ticket's closing time and SLA result are unchanged

        Examples:
            | state     |
            | CLOSED    |
            | CANCELLED |

    # AC8
    @BR3
    Scenario: Refuse to close another company's ticket
        Given I am logged in as an operator of "Company A"
        And "Company B" has a ticket in state IN_PROGRESS
        When I try to close "Company B"'s ticket
        Then the request is refused with 403
        And the ticket and the vehicle are unchanged

    # AC9 (the dashboard is the Maintenance page and the fleet is the Vehicles page, agreed with the PO)
    Scenario: Closed ticket leaves the open-tickets list
        Given I am logged in as an operator
        And my company has a ticket in state IN_PROGRESS shown in the dashboard's open tickets
        When I close the ticket
        Then it no longer appears in the open tickets on my dashboard
        And the vehicle's new state appears in the fleet status

    # Agreed with the PO (the maintenance ticket lifecycle): the "assigned" box, then the repair starts
    Scenario: Assign a ticket
        Given I am logged in as an operator
        And my company has a ticket in state OPEN
        When I mark the ticket as assigned
        Then the ticket changes to ASSIGNED

    Scenario: Start the repair of an assigned ticket
        Given I am logged in as an operator
        And my company has a ticket in state OPEN
        And I marked the ticket as assigned
        When I start the repair
        Then the ticket changes to IN_PROGRESS
        And the vehicle stays UNDER_MAINTENANCE

    # Agreed with the PO: unticking the box takes the ticket back to OPEN
    Scenario: Unassign a ticket
        Given I am logged in as an operator
        And my company has a ticket in state ASSIGNED
        When I mark the ticket as not assigned
        Then the ticket changes to OPEN

    # Agreed with the PO: a duplicate or invalid report is cancelled; the vehicle leaves maintenance with its last ticket
    @BR30 @BR5
    Scenario Outline: Cancel a ticket
        Given I am logged in as an operator
        And my company has a ticket in state <state>
        When I cancel the ticket
        Then the ticket changes to CANCELLED
        And the vehicle changes to AVAILABLE

        Examples:
            | state    |
            | OPEN     |
            | ASSIGNED |

    # The lifecycle: once the repair has started, the ticket can only be closed
    Scenario: Refuse to cancel a ticket in progress
        Given I am logged in as an operator
        And my company has a ticket in state IN_PROGRESS
        When I cancel the ticket
        Then the request is refused with a 422 and a clear message
        And the ticket and the vehicle stay in their current states
