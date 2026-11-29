import type { ReactNode } from 'react'

/** A small label with a coloured background, for a state (Active, Down). */
export function Badge({ colours, children }: { colours: string; children: ReactNode }) {
  return <span className={`inline-block px-2.5 py-1 text-xs font-semibold ${colours}`}>{children}</span>
}

/** Whether a company or an account is active; inactive ones cannot be used to log in. */
export function StatusBadge({ active }: { active: boolean }) {
  return (
    <Badge colours={active ? 'bg-emerald-50 text-emerald-800' : 'bg-gray-100 text-gray-600'}>
      {active ? 'Active' : 'Deactivated'}
    </Badge>
  )
}
