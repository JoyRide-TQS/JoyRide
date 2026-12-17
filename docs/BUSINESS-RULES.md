# Business rules

What the platform must allow and refuse. How it is implemented (classes, locks, tables) is not covered here.

Tourists search, book and pay for services of several companies in one place. Operators manage their company's hubs, vehicles, drivers, trips and maintenance. Admins onboard companies, control access and watch the platform's health.

## Find a rule

| Area | Rules |
|---|---|
| [Accounts and companies](#accounts-and-companies) | BR1, BR2, BR3 |
| [Hubs, vehicles and drivers](#hubs-vehicles-and-drivers) | BR4, BR5, BR34 |
| [Rules of use](#rules-of-use) | BR31 |
| [Trips](#trips) | BR6 to BR10 |
| [Bookings and itineraries](#bookings-and-itineraries) | BR11 to BR15, BR33 |
| [Cancellations, payments and refunds](#cancellations-payments-and-refunds) | BR16, BR17, BR24 to BR27 |
| [Kart rentals](#kart-rentals) | BR18 to BR23 |
| [Maintenance and problem reports](#maintenance-and-problem-reports) | BR28, BR29, BR30 |
| [Revenue and dashboards](#revenue-and-dashboards) | BR32 |

Where the code does not match a rule: [Open differences](#open-differences).

## How to read this document

Each area has:

- **Rules** and their boundaries, from the Product Specification report (version 2026-11-03, section 3).
- **As built:** details from `AGENTS.md` and the code that the rules do not spell out. They are not new rules.
- **Lifecycle**, where there is one: the specification's diagram (section 3.3) and what the code does.

| Status | Meaning (checked against `dev` on 2026-11-26) |
|---|---|
| Implemented | The code follows the rule |
| Differs | See [Open differences](#open-differences) |
| *(planned)* | Not implemented yet |

- When the specification and the code differ, neither wins by default: ask the Product Owner. Do not change code or rules to settle it on your own.
- Never invent or infer a rule. If something is unclear or missing, ask.
- Change this file in the same pull request that changes a rule.
- Days and calendar dates are in Lisbon time (Europe/Lisbon).

## Rule catalogue

### Accounts and companies

| ID | Rule | Boundaries | Status |
|---|---|---|---|
| BR1 | A tourist can register only from the minimum age of 18 | One day short of 18 is refused; exactly 18 is accepted | Implemented |
| BR2 | An account email is unique across the platform, ignoring case | With `a@x.com` taken, `A@x.com` is refused | Implemented (enforced by Keycloak) |
| BR3 | An operator only accesses their own company's data | Another company's vehicle: 403 | Implemented |

**As built:**

- Roles are `TOURIST`, `OPERATOR` and `ADMIN`. Tourists sign up themselves; only they need a birth date.
- BR1 also applies when the `TOURIST` role is given to an existing account.
- Company names are unique ignoring case. NIFs have 9 digits and are unique.
- A company and its first operator are created together or not at all.
- Deactivating a company disables its operators' accounts and ends their sessions; reactivating it enables them.
- An operator always has an active company. A new operator profile has no company until an admin sets it.
- An admin cannot remove their own `ADMIN` role or deactivate themselves.

### Hubs, vehicles and drivers

| ID | Rule | Boundaries | Status |
|---|---|---|---|
| BR4 | A hub cannot store more vehicles than its maximum | Maximum 10: the 10th is accepted, the 11th refused | Implemented |
| BR5 | A vehicle only changes state along valid transitions (see [Vehicle lifecycle](#vehicle-lifecycle)) | In use to inactive, in use to maintenance and retired to available are refused; available to inactive is accepted | Differs |
| BR34 | Two drivers cannot have the same licence number | Driver A with 12345 and driver B with 12345: refused | Differs |

**As built:**

- The maximum of a hub cannot be set below the vehicles already there.
- Vehicle codes are unique on the platform, ignoring case.
- A reserved or in-use vehicle keeps its hub, energy type and licence category. A retired vehicle cannot be edited.
- A vehicle edit is refused if its new seats do not hold every scheduled trip, or a driver of one lacks the new licence category.
- A vehicle taken out of service leaves its scheduled trips. They keep their driver; the tourists keep their bookings and are notified.
- Drivers have no account. A licence number is stored trimmed and in upper case.
- The fleet telemetry (SCRUM-264) sets a vehicle's energy level, position and lock state. BR7 uses that energy level. Its hub stays the one the operator chose; the telemetry never changes it.
- The telemetry follows the trips (SCRUM-429): a vehicle is unlocked when its trip starts and locked when it ends, once the change is committed. Unlocked, it rides the trip's route and goes back to its hub (SCRUM-432). A vehicle on no trip in progress that reports itself unlocked at a hub is locked again, so one whose lock was refused while it still rode is never left unlocked. A command that cannot be sent (broker down, telemetry off) never stops the trip from starting or ending.
- A fault reported by the telemetry is only recorded and shown to the operator. The vehicle keeps its state and no maintenance ticket is opened: the operator decides (team decision for SCRUM-264).
- A licence already expired cannot be registered (expiring today is accepted). One that expires later is flagged.
- A driver holds one or more of the platform's licence categories.

#### Vehicle lifecycle

A new vehicle is `INACTIVE`. `RETIRED` is final. The diagram's `MAINTENANCE` is `UNDER_MAINTENANCE` in the code.

| From | To | Trigger | In the code |
|---|---|---|---|
| `INACTIVE` | `AVAILABLE` | Activate | By the operator |
| `AVAILABLE` | `INACTIVE` | Deactivate | By the operator |
| `AVAILABLE` | `RESERVED` | Booked for a period | When assigned to a scheduled trip |
| `RESERVED` | `AVAILABLE` | Booking cancelled or expired | When it has no scheduled trip left |
| `RESERVED` | `IN_USE` | Trip starts | Also from `AVAILABLE` |
| `AVAILABLE` | `IN_USE` | Immediate rental | Rentals are *(planned)* |
| `IN_USE` | `AVAILABLE` | Use ends | `RESERVED` if it has other scheduled trips |
| `AVAILABLE` or `RESERVED` | `UNDER_MAINTENANCE` | Ticket opened | Only way into maintenance |
| `UNDER_MAINTENANCE` | `AVAILABLE` | Ticket closed | Repaired or cancelled, and no other open ticket |
| `UNDER_MAINTENANCE` | `RETIRED` | Not repairable | Same, on closing a ticket |
| `INACTIVE` | `RETIRED` | Retire | By the operator |

### Rules of use

| ID | Rule | Boundaries | Status |
|---|---|---|---|
| BR31 | An operator's rules of use must be valid, and changes apply only to new bookings | Opening time equal to closing time refused; a price of -0.01 EUR refused; existing bookings unchanged | Implemented |

Each company sets its own. A company that never saved any has the defaults.

| Setting | Default | Rule |
|---|---|---|
| Minimum trip duration | 30 minutes | |
| Maximum trip duration | 8 hours | |
| Booking cutoff before departure | 30 minutes | BR12 |
| Time to pay a booking | 15 minutes | BR15 |
| Minimum energy level (battery vehicles) | 30% | BR7 |
| Turnaround gap between trips | 15 minutes | BR8 |

**As built:**

- The minimum duration cannot be above the maximum.
- A new trip, or a change of schedule or departure hub, fits the duration range and one opening of the hub.
- A closing time earlier than the opening time is after midnight.
- A change that keeps the schedule (for example, the price) is not checked against newer rules.
- A booking keeps its price and deadline to pay when the rules or the trip's price change.
- A price per seat is above zero.
- New opening hours can leave scheduled trips outside them: those stay scheduled with their bookings, and the operator is told which ones.

### Trips

| ID | Rule | Boundaries | Status |
|---|---|---|---|
| BR6 | A trip's capacity cannot exceed the seats of its assigned vehicle | 20 seats: capacity 20 accepted, 21 refused | Implemented |
| BR7 | A vehicle is assigned only if it is available and its energy is at or above the minimum | Minimum 30%: 29% refused, 30% accepted; under maintenance refused | Differs |
| BR8 | A vehicle or driver is not assigned to two overlapping trips, including a turnaround gap | Gap of 15 minutes: 14 refused, 15 accepted | Implemented (the gap is set by each company) |
| BR9 | A driver is assigned only with a licence valid on the trip date, in the category of the vehicle | Expiry on the trip day accepted; the day before refused | Implemented (valid until the day the trip ends) |
| BR10 | When an operator changes a trip, its capacity cannot go below the seats booked | 12 booked: 12 accepted, 11 refused | Implemented |

**As built:**

- *Creating:* the departure hub is the company's. The end is after the start, and the start is not in the past. A route has at least a departure and an arrival point. A new trip has no vehicle or driver, and tourists only see it once it has both.
- *Assigning and changing:* only a scheduled trip is assigned, changed or cancelled. An assignment keeps what is not sent. The vehicle is at the trip's hub.
- A change is refused if the vehicle (seats, hub), the driver (licence) or their availability no longer fits.
- A new schedule notifies the tourists, who may then [cancel with a full refund](#cancellations-payments-and-refunds).
- Cancelling a trip frees its vehicle and driver.
- *Starting:* only a scheduled trip with a vehicle and a driver starts, and the driver is on no other trip in progress. It puts the vehicle in use and expires the trip's unpaid bookings.
- *Ending:* needs a trip in progress with an actual start. Paid bookings become completed.
- *Correcting times:* a time is never in the future, a start is never before the scheduled start, and the end is after the start.
- A completed trip with an actual end is corrected only while it ended less than 24 hours ago (exactly 24 is too late).
- A trip in progress only has its start corrected. Scheduled and cancelled trips have nothing to correct.
- A correction that changes the times notifies tourists with confirmed or completed bookings.

#### Trip lifecycle

| From | To | Trigger | In the code |
|---|---|---|---|
| New | `SCHEDULED` | Created with route, schedule, capacity and price | Same |
| `SCHEDULED` | `IN_PROGRESS` | Started, manually or automatically | Manual only |
| `IN_PROGRESS` | `COMPLETED` | Ended, manually or automatically | Manual only |
| `SCHEDULED` | `CANCELLED` | Cancelled by the operator | Same |

### Bookings and itineraries

| ID | Rule | Boundaries | Status |
|---|---|---|---|
| BR11 | A booking asks for 1 up to the remaining seats, and seats are never oversold | 5 left: 0 refused, 5 accepted, 6 refused; of two simultaneous bookings for the last seat, only one succeeds | Implemented |
| BR12 | A trip is booked only up to a cutoff before departure | Cutoff 30 minutes: 30 before accepted, 29 refused | Implemented (set by each company) |
| BR13 | Itinerary trips do not overlap and keep a minimum transfer gap; they may belong to several companies | Gap of 15 minutes: 14 refused, 15 accepted; at most 10 trips, the 11th refused | Differs |
| BR14 | An itinerary is booked all at once: if any trip cannot be booked, nothing is | Last trip full: the whole itinerary is refused and no seats are held | Implemented |
| BR15 | An unpaid online booking holds its seats for a limited time | Hold 15 minutes: held at 14:59, released at 15:01 | Implemented (set by each company) |
| BR33 | One person cannot buy all the seats of a trip: each vehicle type has a limit | Tuk-tuk 4, moliceiro 10, tourist train 10, kart 8 | Implemented |

**As built:**

- Trips inside the cutoff, started or cancelled are not offered.
- A tourist with an unpaid booking on a trip adds seats to it, without restarting the time to pay.
- A paid booking cannot change: the tourist cancels it and books again.
- A booking gets a code only when its payment confirms it.
- A tourist builds one draft itinerary at a time, and may start another while a booked one waits for payment. All its trips take the same number of seats.
- An itinerary trip that changed shows why it is unavailable, and blocks the booking until substituted or removed.
- An itinerary with only cancelled or expired bookings is cancelled. One with a completed trip stays booked.

#### Booking lifecycle

| From | To | Trigger | In the code |
|---|---|---|---|
| New | `PENDING_PAYMENT` | A tourist books seats | Same |
| `PENDING_PAYMENT` | `CONFIRMED` | Payment | Online payment (BR24). Paying in person is *(planned)* |
| `PENDING_PAYMENT` | `EXPIRED` | Time to pay is over | Also when the trip starts |
| `PENDING_PAYMENT` | `CANCELLED` | The tourist cancels | Also when the trip is cancelled |
| `CONFIRMED` | `CANCELLED` | The tourist cancels, or the trip is cancelled | Same |
| `CONFIRMED` | `COMPLETED` | The trip is completed | Same |

The diagram needs fixing: both arrows to `CONFIRMED` are labelled "pay in person chosen", and the arrow to `EXPIRED` is labelled "Text".

### Cancellations, payments and refunds

| ID | Rule | Boundaries | Status |
|---|---|---|---|
| BR16 | A cancellation's refund depends on the time before the trip: 100% at 24 hours or more, 50% from 2 up to 24 hours, 0% under 2 hours. Cancelling one itinerary trip refunds only that trip | Exactly 24 h: 100%; 23 h 59 min: 50%; exactly 2 h: 50%; 1 h 59 min: 0% | Implemented |
| BR17 | When the operator cancels a trip, all its bookings are cancelled with a full refund | 0, 1 or several bookings: all refunded 100% | Implemented |
| BR24 | A booking is confirmed only after Stripe reports a successful payment, and a repeated webhook has no further effect | Success confirms; failure stays pending; a duplicate does not confirm twice | Implemented |
| BR25 | An itinerary payment is split by company, and the parts add up exactly to the total | 10.00 EUR across 3 companies adds up to 10.00 EUR to the cent | Implemented |
| BR26 | A cash payment is recorded by an operator of the trip's company before the trip starts, for exactly the amount due | 1 minute before the start accepted; at or after it, or another amount, refused | *(planned)* |
| BR27 | A refund is never more than the amount paid | Paid 20 EUR: 20 accepted, 20.01 refused | Implemented |

**As built:**

- A tourist pays a booking, a whole booked itinerary, or a cart of single trips and whole itineraries, never part of an itinerary, and only within the time to pay.
- A successful payment that arrives after expiry or after its trip started, or for a paid booking, is refunded automatically.
- Payments are Stripe test mode or a fake gateway: no real money.
- A tourist cancels a single booking, an itinerary trip, or a whole booked itinerary (not once under way). A started trip cannot be cancelled.
- A cancelled booking is kept and releases its seats. An unpaid one has no refund.
- Only a booking paid online is refunded, to the payment that paid it, at most once. Amounts are rounded down to the cent.
- A booking whose trip the operator rescheduled is refunded in full.
- A trip cancelled in the cart no longer counts when the rest of its itinerary is paid.

### Kart rentals

| ID | Rule | Boundaries | Status |
|---|---|---|---|
| BR18 | A rental lasts between the minimum and maximum duration, within the hub's opening hours | 29 minutes refused (minimum 30); 8 h accepted, 8 h 01 refused; ending at closing time accepted, 1 minute later refused | *(planned)* |
| BR19 | A kart has no overlapping rentals, and a tourist at most one active rental | Back-to-back accepted; 1 minute of overlap or a second active rental refused | *(planned)* |
| BR20 | A kart is rented immediately only if available, locked at the hub and with enough battery | Minimum 20%: 19% refused, 20% accepted; unlocked refused | *(planned)* |
| BR21 | A kart unlocks only after its deposit is paid | Deposit 50 EUR: unpaid refused, paid accepted | *(planned)* |
| BR22 | A late return is charged for every started block after a grace period | Grace 10 min, blocks of 15 min: 10 late costs nothing; 11 and 25 cost 1 block; 26 costs 2 | *(planned)* |
| BR23 | Damage withheld from a deposit is above zero, at most what is left of it, linked to a ticket, and applied within a time limit after the return | 50 EUR deposit with 10 EUR overtime: 0 refused, 40 accepted, 40.01 refused; with a 7-day limit, day 8 refused | *(planned)* |

### Maintenance and problem reports

| ID | Rule | Boundaries | Status |
|---|---|---|---|
| BR28 | Only a tourist who booked or rented a vehicle can report a problem with it; opening a ticket puts the vehicle under maintenance | A tourist without a booking or rental gets 403 | Differs |
| BR29 | A ticket's SLA deadline depends on its priority, and the ticket goes to a technician of the same company | High 4 h, medium 24 h, low 72 h; another company's technician refused | Differs |
| BR30 | A ticket meets its SLA if closed by the deadline; the vehicle is available again only without other open tickets | Closed exactly at the deadline: met; 1 s later: breached | Implemented |

**As built:**

- A ticket has a title, a priority and an optional description (up to 2000 characters).
- It is opened for an available, reserved or under-maintenance vehicle.
- A ticket is overdue only after its deadline. Closed and cancelled tickets never change and are never overdue.
- A not-repairable outcome retires the vehicle and closes its other open tickets.
- A tourist reports problems with no limit in number or time. The description is required (up to 2000 characters), and the vehicle is the one the trip had.
- Operators see their company's reports without knowing who the tourist is. Each operator marks them read separately.

#### Maintenance ticket lifecycle

| From | To | Trigger | In the code |
|---|---|---|---|
| New | `OPEN` | Ticket opened | Same |
| `OPEN` | `ASSIGNED` | Assigned to a technician | State only, no technician records |
| `ASSIGNED` | `ASSIGNED` | Reassigned to another technician | *(planned)* |
| `ASSIGNED` | `OPEN` | Not in the diagram | Unassigned. `AGENTS.md` calls the code's lifecycle "the PO's diagram" |
| `ASSIGNED` | `IN_PROGRESS` | Technician starts work | Same |
| `IN_PROGRESS` | `CLOSED` | Repaired | The outcome is repaired or not repairable |
| `OPEN` or `ASSIGNED` | `CANCELLED` | Duplicate or invalid report | Same |

### Revenue and dashboards

| ID | Rule | Boundaries | Status |
|---|---|---|---|
| BR32 | Revenue is confirmed payments minus refunds, grouped by day in Lisbon time | Payments at 23:59 and 00:01 count on different days | Implemented |

**As built:**

- The revenue period includes both days, and defaults to the last 30 days up to today. A start after the end is refused.
- Refunds count when recorded, including those still being sent. Unpaid bookings and late payments given back do not count.
- A trip whose vehicle was taken out of service counts without a vehicle.
- The tourist dashboard lists paid bookings only: active (confirmed) and past (completed).
- Total spent is paid minus refunded. Pending, failed and late payments given back whole are not charges.
- On the operator dashboard, booked seats count confirmed, completed and unpaid bookings still within their time to pay.

## Open differences

Between the specification and the code. Each one needs a decision, then an update to the specification, the code or this table.

| Rule | Specification | Code today |
|---|---|---|
| BR5 | A trip starts from reserved; maintenance goes to available | A trip also starts from available; a vehicle with other scheduled trips goes back to reserved; it leaves maintenance only with its last open ticket |
| BR7 | The vehicle is available | A reserved vehicle is also accepted. The minimum is set by each company and does not apply to diesel and petrol vehicles (the code says this was agreed with the PO) |
| BR13 | At most 10 trips, with the minimum transfer gap | Also requires all trips to fit within 5 days |
| BR28 | A tourist who booked or rented can report | Only for a completed booking. The report opens no ticket: the operator decides. Rentals do not exist |
| BR29 | The ticket goes to a technician of the same company | There are no technician records, only the `ASSIGNED` state |
| BR34 | Two drivers cannot share a licence number | Unique only within a company: another company may use the same number |

The previous `AGENTS.md` and code comments also use BR34 for refusing an already expired licence, and BR31 for hours that run past midnight. The specification's text does not include either.
