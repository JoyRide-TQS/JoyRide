@SCRUM-76
Feature: Cucumber and Xray setup
    Technical smoke check that the Cucumber scenarios run in the build
    and that their results reach Xray. It holds no business rule.

    Scenario: The backend starts for the Cucumber scenarios
        Given the JoyRide backend is started
        Then the application context contains the JoyRide application
