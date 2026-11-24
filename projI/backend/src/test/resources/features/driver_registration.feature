@SCRUM-53
Feature: Register drivers
    As an Operator,
    I want to register the drivers of my company,
    So that I can associate each driver to a vehicle

    Background:
        Given the companies "Company A" and "Company B" exist

    # AC1
    Scenario: Register a driver
        Given I am logged in as an operator of "Company A"
        When I register a driver "Ana" "Sample" with licence number "AV-123456", licence categories "B, D" and licence expiry date 2030-12-31
        Then the driver is created and linked to "Company A"
        And "Ana Sample" appears in my company's list of drivers

    # AC2
    Scenario Outline: Required fields are missing
        Given I am logged in as an operator of "Company A"
        When I register a driver without the <field>
        Then the registration is refused
        And I see an error saying the field "<field>" is required

        Examples:
            | field             |
            | firstName         |
            | lastName          |
            | licenceNumber     |
            | licenceCategories |
            | licenceExpiry     |

    # AC3
    Scenario: Invalid licence category
        Given I am logged in as an operator of "Company A"
        When I register a driver with the licence category "pesados"
        Then the registration is refused
        And I see an error saying the licence category is invalid

    # AC4
    @BR34
    Scenario Outline: Licence number already registered in my company
        Given "Company A" has a driver with licence number "AV-123456"
        And I am logged in as an operator of "Company A"
        When I register another driver with licence number "<licence number>"
        Then the registration is refused
        And I see an error saying the licence number is already registered

        Examples:
            | licence number |
            | AV-123456      |
            | av-123456      |

    # AC5
    @BR34
    Scenario: Same licence number in another company
        Given "Company B" has a driver with licence number "AV-123456"
        And I am logged in as an operator of "Company A"
        When I register a driver with licence number "AV-123456"
        Then the driver is created and linked to "Company A"

    # AC6
    @BR34
    Scenario: Expired licence is refused
        Given I am logged in as an operator of "Company A"
        And today is 2026-11-22
        When I register a driver with licence expiry date 2026-11-21
        Then the registration is refused
        And I see an error saying the licence has expired

    # AC7
    @BR34
    Scenario: Licence expiring today is accepted
        Given I am logged in as an operator of "Company A"
        And today is 2026-11-22
        When I register a driver with licence expiry date 2026-11-22
        Then the driver is created and linked to "Company A"

    # AC8
    @BR3
    Scenario: Only my company's drivers are listed
        Given "Company A" has a driver with licence number "AV-123456"
        And "Company B" has a driver with licence number "PT-000001"
        And "Company B" has a driver with licence number "PT-000002"
        And I am logged in as an operator of "Company A"
        When I open my company's list of drivers
        Then I see only the drivers of "Company A"

    # AC9
    @BR3
    Scenario: Cannot access another company's driver
        Given "Company B" has a driver with licence number "PT-000001"
        And I am logged in as an operator of "Company A"
        When I request the details of the driver with licence number "PT-000001"
        Then the request is refused with 403

    # AC10
    Scenario: Drivers have no platform access
        Given I am logged in as an operator of "Company A"
        When I register a driver with licence number "AV-123456"
        Then the driver is created and linked to "Company A"
        And no user account or login credentials are created for that driver
