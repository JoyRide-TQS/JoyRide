// Copy of projI/frontend/src/components/landing/StreakCarousel.tsx,
// as the Keycloak theme is a separate app: change both together.
import { useEffect, useState } from 'react'

export interface Slide {
  src: string
  alt: string
}

const AUTOPLAY_MS = 5000

/**
 * Height of the streaks: large on the landing page, compact in the left half of the login split screen. There the
 * compact streaks shrink on short windows (down to 9 or 10rem), so the headline, text and carousel fit without a
 * scrollbar; 32rem and 28rem are the panel's padding and the rest of its content.
 */
const HEIGHTS = {
  large: 'h-72 sm:h-[26rem] xl:h-[32rem]',
  compact: 'h-[clamp(9rem,calc(100dvh-32rem),16rem)] xl:h-[clamp(10rem,calc(100dvh-28rem),20rem)]',
}

/**
 * Carousel of slanted image streaks, one per slide, that never change place: the selected streak is wide and the
 * others are narrow. The arrows (or the timer) select the next or previous streak; the old one shrinks while the
 * new one expands. Autoplay stops while the pointer or keyboard focus is on the carousel, and when the user
 * prefers reduced motion.
 */
export function StreakCarousel({
  slides,
  label,
  size = 'large',
}: {
  slides: Slide[]
  label: string
  size?: keyof typeof HEIGHTS
}) {
  const [selected, setSelected] = useState(0)
  const [paused, setPaused] = useState(false)
  const count = slides.length

  const next = () => setSelected((index) => (index + 1) % count)
  const previous = () => setSelected((index) => (index - 1 + count) % count)

  useEffect(() => {
    const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    if (paused || reducedMotion || count < 2) {
      return
    }
    const timer = window.setInterval(() => setSelected((index) => (index + 1) % count), AUTOPLAY_MS)
    return () => window.clearInterval(timer)
  }, [paused, count])

  if (count === 0) {
    return null
  }

  return (
    <section
      aria-roledescription="carousel"
      aria-label={label}
      onMouseEnter={() => setPaused(true)}
      onMouseLeave={() => setPaused(false)}
      onFocus={() => setPaused(true)}
      onBlur={() => setPaused(false)}
    >
      <div className={`flex items-stretch justify-center gap-3 px-8 sm:gap-5 sm:px-12 xl:px-16 ${HEIGHTS[size]}`}>
        {slides.map((slide, index) => (
          // The streak is slanted; the image inside is slanted back so it stays upright. Slanting it back leaves
          // a triangle uncovered on each side, so the image is wider than the streak (by 5rem on each side, enough
          // for the tallest streak) and the overflow is hidden. Only the width animates, so streaks keep their place.
          <div
            key={slide.src}
            className={`${index === selected ? 'w-1/2' : 'w-1/5'} relative -skew-x-12 overflow-hidden border-[6px] border-white shadow-xl ring-1 ring-gray-200 motion-safe:transition-[width] motion-safe:duration-500 motion-safe:ease-in-out`}
          >
            <img
              src={slide.src}
              alt={slide.alt}
              className="absolute inset-y-0 -left-20 h-full w-[calc(100%+10rem)] max-w-none skew-x-12 object-cover"
            />
          </div>
        ))}
      </div>

      <div className="mt-6 flex justify-end gap-2 pr-6">
        <button
          type="button"
          aria-label="Previous image"
          className="clip-corners border border-brand-navy px-4 py-1.5 text-brand-navy hover:bg-gray-50"
          onClick={previous}
        >
          ←
        </button>
        <button
          type="button"
          aria-label="Next image"
          className="clip-corners bg-brand-orange px-4 py-1.5 text-white hover:bg-brand-yellow hover:text-brand-navy"
          onClick={next}
        >
          →
        </button>
      </div>

      {/* Announces the change to screen readers only when the user moves the carousel, not on every autoplay step */}
      <p className="sr-only" aria-live={paused ? 'polite' : 'off'}>
        {`Image ${selected + 1} of ${count}: ${slides[selected].alt}`}
      </p>
    </section>
  )
}
