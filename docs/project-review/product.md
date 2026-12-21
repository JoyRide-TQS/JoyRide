# Product findings

Rule numbers are the repository's, as in [BUSINESS-RULES.md](../BUSINESS-RULES.md). Java paths start at `projI/backend/src/main/java/ua/tqs/joyride/`. Index: [README.md](README.md).

## REV-01 Electric vehicles cannot be assigned on the deployed platform

**Bug, High.** BR7, NFR2, scenario 3.

A vehicle's energy level only comes from the telemetry: the registration form has no such field. The deployed platform has no RabbitMQ and no simulator, and leaves the telemetry off (`joyride.telemetry.enabled=false`). An electric or hybrid vehicle therefore never has a level, and BR7 refuses it. Diesel and petrol vehicles are not affected.

Steps, on the deployed platform:

1. As an operator, register an `ELECTRIC` vehicle and activate it.
2. Create a trip from its hub and assign the vehicle.
3. Expected: assigned. Actual: refused, "The vehicle's energy level is too low: ... has not reported it yet". A trip without a vehicle is not offered to tourists.

Found in the code and configuration; not tried on the deployed platform.

- **Where:** `service/operator/TripAssignmentRules.java` (`tooLittleEnergy`), `projI/deploy/docker-compose.yml`
- **Recommendation:** add RabbitMQ and the simulator to `projI/deploy`, publish the simulator's image in CI and turn the telemetry on.
- **Follow-up ticket:** "Deploy the fleet simulator and RabbitMQ" (SCRUM-453)

## REV-02 A started payment keeps its old amount when seats are added

**Bug, High.** BR15, BR24, BR25.

`PATCH /api/v1/bookings/{id}` adds seats to an unpaid booking and raises its price, but a payment already started for it keeps the old amount and is used again. When Stripe reports success, the split finds that the amounts differ and throws an exception. The tourist is charged, the webhook answers with an error and the booking is never confirmed.

Steps:

1. Book 1 seat of 9.00 EUR and start paying it (`POST /api/v1/bookings/{id}/payments`), without finishing.
2. Set the booking to 4 seats with the `PATCH`. Its price is now 36.00 EUR.
3. Start paying again. Expected: 36.00 EUR. Actual: 9.00 EUR.
4. Finish the payment. Expected: confirmed. Actual: "The bookings add up to 36.00, but the payment is of 9.00."

Steps 3 and 4 were reproduced in a unit test of `PaymentService`. The web UI does not offer to add seats to a booking today, so only direct calls to the API reach it. The money is only given back if the same event arrives again after the booking expires.

- **Where:** `service/payment/PaymentService.java` (`startedPaymentOf`, `paymentConfirmed`), `service/tourist/BookingService.java` (`addSeats`)
- **Recommendation:** use a started payment again only when its amount is still the bookings' total, and give the money back when a confirmed payment no longer matches. Add both cases to `PaymentServiceTest`.
- **Follow-up ticket:** "Fix the amount of a started payment when the booking changes" (SCRUM-445)

## REV-03 Trips of a deactivated company can still be booked

**Gap, Medium.** No rule covers it.

Deactivating a company disables its operators and takes it out of the search filters, but its scheduled trips still appear in the search and can be booked and paid. Nobody can start, change or cancel them, as the operators cannot log in.

Steps:

1. A company has a scheduled trip with a vehicle and a driver.
2. As the admin, deactivate the company.
3. As a tourist, search for the trip and book it. Actual: it is offered and the booking is accepted.

Found in the code, not run.

- **Where:** `repository/tripsearch/TripSearchQueriesImpl.java`, `service/tourist/TripSearchService.java` (`isOfferedToTourists`), `service/admin/CompanyAdminService.java` (`setActive`)
- **Recommendation:** the Product Owner decides whether these trips stop being offered, and what happens to the bookings already made. Then write the rule and its tests.
- **Follow-up ticket:** "Decide and implement what happens to a deactivated company's trips" (SCRUM-474)

## REV-04 Kart rentals and payment in person do not exist

**Gap, High.** Vision, personas, vehicle lifecycle, the specification's BR18.

The specification's vision promises to "rent karts by hub and type, for a period or immediately" and to "pay in person". Neither exists: a kart is only a type of vehicle for trips, and only online payments are accepted. The new rules table dropped the rental and cash rules, but kept the one on damage withheld from a deposit, which needs rentals. "Known limitations" does not mention any of it.

- **Where:** specification sections 1.1, 1.2, 2.1, 2.2, 3.2, 3.3 and 4.3; `entity/payment/PaymentMethodType.java` has `CASH`, which no payment can use
- **Recommendation:** the Product Owner confirms they are out of scope. Then list them in "Known limitations", and correct the vision, the personas, the diagrams and the deposit rule.
- **Decision (2026-12-20):** rentals and payment in person are out of scope and were removed from the code and the documents; a kart stays a vehicle type for trips, and tourists only pay online. The specification is corrected separately.
- **Follow-up ticket:** "Align the specification with the delivered scope: rentals and payment in person" (SCRUM-458)

## REV-05 The default minimum energy level is 30%, not 20%

**Difference, Medium.** BR7.

The specification now says 20% (19% refused, 20% accepted). The default in the code, the rules and their tests is 30%. Each company can change its own.

Steps: with a company that never changed its rules, assign an electric vehicle at 25%. Expected by the specification: accepted. Actual: refused.

- **Where:** `service/operator/RulesOfUse.java` (`DEFAULTS`)
- **Recommendation:** the Product Owner chooses one value; then change the code and its tests, or the specification. Also settle in the specification that the rule does not apply to diesel and petrol vehicles, and that reserved vehicles are accepted.
- **Follow-up ticket:** "Agree on the default minimum energy level"

## REV-06 Two companies can register the same licence number

**Difference, Medium.** BR34 (BR28 in the specification).

The specification refuses two drivers with the same licence number. The code and the database only refuse it within one company.

Steps: register a driver with licence `12345` in company A, then another with `12345` in company B. Expected by the specification: refused. Actual: accepted.

- **Where:** `service/operator/DriverService.java` (`registerDriver`), migration `V10__driver_registration.sql`
- **Recommendation:** the Product Owner decides. A driver may work for two companies, so the code may be the better rule; in that case, correct the specification.
- **Follow-up ticket:** "Decide whether licence numbers are unique on the platform or in the company"

## REV-07 Texts always say 15 minutes to pay

**Bug, Low.** BR15.

Each company sets its time to pay, but the web UI and some error messages always say 15 minutes.

Steps:

1. As an operator, set the time to pay to 5 minutes.
2. As a tourist, book a trip of that company.
3. Actual: the confirmation says "Pay by" with the right time, then "You have 15 minutes to pay".

- **Where:** `BookingConfirmation.tsx`, `BookingPanel.tsx`, `ItineraryBooked.tsx`, `PaymentResult.tsx` and `CartPage.tsx` in `projI/frontend/src`; `service/payment/PaymentService.java`; `service/tourist/CancellationService.java`
- **Recommendation:** show the booking's own deadline, or leave the number out. Before the booking exists, the web UI needs the company's value from the API.
- **Follow-up ticket:** "Show the company's own time to pay" (SCRUM-471)

## REV-08 A payment confirmed while the trip starts may be lost

**Bug, Medium. Suspected: found by reading the code, not reproduced.** BR24.

Starting a trip expires its unpaid bookings without locking them, and a booking has no version check. If Stripe confirms a payment at that moment, the start can overwrite the confirmed booking with expired: the tourist paid and has no booking. Adding seats to a booking has the same weakness.

- **Where:** `service/operator/TripProgressService.java` (`moveBookings`), `service/tourist/BookingService.java` (`addSeats`)
- **Recommendation:** first prove it with a concurrent integration test. If it fails, lock the bookings before changing them: `BookingRepository.lockByTripIdAndStatusIn` already exists. Check the order of the locks, to avoid a deadlock with the webhook.
- **Follow-up ticket:** "Test and fix a payment confirmed while its trip starts" (SCRUM-446)
