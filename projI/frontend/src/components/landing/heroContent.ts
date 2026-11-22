import touristTrain from '../../assets/comboio-turistico.jpg'
import moliceiro from '../../assets/moliceiro.jpg'
import tuktuk from '../../assets/tuktuk.jpg'
import type { Slide } from './StreakCarousel'

/*
 * The landing page's headline, text and images. Keycloak's login and sign-up pages show a copy of them in their left
 * half (projI/keycloak-theme/src/login/BrandPanel.tsx): change both together. The headline is in HeroTitle.tsx.
 */

export const HERO_SLIDES: Slide[] = [
  { src: moliceiro, alt: 'Moliceiro boat tour' },
  { src: tuktuk, alt: 'Tuk-tuk tour' },
  { src: touristTrain, alt: 'Tourist train ride' },
]

export const HERO_TEXT =
  'Search tourist trips, book your seats, combine trips from different companies into one itinerary, rent vehicles ' +
  'and pay online.'

/**
 * Names that pair each part of the landing page with the same part of the split screen (AuthSplitPreview), so the
 * browser's view transition moves it from one place to the other. A name may be on one element at a time.
 */
export const AUTH_TRANSITION_NAMES = {
  title: 'auth-title',
  text: 'auth-text',
  carousel: 'auth-carousel',
  panel: 'auth-panel',
} as const
