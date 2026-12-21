import type { RouteStop } from '../../../types/operator'
import { RoutePreview } from '../../shared/map/RoutePreview'

/** The trip's route under its facts: the map with its numbered stops, and their names in order. */
export function TripRouteSection({ route, title }: { route: RouteStop[]; title: string }) {
  if (route.length === 0) return null
  return (
    <section aria-labelledby="trip-route" className="mt-8">
      <h2 id="trip-route" className="text-xs font-semibold tracking-widest text-gray-500 uppercase">
        Route
      </h2>
      <div className="mt-4 border border-gray-200 bg-white">
        <RoutePreview stops={route} label={`Map of the route of ${title}`} interactive height="h-72" />
        <ol aria-label="Stops" className="divide-y divide-gray-100">
          {route.map((stop, index) => (
            <li key={`${index}-${stop.name}`} className="flex items-center gap-3 px-4 py-2.5 text-sm text-gray-700">
              <span
                aria-hidden="true"
                className={`flex h-6 w-6 shrink-0 items-center justify-center rounded-full text-xs font-bold text-white ${
                  index === 0 || index === route.length - 1 ? 'bg-brand-orange' : 'bg-brand-navy'
                }`}
              >
                {index + 1}
              </span>
              {stop.name}
            </li>
          ))}
        </ol>
      </div>
    </section>
  )
}
