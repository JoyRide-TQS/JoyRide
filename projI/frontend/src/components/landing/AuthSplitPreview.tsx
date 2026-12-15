import logo from '../../assets/JoyRide-logo.svg'
import { AUTH_TRANSITION_NAMES, HERO_SLIDES, HERO_TEXT } from './heroContent'
import { HeroTitle } from './HeroTitle'
import { StreakCarousel } from './StreakCarousel'

/**
 * The last frame of the animation to Keycloak's login or sign-up page (utils/authTransition.ts): the landing
 * content in the left half and Keycloak's grey background in the right half, where the form will appear. Keycloak's
 * page opens with the same layout (projI/keycloak-theme/src/login/BrandPanel.tsx), so keep both in step.
 * It is only a picture of what comes next: hidden from assistive technology and not interactive.
 */
export function AuthSplitPreview() {
  return (
    <div aria-hidden="true" inert className="fixed inset-0 z-50 grid grid-cols-2 bg-white">
      <div className="relative flex flex-col justify-center-safe overflow-y-auto px-16 pt-20 pb-10">
        <img src={logo} alt="" className="absolute top-4 left-6 h-10 w-auto" />
        <p
          className="text-4xl leading-tight font-bold text-brand-navy xl:text-5xl"
          style={{ viewTransitionName: AUTH_TRANSITION_NAMES.title }}
        >
          <HeroTitle />
        </p>
        <p className="mt-5 max-w-lg text-gray-600" style={{ viewTransitionName: AUTH_TRANSITION_NAMES.text }}>
          {HERO_TEXT}
        </p>
        <div className="mt-10" style={{ viewTransitionName: AUTH_TRANSITION_NAMES.carousel }}>
          <StreakCarousel slides={HERO_SLIDES} label="JoyRide experiences" size="compact" />
        </div>
      </div>
      <div className="bg-gray-50" style={{ viewTransitionName: AUTH_TRANSITION_NAMES.panel }} />
    </div>
  )
}
