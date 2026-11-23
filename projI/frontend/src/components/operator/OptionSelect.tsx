import type { SelectHTMLAttributes } from 'react'
import type { UseQueryResult } from '@tanstack/react-query'
import type { VehicleOption } from '../../types/operator'

interface OptionSelectProps extends Omit<SelectHTMLAttributes<HTMLSelectElement>, 'value'> {
  value: string
  options: UseQueryResult<VehicleOption[]>
  placeholder: string
}

/**
 * A required select of a list the backend gives (types, energy types, licence categories), in the vehicle and driver
 * forms. While the list loads, or if it can't be loaded, the select says so and can't be used; the value already
 * chosen always stays shown.
 */
export function OptionSelect({ options, placeholder, disabled, ...props }: OptionSelectProps) {
  const choices = options.data ?? []
  const status = options.isPending ? 'Loading…' : options.isError ? 'Could not load the choices' : placeholder
  return (
    <select {...props} required disabled={disabled || !options.data}>
      <option value="" disabled>
        {status}
      </option>
      {choices.map((option) => (
        <option key={option.value} value={option.value}>
          {option.label}
        </option>
      ))}
      {props.value && !choices.some((option) => option.value === props.value) && (
        <option value={props.value}>{props.value}</option>
      )}
    </select>
  )
}
