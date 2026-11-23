import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { CompanyForm } from '../../components/admin/CompanyForm'
import { Initial } from '../../components/admin/Initial'
import { StatusBadge } from '../../components/admin/StatusBadge'
import { dangerRowButton, rowButton, tableCard, tableHead, tableRow } from '../../components/admin/ui'
import { Dialog } from '../../components/operator/Dialog'
import { EmptyState, LoadError, Notice, PageHeader } from '../../components/operator/PageParts'
import { errorMessage, primaryButton, secondaryButton } from '../../components/operator/ui'
import { adminKeys, listCompanies, setCompanyActive } from '../../services/admin'
import type { Company } from '../../types/admin'

/** The form or confirmation on top of the page, if any. */
type Open =
  | { kind: 'none' }
  | { kind: 'register' }
  | { kind: 'edit'; company: Company }
  | { kind: 'status'; company: Company }

/**
 * The companies of the platform (SCRUM-48): the admin registers a company with its first operator, edits it, and
 * deactivates it, which also stops its operators from logging in.
 */
export function CompaniesPage() {
  const queryClient = useQueryClient()
  const [open, setOpen] = useState<Open>({ kind: 'none' })
  const [notice, setNotice] = useState<{ tone: 'success' | 'error'; text: string } | null>(null)

  const companies = useQuery({ queryKey: adminKeys.companies, queryFn: ({ signal }) => listCompanies(signal) })

  const changeStatus = useMutation({
    mutationFn: (company: Company) => setCompanyActive(company.id, !company.active),
    onSuccess: async (saved) => {
      await queryClient.invalidateQueries({ queryKey: adminKeys.companies })
      await queryClient.invalidateQueries({ queryKey: adminKeys.accounts })
      setNotice({
        tone: 'success',
        text: saved.active
          ? `${saved.name} was activated, with its operators.`
          : `${saved.name} was deactivated. Its operators can no longer log in.`,
      })
      setOpen({ kind: 'none' })
    },
    onError: (error) => {
      setNotice({ tone: 'error', text: errorMessage(error, 'Could not change the company. Try again.') })
      setOpen({ kind: 'none' })
    },
  })

  const close = () => setOpen({ kind: 'none' })

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <PageHeader eyebrow="Admin" title="Companies">
        <button type="button" className={primaryButton} onClick={() => setOpen({ kind: 'register' })}>
          Register company
        </button>
      </PageHeader>
      <p className="mt-3 max-w-2xl text-gray-600">
        The companies that offer trips on JoyRide. Each one is registered with its first operator, who then manages its
        hubs, vehicles, trips and services.
      </p>

      {notice && (
        <Notice tone={notice.tone} onDismiss={() => setNotice(null)}>
          {notice.text}
        </Notice>
      )}

      <section aria-label="Companies" aria-busy={companies.isFetching}>
        {companies.isPending && <p className="mt-6 text-gray-600">Loading companies…</p>}
        {companies.isError && (
          <LoadError title="Could not load the companies" error={companies.error} onRetry={() => void companies.refetch()} />
        )}
        {companies.data && companies.data.length === 0 && (
          <EmptyState title="No companies yet" text="Register the first company and its operator." />
        )}
        {companies.data && companies.data.length > 0 && (
          <div className={tableCard}>
            <table className="w-full min-w-[48rem] text-left text-sm">
              <thead className={tableHead}>
                <tr>
                  <th scope="col" className="px-5 py-3">Company</th>
                  <th scope="col" className="px-5 py-3">NIF</th>
                  <th scope="col" className="px-5 py-3">Status</th>
                  <th scope="col" className="px-5 py-3 text-right">
                    <span className="sr-only">Actions</span>
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-gray-100">
                {companies.data.map((company) => (
                  <tr key={company.id} className={`${tableRow} ${company.active ? '' : 'text-gray-500'}`}>
                    <td className="px-5 py-4">
                      <div className="flex items-center gap-3">
                        <Initial name={company.name} />
                        <span>
                          <span className="block font-semibold text-brand-navy">{company.name}</span>
                          <span className="block text-gray-500">{company.email}</span>
                        </span>
                      </div>
                    </td>
                    <td className="px-5 py-4 text-gray-600 tabular-nums">{company.nif}</td>
                    <td className="px-5 py-4">
                      <StatusBadge active={company.active} />
                    </td>
                    <td className="px-5 py-4">
                      <div className="flex flex-wrap justify-end gap-2">
                        <button
                          type="button"
                          className={rowButton}
                          aria-label={`Edit ${company.name}`}
                          onClick={() => setOpen({ kind: 'edit', company })}
                        >
                          Edit
                        </button>
                        <button
                          type="button"
                          className={company.active ? dangerRowButton : rowButton}
                          aria-label={`${company.active ? 'Deactivate' : 'Activate'} ${company.name}`}
                          onClick={() => setOpen({ kind: 'status', company })}
                        >
                          {company.active ? 'Deactivate' : 'Activate'}
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <Dialog
        open={open.kind === 'register' || open.kind === 'edit'}
        size="lg"
        title={open.kind === 'edit' ? `Edit ${open.company.name}` : 'Register a company'}
        onClose={close}
      >
        {(open.kind === 'register' || open.kind === 'edit') && (
          <CompanyForm
            key={open.kind === 'edit' ? open.company.id : 'new'}
            company={open.kind === 'edit' ? open.company : undefined}
            onCancel={close}
            onSaved={(saved) => {
              setNotice({
                tone: 'success',
                text:
                  open.kind === 'edit'
                    ? `${saved.name} was updated.`
                    : `${saved.name} was registered. Its operator can log in with the temporary password.`,
              })
              close()
            }}
          />
        )}
      </Dialog>

      <Dialog
        open={open.kind === 'status'}
        title={open.kind === 'status' ? `${open.company.active ? 'Deactivate' : 'Activate'} ${open.company.name}?` : ''}
        onClose={close}
      >
        {open.kind === 'status' && (
          <div className="space-y-5">
            <p className="text-gray-700">
              {open.company.active
                ? 'Its operators will no longer be able to log in, and its trips leave the search filters.'
                : 'Its operators will be able to log in again.'}
            </p>
            <div className="flex flex-wrap justify-end gap-3">
              <button type="button" className={secondaryButton} onClick={close}>
                Cancel
              </button>
              <button
                type="button"
                className={primaryButton}
                disabled={changeStatus.isPending}
                onClick={() => changeStatus.mutate(open.company)}
              >
                {changeStatus.isPending ? 'Saving…' : open.company.active ? 'Deactivate' : 'Activate'}
              </button>
            </div>
          </div>
        )}
      </Dialog>
    </div>
  )
}
