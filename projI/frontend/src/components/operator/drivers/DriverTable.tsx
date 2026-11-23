import type { Driver } from '../../../types/operator'
import { formatDate, licencesText } from '../../../utils/licence'

/** The company's drivers as a table, one row per driver, in the backend's order (last name, then first name). */
export function DriverTable({ drivers, busy }: { drivers: Driver[]; busy: boolean }) {
  return (
    <div className="mt-6 overflow-x-auto border border-gray-200 bg-white">
      <table className="w-full min-w-[40rem] text-left text-sm" aria-busy={busy}>
        <thead className="border-b border-gray-200 bg-gray-50 text-xs font-semibold tracking-wide text-brand-navy uppercase">
          <tr>
            <th scope="col" className="px-5 py-3">Driver</th>
            <th scope="col" className="px-5 py-3">Licence number</th>
            <th scope="col" className="px-5 py-3">Categories</th>
            <th scope="col" className="px-5 py-3">Expires</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-gray-100">
          {drivers.map((driver) => (
            <tr key={driver.id}>
              <td className="px-5 py-4">
                <span className="font-semibold text-brand-navy">
                  {driver.firstName} {driver.lastName}
                </span>
              </td>
              <td className="px-5 py-4 font-mono text-gray-700">{driver.licenceNumber}</td>
              <td className="px-5 py-4 text-gray-600">{licencesText(driver.licenceCategories)}</td>
              <td className="px-5 py-4">
                <span className={driver.licenceExpired ? 'text-gray-500' : 'text-gray-600'}>
                  {formatDate(driver.licenceExpiry)}
                </span>
                {driver.licenceExpired && (
                  <span className="ml-2 inline-block bg-red-100 px-2.5 py-1 text-xs font-semibold text-red-800">
                    Expired
                  </span>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
