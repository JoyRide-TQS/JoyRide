import { Suspense, lazy } from 'react'
import type { ClassKey } from 'keycloakify/login'
import DefaultPage from 'keycloakify/login/DefaultPage'
import Template from 'keycloakify/login/Template'
import type { KcContext } from './KcContext'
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

  return (
    <Suspense>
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

const button = 'inline-flex cursor-pointer items-center justify-center rounded-md px-4 py-2 font-medium transition-colors'
const outlined = 'border border-gray-300 bg-white text-gray-700 hover:bg-gray-50'

const classes = {
  kcBodyClass: 'min-h-screen bg-gray-50 text-gray-900 antialiased',
  kcLoginClass: 'flex min-h-screen flex-col items-center justify-center px-4 py-10',
  kcHeaderClass: 'mb-6 text-center',
  kcHeaderWrapperClass: 'text-3xl font-bold text-blue-600',
  kcFormCardClass: 'w-full max-w-md rounded-xl bg-white p-8 shadow-md ring-1 ring-gray-200',
  kcFormHeaderClass: 'mb-6 text-xl font-semibold',
  kcContentWrapperClass: 'flex flex-col gap-1',
  kcFormClass: 'space-y-4',
  kcFormGroupClass: 'space-y-1',
  kcLabelWrapperClass: 'flex items-baseline gap-1 text-sm font-medium text-gray-700',
  kcLabelClass: 'text-sm font-medium text-gray-700',
  kcInputClass:
    'block w-full rounded-md border border-gray-300 bg-white px-3 py-2 shadow-sm ' +
    'focus:border-blue-500 focus:ring-2 focus:ring-blue-500/30 focus:outline-none',
  kcInputGroup: 'flex gap-2',
  kcInputErrorMessageClass: 'mt-1 block text-sm text-red-600',
  kcInputHelperTextBeforeClass: 'text-sm text-gray-500',
  kcInputHelperTextAfterClass: 'text-sm text-gray-500',
  kcFormPasswordVisibilityButtonClass: `${button} ${outlined} px-3 text-sm`,
  kcFormPasswordVisibilityIconShow: "not-italic before:content-['Show']",
  kcFormPasswordVisibilityIconHide: "not-italic before:content-['Hide']",
  kcFormSettingClass: 'flex items-center justify-between text-sm',
  kcFormOptionsWrapperClass: 'text-sm',
  kcCheckboxInputClass: 'mr-2 accent-blue-600',
  kcCheckInputClass: 'mr-2 accent-blue-600',
  kcFormButtonsClass: 'pt-2',
  kcButtonClass: button,
  kcButtonPrimaryClass: 'bg-blue-600 text-white hover:bg-blue-700',
  kcButtonDefaultClass: outlined,
  kcButtonSecondaryClass: outlined,
  kcButtonBlockClass: 'w-full',
  kcButtonLargeClass: 'py-2.5',
  kcAlertClass: 'flex gap-2 rounded-md border p-3 text-sm',
  kcSignUpClass: 'mt-6 text-center text-sm text-gray-600',
} satisfies { [key in ClassKey]?: string }
