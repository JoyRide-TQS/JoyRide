@SCRUM-901 @BR1
Feature: Old feature with a Background
    A feature whose first scenarios already have Tests in Xray.

    Background:
        Given a shared setup

    # AC1
    Scenario: Existing one
        Given something
        Then it works

    Scenario: Existing two
        Given something
        Then it works

    # AC3, added later
    @BR2
    Scenario: New plain
        Given something new
        Then it works

    Scenario Outline: New outline for <kind>
        Given a <kind>
        Then it works

        Examples:
            | kind |
            | car  |
            | van  |
            | bike |
