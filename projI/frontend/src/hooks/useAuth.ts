import { useContext } from 'react'
import { AuthContext, type AuthState } from '../contexts/AuthContext'

/** The logged-in user and login actions; must be used inside the auth provider (see main.tsx). */
export function useAuth(): AuthState {
  const auth = useContext(AuthContext)
  if (!auth) {
    throw new Error('useAuth must be used inside the auth provider')
  }
  return auth
}
