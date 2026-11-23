import type { Role } from '../contexts/AuthContext'

/** A company, as returned by GET /api/v1/companies (backend: CompanyResponse). */
export interface Company {
  id: string
  name: string
  email: string
  /** Portuguese tax number, 9 digits */
  nif: string
  active: boolean
}

/** The new data of a company to edit (backend: CompanyRequest). */
export type CompanyInput = Omit<Company, 'id' | 'active'>

/** The account of an operator to create in Keycloak (backend: OperatorAccountRequest). */
export interface OperatorAccountInput {
  email: string
  firstName: string
  lastName: string
  /** First password; the operator changes it at their first login. Never stored by JoyRide. */
  temporaryPassword: string
}

/** A company to register with its first operator (backend: CompanyRegistrationRequest). */
export interface CompanyRegistrationInput extends CompanyInput {
  operator: OperatorAccountInput
}

/** An account, as returned by GET /api/v1/accounts (backend: AccountResponse). */
export interface Account {
  /** Id of the account in Keycloak */
  id: string
  email: string | null
  firstName: string | null
  lastName: string | null
  /** False if the account was deactivated: it cannot log in */
  enabled: boolean
  roles: Role[]
  /** The operator's company; null for other accounts */
  companyId: string | null
  companyName: string | null
}

/** One page of accounts (backend: AccountPageResponse). */
export interface AccountPage {
  items: Account[]
  /** Number of accounts that match the search, in every page */
  total: number
  page: number
  size: number
}

/** An operator or admin account to create (backend: AccountRequest). */
export interface AccountInput extends OperatorAccountInput {
  roles: Role[]
  companyId: string | null
}

/** The new email and names of an account (backend: AccountProfileRequest). */
export type AccountProfileInput = Omit<OperatorAccountInput, 'temporaryPassword'>

/** The roles an account must have (backend: AccountRolesRequest); companyId is required with OPERATOR. */
export interface AccountRolesInput {
  roles: Role[]
  companyId: string | null
}
