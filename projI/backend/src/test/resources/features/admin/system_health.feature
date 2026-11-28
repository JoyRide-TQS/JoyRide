@SCRUM-46
Feature: Monitor the system health status
    As an Admin,
    I want to monitor the system health status,
    So that if something crashes I can fix it as soon as possible.

    The components are the backend, the database, Keycloak and the payment gateway; the telemetry simulator joins them
    when it exists. A stand-in plays each component, so a scenario chooses which one answers.

    Scenario: See the status of every component
        Given I am logged in as an admin
        When I open the System Health page
        Then I see the backend, the database, Keycloak and the payment gateway, each with its status
        And I see when each one was last checked

    Scenario: A component that is down is shown with its reason
        Given I am logged in as an admin
        And the database is not reachable
        When I open the System Health page
        Then the database is shown as DOWN, with the reason and since when
        And the overall status is DOWN

    Scenario: A slow component is shown as degraded
        Given I am logged in as an admin
        And a component takes more than 2 seconds to answer
        When its status is checked
        Then it is shown as DEGRADED

    Scenario: The status refreshes on its own
        Given I am logged in as an admin
        And I am on the System Health page
        And the database stops answering
        When 30 seconds pass
        Then the statuses are checked again without me reloading the page

    Scenario: Admins are told when a component goes down
        Given I am logged in as an admin
        And another admin exists
        And every component is UP
        When the database goes DOWN
        Then every admin gets an in-app notification

    Scenario: The time a component went down and came back is recorded
        Given I am logged in as an admin
        And every component is UP
        And the database went DOWN
        When the database comes back UP
        Then the time it went down and the time it came back are recorded

    Scenario Outline: Only admins can see the system health
        Given I am logged in as <someone>
        When they ask for the system health
        Then the request is refused with 403

        Examples:
            | someone      |
            | a tourist    |
            | an operator  |

    Scenario: The public health check shows no details
        Given I am not logged in
        When someone who is not logged in asks for the health check
        Then they only get UP or DOWN, with no component details or secrets
