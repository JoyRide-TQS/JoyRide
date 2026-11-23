import { useState, type FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ApiError } from '../../services/ApiError'
import { adminKeys, registerCompany, updateCompany } from '../../services/admin'
import type { Company } from '../../types/admin'
import { errorMessage, primaryButton, secondaryButton } from '../operator/ui'
import { FormError, FormField } from './FormField'

interface Values {
  name: string
  email: string
  nif: string
  operatorEmail: string
  operatorFirstName: string
  operatorLastName: string
  temporaryPassword: string
}

const EMPTY: Values = {
  name: '',
  email: '',
  nif: '',
  operatorEmail: '',
  operatorFirstName: '',
  operatorLastName: '',
  temporaryPassword: '',
}

interface CompanyFormProps {
  /** The company to edit; without it the form registers a new company with its first operator */
  company?: Company
  onCancel: () => void
  onSaved: (company: Company) => void
}

/**
 * Registers a company with the account of its first operator, or edits a company (SCRUM-48). The API checks
 * everything: its messages are shown next to their field (400), or above the buttons for a name, NIF or email that is
 * already taken (409). Nothing is created when the API refuses the form.
 */
export function CompanyForm({ company, onCancel, onSaved }: CompanyFormProps) {
  const queryClient = useQueryClient()
  const [values, setValues] = useState<Values>(
    company ? { ...EMPTY, name: company.name, email: company.email, nif: company.nif } : EMPTY,
  )

  const save = useMutation({
    mutationFn: (current: Values) => {
      const data = { name: current.name.trim(), email: current.email.trim(), nif: current.nif.trim() }
      if (company) return updateCompany(company.id, data)
      return registerCompany({
        ...data,
        operator: {
          email: current.operatorEmail.trim(),
          firstName: current.operatorFirstName.trim(),
          lastName: current.operatorLastName.trim(),
          temporaryPassword: current.temporaryPassword,
        },
      })
    },
    onSuccess: async (saved) => {
      await queryClient.invalidateQueries({ queryKey: adminKeys.companies })
      await queryClient.invalidateQueries({ queryKey: adminKeys.accounts })
      onSaved(saved)
    },
  })

  const fieldErrors = save.error instanceof ApiError ? save.error.fieldErrors : {}
  const formError =
    save.isError && Object.keys(fieldErrors).length === 0
      ? errorMessage(save.error, 'Could not save the company. Check your connection and try again.')
      : null

  function set(field: keyof Values) {
    return (value: string) => setValues((current) => ({ ...current, [field]: value }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    save.mutate(values)
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <fieldset className="space-y-5">
        <legend className="text-sm font-semibold tracking-wide text-brand-orange uppercase">Company</legend>
        <FormField
          id="company-name"
          label="Name"
          value={values.name}
          onChange={set('name')}
          error={fieldErrors.name}
          required
          maxLength={255}
          placeholder="Ria Tours"
        />
        <div className="grid gap-5 sm:grid-cols-2">
          <FormField
            id="company-email"
            label="Contact email"
            type="email"
            value={values.email}
            onChange={set('email')}
            error={fieldErrors.email}
            required
            maxLength={255}
            placeholder="contact@company.pt"
          />
          <FormField
            id="company-nif"
            label="NIF"
            value={values.nif}
            onChange={set('nif')}
            error={fieldErrors.nif}
            required
            inputMode="numeric"
            pattern="\d{9}"
            maxLength={9}
            placeholder="500000000"
            hint="9 digits"
          />
        </div>
      </fieldset>

      {!company && (
        <fieldset className="space-y-5 border-t border-gray-100 pt-5">
          <legend className="text-sm font-semibold tracking-wide text-brand-orange uppercase">First operator</legend>
          <p className="text-sm text-gray-600">
            Their account is created with the role Operator. They log in with this temporary password and must choose a
            new one.
          </p>
          <FormField
            id="operator-email"
            label="Email"
            type="email"
            value={values.operatorEmail}
            onChange={set('operatorEmail')}
            error={fieldErrors['operator.email']}
            required
            maxLength={255}
            autoComplete="off"
          />
          <div className="grid gap-5 sm:grid-cols-2">
            <FormField
              id="operator-firstName"
              label="First name"
              value={values.operatorFirstName}
              onChange={set('operatorFirstName')}
              error={fieldErrors['operator.firstName']}
              required
              maxLength={255}
            />
            <FormField
              id="operator-lastName"
              label="Last name"
              value={values.operatorLastName}
              onChange={set('operatorLastName')}
              error={fieldErrors['operator.lastName']}
              required
              maxLength={255}
            />
          </div>
          <FormField
            id="operator-temporaryPassword"
            label="Temporary password"
            type="password"
            value={values.temporaryPassword}
            onChange={set('temporaryPassword')}
            error={fieldErrors['operator.temporaryPassword']}
            required
            minLength={8}
            maxLength={128}
            autoComplete="new-password"
            hint="At least 8 characters. Give it to the operator in person."
          />
        </fieldset>
      )}

      <FormError message={formError} />

      <div className="flex flex-wrap justify-end gap-3 border-t border-gray-100 pt-5">
        <button type="button" onClick={onCancel} className={secondaryButton}>
          Cancel
        </button>
        <button type="submit" disabled={save.isPending} className={primaryButton}>
          {save.isPending ? 'Saving…' : company ? 'Save changes' : 'Register company'}
        </button>
      </div>
    </form>
  )
}
