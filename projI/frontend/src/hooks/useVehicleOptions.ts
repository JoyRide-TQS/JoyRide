import { useQuery } from '@tanstack/react-query'
import {
  listEnergyTypes,
  listLicenceCategories,
  listVehicleTypes,
  vehicleOptionKeys,
} from '../services/vehicleOptions'
import type { VehicleOption } from '../types/operator'

/** The platform's lists hardly ever change, so they are fetched once per visit. */
const ONCE = { staleTime: Infinity, gcTime: Infinity } as const

/** The choices of the vehicle form, from the backend: vehicle types, energy types and licence categories. */
export function useVehicleOptions() {
  const types = useQuery({
    queryKey: vehicleOptionKeys.types,
    queryFn: ({ signal }) => listVehicleTypes(signal),
    ...ONCE,
  })
  const energyTypes = useQuery({
    queryKey: vehicleOptionKeys.energyTypes,
    queryFn: ({ signal }) => listEnergyTypes(signal),
    ...ONCE,
  })
  const licenceCategories = useQuery({
    queryKey: vehicleOptionKeys.licenceCategories,
    queryFn: ({ signal }) => listLicenceCategories(signal),
    ...ONCE,
  })
  return { types, energyTypes, licenceCategories }
}

/** The label of a value, or the value itself while the list loads or if the list doesn't have it. */
export function optionLabel(options: VehicleOption[] | undefined, value: string): string {
  return options?.find((option) => option.value === value)?.label ?? value
}
