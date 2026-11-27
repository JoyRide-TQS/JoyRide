@SCRUM-52
Feature: Register and edit vehicles
    As an Operator,
    I want to register and edit vehicles,
    So that I can link all company vehicles to the app, and do the trips according to the number of vehicles.

    Background:
        Given the companies "Company A" and "Company B" exist
        And "Company A" has a hub "Aveiro Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"

    # AC1
    Scenario: Register a vehicle
        Given I am logged in as an operator of "Company A"
        When I register a vehicle "BUS-01" of type TOURIST_TRAIN, energy DIESEL, licence D, with 30 seats, at the hub "Aveiro Hub", described as "Red city train"
        Then the vehicle is created and linked to "Company A"
        And "BUS-01" appears in my company's list of vehicles with the state INACTIVE

    # AC2
    Scenario Outline: A required field is missing
        Given I am logged in as an operator of "Company A"
        When I register a vehicle without its <field>
        Then the vehicle is not created
        And I am told the field "<field>" is missing

        Examples:
            | field           |
            | code            |
            | type            |
            | energyType      |
            | licenceCategory |
            | seatCapacity    |
            | hubId           |

    # AC3
    Scenario Outline: The code is already in use on the platform
        Given "Company B" has a vehicle "BUS-01" in AVAILABLE state
        And I am logged in as an operator of "Company A"
        When I register a vehicle with the code "<code>"
        Then the vehicle is not created
        And I am told the code is already in use

        Examples:
            | code   |
            | BUS-01 |
            | bus-01 |

    # AC4
    Scenario Outline: Choose the licence category from the platform's list
        Given I am logged in as an operator of "Company A"
        When I register a vehicle with the licence category "<category>"
        Then the vehicle is created and linked to "Company A"
        And its licence category is <category>

        Examples:
            | category |
            | AM       |
            | A1       |
            | A2       |
            | A        |
            | B        |
            | C        |
            | D        |
            | BOAT     |

    # AC4
    Scenario: A licence category outside the platform's list is refused
        Given I am logged in as an operator of "Company A"
        When I register a vehicle with the licence category "pesados"
        Then the vehicle is not created

    # AC5
    Scenario: Seat capacity of at least one
        Given I am logged in as an operator of "Company A"
        When I register a vehicle with 0 seats
        Then the vehicle is not created
        And I am told the field "seatCapacity" is invalid

    # AC5
    Scenario: A vehicle with one seat is accepted
        Given I am logged in as an operator of "Company A"
        When I register a vehicle with 1 seat
        Then the vehicle is created and linked to "Company A"

    # AC6
    @BR4 @SCRUM-70
    Scenario: A vehicle can take the hub's last free place
        Given I am logged in as an operator of "Company A"
        And the hub "Aveiro Hub" stores 9 vehicles
        When I register a vehicle with the code "BUS-10" at the hub "Aveiro Hub"
        Then the vehicle is created and linked to "Company A"

    @BR4 @SCRUM-70
    Scenario: The hub's maximum number of vehicles
        Given I am logged in as an operator of "Company A"
        And the hub "Aveiro Hub" stores 9 vehicles
        And I registered a vehicle with the code "BUS-10" at the hub "Aveiro Hub"
        When I register a vehicle with the code "BUS-11" at the hub "Aveiro Hub"
        Then the vehicle is not created
        And I am told the hub is full

    # AC7
    Scenario Outline: Edit a vehicle
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Ilhavo Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And "Company A" has a vehicle "BUS-01" in <state> state
        When I change the vehicle "BUS-01" to energy ELECTRIC, licence B, with 2 seats, at the hub "Ilhavo Hub", described as "Electric city train"
        Then the changes are saved
        And "BUS-01" appears in my company's list of vehicles as a TOURIST_TRAIN, energy ELECTRIC, licence B, with 2 seats, at the hub "Ilhavo Hub", described as "Electric city train"

        Examples:
            | state             |
            | AVAILABLE         |
            | INACTIVE          |
            | UNDER_MAINTENANCE |

    # AC8
    Scenario Outline: No changes while the vehicle is reserved or in use
        Given I am logged in as an operator of "Company A"
        And "Company A" has a hub "Ilhavo Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And "Company A" has a vehicle "BUS-01" in <state> state
        When I try to change the <field> of the vehicle "BUS-01"
        Then the change is refused and I am told the vehicle is reserved or in use
        And the vehicle "BUS-01" is unchanged

        Examples:
            | state    | field            |
            | RESERVED | hub              |
            | RESERVED | energy type      |
            | RESERVED | licence category |
            | IN_USE   | hub              |
            | IN_USE   | energy type      |
            | IN_USE   | licence category |

    # Not in the story's ACs; asked in the review of SCRUM-52: a vehicle's type is set when it is registered
    Scenario: The type is not editable
        Given I am logged in as an operator of "Company A"
        And "Company A" has a vehicle "BUS-01" in AVAILABLE state
        When I change the description of the vehicle "BUS-01" and also send the type KART
        Then the changes are saved
        And the vehicle "BUS-01" is still a TOURIST_TRAIN

    # Not in the story's ACs; agreed with the product owner: like its state (SCRUM-51), a retired vehicle is final
    Scenario: A retired vehicle cannot be edited
        Given I am logged in as an operator of "Company A"
        And "Company A" has a vehicle "BUS-01" in RETIRED state
        When I try to change the description of the vehicle "BUS-01"
        Then the request is refused with 422 and the message "A retired vehicle can't be edited."
        And the vehicle "BUS-01" is unchanged

    # AC9
    @BR6
    Scenario: The seat capacity cannot go below an assigned trip's capacity
        Given I am logged in as an operator of "Company A"
        And "Company A" has a vehicle "BUS-01" in AVAILABLE state with 30 seats
        And the vehicle "BUS-01" is assigned to a scheduled trip with a capacity of 20
        When I change the seat capacity of the vehicle "BUS-01" to 19
        Then the request is refused with a 422 and a clear message
        And the vehicle "BUS-01" is unchanged

    # AC9
    @BR6
    Scenario: The seat capacity can be lowered to an assigned trip's capacity
        Given I am logged in as an operator of "Company A"
        And "Company A" has a vehicle "BUS-01" in AVAILABLE state with 30 seats
        And the vehicle "BUS-01" is assigned to a scheduled trip with a capacity of 20
        And I tried to change the seat capacity of the vehicle "BUS-01" to 19
        When I change the seat capacity of the vehicle "BUS-01" to 20
        Then the changes are saved

    # AC10
    Scenario: The state and the telemetry are not editable
        Given I am logged in as an operator of "Company A"
        And "Company A" has a vehicle "BUS-01" in INACTIVE state
        When I change the description of the vehicle "BUS-01" and also send a state, energy level, position and last telemetry time
        Then the changes are saved
        And the vehicle "BUS-01" keeps its state, energy level, position and last telemetry time

    # AC11
    @BR3
    Scenario: Register a vehicle at another company's hub
        Given "Company B" has a hub "Porto Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And I am logged in as an operator of "Company A"
        When I register a vehicle with the code "BUS-01" at the hub "Porto Hub"
        Then the request is refused with 403
        And the vehicle is not created

    # AC11
    @BR3
    Scenario: Edit a vehicle of another company
        Given "Company B" has a hub "Porto Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And "Company B" has a vehicle "BUS-01" in AVAILABLE state
        And I am logged in as an operator of "Company A"
        When I try to change the description of the vehicle "BUS-01"
        Then the request is refused with 403
        And the vehicle "BUS-01" is unchanged

    # AC11
    @BR3
    Scenario: View a vehicle of another company
        Given "Company B" has a vehicle "BUS-01" in AVAILABLE state
        And I am logged in as an operator of "Company A"
        When I view the vehicle "BUS-01"
        Then the request is refused with 403
        And no data of the vehicle "BUS-01" is returned

    # AC11
    @BR3
    Scenario: Move a vehicle to another company's hub
        Given "Company B" has a hub "Porto Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And "Company A" has a vehicle "BUS-01" in AVAILABLE state
        And I am logged in as an operator of "Company A"
        When I try to change the hub of the vehicle "BUS-01" to "Porto Hub"
        Then the request is refused with 403
        And the vehicle "BUS-01" is unchanged

    # AC12
    Scenario Outline: Only operators register vehicles
        Given <who>
        When I register a vehicle with the code "BUS-01" at the hub "Aveiro Hub"
        Then the request is refused with <status>
        And the vehicle is not created

        Examples:
            | who                          | status |
            | I am not logged in           | 401    |
            | I am logged in as a tourist  | 403    |
            | I am logged in as an admin   | 403    |

    # AC12
    Scenario Outline: Only operators edit vehicles
        Given "Company A" has a vehicle "BUS-01" in AVAILABLE state
        And <who>
        When I try to change the description of the vehicle "BUS-01"
        Then the request is refused with <status>
        And the vehicle "BUS-01" is unchanged

        Examples:
            | who                          | status |
            | I am not logged in           | 401    |
            | I am logged in as a tourist  | 403    |
            | I am logged in as an admin   | 403    |

    # AC13 (the story's example "pesados" is D, passenger vehicles; "barco" is BOAT)
    @BR9
    Scenario: The licence category cannot leave the assigned driver without a licence
        Given I am logged in as an operator of "Company A"
        And "Company A" has a vehicle "BUS-01" in AVAILABLE state with the licence category D
        And the vehicle "BUS-01" is assigned to a scheduled trip whose driver has a D licence
        When I change the licence category of the vehicle "BUS-01" to BOAT
        Then the change is refused and I am told the assigned driver doesn't have that licence category
        And the vehicle "BUS-01" is unchanged
