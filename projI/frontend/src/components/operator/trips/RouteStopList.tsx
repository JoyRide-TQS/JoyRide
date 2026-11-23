import type { RouteStop } from '../../../types/operator'
import { CloseIcon } from '../../tourist/icons'

/** A stop being edited; the key keeps each row's input while stops move up and down. */
export interface EditableStop extends RouteStop {
  key: number
}

const iconButton =
  'p-1.5 text-gray-500 hover:bg-gray-100 hover:text-brand-navy disabled:cursor-not-allowed disabled:opacity-30'

interface RouteStopListProps {
  stops: EditableStop[]
  /** The API's messages by field, e.g. "route" or "route[1].name" */
  errors: Record<string, string>
  onChange: (stops: EditableStop[]) => void
}

/** The stops of the route in order, to name, reorder or remove; they are added on the map. */
export function RouteStopList({ stops, errors, onChange }: RouteStopListProps) {
  function update(index: number, changes: Partial<RouteStop>) {
    onChange(stops.map((stop, i) => (i === index ? { ...stop, ...changes } : stop)))
  }

  function move(index: number, by: -1 | 1) {
    const next = [...stops]
    ;[next[index], next[index + by]] = [next[index + by], next[index]]
    onChange(next)
  }

  function remove(index: number) {
    onChange(stops.filter((_, i) => i !== index))
  }

  if (stops.length === 0) {
    return (
      <p className="mt-2 text-sm text-gray-500">
        No stops yet. Choose the departure hub, then click the map to add the other stops.
      </p>
    )
  }

  return (
    <ol className="mt-3 space-y-2">
      {stops.map((stop, index) => {
        const nameError = errors[`route[${index}].name`]
        const placeError = errors[`route[${index}].latitude`] ?? errors[`route[${index}].longitude`]
        const role = index === 0 ? 'Departure' : index === stops.length - 1 ? 'Arrival' : `Stop ${index + 1}`
        return (
          <li key={stop.key} className="flex items-start gap-3">
            <span
              aria-hidden="true"
              className={`mt-1.5 flex h-7 w-7 shrink-0 items-center justify-center text-xs font-bold text-white ${
                index === 0 || index === stops.length - 1 ? 'bg-brand-orange' : 'bg-brand-navy'
              }`}
            >
              {index + 1}
            </span>
            <div className="min-w-0 flex-1">
              <label htmlFor={`route-stop-${stop.key}`} className="sr-only">
                Name of stop {index + 1} ({role})
              </label>
              <input
                id={`route-stop-${stop.key}`}
                value={stop.name}
                onChange={(event) => update(index, { name: event.target.value })}
                required
                maxLength={255}
                placeholder={`${role} name`}
                aria-invalid={nameError ? true : undefined}
                className={`block w-full border bg-white px-3 py-1.5 text-sm focus:border-brand-navy focus:ring-2 focus:ring-brand-navy/20 focus:outline-none ${
                  nameError ? 'border-red-400' : 'border-gray-300'
                }`}
              />
              <p className="mt-0.5 text-xs text-gray-500">
                {role} · {stop.latitude.toFixed(5)}, {stop.longitude.toFixed(5)}
              </p>
              {(nameError || placeError) && <p className="mt-0.5 text-xs text-red-700">{nameError ?? placeError}</p>}
            </div>
            <div className="mt-1 flex shrink-0">
              <button
                type="button"
                className={iconButton}
                onClick={() => move(index, -1)}
                disabled={index === 0}
                aria-label={`Move stop ${index + 1} up`}
              >
                ↑
              </button>
              <button
                type="button"
                className={iconButton}
                onClick={() => move(index, 1)}
                disabled={index === stops.length - 1}
                aria-label={`Move stop ${index + 1} down`}
              >
                ↓
              </button>
              <button
                type="button"
                className={iconButton}
                onClick={() => remove(index)}
                aria-label={`Remove stop ${index + 1}`}
              >
                <CloseIcon className="h-4 w-4" />
              </button>
            </div>
          </li>
        )
      })}
    </ol>
  )
}
