@SCRUM-47
Feature: Sign up and log in according to role
    As a User
    I want to sign up and log in into my account, according to my role
    So that I can see services as a tourist, manage vehicles, hubs, trips and services as an operator,
    and manage the app and the operators as an admin

    Sign-up and login happen on the Keycloak pages; the web UI then asks the API for the account
    and uses its role to choose the area to show.

    Scenario: A person who signs up becomes a tourist
        Given a person signed up in Keycloak with the email "new.tourist@example.test"
        When they open their JoyRide account
        Then the account has the email "new.tourist@example.test"
        And the account has the role "TOURIST"

    @BR1
    Scenario: A person who turns 18 today can register as a tourist
        Given a person who turns 18 today signed up in Keycloak
        When they open their JoyRide account
        Then the account has the role "TOURIST"

    @BR1
    Scenario: A person one day short of 18 cannot register as a tourist
        Given a person who turns 18 tomorrow signed up in Keycloak
        When they open their JoyRide account
        Then they are told that tourists must be at least 18 years old

    Scenario Outline: A user who logs in gets the role of their area
        Given a user with the role "<role>" logged in through Keycloak
        When they open their JoyRide account
        Then the account has the role "<role>"

        Examples:
            | role     |
            | TOURIST  |
            | OPERATOR |
            | ADMIN    |

    Scenario: Without a valid login the account is not shown
        Given a person who is not logged in
        When they open their JoyRide account
        Then they are asked to log in

    Scenario: A user cannot use the area of another role
        Given a user with the role "TOURIST" logged in through Keycloak
        When they open an area reserved to admins
        Then access is denied
