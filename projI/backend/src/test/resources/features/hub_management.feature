@SCRUM-50
Feature: Register and edit the company's hub
    As an Operator,
    I want to be able to register and edit the hubs of my company,
    So that I can associate vehicles, trips and services to that hub.

    Background:
        Given the companies "Company A" and "Company B" exist
        And I am logged in as an operator of "Company A"

    # AC1
    Scenario: Register a hub
        When I register a hub "Aveiro Hub" at "1 Synthetic Street" (latitude 40.640600, longitude -8.653800) with a maximum of 10 vehicles, open from "09:00" to "19:00"
        Then the hub is created and linked to "Company A"
        And "Aveiro Hub" appears in my company's list of hubs

    # AC2
    Scenario: Edit a hub
        Given "Company A" has a hub "Aveiro Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        When I change the hub "Aveiro Hub" to "Ilhavo Hub" at "2 Synthetic Avenue" (latitude 40.600000, longitude -8.660000) with a maximum of 12 vehicles, open from "08:30" to "20:00"
        Then the hub "Ilhavo Hub" has the address "2 Synthetic Avenue", a maximum of 12 vehicles and is open from "08:30" to "20:00"

    # AC3 (also AC14 of SCRUM-70)
    @BR3 @SCRUM-70
    Scenario: View a hub of another company
        Given "Company B" has a hub "Porto Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        When I view the hub "Porto Hub"
        Then the request is refused with 403

    # AC3
    @BR3
    Scenario: Edit a hub of another company
        Given "Company B" has a hub "Porto Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        When I change the maximum number of vehicles of the hub "Porto Hub" to 5
        Then the request is refused with 403
        And the hub "Porto Hub" still has a maximum of 10 vehicles

    # AC4 (a maximum below the vehicles at the hub) and AC5 (opening hours) are checked in rules_of_use.feature, in
    # scenarios also tagged @SCRUM-50. The 10th and 11th vehicle are checked in vehicle_registration.feature.
