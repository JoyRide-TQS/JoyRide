@SCRUM-62
Feature: Pay for a booking online
    As a Tourist,
    I want to pay for a booking online,
    So that I can pay beforehand.

    Background:
        Given it is "2026-12-01T09:00:00Z"
        And I am logged in as a tourist

    # AC1
    @BR24
    Scenario: Successful payment
        Given a PENDING_PAYMENT booking
        When Stripe (test mode) reports a successful payment
        Then the booking becomes CONFIRMED

    # AC2
    @BR24
    Scenario: Failed payment
        Given a PENDING_PAYMENT booking
        When the payment fails
        Then the booking stays PENDING_PAYMENT and I can try again before the hold expires

    # AC3
    @BR24
    Scenario: Duplicate webhook
        Given a PENDING_PAYMENT booking
        When Stripe send the same webhook twice
        Then the booking is confirmed once and nothing is charged twice

    # AC4
    @BR15
    Scenario: Can't pay after the hold expired
        Given the booking is EXPIRED
        When I try to pay
        Then payment is refused

    # AC4: the tourist started paying in time, but Stripe reports the payment after the hold expired
    @BR15 @BR24
    Scenario: Payment reported after the hold expired is rejected
        Given a PENDING_PAYMENT booking
        And I started paying it
        And the hold expired
        When Stripe (test mode) reports a successful payment
        Then the payment is rejected and the booking stays EXPIRED
        And the payment is refunded

    # AC5: the BR25 example, €10.00 split across 3 companies (Ria Tours has two trips)
    @BR25
    Scenario: Itinerary paid in one step
        Given an itinerary of 10.00€ with trips from 3 companies:
            | title           | company       | price |
            | Morning canal   | Ria Tours     | 2.00  |
            | Old town tuktuk | Tuk Aveiro    | 3.33  |
            | Late canal      | Ria Tours     | 1.33  |
            | Beach train     | Costa Nova Go | 3.34  |
        And I asked to pay the itinerary
        When Stripe (test mode) reports a successful payment
        Then the payment is split by company:
            | company       | amount |
            | Ria Tours     | 3.33   |
            | Tuk Aveiro    | 3.33   |
            | Costa Nova Go | 3.34   |
        And the parts add up to exactly 10.00€
        And the user only clicks one button to pay for everything
