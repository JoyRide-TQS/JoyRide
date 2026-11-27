@SCRUM-48
Feature: Register companies and operators, and manage accounts and roles
    As an Admin,
    I want to register companies and their operators,
    So that they can add services, trips, vehicles and hubs.

    Accounts live in Keycloak; the admin manages them from the operators management area of the app.

    Scenario: Register a company with its first operator
        Given I am logged in as an admin
        When I register the company "Ria Tours" with the NIF "500000001" and its operator "operator@ria.example.test"
        Then the company "Ria Tours" is created and active
        And the account "operator@ria.example.test" is created in Keycloak with the role "OPERATOR"
        And "operator@ria.example.test" must change the temporary password at the first login
        And "operator@ria.example.test" is an operator of "Ria Tours"

    Scenario: The new operator manages the hubs of their company
        Given I am logged in as an admin
        And I registered the company "Ria Tours" with its operator "operator@ria.example.test"
        When "operator@ria.example.test" logs in and registers the hub "Ria Hub"
        Then the hub "Ria Hub" belongs to "Ria Tours"

    @BR3
    Scenario: Each operator only sees the data of their own company
        Given "Company B" has a hub "Porto Hub" with a maximum of 10 vehicles, open from "09:00" to "19:00"
        And I am logged in as an admin
        And I registered the company "Ria Tours" with its operator "operator@ria.example.test"
        When "operator@ria.example.test" logs in and lists the hubs
        Then the hub "Porto Hub" is not in the list

    Scenario Outline: Invalid company data shows an error and nothing is created
        Given I am logged in as an admin
        When I register a company whose <field> is "<value>"
        Then the request is refused with 400
        And no company and no account were created

        Examples:
            | field          | value          |
            | name           |                |
            | email          | not-an-email   |
            | NIF            | 12345          |
            | operator email | not-an-email   |
            | password       | short          |

    Scenario: A company name already taken, ignoring case
        Given the companies "Ria Tours" and "Dunes Karting" exist
        And I am logged in as an admin
        When I register the company "RIA TOURS" with the NIF "500000002" and its operator "new@ria.example.test"
        Then the request is refused with 409 and the message "A company named RIA TOURS already exists."
        And no account was created in Keycloak

    @BR2
    Scenario: An operator email already taken
        Given an account "taken@example.test" exists in Keycloak with the role "TOURIST"
        And I am logged in as an admin
        When I register the company "Ria Tours" with the NIF "500000003" and its operator "Taken@Example.test"
        Then the request is refused with 409 and the message "An account with the email Taken@Example.test already exists."
        And the company "Ria Tours" does not exist

    Scenario: List and edit companies
        Given I am logged in as an admin
        And I registered the company "Ria Tours" with its operator "operator@ria.example.test"
        When I change the company "Ria Tours" to "Ria Boats" with the email "boats@ria.example.test"
        Then the companies list shows "Ria Boats" with the email "boats@ria.example.test"

    Scenario: Deactivate a company: its operators can no longer log in
        Given I am logged in as an admin
        And I registered the company "Ria Tours" with its operator "operator@ria.example.test"
        When I deactivate the company "Ria Tours"
        Then the company "Ria Tours" is inactive
        And "operator@ria.example.test" cannot log in

    Scenario: List accounts with their roles and company
        Given an account "tourist@example.test" exists in Keycloak with the role "TOURIST"
        And I am logged in as an admin
        And I registered the company "Ria Tours" with its operator "operator@ria.example.test"
        When I list the accounts
        Then the accounts list shows "tourist@example.test" with the roles "TOURIST"
        And the accounts list shows "operator@ria.example.test" with the roles "OPERATOR" in "Ria Tours"

    Scenario: Edit an account
        Given an account "tourist@example.test" exists in Keycloak with the role "TOURIST"
        And I am logged in as an admin
        When I change the email of "tourist@example.test" to "renamed@example.test"
        Then the account "renamed@example.test" exists in Keycloak

    Scenario Outline: Assign roles
        Given an account "person@example.test" exists in Keycloak with the role "<before>"
        And the company "Ria Tours" exists
        And I am logged in as an admin
        When I give "person@example.test" the roles "<after>"
        Then "person@example.test" has the roles "<after>"

        Examples:
            | before   | after            |
            | TOURIST  | ADMIN            |
            | TOURIST  | OPERATOR         |
            | OPERATOR | TOURIST          |
            | ADMIN    | TOURIST, ADMIN   |

    Scenario: An account given the OPERATOR role is linked to the chosen company
        Given an account "person@example.test" exists in Keycloak with the role "TOURIST"
        And the company "Ria Tours" exists
        And I am logged in as an admin
        When I give "person@example.test" the roles "OPERATOR"
        Then "person@example.test" is an operator of "Ria Tours"

    Scenario: The OPERATOR role needs a company
        Given an account "person@example.test" exists in Keycloak with the role "TOURIST"
        And I am logged in as an admin
        When I give "person@example.test" the roles "OPERATOR" without a company
        Then the request is refused with 422 and the message "An operator must belong to a company: choose one."
        And "person@example.test" has the roles "TOURIST"

    @BR1
    Scenario: Only adults can be given the TOURIST role
        Given an account "minor@example.test" born 17 years ago exists in Keycloak with the role "ADMIN"
        And I am logged in as an admin
        When I give "minor@example.test" the roles "TOURIST"
        Then the request is refused with 422
        And "minor@example.test" has the roles "ADMIN"

    Scenario: A deactivated account cannot authenticate
        Given an account "tourist@example.test" exists in Keycloak with the role "TOURIST"
        And I am logged in as an admin
        When I deactivate the account "tourist@example.test"
        Then "tourist@example.test" cannot log in

    Scenario: An admin cannot deactivate their own account
        Given I am logged in as an admin
        When I deactivate my own account
        Then the request is refused with 422 and the message "You cannot deactivate your own account."

    Scenario Outline: Only admins register companies and manage accounts
        Given I am logged in as <who>
        When I register the company "Ria Tours" with the NIF "500000004" and its operator "operator@ria.example.test"
        Then the request is refused with 403
        And no company and no account were created

        Examples:
            | who          |
            | a tourist    |
            | an operator  |

    Scenario Outline: Only admins deactivate accounts
        Given an account "tourist@example.test" exists in Keycloak with the role "TOURIST"
        And I am logged in as <who>
        When I deactivate the account "tourist@example.test"
        Then the request is refused with 403
        And "tourist@example.test" can log in

        Examples:
            | who          |
            | a tourist    |
            | an operator  |
