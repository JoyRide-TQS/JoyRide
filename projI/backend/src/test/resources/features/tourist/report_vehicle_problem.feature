@SCRUM-65
Feature: Report a problem with a vehicle
    As a Tourist,
    I want to report a vehicle issue,
    So that operators are notified and can address the problem.

    Background:
        Given I am logged in as a tourist

    # AC1
    @BR28
    Scenario: Report from a COMPLETED booking
        Given I booked a trip that uses the vehicle
        And it's COMPLETED
        When I submit a report with a description
        Then the report is saved, linked to the vehicle and my booking
        And the operator of the vehicle’s company can see it

    # AC2
    @BR28
    Scenario: Tourist can’t report problem of a booking that’s not his
        When I report a vehicle of a trip I never booked
        Then it’s refused with a 403
