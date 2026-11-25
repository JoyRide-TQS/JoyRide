import type { ReactNode } from 'react'

/** A section of the operator's dashboard: a title, an optional control on the right and its content. */
export function DashboardSection({
  title,
  count,
  action,
  children,
}: {
  title: string
  /** How many items the section lists, shown next to the title */
  count?: number
  action?: ReactNode
  children: ReactNode
}) {
  const id = `dashboard-${title.toLowerCase().replaceAll(/[^a-z]+/g, '-')}`
  return (
    <section aria-labelledby={id} className="mt-10">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <h2 id={id} className="text-xl font-bold text-brand-navy">
          {title}
          {count !== undefined && <span className="ml-2 text-base font-medium text-gray-500">({count})</span>}
        </h2>
        {action}
      </div>
      {children}
    </section>
  )
}

/** AC14: a section with nothing to show says so. */
export function NothingToShow({ text }: { text: string }) {
  return (
    <p className="mt-4 border border-dashed border-gray-300 px-5 py-6 text-center text-sm text-gray-600">{text}</p>
  )
}

/** The frame of the dashboard's tables: scrolls sideways on narrow screens. */
export function DashboardTable({ label, head, children }: { label: string; head: string[]; children: ReactNode }) {
  return (
    <div className="mt-4 overflow-x-auto border border-gray-200 bg-white">
      <table aria-label={label} className="w-full min-w-[56rem] text-left text-sm">
        <thead className="border-b border-gray-200 bg-gray-50 text-xs font-semibold tracking-wide text-brand-navy uppercase">
          <tr>
            {head.map((column) => (
              <th key={column} scope="col" className="px-5 py-3">
                {column}
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-gray-100">{children}</tbody>
      </table>
    </div>
  )
}
