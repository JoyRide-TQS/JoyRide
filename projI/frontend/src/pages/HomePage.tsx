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
            <div className="mt-8 flex flex-wrap gap-3">
              <button
                type="button"
                className={`${button} bg-brand-navy text-white hover:bg-brand-navy/85`}
                onClick={() => register('/')}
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
          )}
        </div>

        <StreakCarousel slides={SLIDES} label="JoyRide experiences" />
      </section>
      <CompaniesSection />
    </>
  )
}
