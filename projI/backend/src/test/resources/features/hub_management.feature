@SCRUM-50
Feature: Register and edit the company's hub
    As an Operator,
    I want to be able to register and edit the hubs of my company,
    So that I can associate vehicles, trips and services to that hub.

    Background:
        Given the companies "Company A" and "Company B" exist

    # AC1
    Scenario: Register a hub
        Given I am logged in as an operator of "Company A"
        When I register a hub "Aveiro Hub" at "1 Synthetic Street" (latitude 40.640600, longitude -8.653800) with a maximum of 10 vehicles, open from "09:00" to "19:00"
        Then the hub is created and linked to "Company A"
        And "Aveiro Hub" appears in my company's list of hubs

    # AC2
    Scenario: Edit a hub
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        When I change the hub "Aveiro Hub" to "Ilhavo Hub" at "2 Synthetic Avenue" (latitude 40.600000, longitude -8.660000) with a maximum of 12 vehicles, open from "08:30" to "20:00"
        Then the hub "Ilhavo Hub" has the address "2 Synthetic Avenue", a maximum of 12 vehicles and is open from "08:30" to "20:00"

    # AC3
    @BR3
    Scenario: View a hub of another company
        Given "Company B" has a hub "Porto Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And I am logged in as an operator of "Company A"
        When I view the hub "Porto Hub"
        Then the request is refused with 403

    # AC3
    @BR3
    Scenario: Edit a hub of another company
        Given "Company B" has a hub "Porto Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And I am logged in as an operator of "Company A"
        When I change the maximum number of vehicles of the hub "Porto Hub" to 5
        Then the request is refused with 403
        And the hub "Porto Hub" still has a maximum of 10 vehicles

    # AC4 (the 10th and 11th vehicle are covered by the vehicle registration story)
    @BR4
    Scenario: Lower the maximum below the vehicles already in the hub
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And the hub "Aveiro Hub" stores 8 vehicles
        When I change the maximum number of vehicles of the hub "Aveiro Hub" to 7
        Then the request is refused with 422
        And the hub "Aveiro Hub" still has a maximum of 10 vehicles

    # AC5
    @BR31
    Scenario: Opening time equal to closing time
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        When I change the opening hours of the hub "Aveiro Hub" to "10:00" to "10:00"
        Then the request is refused with 422 and the message "The opening time must be different from the closing time."
        And the hub "Aveiro Hub" is still open from "09:00" to "19:00"

    # AC5
    @BR31
    Scenario: Opening hours that cross midnight
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Aveiro Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        When I change the opening hours of the hub "Aveiro Hub" to "19:00" to "02:00"
        Then the hub "Aveiro Hub" is open from "19:00" to "02:00"
