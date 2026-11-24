@SCRUM-68
Feature: See active and past bookings, payments and charges on the dashboard
    As a Tourist,
    I want to be able to view a Dashboard with booking history, payments and charges.
    So that I can keep track of what I have already done, what I have booked for the future, and my spending.

    Background:
        Given it is "2026-12-01T09:00:00Z"
        And I am logged in as a tourist

    # AC1
    Scenario Outline: Paid trips are split into active and past
        Given I have a paid <state> booking
        When I open the dashboard 
        Then it appears under "<section>"

        Examples:
            | state     | section |
            | CONFIRMED | active  |
            | COMPLETED | past    |

    # AC1 
    Scenario Outline: Bookings the tourist will not take are not listed
        Given I have <booking>
        When I open the dashboard
        Then it does not appear among my bookings

        Examples:
            | booking                          |
            | a booking waiting for payment    |
            | an expired booking               |
            | a paid booking I cancelled       |
            | a booking the operator cancelled |

    # AC2 
    Scenario: Each bookings shows its payment 
        Given I paid 20.00€ by card for a booking
        When I open the dashboard
        Then the booking shows 20.00€, CARD and SUCCEEDED

    # AC2 
    @BR25
    Scenario: An itinerary paid in one step is one payment
        Given I paid 45.00€ for an itinerary of 3 trips
        When I open the dashboard
        Then my payments and charges list one payment of 45.00€ for the itinerary
        And my total spent is 45.00€

    # AC2
    Scenario: Payments that did not go through are not charges
        Given a payment of mine failed
        And a payment of mine is still waiting for Stripe
        When I open the dashboard
        Then neither appears in my payments and charges
        And my total spent is 0.00€

    # AC3 
    Scenario: Empty dashboard
        Given I have no bookings 
        When I open the dashboard 
        Then I see no active and no past bookings 
        And I see no payments and charges 
        And my total spent is 0.00€ 

    # AC4
    @BR16
    Scenario Outline: Cancel an active booking from the dashboard
        Given I paid 20.00€ for a booking of a trip that departs in <time>
        And the dashboard shows it can be cancelled with a <percent> refund
        When I cancel it from the dashboard
        Then it no longer appears among my bookings
        And my payments and charges <refund line>
        And my total spent is <total>

        Examples:
            | time | percent | refund line               | total  |
            | 30h  | 100%    | show a refund of 20.00€   | 0.00€  |
            | 5h   | 50%     | show a refund of 10.00€   | 10.00€ |
            | 1h   | 0%      | show no refund            | 20.00€ |

    # AC4
    Scenario: Cancel a whole itinerary from the dashboard
        Given I paid 45.00€ for an itinerary of 3 trips departing in 30 hours
        When I cancel the itinerary from the dashboard
        Then none of its trips appears among my bookings
        And my payments and charges show 3 refunds of 15.00€
        And my total spent is 0.00€

    # AC4
    Scenario: A trip under way cannot be cancelled
        Given I paid for a booking of a trip that started 10 minutes ago
        When I open the dashboard
        Then it appears under "active" and cannot be cancelled