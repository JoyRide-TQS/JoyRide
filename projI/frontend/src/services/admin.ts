import type {
  Account,
  AccountInput,
  AccountPage,
  AccountProfileInput,
  AccountRolesInput,
  Company,
  CompanyInput,
  CompanyRegistrationInput,
} from '../types/admin'
import { api } from './apiClient'

/** Query keys of the admin pages, for TanStack Query (SCRUM-48). */
export const adminKeys = {
  companies: ['admin', 'companies'] as const,
  accounts: ['admin', 'accounts'] as const,
  accountPage: (search: string, page: number) => ['admin', 'accounts', search, page] as const,
}

/** GET /api/v1/companies: every company, by name. */
export function listCompanies(signal?: AbortSignal): Promise<Company[]> {
  return api.get<Company[]>('/api/v1/companies', signal)
}

/** POST /api/v1/companies: registers a company with its first operator (created in Keycloak). */
export function registerCompany(input: CompanyRegistrationInput): Promise<Company> {
  return api.post<Company>('/api/v1/companies', input)
}

/** PUT /api/v1/companies/{id}: edits a company's name, email and NIF. */
export function updateCompany(id: string, input: CompanyInput): Promise<Company> {
  return api.put<Company>(`/api/v1/companies/${encodeURIComponent(id)}`, input)
}

/** PUT /api/v1/companies/{id}/status: (de)activates a company and its operators' accounts. */
export function setCompanyActive(id: string, active: boolean): Promise<Company> {
  return api.put<Company>(`/api/v1/companies/${encodeURIComponent(id)}/status`, { active })
}

/** GET /api/v1/accounts: one page of accounts, optionally only those matching the search. */
export function listAccounts(search: string, page: number, size: number, signal?: AbortSignal): Promise<AccountPage> {
  const query = new URLSearchParams({ page: String(page), size: String(size) })
  if (search.trim()) query.set('search', search.trim())
  return api.get<AccountPage>(`/api/v1/accounts?${query.toString()}`, signal)
}

/** POST /api/v1/accounts: creates an operator or admin account. */
export function createAccount(input: AccountInput): Promise<Account> {
  return api.post<Account>('/api/v1/accounts', input)
}

/** PUT /api/v1/accounts/{id}: edits an account's email and names. */
export function updateAccount(id: string, input: AccountProfileInput): Promise<Account> {
  return api.put<Account>(`/api/v1/accounts/${encodeURIComponent(id)}`, input)
}

/** PUT /api/v1/accounts/{id}/roles: sets an account's roles (and the operator's company). */
export function setAccountRoles(id: string, input: AccountRolesInput): Promise<Account> {
  return api.put<Account>(`/api/v1/accounts/${encodeURIComponent(id)}/roles`, input)
}

/** PUT /api/v1/accounts/{id}/status: (de)activates an account; a deactivated account cannot log in. */
export function setAccountEnabled(id: string, enabled: boolean): Promise<Account> {
  return api.put<Account>(`/api/v1/accounts/${encodeURIComponent(id)}/status`, { enabled })
}
