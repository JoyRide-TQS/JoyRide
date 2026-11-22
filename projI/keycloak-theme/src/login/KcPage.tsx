import { Suspense, lazy } from 'react'
import type { ClassKey } from 'keycloakify/login'
import DefaultPage from 'keycloakify/login/DefaultPage'
import Template from 'keycloakify/login/Template'
import type { KcContext } from './KcContext'
import { BackToApp } from './BackToApp'
import { BrandPanel } from './BrandPanel'
import { useI18n } from './i18n'
import '../index.css'

const UserProfileFormFields = lazy(() => import('keycloakify/login/UserProfileFormFields'))

/**
 * Every Keycloak login page (login, sign-up, errors, password reset, ...) with Keycloak's own CSS turned off
 * and its CSS classes mapped to Tailwind, so they look like the JoyRide web UI. Only the look changes:
 * the pages, their fields and their behaviour are Keycloak's.
 */
export default function KcPage({ kcContext }: { kcContext: KcContext }) {
  const { i18n } = useI18n({ kcContext })
  // The web UI's home page (the client's base URL); unknown on a few pages, which then have no way back
  const appUrl = 'baseUrl' in kcContext.client ? kcContext.client.baseUrl : undefined

  return (
    <Suspense>
      {/* Left half on large screens: the landing page's headline and carousel; the page itself is the right half */}
      <BrandPanel appUrl={appUrl} />
      <BackToApp appUrl={appUrl} />
      <DefaultPage
        kcContext={kcContext}
        i18n={i18n}
        classes={classes}
        Template={Template}
        doUseDefaultCss={false}
        UserProfileFormFields={UserProfileFormFields}
        doMakeUserConfirmPassword={true}
      />
    </Suspense>
  )
}

// Same buttons as the web UI: rectangular, with the corners cut on hover (clip-corners, in index.css)
const button = 'clip-corners inline-flex cursor-pointer items-center justify-center px-5 py-2.5 font-medium'
const outlined = 'border border-gray-300 bg-white text-brand-navy hover:bg-gray-50'
const focusRing = 'focus:border-brand-navy focus:ring-2 focus:ring-brand-orange/40 focus:outline-none'

const classes = {
  kcBodyClass: 'min-h-screen bg-gray-50 font-sans text-gray-900 antialiased',
  // On large screens the page is the right half; BrandPanel fills the left half
  kcLoginClass: 'flex min-h-screen flex-col items-center justify-center px-4 pt-20 pb-10 lg:ml-[50%] lg:py-10',
  // The logo above the card only on small screens; on large ones it is in BrandPanel
  kcHeaderClass: 'mb-8 text-center lg:hidden',
  kcHeaderWrapperClass: 'joyride-logo',
  // Square card with an orange bar on top, like the panels of the web UI
  // kc-card: slides in when the page is opened from the web UI (see main.tsx and index.css)
  kcFormCardClass: 'kc-card w-full max-w-md border border-gray-200 border-t-4 border-t-brand-orange bg-white p-8 shadow-md',
  kcFormHeaderClass: 'mb-6 flex flex-col',
  kcContentWrapperClass: 'flex flex-col gap-1',
  kcFormClass: 'space-y-4',
  kcFormGroupClass: 'space-y-1',
  kcLabelWrapperClass: 'flex items-baseline gap-1 text-sm font-medium text-brand-navy',
  kcLabelClass: 'text-sm font-medium text-brand-navy',
  kcInputClass: `block w-full border border-gray-300 bg-white px-3 py-2 ${focusRing}`,
  kcInputGroup: 'flex gap-2',
  kcInputErrorMessageClass: 'mt-1 block text-sm text-red-600',
  kcInputHelperTextBeforeClass: 'text-sm text-gray-500',
  kcInputHelperTextAfterClass: 'text-sm text-gray-500',
  kcFormPasswordVisibilityButtonClass: `${button} ${outlined} px-3 text-sm`,
  kcFormPasswordVisibilityIconShow: "not-italic before:content-['Show']",
  kcFormPasswordVisibilityIconHide: "not-italic before:content-['Hide']",
  kcFormSettingClass: 'flex items-center justify-between text-sm',
  kcFormOptionsWrapperClass: 'text-sm',
  kcCheckboxInputClass: 'mr-2 accent-brand-navy',
  kcCheckInputClass: 'mr-2 accent-brand-navy',
  kcFormButtonsClass: 'pt-2',
  kcButtonClass: button,
  kcButtonPrimaryClass: 'bg-brand-navy text-white hover:bg-brand-navy/85',
  kcButtonDefaultClass: outlined,
  kcButtonSecondaryClass: outlined,
  kcButtonBlockClass: 'w-full',
  kcButtonLargeClass: 'py-3',
  kcAlertClass: 'flex gap-2 border p-3 text-sm',
  kcSignUpClass: 'mt-6 text-center text-sm text-gray-600',
} satisfies { [key in ClassKey]?: string }
