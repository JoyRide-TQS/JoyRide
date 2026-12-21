import type { TouristDashboard } from '../../../types/dashboard'
import { formatPrice } from '../../../utils/tripFormat'

/** AC2: what the tourist has spent: everything paid minus everything refunded. */
export function SpendingSummary({ charges }: { charges: TouristDashboard['charges'] }) {
  return (
    <section aria-labelledby="total-spent" className="border border-gray-200 bg-white p-6 shadow-sm">
      <h2 id="total-spent" className="text-sm font-semibold tracking-widest text-brand-orange-dark uppercase">
        Total spent
      </h2>
      <p className="mt-2 text-4xl font-bold text-brand-navy">{formatPrice(charges.totalSpent)}</p>
      <dl className="mt-4 space-y-1 border-t border-gray-100 pt-4 text-sm">
        <div className="flex justify-between gap-4">
          <dt className="text-gray-600">Paid</dt>
          <dd className="font-medium text-brand-navy">{formatPrice(charges.totalPaid)}</dd>
        </div>
        <div className="flex justify-between gap-4">
          <dt className="text-gray-600">Refunded</dt>
          <dd className="font-medium text-green-700">−{formatPrice(charges.totalRefunded)}</dd>
        </div>
      </dl>
    </section>
  )
}
