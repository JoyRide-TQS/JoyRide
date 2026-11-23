import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { Role } from '../../contexts/AuthContext'
import { ApiError } from '../../services/ApiError'
import { adminKeys, createAccount, listCompanies, setAccountRoles, updateAccount } from '../../services/admin'
import type { Account } from '../../types/admin'
import { errorMessage, primaryButton, secondaryButton } from '../operator/ui'
import { FormError, FormField, inputClass, labelClass } from './FormField'

/** What each role may do, as shown next to its checkbox. */
const ROLE_OPTIONS: { role: Role; label: string; description: string }[] = [
  { role: 'TOURIST', label: 'Tourist', description: 'Searches and books trips. Needs a birth date showing 18 or older.' },
  { role: 'OPERATOR', label: 'Operator', description: "Manages the hubs, vehicles, trips and services of their company." },
  { role: 'ADMIN', label: 'Admin', description: 'Manages companies, accounts and roles.' },
]

interface FormProps {
  onCancel: () => void
  onSaved: (account: Account) => void
}

function useSaveAccount<T>(save: (input: T) => Promise<Account>, onSaved: (account: Account) => void) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: save,
    onSuccess: async (saved) => {
      await queryClient.invalidateQueries({ queryKey: adminKeys.accounts })
      onSaved(saved)
    },
  })
}

/** The API's messages: per field (400), or for the whole form (409, 422, 502). */
function errorsOf(error: unknown, isError: boolean) {
  const fieldErrors = error instanceof ApiError ? error.fieldErrors : {}
  const formError =
    isError && Object.keys(fieldErrors).length === 0
      ? errorMessage(error, 'Could not save the account. Check your connection and try again.')
      : null
  return { fieldErrors, formError }
}

function Buttons({ pending, label, onCancel }: { pending: boolean; label: string; onCancel: () => void }) {
  return (
    <div className="flex flex-wrap justify-end gap-3 border-t border-gray-100 pt-5">
      <button type="button" onClick={onCancel} className={secondaryButton}>
        Cancel
      </button>
      <button type="submit" disabled={pending} className={primaryButton}>
        {pending ? 'Saving…' : label}
      </button>
    </div>
  )
}

/** Choose the account's roles and, for an operator, their company. */
function RolePicker({
  roles,
  companyId,
  allowTourist,
  onRolesChange,
  onCompanyChange,
  companyError,
}: {
  roles: Role[]
  companyId: string
  allowTourist: boolean
  onRolesChange: (roles: Role[]) => void
  onCompanyChange: (companyId: string) => void
  companyError?: string
}) {
  const companies = useQuery({ queryKey: adminKeys.companies, queryFn: ({ signal }) => listCompanies(signal) })
  const activeCompanies = companies.data?.filter((company) => company.active) ?? []

  function toggle(role: Role, checked: boolean) {
    onRolesChange(checked ? [...roles, role] : roles.filter((current) => current !== role))
  }

  return (
    <fieldset className="space-y-3">
      <legend className={labelClass}>Roles</legend>
      {ROLE_OPTIONS.filter((option) => allowTourist || option.role !== 'TOURIST').map((option) => (
        <label key={option.role} className="flex items-start gap-3 border border-gray-200 px-4 py-3 hover:bg-gray-50">
          <input
            type="checkbox"
            className="mt-1 h-4 w-4 accent-brand-navy"
            checked={roles.includes(option.role)}
            onChange={(event) => toggle(option.role, event.target.checked)}
          />
          <span>
            <span className="block font-medium text-brand-navy">{option.label}</span>
            <span className="block text-sm text-gray-600">{option.description}</span>
          </span>
        </label>
      ))}
      {roles.includes('OPERATOR') && (
        <div>
          <label htmlFor="account-company" className={labelClass}>
            Company
          </label>
          <select
            id="account-company"
            required
            value={companyId}
            onChange={(event) => onCompanyChange(event.target.value)}
            aria-invalid={companyError ? true : undefined}
            className={`${inputClass} ${companyError ? 'border-red-400' : 'border-gray-300'}`}
          >
            <option value="">{companies.isPending ? 'Loading companies…' : 'Choose a company'}</option>
            {activeCompanies.map((company) => (
              <option key={company.id} value={company.id}>
                {company.name}
              </option>
            ))}
          </select>
          {companyError && <p className="mt-1 text-sm text-red-700">{companyError}</p>}
        </div>
      )}
    </fieldset>
  )
}

/** Creates an operator or admin account with a temporary password (tourists sign up themselves). */
export function CreateAccountForm({ onCancel, onSaved }: FormProps) {
  const [values, setValues] = useState({ email: '', firstName: '', lastName: '', temporaryPassword: '' })
  const [roles, setRoles] = useState<Role[]>(['OPERATOR'])
  const [companyId, setCompanyId] = useState('')
  const save = useSaveAccount(createAccount, onSaved)
  const { fieldErrors, formError } = errorsOf(save.error, save.isError)

  function set(field: keyof typeof values) {
    return (value: string) => setValues((current) => ({ ...current, [field]: value }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    save.mutate({
      email: values.email.trim(),
      firstName: values.firstName.trim(),
      lastName: values.lastName.trim(),
      temporaryPassword: values.temporaryPassword,
      roles,
      companyId: roles.includes('OPERATOR') && companyId ? companyId : null,
    })
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <FormField id="new-email" label="Email" type="email" value={values.email} onChange={set('email')}
        error={fieldErrors.email} required maxLength={255} autoComplete="off" />
      <div className="grid gap-5 sm:grid-cols-2">
        <FormField id="new-firstName" label="First name" value={values.firstName} onChange={set('firstName')}
          error={fieldErrors.firstName} required maxLength={255} />
        <FormField id="new-lastName" label="Last name" value={values.lastName} onChange={set('lastName')}
          error={fieldErrors.lastName} required maxLength={255} />
      </div>
      <FormField id="new-temporaryPassword" label="Temporary password" type="password"
        value={values.temporaryPassword} onChange={set('temporaryPassword')} error={fieldErrors.temporaryPassword}
        required minLength={8} maxLength={128} autoComplete="new-password"
        hint="At least 8 characters. They must choose a new one at their first login." />
      <RolePicker roles={roles} companyId={companyId} allowTourist={false} onRolesChange={setRoles}
        onCompanyChange={setCompanyId} companyError={fieldErrors.companyId} />
      {fieldErrors.roles && <p className="text-sm text-red-700">{fieldErrors.roles}</p>}
      <FormError message={formError} />
      <Buttons pending={save.isPending} label="Create account" onCancel={onCancel} />
    </form>
  )
}

/** Edits an account's email (also their login name) and names. */
export function AccountProfileForm({ account, onCancel, onSaved }: FormProps & { account: Account }) {
  const [values, setValues] = useState({
    email: account.email ?? '',
    firstName: account.firstName ?? '',
    lastName: account.lastName ?? '',
  })
  const save = useSaveAccount((input: typeof values) => updateAccount(account.id, input), onSaved)
  const { fieldErrors, formError } = errorsOf(save.error, save.isError)

  function set(field: keyof typeof values) {
    return (value: string) => setValues((current) => ({ ...current, [field]: value }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    save.mutate({ email: values.email.trim(), firstName: values.firstName.trim(), lastName: values.lastName.trim() })
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <FormField id="edit-email" label="Email" type="email" value={values.email} onChange={set('email')}
        error={fieldErrors.email} required maxLength={255} hint="Also the email they log in with." />
      <div className="grid gap-5 sm:grid-cols-2">
        <FormField id="edit-firstName" label="First name" value={values.firstName} onChange={set('firstName')}
          error={fieldErrors.firstName} required maxLength={255} />
        <FormField id="edit-lastName" label="Last name" value={values.lastName} onChange={set('lastName')}
          error={fieldErrors.lastName} required maxLength={255} />
      </div>
      <FormError message={formError} />
      <Buttons pending={save.isPending} label="Save changes" onCancel={onCancel} />
    </form>
  )
}

/** Sets an account's roles: TOURIST, OPERATOR (with their company) and ADMIN. */
export function AccountRolesForm({ account, onCancel, onSaved }: FormProps & { account: Account }) {
  const [roles, setRoles] = useState<Role[]>(account.roles)
  const [companyId, setCompanyId] = useState(account.companyId ?? '')
  const save = useSaveAccount(
    (input: { roles: Role[]; companyId: string | null }) => setAccountRoles(account.id, input),
    onSaved,
  )
  const { fieldErrors, formError } = errorsOf(save.error, save.isError)

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    save.mutate({ roles, companyId: roles.includes('OPERATOR') && companyId ? companyId : null })
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <RolePicker roles={roles} companyId={companyId} allowTourist onRolesChange={setRoles}
        onCompanyChange={setCompanyId} companyError={fieldErrors.companyId} />
      {roles.length === 0 && <p className="text-sm text-gray-600">Choose at least one role.</p>}
      {fieldErrors.roles && <p className="text-sm text-red-700">{fieldErrors.roles}</p>}
      <FormError message={formError} />
      <div className="flex flex-wrap justify-end gap-3 border-t border-gray-100 pt-5">
        <button type="button" onClick={onCancel} className={secondaryButton}>
          Cancel
        </button>
        <button type="submit" disabled={save.isPending || roles.length === 0} className={primaryButton}>
          {save.isPending ? 'Saving…' : 'Save roles'}
        </button>
      </div>
    </form>
  )
}
