import touristTrain from '../assets/comboio-turistico.jpg'
import logo from '../assets/JoyRide-logo.svg'
import moliceiro from '../assets/moliceiro.jpg'
import tuktuk from '../assets/tuktuk.jpg'
import { StreakCarousel, type Slide } from './StreakCarousel'

/*
 * Copy of the web UI's landing content (projI/frontend/src/components/landing/heroContent.ts and HeroTitle.tsx)
 * with the layout of its split screen (AuthSplitPreview.tsx): the web UI animates to this layout before it opens
 * this page, so the two must match. Change them together.
 */
const SLIDES: Slide[] = [
  { src: moliceiro, alt: 'Moliceiro boat tour' },
  { src: tuktuk, alt: 'Tuk-tuk tour' },
  { src: touristTrain, alt: 'Tourist train ride' },
]

/**
 * Left half of the login and sign-up pages on large screens: the JoyRide logo, headline and carousel, as on the
 * landing page. Hidden on small screens, where the form takes the whole width.
 */
export function BrandPanel({ appUrl }: { appUrl?: string }) {
  const logoImage = <img src={logo} alt="JoyRide" className="h-10 w-auto" />

  return (
    <aside className="fixed inset-y-0 left-0 hidden w-1/2 flex-col justify-center-safe overflow-y-auto bg-white px-16 pt-20 pb-10 lg:flex">
      <div className="absolute top-4 left-6">{appUrl ? <a href={appUrl}>{logoImage}</a> : logoImage}</div>
      <p className="text-4xl leading-tight font-bold text-brand-navy xl:text-5xl">
        Plan your whole trip <span className="text-brand-orange-dark">in one ride</span>
      </p>
      <p className="mt-5 max-w-lg text-gray-600">
        Search tourist trips, book your seats, combine trips from different companies into one itinerary, rent vehicles
        and pay online.
      </p>
      <div className="mt-10">
        <StreakCarousel slides={SLIDES} label="JoyRide experiences" size="compact" />
      </div>
    </aside>
  )
}
