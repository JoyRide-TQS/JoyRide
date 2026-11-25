import type { ReactNode } from 'react'

/**
 * A section of the operator's dashboard: a title with how many items it lists, an optional control on the right and
 * its content. Its id is the anchor the "At a glance" cards link to.
 */
export function DashboardSection({
  id,
  title,
  count,
  action,
  children,
}: {
  id: string
  title: string
  /** How many items the section lists, shown next to the title */
  count?: number
  action?: ReactNode
  children: ReactNode
}) {
  return (
    <section id={id} aria-labelledby={`${id}-title`} className="mt-12 scroll-mt-24">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <h2 id={`${id}-title`} className="text-xl font-bold text-brand-navy">
          {title}
          {count !== undefined && (
            <span className="ml-2 inline-block bg-brand-navy/10 px-2 py-0.5 align-middle text-sm font-semibold">
              {count}
            </span>
          )}
        </h2>
        {action}
      </div>
      {children}
    </section>
  )
}

/** AC14: a section with nothing to show says so, in a few words. */
export function NothingToShow({ title }: { title: string }) {
  return (
    <p className="mt-4 border border-dashed border-gray-300 px-5 py-6 text-center text-sm font-medium text-gray-500">
      {title}
    </p>
  )
}

/** A column of the dashboard's tables: its name, with an icon before it when there is one. */
export interface Column {
  text: string
  icon?: ReactNode
}

/** The frame of the dashboard's tables: scrolls sideways on narrow screens. */
export function DashboardTable({ label, head, children }: { label: string; head: Column[]; children: ReactNode }) {
  return (
    <div className="mt-4 overflow-x-auto border border-gray-200 bg-white">
      <table aria-label={label} className="w-full min-w-[48rem] text-left text-sm">
        <thead className="border-b border-gray-200 bg-gray-50 text-xs font-semibold tracking-wide text-brand-navy uppercase">
          <tr>
            {head.map((column) => (
              <th key={column.text} scope="col" className="px-5 py-3">
                <span className="inline-flex items-center gap-1.5">
                  {column.icon}
                  {column.text}
                </span>
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-gray-100">{children}</tbody>
      </table>
    </div>
  )
}

/** A thin bar for how full something is (seats, energy), with the numbers as text next to it. */
export function Meter({ value, max, tone, label }: { value: number; max: number; tone: string; label: string }) {
  const percent = max > 0 ? Math.min(100, Math.max(0, (value / max) * 100)) : 0
  return (
    <span className="flex items-center gap-2">
      <span aria-hidden="true" className="h-1.5 w-16 shrink-0 bg-gray-200">
        <span className={`block h-full ${tone}`} style={{ width: `${percent}%` }} />
      </span>
      <span className="whitespace-nowrap">{label}</span>
    </span>
  )
}
