import { useState, type FormEvent } from 'react'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { AccountProfileForm, AccountRolesForm, CreateAccountForm } from '../../components/admin/AccountForms'
import { inputClass } from '../../components/admin/FormField'
import { Initial } from '../../components/admin/Initial'
import { StatusBadge } from '../../components/admin/StatusBadge'
import { dangerRowButton, rowButton, tableCard, tableHead, tableRow } from '../../components/admin/ui'
import { Dialog } from '../../components/operator/Dialog'
import { EmptyState, LoadError, Notice, PageHeader } from '../../components/operator/PageParts'
import { errorMessage, primaryButton, secondaryButton } from '../../components/operator/ui'
import type { Role } from '../../contexts/AuthContext'
import { adminKeys, listAccounts, setAccountEnabled } from '../../services/admin'
import type { Account } from '../../types/admin'

const PAGE_SIZE = 20

const ROLE_LABELS: Record<Role, string> = { TOURIST: 'Tourist', OPERATOR: 'Operator', ADMIN: 'Admin' }

type Open =
  | { kind: 'none' }
  | { kind: 'create' }
  | { kind: 'profile'; account: Account }
  | { kind: 'roles'; account: Account }
  | { kind: 'status'; account: Account }

function nameOf(account: Account): string {
  return [account.firstName, account.lastName].filter(Boolean).join(' ') || (account.email ?? 'No name')
}

/**
 * Every account of the platform (SCRUM-48): the admin finds an account, edits its email and names, sets its roles
 * (an operator's company too) and deactivates it, so it can no longer log in.
 */
export function AccountsPage() {
  const queryClient = useQueryClient()
  const [searchText, setSearchText] = useState('')
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)
  const [open, setOpen] = useState<Open>({ kind: 'none' })
  const [notice, setNotice] = useState<{ tone: 'success' | 'error'; text: string } | null>(null)

  const accounts = useQuery({
    queryKey: adminKeys.accountPage(search, page),
    queryFn: ({ signal }) => listAccounts(search, page, PAGE_SIZE, signal),
    placeholderData: keepPreviousData,
  })

  const changeStatus = useMutation({
    mutationFn: (account: Account) => setAccountEnabled(account.id, !account.enabled),
    onSuccess: async (saved) => {
      await queryClient.invalidateQueries({ queryKey: adminKeys.accounts })
      setNotice({
        tone: 'success',
        text: saved.enabled ? `${nameOf(saved)} can log in again.` : `${nameOf(saved)} can no longer log in.`,
      })
      setOpen({ kind: 'none' })
    },
    onError: (error) => {
      setNotice({ tone: 'error', text: errorMessage(error, 'Could not change the account. Try again.') })
      setOpen({ kind: 'none' })
    },
  })

  const close = () => setOpen({ kind: 'none' })
  const saved = (text: string) => {
    setNotice({ tone: 'success', text })
    close()
  }

  function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSearch(searchText.trim())
    setPage(0)
  }

  const total = accounts.data?.total ?? 0
  const lastPage = Math.max(0, Math.ceil(total / PAGE_SIZE) - 1)

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <PageHeader eyebrow="Admin" title="Accounts">
        <button type="button" className={primaryButton} onClick={() => setOpen({ kind: 'create' })}>
          Create account
        </button>
      </PageHeader>
      <p className="mt-3 max-w-2xl text-gray-600">
        Tourists, operators and admins. Tourists sign up themselves; create operators and admins here.
      </p>

      <form role="search" onSubmit={handleSearch} className="mt-6 flex max-w-xl gap-3">
        <label htmlFor="account-search" className="sr-only">
          Search accounts
        </label>
        <input
          id="account-search"
          type="search"
          value={searchText}
          onChange={(event) => setSearchText(event.target.value)}
          maxLength={255}
          placeholder="Email or name"
          className={`${inputClass} mt-0 border-gray-300`}
        />
        <button type="submit" className={secondaryButton}>
          Search
        </button>
      </form>

      {notice && (
        <Notice tone={notice.tone} onDismiss={() => setNotice(null)}>
          {notice.text}
        </Notice>
      )}

      <section aria-label="Accounts" aria-busy={accounts.isFetching}>
        {accounts.isPending && <p className="mt-6 text-gray-600">Loading accounts…</p>}
        {accounts.isError && (
          <LoadError title="Could not load the accounts" error={accounts.error} onRetry={() => void accounts.refetch()} />
        )}
        {accounts.data && accounts.data.items.length === 0 && (
          <EmptyState title="No accounts found" text={search ? `Nothing matches “${search}”.` : undefined} />
        )}
        {accounts.data && accounts.data.items.length > 0 && (
          <>
            <div className={tableCard}>
              <table className="w-full min-w-[60rem] text-left text-sm">
                <thead className={tableHead}>
                  <tr>
                    <th scope="col" className="px-5 py-3">Account</th>
                    <th scope="col" className="px-5 py-3">Roles</th>
                    <th scope="col" className="px-5 py-3">Company</th>
                    <th scope="col" className="px-5 py-3">Status</th>
                    <th scope="col" className="px-5 py-3 text-right">
                      <span className="sr-only">Actions</span>
                    </th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-gray-100">
                  {accounts.data.items.map((account) => (
                    <tr key={account.id} className={`${tableRow} ${account.enabled ? '' : 'text-gray-500'}`}>
                      <td className="px-5 py-4">
                        <div className="flex items-center gap-3">
                          <Initial name={nameOf(account)} />
                          <span>
                            <span className="block font-semibold text-brand-navy">{nameOf(account)}</span>
                            <span className="block text-gray-500">{account.email}</span>
                          </span>
                        </div>
                      </td>
                      <td className="px-5 py-4">
                        <span className="flex flex-wrap gap-1.5">
                          {account.roles.length === 0 && <span className="text-gray-400">None</span>}
                          {account.roles.map((role) => (
                            <span key={role} className="bg-brand-yellow/25 px-2 py-0.5 text-xs font-semibold text-brand-navy">
                              {ROLE_LABELS[role]}
                            </span>
                          ))}
                        </span>
                      </td>
                      <td className="px-5 py-4 text-gray-600">{account.companyName ?? '—'}</td>
                      <td className="px-5 py-4">
                        <StatusBadge active={account.enabled} />
                      </td>
                      <td className="px-5 py-4">
                        <div className="flex flex-wrap justify-end gap-2">
                          <button type="button" className={rowButton} aria-label={`Edit ${nameOf(account)}`}
                            onClick={() => setOpen({ kind: 'profile', account })}>
                            Edit
                          </button>
                          <button type="button" className={rowButton} aria-label={`Roles of ${nameOf(account)}`}
                            onClick={() => setOpen({ kind: 'roles', account })}>
                            Roles
                          </button>
                          <button type="button" className={account.enabled ? dangerRowButton : rowButton}
                            aria-label={`${account.enabled ? 'Deactivate' : 'Activate'} ${nameOf(account)}`}
                            onClick={() => setOpen({ kind: 'status', account })}>
                            {account.enabled ? 'Deactivate' : 'Activate'}
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <nav aria-label="Pages of accounts" className="mt-4 flex items-center justify-between gap-4 text-sm text-gray-600">
              <span>
                {page * PAGE_SIZE + 1}–{page * PAGE_SIZE + accounts.data.items.length} of {total}
              </span>
              <span className="flex gap-2">
                <button type="button" className={secondaryButton} disabled={page === 0} onClick={() => setPage(page - 1)}>
                  Previous
                </button>
                <button type="button" className={secondaryButton} disabled={page >= lastPage}
                  onClick={() => setPage(page + 1)}>
                  Next
                </button>
              </span>
            </nav>
          </>
        )}
      </section>

      <Dialog open={open.kind === 'create'} size="lg" title="Create an account" onClose={close}>
        {open.kind === 'create' && (
          <CreateAccountForm onCancel={close}
            onSaved={(account) => saved(`${nameOf(account)} was created. They log in with the temporary password.`)} />
        )}
      </Dialog>

      <Dialog open={open.kind === 'profile'} size="lg"
        title={open.kind === 'profile' ? `Edit ${nameOf(open.account)}` : ''} onClose={close}>
        {open.kind === 'profile' && (
          <AccountProfileForm key={open.account.id} account={open.account} onCancel={close}
            onSaved={(account) => saved(`${nameOf(account)} was updated.`)} />
        )}
      </Dialog>

      <Dialog open={open.kind === 'roles'} size="lg"
        title={open.kind === 'roles' ? `Roles of ${nameOf(open.account)}` : ''} onClose={close}>
        {open.kind === 'roles' && (
          <AccountRolesForm key={open.account.id} account={open.account} onCancel={close}
            onSaved={(account) => saved(`The roles of ${nameOf(account)} were saved.`)} />
        )}
      </Dialog>

      <Dialog open={open.kind === 'status'}
        title={open.kind === 'status' ? `${open.account.enabled ? 'Deactivate' : 'Activate'} ${nameOf(open.account)}?` : ''}
        onClose={close}>
        {open.kind === 'status' && (
          <div className="space-y-5">
            <p className="text-gray-700">
              {open.account.enabled
                ? 'They will be logged out and will not be able to log in again until the account is activated.'
                : 'They will be able to log in again.'}
            </p>
            <div className="flex flex-wrap justify-end gap-3">
              <button type="button" className={secondaryButton} onClick={close}>
                Cancel
              </button>
              <button type="button" className={primaryButton} disabled={changeStatus.isPending}
                onClick={() => changeStatus.mutate(open.account)}>
                {changeStatus.isPending ? 'Saving…' : open.account.enabled ? 'Deactivate' : 'Activate'}
              </button>
            </div>
          </div>
        )}
      </Dialog>
    </div>
  )
}
