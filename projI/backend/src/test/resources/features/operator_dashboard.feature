@SCRUM-69
Feature: See the dashboard of the vehicles, today's trips and future ones, and tickets
    As an Operator,
    I want to view a dashboard with vehicles, today's and future trips, and maintenance tickets,
    So that I can keep track of the day's activities.

    # "When I open the dashboard" is the tourist's dashboard (SCRUM-68): here it is "the operator dashboard".
    # Today is the calendar day in GMT (UTC+0): 1 December 2026.
    Background:
        Given it is "2026-12-01T09:00:00Z"

    # AC1
    Scenario: Access the dashboard
        Given I am logged in as an operator
        And my company has the hubs "Harbour" and "Station"
        And my company has these vehicles:
            | code    | type      | state     | hub     | energy | last telemetry       |
            | BOAT-01 | MOLICEIRO | AVAILABLE | Harbour | 80     | 2026-12-01T08:55:00Z |
        And my company has these trips:
            | title     | start                | end                  | state     | hub     | vehicle | driver     | capacity | booked |
            | Salt pans | 2026-12-01T15:00:00Z | 2026-12-01T16:00:00Z | SCHEDULED | Harbour | BOAT-01 | Ana Sample | 20       | 0      |
            | Lagoon    | 2026-12-03T10:00:00Z | 2026-12-03T11:00:00Z | SCHEDULED | Harbour | BOAT-01 | Ana Sample | 20       | 0      |
        And my company has these maintenance tickets:
            | title      | vehicle | state | SLA deadline         |
            | Worn ropes | BOAT-01 | OPEN  | 2026-12-02T09:00:00Z |
        And the company "Other Company" has the vehicle "THEIRS-01", a trip "Their trip" today and a ticket "Their ticket"
        When I open the operator dashboard
        Then I see the sections for vehicles, today's trips, future trips and maintenance tickets
        And I see "BOAT-01", "Salt pans", "Lagoon" and "Worn ropes"
        And I see nothing of "Other Company"

    # AC2
    Scenario Outline: Deny access to non-operators
        Given <who>
        And the company "Other Company" has the vehicle "THEIRS-01", a trip "Their trip" today and a ticket "Their ticket"
        When I open the operator dashboard
        Then the request is refused with <status>
        And no company data is shown

        Examples:
            | who                         | status |
            | I am logged in as a tourist | 403    |
            | I am logged in as an admin  | 403    |
            | I am not logged in          | 401    |

    # AC3
    Scenario: See the vehicle count per state
        Given I am logged in as an operator
        And my company has the hubs "Harbour" and "Station"
        And my company has these vehicles:
            | code  | type      | state             | hub     | energy | last telemetry |
            | AV-01 | MOLICEIRO | AVAILABLE         | Harbour | 80     |                |
            | AV-02 | TUKTUK    | AVAILABLE         | Station | 75     |                |
            | RS-01 | MOLICEIRO | RESERVED          | Harbour | 90     |                |
            | IU-01 | TUKTUK    | IN_USE            | Station | 60     |                |
            | MT-01 | KART      | UNDER_MAINTENANCE | Station | 20     |                |
            | IN-01 | KART      | INACTIVE          | Station | 10     |                |
            | RT-01 | KART      | RETIRED           | Station | 0      |                |
        When I open the operator dashboard
        Then the vehicle counts are:
            | state             | count |
            | AVAILABLE         | 2     |
            | RESERVED          | 1     |
            | IN_USE            | 1     |
            | UNDER_MAINTENANCE | 1     |
            | INACTIVE          | 1     |
            | RETIRED           | 1     |

    # AC4
    Scenario: See the full list of vehicles
        Given I am logged in as an operator
        And my company has the hubs "Harbour" and "Station"
        And my company has these vehicles:
            | code    | type      | state    | hub     | energy | last telemetry       |
            | TUK-02  | TUKTUK    | RESERVED | Station | 42.5   | 2026-12-01T08:55:00Z |
            | BOAT-01 | MOLICEIRO | IN_USE   | Harbour | 80     |                      |
        When I open the operator dashboard
        Then the vehicle list is:
            | code    | type      | state    | hub     | energy | last telemetry       |
            | BOAT-01 | MOLICEIRO | IN_USE   | Harbour | 80     |                      |
            | TUK-02  | TUKTUK    | RESERVED | Station | 42.5   | 2026-12-01T08:55:00Z |

    # AC5
    Scenario: Hide retired vehicles by default
        Given I am logged in as an operator
        And my company has the hubs "Harbour" and "Station"
        And my company has these vehicles:
            | code  | type | state     | hub     | energy | last telemetry |
            | AV-01 | KART | AVAILABLE | Harbour | 80     |                |
            | RT-01 | KART | RETIRED   | Harbour | 0      |                |
        When I open the operator dashboard
        Then the vehicle list shows "AV-01"
        And the vehicle list does not show "RT-01"

    # AC6
    Scenario: Show retired vehicles
        Given I am logged in as an operator
        And my company has the hubs "Harbour" and "Station"
        And my company has these vehicles:
            | code  | type | state     | hub     | energy | last telemetry |
            | AV-01 | KART | AVAILABLE | Harbour | 80     |                |
            | RT-01 | KART | RETIRED   | Harbour | 0      |                |
        When I open the operator dashboard with retired vehicles shown
        Then the vehicle list shows "AV-01"
        And the vehicle list shows "RT-01"

    # AC7
    Scenario: See today's trips
        Given I am logged in as an operator
        And my company has the hubs "Harbour" and "Station"
        And my company has these vehicles:
            | code    | type      | state    | hub     | energy | last telemetry |
            | BOAT-01 | MOLICEIRO | RESERVED | Harbour | 80     |                |
        And my company has these trips:
            | title     | start                | end                  | state       | hub     | vehicle | driver     | capacity | booked |
            | Sunset    | 2026-12-01T17:00:00Z | 2026-12-01T18:00:00Z | SCHEDULED   | Harbour | BOAT-01 | Ana Sample | 20       | 5      |
            | Sunrise   | 2026-12-01T07:00:00Z | 2026-12-01T08:00:00Z | COMPLETED   | Harbour | BOAT-01 | Ana Sample | 20       | 12     |
            | Canals    | 2026-12-01T08:30:00Z | 2026-12-01T10:00:00Z | IN_PROGRESS | Harbour | BOAT-01 | Ana Sample | 20       | 8      |
            | Yesterday | 2026-11-30T15:00:00Z | 2026-11-30T16:00:00Z | COMPLETED   | Harbour | BOAT-01 | Ana Sample | 20       | 3      |
            | Tomorrow  | 2026-12-02T10:00:00Z | 2026-12-02T11:00:00Z | SCHEDULED   | Harbour | BOAT-01 | Ana Sample | 20       | 0      |
        When I open the operator dashboard
        Then today's trips are, in order:
            | title   | start                | end                  | state       | seats | vehicle | driver     |
            | Sunrise | 2026-12-01T07:00:00Z | 2026-12-01T08:00:00Z | COMPLETED   | 12/20 | BOAT-01 | Ana Sample |
            | Canals  | 2026-12-01T08:30:00Z | 2026-12-01T10:00:00Z | IN_PROGRESS | 8/20  | BOAT-01 | Ana Sample |
            | Sunset  | 2026-12-01T17:00:00Z | 2026-12-01T18:00:00Z | SCHEDULED   | 5/20  | BOAT-01 | Ana Sample |

    # AC8
    Scenario: See future trips
        Given I am logged in as an operator
        And my company has the hubs "Harbour" and "Station"
        And my company has these vehicles:
            | code    | type      | state    | hub     | energy | last telemetry |
            | BOAT-01 | MOLICEIRO | RESERVED | Harbour | 80     |                |
        And my company has these trips:
            | title      | start                | end                  | state     | hub     | vehicle | driver     | capacity | booked |
            | Next week  | 2026-12-08T10:00:00Z | 2026-12-08T11:00:00Z | SCHEDULED | Harbour | BOAT-01 | Ana Sample | 20       | 2      |
            | Tomorrow   | 2026-12-02T10:00:00Z | 2026-12-02T11:00:00Z | SCHEDULED | Harbour | BOAT-01 | Ana Sample | 20       | 4      |
            | Called off | 2026-12-03T10:00:00Z | 2026-12-03T11:00:00Z | CANCELLED | Harbour |         |            | 20       | 0      |
            | Today      | 2026-12-01T17:00:00Z | 2026-12-01T18:00:00Z | SCHEDULED | Harbour | BOAT-01 | Ana Sample | 20       | 0      |
        When I open the operator dashboard
        Then the future trips are, in order:
            | title     | start                | end                  | state     | seats | vehicle | driver     |
            | Tomorrow  | 2026-12-02T10:00:00Z | 2026-12-02T11:00:00Z | SCHEDULED | 4/20  | BOAT-01 | Ana Sample |
            | Next week | 2026-12-08T10:00:00Z | 2026-12-08T11:00:00Z | SCHEDULED | 2/20  | BOAT-01 | Ana Sample |

    # AC9
    Scenario Outline: Flag trips without a vehicle or driver
        Given I am logged in as an operator
        And my company has the hubs "Harbour" and "Station"
        And my company has these vehicles:
            | code    | type      | state    | hub     | energy | last telemetry |
            | BOAT-01 | MOLICEIRO | RESERVED | Harbour | 80     |                |
        And my company has these trips:
            | title  | start   | end   | state     | hub     | vehicle   | driver   | capacity | booked |
            | Lagoon | <start> | <end> | SCHEDULED | Harbour | <vehicle> | <driver> | 20       | 0      |
        When I open the operator dashboard
        Then the trip "Lagoon" is flagged as missing <missing>

        Examples:
            | start                | end                  | vehicle | driver     | missing                |
            | 2026-12-01T15:00:00Z | 2026-12-01T16:00:00Z |         | Ana Sample | a vehicle              |
            | 2026-12-01T15:00:00Z | 2026-12-01T16:00:00Z | BOAT-01 |            | a driver               |
            | 2026-12-04T10:00:00Z | 2026-12-04T11:00:00Z |         |            | a vehicle and a driver |
            | 2026-12-04T10:00:00Z | 2026-12-04T11:00:00Z | BOAT-01 | Ana Sample | nothing                |

    # AC10
    Scenario: See active maintenance tickets
        Given I am logged in as an operator
        And my company has the hubs "Harbour" and "Station"
        And my company has these vehicles:
            | code    | type      | state             | hub     | energy | last telemetry |
            | BOAT-01 | MOLICEIRO | UNDER_MAINTENANCE | Harbour | 80     |                |
        And my company has these maintenance tickets:
            | title       | vehicle | state       | SLA deadline         |
            | Later       | BOAT-01 | IN_PROGRESS | 2026-12-03T10:00:00Z |
            | Sooner      | BOAT-01 | OPEN        | 2026-12-01T13:00:00Z |
            | Middle      | BOAT-01 | ASSIGNED    | 2026-12-02T10:00:00Z |
            | Repaired    | BOAT-01 | CLOSED      | 2026-12-01T12:00:00Z |
            | Duplicate   | BOAT-01 | CANCELLED   | 2026-12-01T12:00:00Z |
        When I open the operator dashboard
        Then the maintenance tickets are, in order:
            | title  | vehicle | state       | technician | SLA deadline         |
            | Sooner | BOAT-01 | OPEN        | Unassigned | 2026-12-01T13:00:00Z |
            | Middle | BOAT-01 | ASSIGNED    | Assigned   | 2026-12-02T10:00:00Z |
            | Later  | BOAT-01 | IN_PROGRESS | Assigned   | 2026-12-03T10:00:00Z |

    # AC11
    @BR30
    Scenario: Highlight overdue tickets
        Given I am logged in as an operator
        And my company has the hubs "Harbour" and "Station"
        And my company has these vehicles:
            | code    | type      | state             | hub     | energy | last telemetry |
            | BOAT-01 | MOLICEIRO | UNDER_MAINTENANCE | Harbour | 80     |                |
        And my company has these maintenance tickets:
            | title       | vehicle | state    | SLA deadline         |
            | Past        | BOAT-01 | OPEN     | 2026-12-01T08:59:59Z |
            | Exactly now | BOAT-01 | ASSIGNED | 2026-12-01T09:00:00Z |
            | Ahead       | BOAT-01 | OPEN     | 2026-12-01T13:00:00Z |
        When I open the operator dashboard
        Then the ticket "Past" is highlighted as overdue
        And the ticket "Exactly now" is not highlighted as overdue
        And the ticket "Ahead" is not highlighted as overdue

    # AC12
    Scenario: Filter the dashboard by hub
        Given I am logged in as an operator
        And my company has the hubs "Harbour" and "Station"
        And my company has these vehicles:
            | code    | type      | state             | hub     | energy | last telemetry |
            | BOAT-01 | MOLICEIRO | AVAILABLE         | Harbour | 80     |                |
            | TUK-01  | TUKTUK    | UNDER_MAINTENANCE | Station | 30     |                |
            | TUK-02  | TUKTUK    | AVAILABLE         | Station | 90     |                |
        And my company has these trips:
            | title         | start                | end                  | state     | hub     | vehicle | driver | capacity | booked |
            | Salt pans     | 2026-12-01T15:00:00Z | 2026-12-01T16:00:00Z | SCHEDULED | Harbour | BOAT-01 |        | 20       | 0      |
            | Old town      | 2026-12-01T16:00:00Z | 2026-12-01T17:00:00Z | SCHEDULED | Station | TUK-02  |        | 4        | 0      |
            | Lagoon        | 2026-12-05T10:00:00Z | 2026-12-05T11:00:00Z | SCHEDULED | Harbour |         |        | 20       | 0      |
            | Art nouveau   | 2026-12-05T11:00:00Z | 2026-12-05T12:00:00Z | SCHEDULED | Station |         |        | 4        | 0      |
        And my company has these maintenance tickets:
            | title      | vehicle | state | SLA deadline         |
            | Worn ropes | BOAT-01 | OPEN  | 2026-12-02T09:00:00Z |
            | Flat tyre  | TUK-01  | OPEN  | 2026-12-01T13:00:00Z |
        When I open the operator dashboard for the hub "Station"
        Then the vehicle list shows only "TUK-01" and "TUK-02"
        And the vehicle counts are:
            | state             | count |
            | AVAILABLE         | 1     |
            | RESERVED          | 0     |
            | IN_USE            | 0     |
            | UNDER_MAINTENANCE | 1     |
            | INACTIVE          | 0     |
            | RETIRED           | 0     |
        And today's trips are only "Old town"
        And the future trips are only "Art nouveau"
        And the maintenance tickets are only "Flat tyre"

    # AC13
    Scenario: Update data only on refresh
        Given I am logged in as an operator
        And my company has the hubs "Harbour" and "Station"
        And my company has these vehicles:
            | code    | type      | state     | hub     | energy | last telemetry |
            | BOAT-01 | MOLICEIRO | AVAILABLE | Harbour | 80     |                |
        And I opened the operator dashboard
        When the vehicle "BOAT-01" changes to INACTIVE
        Then the dashboard I opened still shows "BOAT-01" as AVAILABLE
        And when I open the operator dashboard again it shows "BOAT-01" as INACTIVE

    # AC14
    Scenario: Show empty sections
        Given I am logged in as an operator
        And my company has the hubs "Harbour" and "Station"
        When I open the operator dashboard
        Then the vehicles, today's trips, future trips and maintenance tickets sections are empty
        And every vehicle count is 0
