import { describe, expect, it } from 'vitest'
import { keycloakUrl } from './keycloak'

describe('keycloakUrl', () => {
  it('uses /auth on the origin the built app was loaded from', () => {
    expect(keycloakUrl(undefined, false, 'https://deti-tqs-11.ua.pt')).toBe('https://deti-tqs-11.ua.pt/auth')
  })

  it("uses the local stack's proxy when running npm run dev", () => {
    expect(keycloakUrl(undefined, true, 'http://localhost:3000')).toBe('http://localhost/auth')
  })

  it('prefers VITE_KEYCLOAK_URL, without a trailing slash', () => {
    expect(keycloakUrl('https://sso.example.test/auth/', false, 'http://localhost')).toBe('https://sso.example.test/auth')
  })

  it('treats an empty VITE_KEYCLOAK_URL as not set', () => {
    expect(keycloakUrl('', false, 'http://localhost')).toBe('http://localhost/auth')
  })
})
