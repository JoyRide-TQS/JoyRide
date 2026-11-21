import type { DeepPartial } from 'keycloakify/tools/DeepPartial'
import { createGetKcContextMock } from 'keycloakify/login/KcContext'
import { kcEnvDefaults, themeNames } from '../kc.gen'
import type { KcContext, KcContextExtension, KcContextExtensionPerPage } from './KcContext'
import KcPage from './KcPage'

/** Fake Keycloak context, to preview the pages with `npm run dev` (see main.tsx). */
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

export function createKcPageStory<PageId extends KcContext['pageId']>(params: { pageId: PageId }) {
  const { pageId } = params

  function KcPageStory(props: { kcContext?: DeepPartial<Extract<KcContext, { pageId: PageId }>> }) {
    return <KcPage kcContext={getKcContextMock({ pageId, overrides: props.kcContext })} />
  }

  return { KcPageStory }
}
