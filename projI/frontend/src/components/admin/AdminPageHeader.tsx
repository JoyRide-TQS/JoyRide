import type { ReactNode } from 'react'

/**
 * The header of every admin page: the title, a short description under it, and the page's main action on the right
 * (e.g. Register company). No eyebrow: the admin navigation already says where you are.
 */
export function AdminPageHeader({
  title,
  description,
  children,
}: {
  title: string
  description: ReactNode
  children?: ReactNode
}) {
  return (
    <header className="flex flex-wrap items-start justify-between gap-4">
      <div className="max-w-2xl">
        <h1 className="text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">{title}</h1>
        <p className="mt-3 text-gray-600">{description}</p>
      </div>
      {children && <div className="shrink-0">{children}</div>}
    </header>
  )
}
