/** A yellow square with the first letter of a name, left of the name in the admin tables. */
export function Initial({ name }: { name: string }) {
  return (
    <span
      aria-hidden="true"
      className="flex h-10 w-10 shrink-0 items-center justify-center bg-brand-yellow/25 font-bold text-brand-navy"
    >
      {name.trim().charAt(0).toUpperCase() || '?'}
    </span>
  )
}
