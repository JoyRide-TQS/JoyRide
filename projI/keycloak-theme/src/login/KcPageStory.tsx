import { createGetKcContextMock } from 'keycloakify/login/KcContext'
import { kcEnvDefaults, themeNames } from '../kc.gen'
import type { KcContextExtension, KcContextExtensionPerPage } from './KcContext'

/** Fake Keycloak context, to preview the pages with `npm run dev` without Keycloak (see main.tsx). */
const kcContextExtension: KcContextExtension = {
  themeName: themeNames[0],
  properties: { ...kcEnvDefaults },
}
const kcContextExtensionPerPage: KcContextExtensionPerPage = {}

export const { getKcContextMock } = createGetKcContextMock({
  kcContextExtension,
  kcContextExtensionPerPage,
  overrides: {},
  overridesPerPage: {},
})
