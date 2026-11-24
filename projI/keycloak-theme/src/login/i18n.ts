import { i18nBuilder } from 'keycloakify/login'
import type { ThemeName } from '../kc.gen'

/** @see https://docs.keycloakify.dev/features/i18n */
const { useI18n, ofTypeI18n } = i18nBuilder
  .withThemeName<ThemeName>()
  .withCustomTranslations({
    en: {
      // Sign-up page: link back to the login page, under the Register button (see #kc-form-options in index.css).
      // The whole sentence is the link, so it is easy to tap; <strong> marks the action.
      backToLogin: 'Already have an account? <strong>Log in</strong>',
    },
  })
  .build()

type I18n = typeof ofTypeI18n

export { useI18n, type I18n }
