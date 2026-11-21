import { Link } from '@tanstack/react-router'

/** What JoyRide offers to tourist companies; follows the operator persona and scenarios of the Product Specification. */
const FEATURES = [
  {
    title: 'Fleet, hubs and drivers',
    text: "Register your hubs, vehicles and drivers in one place and follow each vehicle's state.",
  },
  {
    title: 'Trips without mistakes',
    text: 'Create trips with route, schedule, capacity and price, and assign only vehicles and licensed drivers that are available.',
  },
  {
    title: 'Maintenance on time',
    text: 'Open a ticket when a vehicle has a problem and follow its SLA deadline until it is fixed.',
  },
  {
    title: 'Payments under control',
    text: 'Receive online payments and record payments in person, so you always know what is paid and what is missing.',
  },
  {
    title: 'Your business at a glance',
    text: 'See your revenue, the trips of the day and the maintenance deadlines to make better decisions.',
  },
  {
    title: 'More tourists, fuller trips',
    text: "Tourists find your trips and combine them with other companies' trips into one itinerary.",
  },
]

/**
 * Landing page section for tourist companies, below the tourist hero. Companies cannot sign up by themselves
 * (an admin creates the company and its operators' accounts), so they contact the team on the contact page.
 */
export function CompaniesSection() {
  return (
    <section id="companies" aria-labelledby="companies-title" className="bg-brand-navy text-white">
      <div className="mx-auto max-w-[100rem] px-6 py-20 lg:px-16">
        <p className="font-semibold text-brand-orange">For companies</p>
        <h2 id="companies-title" className="mt-2 max-w-3xl text-3xl leading-tight font-bold sm:text-4xl">
          Your whole operation <span className="text-brand-yellow">in one place</span>
        </h2>

        <ul className="mt-12 grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {FEATURES.map((feature) => (
            <li key={feature.title} className="border border-white/10 bg-white/5 p-6">
              {/* Slanted bar, like the stripes of the logo */}
              <span aria-hidden="true" className="block h-1.5 w-10 -skew-x-[30deg] bg-brand-orange" />
              <h3 className="mt-4 text-lg font-semibold">{feature.title}</h3>
              <p className="mt-2 text-sm leading-relaxed text-white/70">{feature.text}</p>
            </li>
          ))}
        </ul>

        <div className="mt-12 flex flex-col gap-5 border-t border-white/10 pt-8 sm:flex-row sm:items-center sm:justify-between">
          <p className="max-w-2xl text-white/75">
            <span className="font-semibold text-white">How to join: </span>
            the JoyRide team registers your company and its operators, who then sets up the hubs and the fleet.
          </p>
          <Link
            to="/contact"
            className="clip-corners shrink-0 bg-brand-orange px-5 py-2.5 font-medium text-brand-navy hover:bg-brand-yellow"
          >
            Contact the JoyRide team
          </Link>
        </div>
      </div>

      {/*
        The navy section ends in a wave (with a yellow line along it) into the white footer below. The white
        background is pulled 1px down to cover the footer's top line, so the two read as one.
      */}
      <svg
        aria-hidden="true"
        viewBox="0 0 1440 140"
        preserveAspectRatio="none"
        className="relative -mb-px block h-20 w-full bg-white sm:h-28"
      >
        <path
          className="fill-brand-yellow"
          d="M0,0 H1440 V58 C1300,78 1100,128 880,118 C620,106 420,48 220,58 C120,63 50,78 0,88 Z"
        />
        <path
          className="fill-brand-navy"
          d="M0,0 H1440 V42 C1300,62 1100,112 880,102 C620,90 420,32 220,42 C120,47 50,62 0,72 Z"
        />
      </svg>
    </section>
  )
}
