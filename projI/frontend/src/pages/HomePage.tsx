import touristTrain from '../assets/comboio-turistico.jpg'
import moliceiro from '../assets/moliceiro.jpg'
import tuktuk from '../assets/tuktuk.jpg'
import { CompaniesSection } from '../components/landing/CompaniesSection'
import { StreakCarousel, type Slide } from '../components/landing/StreakCarousel'
import { useAuth } from '../hooks/useAuth'

const SLIDES: Slide[] = [
  { src: moliceiro, alt: 'Moliceiro boat tour' },
  { src: tuktuk, alt: 'Tuk-tuk tour' },
  { src: touristTrain, alt: 'Tourist train ride' },
]

const button = 'clip-corners px-5 py-2.5 font-medium'

/**
 * Landing page: what JoyRide is for tourists (with sign-up and login for visitors) and, below, for companies
 * (CompaniesSection). Logged-in users with a role never stay
 * here (routes/index.tsx sends them to their area).
 */
export function HomePage() {
  const { authenticated, login, register } = useAuth()

  return (
    <>
      <section className="mx-auto grid max-w-[100rem] items-center gap-12 px-6 py-12 lg:min-h-[calc(100vh-5rem)] lg:grid-cols-[2fr_3fr] lg:px-16">
        <div>
          <h1 className="mt-2 text-4xl leading-tight font-bold text-brand-navy sm:text-5xl">
            Plan your whole trip <span className="text-brand-orange">in one ride</span>
          </h1>
          <p className="mt-5 max-w-lg text-gray-600">
            Search tourist trips, book your seats, combine trips from different companies into one itinerary, rent
            vehicles and pay online.
          </p>

          {!authenticated && (
            <div className="mt-8">
              <div className="flex flex-wrap gap-3">
                <button
                  type="button"
                  className={`${button} bg-brand-navy text-white hover:bg-brand-navy/85`}
                  onClick={() => register('/')}
                  aria-describedby="why-account"
                >
                  Create account
                </button>
                <button
                  type="button"
                  className={`${button} border border-gray-300 hover:bg-gray-50`}
                  onClick={() => login('/')}
                >
                  Log in
                </button>
              </div>

              {/* Hand-drawn style arrow with a loop, from the note up to "Create account" */}
              <div className="mt-1 flex items-start gap-1 pl-8">
                <LoopArrow />
                <p id="why-account" className="mt-14 max-w-xs text-sm text-gray-600">
                  You need an account so that we can save your choices and guarantee that you have your trips waiting for you :)
                </p>
              </div>
            </div>
          )}
        </div>

        <StreakCarousel slides={SLIDES} label="JoyRide experiences" />
      </section>
      <CompaniesSection />
    </>
  )
}

/** Orange arrow with a loop (logo colours) that starts next to the note and points up at "Create account". */
function LoopArrow() {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 120 90"
      fill="none"
      strokeLinecap="round"
      strokeLinejoin="round"
      className="h-20 w-28 shrink-0"
    >
      <path
        className="stroke-brand-orange"
        strokeWidth="3"
        d="M112 80 C80 84 55 72 58 54 C60 40 78 40 76 54 C74 68 40 68 30 48 C24 36 22 22 22 8"
      />
      <path className="stroke-brand-orange" strokeWidth="3" d="M13 18 L22 6 L31 18" />
    </svg>
  )
}
