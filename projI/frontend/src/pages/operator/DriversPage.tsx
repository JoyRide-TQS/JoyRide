import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Dialog } from '../../components/operator/Dialog'
import { DriverForm } from '../../components/operator/drivers/DriverForm'
import { DriverTable } from '../../components/operator/drivers/DriverTable'
import { EmptyState, LoadError, LoadingBlocks, Notice, PageHeader } from '../../components/operator/PageParts'
import { primaryButton } from '../../components/operator/ui'
import { driverKeys, listDrivers } from '../../services/drivers'

/**
 * The drivers of the operator's company (SCRUM-53), with their driving licence; a licence that has expired since the
 * driver was registered is marked. The operator registers drivers in a form on top of the page. Drivers have no
 * account on JoyRide.
 */
export function DriversPage() {
  const [registering, setRegistering] = useState(false)
  const [savedMessage, setSavedMessage] = useState<string | null>(null)

  const drivers = useQuery({ queryKey: driverKeys.all, queryFn: ({ signal }) => listDrivers(signal) })
  const expired = drivers.data?.filter((driver) => driver.licenceExpired).length ?? 0

  function startRegistering() {
    setSavedMessage(null)
    setRegistering(true)
  }

  const registerButton = (
    <button type="button" className={primaryButton} onClick={startRegistering}>
      Register driver
    </button>
  )

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <PageHeader eyebrow="Operator" title="Drivers">
        {drivers.data && drivers.data.length > 0 && registerButton}
      </PageHeader>
      <p className="mt-3 max-w-2xl text-gray-600">
        The people who drive your company's vehicles. They don't get an account on JoyRide.
      </p>

      {savedMessage && (
        <Notice tone="success" onDismiss={() => setSavedMessage(null)}>
          {savedMessage}
        </Notice>
      )}

      <section aria-label="Your drivers" aria-busy={drivers.isFetching}>
        {drivers.isPending && <LoadingBlocks label="Loading drivers" />}
        {drivers.isError && (
          <LoadError title="Could not load the drivers" error={drivers.error} onRetry={() => void drivers.refetch()} />
        )}
        {drivers.data && drivers.data.length === 0 && (
          <EmptyState title="No drivers yet" text="Register your company's drivers to assign them to vehicles and trips.">
            {registerButton}
          </EmptyState>
        )}
        {drivers.data && drivers.data.length > 0 && (
          <>
            {expired > 0 && (
              <p className="mt-6 border border-brand-yellow bg-brand-yellow/15 px-4 py-3 text-sm text-brand-navy">
                {expired === 1 ? '1 driver has' : `${expired} drivers have`} an expired licence.
              </p>
            )}
            <DriverTable drivers={drivers.data} busy={drivers.isFetching} />
          </>
        )}
      </section>

      <Dialog open={registering} size="lg" title="Register a driver" onClose={() => setRegistering(false)}>
        {registering && (
          <DriverForm
            onCancel={() => setRegistering(false)}
            onSaved={(saved) => {
              setSavedMessage(`${saved.firstName} ${saved.lastName} was registered.`)
              setRegistering(false)
            }}
          />
        )}
      </Dialog>
    </div>
  )
}
