/**
 * Texts of the legal pages. They describe the platform as built, from docs/BUSINESS-RULES.md (accounts, bookings,
 * payments, cancellations and refunds) and docs/SECURITY.md (personal data): when a rule or the data the platform
 * keeps changes, change these texts in the same pull request.
 */

export interface LegalSection {
  heading: string
  paragraphs?: string[]
  items?: string[]
}

export interface LegalText {
  title: string
  /** Date of the last change, shown under the title */
  updated: string
  intro: string
  sections: LegalSection[]
}

const UPDATED = '9 December 2026'

const ACADEMIC_PROJECT =
  'JoyRide is an academic project of the Software Testing and Quality course (TQS) at the University of Aveiro. ' +
  'Payments run in Stripe test mode or are simulated: no real money is charged and no real trips are sold.'

export const TERMS: LegalText = {
  title: 'Terms and conditions',
  updated: UPDATED,
  intro:
    'These terms explain how you can use JoyRide to find, book and pay for tourist trips run by several companies, ' +
    'and what happens when you or a company cancel or change a booking. ' +
    ACADEMIC_PROJECT,
  sections: [
    {
      heading: 'What JoyRide is',
      paragraphs: [
        'JoyRide brings the trips of several tourist companies (tuk-tuks, moliceiros, tourist trains and karts) into ' +
          'one place. The companies run the trips: they set their routes, schedules, prices and rules of use. ' +
          'JoyRide lets you search those trips, book seats, combine trips into one itinerary and pay online.',
      ],
    },
    {
      heading: 'Your account',
      items: [
        'You must be at least 18 years old to sign up as a tourist.',
        'Each email address can have only one account, whatever its upper or lower case.',
        'Keep your password to yourself: you are responsible for what is done with your account.',
        'Companies do not sign up by themselves. The JoyRide team registers a company and creates the accounts of ' +
          'its operators. When a company is deactivated, its operators can no longer log in.',
      ],
    },
    {
      heading: 'Booking trips',
      items: [
        'A booking takes from 1 seat up to the seats still free on the trip. Seats are never sold twice.',
        'One booking takes at most 4 seats on a tuk-tuk, 10 on a moliceiro, 10 on a tourist train and 8 on a kart.',
        'A trip can be booked only until a cutoff before departure, set by each company (30 minutes unless the ' +
          'company chose otherwise).',
        'An unpaid booking holds its seats only for the time to pay set by the company (15 minutes unless the ' +
          'company chose otherwise). After that it expires and the seats are released.',
        'Your booking is confirmed, and gets its code, only once its payment succeeds. A paid booking cannot be ' +
          'changed: cancel it and book again.',
      ],
    },
    {
      heading: 'Itineraries',
      items: [
        'An itinerary combines up to 10 trips, also from different companies, that fit within 5 days.',
        'Its trips cannot overlap and must leave a minimum gap between them to get from one to the next.',
        'An itinerary is booked all at once: if one of its trips cannot be booked, none of them is.',
        'Each company receives its own part of an itinerary payment, and the parts always add up to the total.',
      ],
    },
    {
      heading: 'Payments',
      items: [
        'You pay online with a card. The card details go straight to Stripe, our payment provider: JoyRide never ' +
          'sees or stores them.',
        'You can pay a booking, a whole itinerary, or a cart of several, but never part of an itinerary, and only ' +
          'within the time to pay.',
        'If a payment arrives after the booking expired, or for a booking already paid, it is refunded ' +
          'automatically.',
      ],
    },
    {
      heading: 'Cancellations and refunds',
      paragraphs: ['You can cancel a booking, one trip of an itinerary or a whole itinerary until the trip starts.'],
      items: [
        '24 hours or more before the trip: full refund.',
        'From 2 hours up to 24 hours before the trip: 50% refund.',
        'Less than 2 hours before the trip: no refund.',
        'Cancelling one trip of an itinerary refunds only that trip.',
        'An unpaid booking is simply cancelled: there is nothing to refund.',
        'A refund goes back to the payment that paid the booking, is never more than what you paid, and is rounded ' +
          'down to the cent.',
      ],
    },
    {
      heading: 'When a company changes or cancels a trip',
      items: [
        'If a company cancels a trip, all its bookings are cancelled and refunded in full.',
        'If a company changes the schedule of a trip, you are notified and may cancel your booking with a full ' +
          'refund.',
        'If the vehicle of a trip is taken out of service, you keep your booking and are notified.',
        "A company's new rules of use apply only to new bookings: your booking keeps its price and its time to pay.",
      ],
    },
    {
      heading: 'Reporting a problem',
      paragraphs: [
        'After a trip, you can report a problem with its vehicle. The company sees the report, but not who sent it.',
      ],
    },
  ],
}

export const PRIVACY: LegalText = {
  title: 'Privacy policy',
  updated: UPDATED,
  intro:
    'This policy explains which personal data JoyRide keeps, why, where it is kept and who it is shared with. ' +
    ACADEMIC_PROJECT,
  sections: [
    {
      heading: 'The data we keep',
      items: [
        'Your account: email address, first and last name, password and, for tourists, birth date. They are kept ' +
          'by Keycloak, our sign-in service, and never copied into JoyRide’s own database, which only keeps a link to ' +
          'your account.',
        'What you do on JoyRide: your bookings, itineraries, payments, refunds, notifications and problem reports.',
        'For companies: the details of the company, its hubs, vehicles and trips, and the names and driving ' +
          'licences of its drivers, who have no account.',
      ],
    },
    {
      heading: 'Why we use it',
      items: [
        'To create your account, let you log in and check that tourists are at least 18 years old.',
        'To book your seats, take your payments and send your refunds.',
        'To tell you when a trip you booked is changed or cancelled.',
        'To let each company run its trips, fleet and maintenance.',
      ],
    },
    {
      heading: 'Who can see it',
      items: [
        'Each company sees only its own data. Its operators see the problem reports about its vehicles without ' +
          'knowing who sent them.',
        'The JoyRide administrators manage the accounts and the companies on the platform.',
        'Card details go only to Stripe, our payment provider.',
        'When receipt emails are turned on, your email address and name, with your payment and reservations, are ' +
          'sent to EmailJS and to our mail provider to deliver the receipt.',
        'We do not sell your data or use it for advertising.',
      ],
    },
    {
      heading: 'Security',
      items: [
        'Every request needs a valid sign-in, and each role (tourist, operator, administrator) only reaches what it ' +
          'is allowed to.',
        'Our logs, metrics and error messages never hold personal data, passwords or sign-in tokens.',
        'Card payments use Stripe in test mode only.',
      ],
    },
    {
      heading: 'Stored in your browser',
      items: [
        'Keycloak keeps your sign-in session in cookies.',
        'JoyRide remembers in your browser when you last saw your notifications, and in the current tab whether you ' +
          'already closed a notice in the cart. It keeps no other data in your browser and uses no tracking or ' +
          'advertising cookies.',
      ],
    },
  ],
}
